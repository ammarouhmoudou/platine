package app.classic;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The movie that is open, the counterpart of Playback. It gives the orders to the host's VideoPlayer, and gives up on
 * one that does not open or stops moving: the player may be stuck by then, so the clock for that is here.
 *
 * Three prefs, all by Movie.key():
 *   video.trying   the movie being opened, written before the player gets the file and gone once it has played a while.
 *                  Still there at the next start means that the player went down with it: that movie asks first then.
 *                  A second word says that it was opened with another audio track than its first.
 *   video.known    "key good" (it has played) or "key bad" (it took the player down, or never opened), one per line,
 *                  newest first.
 *   video.places   "key ms", where each movie was left, one per line, newest first.
 * And two that are choices for every movie, as tags (Movies.tags, Movie.SubFile), found again by language:
 *   video.audio    "" = the first track of the file.
 *   video.subs     "off" = none.
 * One that is gone most of the time:
 *   video.untried  "was:" and video.audio as it was before a choice that no movie has been heard with yet.
 *
 * Everything here runs on the UI thread.
 */
final class MoviePlayback implements VideoPlayer.Listener {
    static final int CLOSED = 0, OPENING = 1, RUNNING = 2, PARKED = 3;     // PARKED: a movie and its place, no player
    static final int OPEN_MAX_MS = 15000;        // longest a movie may take to open
    static final int STALL_MS = 10000;           // longest it may stand still while it should play
    static final int TAIL_MS = 3000;             // standing still this close to the end is the end
    static final int PROVEN_MS = 10000;          // played this long, the movie is no danger to the player
    static final int SETTLE_MS = 400;            // the wheel has been still this long: now the movie jumps
    static final int KEEP_MS = 30000;            // while playing, the place is saved this often
    static final int EARLY_MS = 30000;           // no place is kept before this one, nor in the last LATE_PERCENT
    static final int LATE_PERCENT = 3;
    static final String TRYING = "video.trying", KNOWN = "video.known", PLACES = "video.places";
    static final String AUDIO = "video.audio", SUBS = "video.subs", OFF = "off";
    static final String UNTRIED = "video.untried", WAS = "was:";
    private static final int WATCH_MS = 500;
    private static final String BAD = "bad", GOOD = "good";

    private final ClassicView v;
    private final Notes known, places;
    private VideoPlayer player;                  // the host's, while it has the movie
    private Movie movie;
    private int state = CLOSED;
    private int run;                             // how the player names this movie; 0 = it has none
    private int at;                              // the place while there is no player to ask
    private int target = -1;                     // where a scrub has got to; the movie itself is not there yet
    private boolean settling;                    // `landing` is waiting
    private int length;
    private int width, height;                   // of the picture in the file; 0 = not known
    private int[] frame;                         // where it goes on the screen
    private boolean picture;                     // and whether it is there

    private int audio;                           // the chosen track, of the header's
    private int heard;                           // the one the player has: another one until carryOn()
    private boolean waits;                       // the list of choices is up, and the movie plays on after it
    private int sub = -1;                        // the chosen one of movie.subs, -1 = none
    private Subtitles text;                      // what is in it, null until it has been read
    private int reads;                           // counts files: one that is read too late is dropped

    private int seen;                            // the last place the player gave, see reached()
    private int still, moved, unsaved;           // for `watch`: ms since it moved, in all, since the place was saved

    MoviePlayback(ClassicView v) {
        this.v = v;
        known = new Notes(v, KNOWN, 60);
        places = new Notes(v, PLACES, 40);
    }

    /** The view starts, or has another host: reads what was saved. A mark that is still there is a movie that went wrong. */
    void load() {
        known.load();
        places.load();
        String[] trying = v.pref(TRYING).split(" ");
        if (trying.length == 0 || trying[0].length() == 0) return;       // none, or damaged
        known.put(trying[0], BAD);
        if (trying.length > 1) {                 // that may have been it: not the same way again
            v.storePref(AUDIO, "");
            tried();
        }
        v.storePref(TRYING, "");
    }

    /** Settings were reset. What is known about the movies is not a setting: it is saved again. The choices are gone. */
    void saveAgain() {
        known.save();
        places.save();
    }

    // ---- what is known about a movie ----

    /** It took the player down the last time, or never opened. */
    boolean bad(Movie m) { return BAD.equals(known.get(m.key())); }
    /** It has played on this player. */
    boolean good(Movie m) { return GOOD.equals(known.get(m.key())); }

    /** Where the movie was left, in ms; 0 = at its start. */
    int place(Movie m) {
        String s = places.get(m.key());
        try { return s == null ? 0 : Math.max(0, Integer.parseInt(s)); } catch (NumberFormatException e) { return 0; }
    }

    void forget(Movie m) { places.put(m.key(), null); }

    // ---- state ----

    boolean isOpen() { return state != CLOSED; }
    Movie movie() { return movie; }
    int state() { return state; }
    /** It plays, or will as soon as it is open. */
    boolean playing() { return player != null && player.isPlaying(); }
    /** The picture is behind the interface. */
    boolean pictureOn() { return state == RUNNING && picture; }
    /** Left, top, right, bottom of the picture, in board pixels. */
    int[] frame() { return frame; }
    int lengthMs() { return length; }
    int positionMs() { return target >= 0 ? target : state == RUNNING ? reached() : at; }

    /**
     * Where the player is. One whose media process has just died can say 0 before it says so. Without a jump to the start
     * that is no place, or the one that was saved would be lost: the last one counts.
     */
    private int reached() {
        int ms = player.positionMs();
        return ms > 0 ? ms : seen;
    }

    // ---- orders ----

    /** Opens a movie where it was left, in place of the music. */
    void open(Movie m) {
        close();
        movie = m;
        length = m.info.lengthMs;
        width = m.info.width;
        height = m.info.height;
        at = place(m);
        audio = Movies.track(m.info, v.pref(AUDIO));
        sub = Movies.subtitles(m.subs, v.pref(SUBS));
        v.radio().leave();
        v.playback().rest();                     // first: memory and the decoder go to the movie
        start();
        readText();
    }

    /** Hands the movie to the player, at `at` and with the chosen audio track. */
    private void start() {
        state = OPENING;
        heard = audio;
        VideoPlayer p = v.hostVideo();
        if (p == null || !movie.unchanged()) {   // another file than the one whose header was read: it could be any
            v.postDelayed(unread, 0);            // later: the screen that opened it is not even up yet
        } else {
            v.storePref(TRYING, movie.key() + (audio == Movies.first(movie.info) ? "" : " audio"));
            player = p;
            p.setListener(this);
            applyVolume();
            reframe();
            run = p.open(movie, at, audio);
            v.postDelayed(tooLong, OPEN_MAX_MS);
        }
        v.filmChanged();
    }

    /** Lets go of the movie and keeps its place. Does nothing when none is open. */
    void close() {
        if (state == CLOSED) return;
        keep();
        stop();
        state = CLOSED;
        movie = null;
        text = null;
        reads++;
        v.filmChanged();
    }

    /** The screen goes off: the player is freed, the movie stays at its place until toggle(). */
    void park() {
        if (state == CLOSED || state == PARKED) return;
        keep();
        stop();
        state = PARKED;
        v.filmChanged();
    }

    private void stop() {
        v.removeCallbacks(tooLong);
        v.removeCallbacks(unread);
        v.removeCallbacks(watch);
        v.removeCallbacks(landing);
        at = positionMs();
        run = 0;                                 // whatever the player still says is about a movie that is gone
        target = -1;
        settling = false;
        picture = false;
        waits = false;
        if (player == null) return;
        player.close();
        player = null;
        proven();
    }

    /** Play or pause. */
    void toggle() {
        if (state == PARKED) { start(); return; }
        if (player == null) return;
        land();
        if (player.isPlaying()) { player.pause(); keep(); } else player.play();
        watch();
        v.filmChanged();
    }

    /**
     * Moves the place by ms. The movie follows when this has rested for SETTLE_MS, or at land(): every jump restarts
     * the decoder, and one for each click of the wheel would keep it busy long after the wheel has stopped.
     */
    void aim(int ms) {
        if (state == CLOSED) return;
        long end = length > 0 ? Math.max(0, length - 1000) : Integer.MAX_VALUE;
        int to = (int) Math.max(0, Math.min(end, (long) positionMs() + ms));
        if (state == PARKED) {
            at = to;
        } else {
            target = to;
            settling = true;
            v.removeCallbacks(landing);
            v.postDelayed(landing, SETTLE_MS);
        }
        v.filmChanged();
    }

    /** The movie goes where aim() has got to. */
    void land() {
        v.removeCallbacks(landing);
        settling = false;
        if (target < 0 || state != RUNNING) return;      // still opening: opened() does it
        player.seekTo(target);
        seen = target;
        target = -1;
        watch();
    }

    private final Runnable landing = new Runnable() {
        public void run() { land(); }
    };

    void applyVolume() { if (player != null) player.setVolume(v.playback().volumePercent() / 100f); }

    /** The size of the picture or the subtitles have changed: its place, for the screen and for the player. */
    private void reframe() {
        frame = fit(width, height, sub >= 0);
        if (player != null) player.place(frame[0], frame[1], frame[2], frame[3]);
    }

    /**
     * The largest place on the screen for a picture of this shape: left, top, right, bottom. In the middle, or higher up
     * when there are subtitles: under a 16:9 picture three lines have room then, and cover nothing.
     */
    static int[] fit(int w, int h, boolean subs) {
        int W = ClassicView.REF_W, H = ClassicView.REF_H;
        if (w <= 0 || h <= 0) return new int[]{ 0, 0, W, H };
        float s = Math.min(W / (float) w, H / (float) h);
        int fw = Math.max(2, Math.min(W, Math.round(w * s))), fh = Math.max(2, Math.min(H, Math.round(h * s)));
        int l = (W - fw) / 2, t = subs ? Math.max(0, (H * 3 / 4 - fh) / 2) : (H - fh) / 2;
        return new int[]{ l, t, l + fw, t + fh };
    }

    // ---- audio and subtitles ----

    /** The chosen audio track, and the chosen one of movie().subs; -1 = none. */
    int audio() { return audio; }
    int sub() { return sub; }

    /** The list of choices comes up: the movie waits behind it. */
    void browse() {
        boolean on = playing();
        if (on) toggle();
        waits = on;
    }

    /** The list is gone: the movie goes on if it did before, with the audio track that is chosen now. */
    void carryOn() {
        boolean on = waits;
        waits = false;
        if (state == PARKED && on) start();
        else if (player == null) return;
        else if (audio != heard) reopen(on);     // a player only promises to change the track before it has started
        else if (on && !player.isPlaying()) toggle();
    }

    /** Play was pressed in the list: once it is gone the movie plays, also one that was paused before. */
    void playAfter() { waits = true; }

    /** Closes the movie and opens it again, at the same place. */
    private void reopen(boolean plays) {
        stop();
        start();
        if (!plays && player != null) player.pause();
        v.filmChanged();
    }

    /** For this movie, from carryOn() on, and for the ones after it. */
    void setAudio(int i) {
        if (v.pref(UNTRIED).length() == 0) v.storePref(UNTRIED, WAS + v.pref(AUDIO));
        audio = i;
        v.storePref(AUDIO, Movies.tags(movie.info).get(i));
    }

    /** For this movie, at once, and for the ones after it. -1 = none. */
    void setSub(int i) {
        v.storePref(SUBS, i < 0 ? OFF : movie.subs.get(i).tag);
        if (i == sub) return;
        sub = i;
        reframe();
        readText();
        v.filmChanged();
    }

    private void readText() {
        text = null;
        final int mine = ++reads;
        if (sub < 0) return;
        final File f = movie.subs.get(sub).file;
        final Subtitles[] got = new Subtitles[1];
        v.host().background(() -> {
            try { got[0] = Subtitles.read(f); } catch (IOException e) { /* said below */ }
        }, () -> {
            if (mine != reads) return;
            if (got[0] != null && got[0].count() > 0) {
                text = got[0];
            } else {                             // off for this movie; the choice stays, for the next one
                sub = -1;
                reframe();
                v.toast("Cannot read these subtitles");
            }
            v.filmChanged();
        });
    }

    /** The subtitles to show now, or null. The same array until they change. */
    String[] lines() { return text == null ? null : text.at(positionMs()); }

    /** How long the movie has to play until lines() changes; very long = never. */
    int nextLineMs() { return text == null ? Integer.MAX_VALUE : text.nextChangeMs(positionMs()) - positionMs(); }

    /** The chosen audio track has been heard, or is given up: there is no way back to the one before. */
    private void tried() { if (v.pref(UNTRIED).length() > 0) v.storePref(UNTRIED, ""); }

    // ---- the place, and the mark ----

    /** In the closing titles, or so close to the end that it counts as the end. */
    private boolean late(int ms) { return length > 0 && ms >= length - Math.max(TAIL_MS, (long) length * LATE_PERCENT / 100); }

    /** Saves the place. The first moments and the closing titles are none: then the movie starts from its beginning. */
    private void keep() {
        unsaved = 0;
        int ms = positionMs();
        String now = ms < EARLY_MS || late(ms) ? null : String.valueOf(ms), had = places.get(movie.key());
        if (now == null ? had != null : !now.equals(had)) places.put(movie.key(), now);
    }

    /** The movie being opened did the player no harm, or is not open any more. */
    private void proven() { if (v.pref(TRYING).length() > 0) v.storePref(TRYING, ""); }

    /** The movie went wrong before it was proven. When it was opened with another audio track, the next try is without. */
    private void blameAudio() {
        if (heard == Movies.first(movie.info) || v.pref(TRYING).length() == 0) return;
        v.storePref(AUDIO, "");
        tried();
    }

    // ---- the clock ----

    private final Runnable tooLong = new Runnable() {
        public void run() {
            known.put(movie.key(), BAD);
            blameAudio();
            over("Cannot play this movie", "It took too long to open\nConvert it on a PC");
        }
    };

    private final Runnable unread = new Runnable() {
        public void run() { over("Cannot play this movie", "The file could not be read\nTry again in a moment"); }
    };

    /** Starts counting afresh: after an order the place may stand still for a moment, or jump. */
    private void watch() {
        v.removeCallbacks(watch);
        still = 0;
        if (state != RUNNING) return;
        seen = reached();
        if (!player.isPlaying()) return;
        v.postDelayed(watch, WATCH_MS);
    }

    private final Runnable watch = new Runnable() {
        public void run() {
            int now = reached();
            if (now == seen) {
                still += WATCH_MS;
                if (still >= STALL_MS) {
                    if (length > 0 && length - now <= TAIL_MS) finished(); else stopped();
                    return;
                }
            } else {
                seen = now;
                still = 0;
                moved += WATCH_MS;
                unsaved += WATCH_MS;
                if (moved == PROVEN_MS) {
                    if (!good(movie)) known.put(movie.key(), GOOD);
                    proven();
                }
                if (unsaved >= KEEP_MS) keep();
            }
            v.postDelayed(this, WATCH_MS);
        }
    };

    // ---- what the player says ----

    public void opened(int run, int lengthMs, int width, int height, int track) {
        if (run != this.run || state != OPENING) return;
        v.removeCallbacks(tooLong);
        state = RUNNING;
        seen = at;
        moved = unsaved = 0;
        if (lengthMs > 0) length = lengthMs;
        if (width > 0 && height > 0) {           // the player knows better than the header, which can be about other pixels
            this.width = width;
            this.height = height;
            reframe();
        }
        if (track != heard) {
            if (audio == heard) {                // no other one was chosen meanwhile
                audio = track;
                String was = v.pref(UNTRIED);
                if (was.startsWith(WAS)) v.storePref(AUDIO, was.substring(WAS.length()));
                tried();
            }
            heard = track;
            v.toast("This player cannot change the audio");
        } else if (Movies.tags(movie.info).indexOf(v.pref(AUDIO)) == track) {
            tried();
        }
        if (!settling) land();
        watch();
        v.filmChanged();
    }

    public void picture(int run) {
        if (run != this.run) return;
        picture = true;
        v.filmChanged();
    }

    public void changed(int run) {
        if (run != this.run) return;
        waits = false;
        keep();
        watch();
        v.filmChanged();
    }

    /**
     * Only believed near the end: the system's MKV reader also says it when a piece in the middle cannot be read. While the
     * wheel scrubs, the movie plays on underneath: when it ends there it is opened again where the wheel has got to.
     */
    public void ended(int run) {
        if (run != this.run) return;
        if (target >= 0 && (length <= 0 || target < length - TAIL_MS)) reopen(playing());
        else if (length <= 0 || late(positionMs())) finished();
        else stopped();
    }

    public void failed(int run, int reason) {
        if (run != this.run) return;
        if (reason == VideoPlayer.DIED) {
            known.put(movie.key(), BAD);
            blameAudio();
            over("The movie stopped", "The player's video system restarted\nConvert this movie on a PC");
        } else if (reason == VideoPlayer.LOST) {
            over("Video has stopped working", "Turn the player off and on again");
        } else if (reason == VideoPlayer.BUSY) {
            over("Cannot play this movie", "Another app is using the sound\nTry again in a moment");
        } else if (state == OPENING) {
            blameAudio();
            over("Cannot play this movie", "The player refused the file\nConvert it on a PC");
        } else {
            stopped();
        }
    }

    /** The end of the movie: back to the list, and next time it starts from its beginning. */
    private void finished() {
        Movie m = movie;
        close();
        forget(m);
        leave(null);
    }

    private void stopped() {
        keep();
        blameAudio();
        String when = "At " + Library.clock(positionMs() / 1000);
        over("The movie stopped", place(movie) > 0 ? when + ". Your place is kept" : when + "\nConvert it on a PC");
    }

    private void over(String headline, String hint) {
        String title = movie.title;
        close();
        leave(new CannotPlayScreen(v, title, headline, hint));
    }

    /** The screens of a movie that is closed make room: for `next`, or for the list they came from. */
    private void leave(Screen next) {
        if (v.top() instanceof MovieOptionsScreen) v.pop();
        if (!(v.top() instanceof MovieScreen)) return;
        if (next == null) v.pop(); else v.replace(next);
    }

    /** A pref made of lines "key value", the newest first, `most` of them at most. */
    private static final class Notes {
        private final ClassicView v;
        private final String pref;
        private final int most;
        private final List<String[]> lines = new ArrayList<String[]>();

        Notes(ClassicView v, String pref, int most) { this.v = v; this.pref = pref; this.most = most; }

        void load() {
            lines.clear();
            for (String s : v.pref(pref).split("\n")) {
                String[] l = s.split(" ");
                if (l.length == 2 && lines.size() < most) lines.add(l);
            }
        }

        String get(String key) {
            for (String[] l : lines) if (l[0].equals(key)) return l[1];
            return null;
        }

        /** value = null takes the line out. */
        void put(String key, String value) {
            for (int i = lines.size() - 1; i >= 0; i--) if (lines.get(i)[0].equals(key)) lines.remove(i);
            if (value != null) lines.add(0, new String[]{ key, value });
            while (lines.size() > most) lines.remove(lines.size() - 1);
            save();
        }

        void save() {
            StringBuilder s = new StringBuilder();
            for (String[] l : lines) s.append(s.length() > 0 ? "\n" : "").append(l[0]).append(' ').append(l[1]);
            if (!s.toString().equals(v.pref(pref))) v.storePref(pref, s.toString());
        }
    }
}
