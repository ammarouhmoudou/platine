package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.List;

/**
 * Videos > Movies and Music Videos: what is on the player, A-Z, with what cannot be played marked as such. The folders
 * are read again each time the list opens, behind the list that is shown. Centre plays a movie from where it was left;
 * held, it forgets that place.
 */
final class MoviesScreen extends ListScreen {
    static final String READING = "Reading your movies…", NO_STORAGE = "The storage is not ready";

    private final boolean clips;
    private List<Movie> from;                   // what `shown` was picked from: Movies hands over a new List each time
    private List<Movie> shown = new ArrayList<Movie>();
    private String kept;                        // path of the selected movie, also while the storage is away and nothing is shown
    private String opening;                     // path of a movie chosen before its header was read: that is being done now

    /** clips = the files under a folder called "Music Videos", else all the others. */
    MoviesScreen(ClassicView v, String title, boolean clips) {
        super(v, title, false, FOOT);
        this.clips = clips;
    }

    void onShow() {
        fill();
        v.movies().refresh();
    }

    void onHide() { opening = null; }

    /** Takes over a list that was read again. The same movie stays selected, wherever it stands now. */
    void fill() {
        if (from == v.movies().all()) return;
        if (!shown.isEmpty()) kept = shown.get(sel).file.getPath();
        from = v.movies().all();
        shown = new ArrayList<Movie>();
        for (Movie m : from) {
            if (m.clip != clips) continue;
            if (m.file.getPath().equals(kept)) sel = shown.size();
            shown.add(m);
        }
        scroll();
    }

    int count() { return shown.size(); }

    String sortKey(int i) { return shown.get(i).title; }

    void wheel(int d) {
        opening = null;                         // the answer would open a movie that is no longer the selected one
        super.wheel(d);
    }

    Screen open() {
        if (shown.isEmpty() || opening != null) return null;
        final Movie m = shown.get(sel);
        if (m.known()) return choose(m);
        final String path = m.file.getPath();
        opening = path;
        v.host().background(() -> m.info = MovieFile.read(m.file), () -> {
            if (!path.equals(opening) || v.top() != this) return;
            opening = null;
            if (v.asleep()) v.moviesChanged();             // nobody is looking any more: no movie starts behind a dark screen
            else v.push(choose(m));
        });
        return null;
    }

    /** The movie itself, or what stands in its way: the reason it cannot be played, or a question. */
    private Screen choose(final Movie m) {
        MovieFile f = m.info;
        int verdict = f.verdict(m.bytes);
        if (verdict == MovieFile.NO) return new CannotPlayScreen(v, m.title, "Cannot play this movie", f.why());
        String headline, hint;
        if (v.film().bad(m)) {
            headline = "This movie went wrong last time";
            hint = "It may do it again";
        } else if (verdict == MovieFile.TRY && !v.film().good(m)) {
            headline = "This movie may not play";
            hint = f.why();
        } else {
            return new MovieScreen(v, m);
        }
        // in the place of the question: Menu then goes from the movie to the list
        return new ConfirmScreen(v, m.title, headline, hint, "Play Anyway", () -> v.replace(new MovieScreen(v, m)));
    }

    void hold() {
        if (shown.isEmpty() || v.film().place(shown.get(sel)) == 0) return;
        v.film().forget(shown.get(sel));
        v.toast("Starts from the beginning");
    }

    /** The right side of a row; null = nothing to say yet. */
    private String state(Movie m) {
        if (m.file.getPath().equals(opening)) return "Opening…";
        if (!m.known()) return null;
        if (m.info.verdict(m.bytes) == MovieFile.NO) return "Cannot play";
        int left = v.film().place(m);
        if (left > 0) return "at " + MusicScreens.length(left);
        return m.info.lengthMs > 0 ? MusicScreens.length(m.info.lengthMs) : null;
    }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        Movie m = shown.get(i);
        float right = w - Theme.PAD_R;
        String state = state(m);
        if (state != null) {
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, on ? SettingsScreen.selDim(th) : th.dim);
            float sw = p.measureText(state);
            c.drawText(state, right - sw, ClassicView.mid(p, y, Theme.ROW_H), p);
            right -= sw + MusicScreens.GAP;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
        rowText(c, m.title, Theme.PAD_L, y, right - Theme.PAD_L, p, on);
    }

    void empty(Canvas c) {
        int s = v.movies().state();
        if (s == Movies.NO_STORAGE) EmptyScreen.paint(v, c, NO_STORAGE, "Unplug the USB cable, or wait a moment");
        else if (s != Movies.READY) EmptyScreen.paint(v, c, READING, "");
        else if (clips) EmptyScreen.paint(v, c, "Just listen to it", "No music videos on the player yet\nPut them in a folder called Music Videos");
        else EmptyScreen.paint(v, c, "Movies? On this screen?", "No movies on the player yet\nPut them in a folder called Movies");
    }

    void draw(Canvas c) {
        super.draw(c);
        if (shown.isEmpty()) return;
        scrollbar(c);
        String many = MusicScreens.count(shown.size(), clips ? "music video" : "movie", clips ? "music videos" : "movies");
        footer(c, from.size() < Movies.MAX_FILES ? many : "The first " + many, v.film().place(shown.get(sel)) > 0 ? "Hold: from the start" : null);
    }
}

/** Why a movie is not played. It waits for a button: the reason takes longer to read than a toast stays up. */
final class CannotPlayScreen extends EmptyScreen {
    CannotPlayScreen(ClassicView v, String title, String headline, String hint) { super(v, title, headline, hint); }

    /** Centre does what Menu does: back to the list. */
    Screen open() {
        v.pop();
        return null;
    }
}

/**
 * A movie. The picture is not drawn here: it is behind the view, and draw() leaves its place empty. Over it come the
 * title bar and a strip with the place in the movie, for a moment after each button, and as long as it does not play.
 * The buttons do what they do on Now Playing, except Next and Previous, which jump, and the centre held, which opens
 * the list of audio tracks and subtitles.
 */
final class MovieScreen extends Screen {
    static final int FORWARD_MS = 30000, BACK_MS = 10000;
    static final long SHOW_MS = 3000;                    // the bars stay this long after a button
    static final float STRIP = 312;                      // top of the strip

    private final Movie movie;
    private boolean opened;
    private long shownUntil, volumeUntil, scrubUntil;
    private final WheelTurn turn = new WheelTurn();      // clicks of the scrub only: the volume does not count
    private final SubtitleText text = new SubtitleText();

    MovieScreen(ClassicView v, Movie movie) {
        super(v, movie.title);
        this.movie = movie;
    }

    /** The second time it comes back from the list of choices, or that list is taken away because the movie is over. */
    void onShow() {
        if (opened) v.film().carryOn(); else v.film().open(movie);
        opened = true;
    }

    void onHide() { scrubUntil = 0; volumeUntil = 0; }

    private boolean scrubbing() { return ClassicView.now() < scrubUntil; }
    private boolean volume() { return ClassicView.now() < volumeUntil; }

    /** The bars are up: a button was just pressed, or the movie does not play. */
    private boolean shown() {
        MoviePlayback film = v.film();
        return !film.pictureOn() || !film.playing() || scrubbing() || volume() || ClassicView.now() < shownUntil;
    }

    private void show() { shownUntil = ClassicView.now() + SHOW_MS; }

    boolean titleBar() { return shown(); }
    boolean seeThrough() { return v.film().pictureOn(); }

    void wheel(int d) {
        if (scrubbing()) {
            turn.click(d);
            v.film().aim(turn.scrub(d, v.film().lengthMs(), v.film().positionMs()));
            scrubUntil = ClassicView.now() + NowPlayingScreen.SCRUB_MS;
        } else {
            v.playback().volumeBy(d);
            volumeUntil = ClassicView.now() + NowPlayingScreen.VOLUME_MS;
        }
    }

    Screen open() {
        if (scrubbing()) {
            scrubUntil = 0;
            v.film().land();
        } else {
            scrubUntil = ClassicView.now() + NowPlayingScreen.SCRUB_MS;
            volumeUntil = 0;
            turn.reset();
        }
        show();
        return null;
    }

    void hold() {
        if (v.asleep()) return;
        v.film().browse();
        v.push(new MovieOptionsScreen(v, movie));
    }

    /** There is something to choose in this movie. */
    private boolean choice() {
        int tracks = 0;
        for (MovieFile.Track t : movie.info.audio) if (t.plays) tracks++;
        return tracks > 1 || !movie.subs.isEmpty();
    }

    /** With the screen off a press does nothing: no sound without a picture. */
    boolean playPause() {
        if (!v.asleep()) { v.film().toggle(); show(); }
        return true;
    }

    boolean next() { return jump(FORWARD_MS); }
    boolean previous() { return jump(-BACK_MS); }

    private boolean jump(int ms) {
        if (!v.asleep()) { v.film().aim(ms); show(); }
        return true;
    }

    /** Also for Menu held. The movie stops here, and not when this leaves the top: another screen may come over it. */
    boolean back() {
        v.film().close();
        return false;
    }

    // Only while something on the screen changes by itself. A movie that runs with nothing over it costs no redraw. With
    // subtitles, one comes when they change, and at least each second: how far the movie is, is partly a guess.
    int tickMs() {
        MoviePlayback film = v.film();
        boolean runs = film.pictureOn() && film.playing();
        int ms = scrubbing() || volume() || runs && shown() ? 250 : 0;
        return runs && film.sub() >= 0 ? Math.min(ms > 0 ? ms : 1000, Math.max(50, film.nextLineMs())) : ms;
    }

    /** Toasts go to the top, also with nothing at the bottom: there one would look like a subtitle, or move when the bars go. */
    float selectedBottom() { return ClassicView.REF_H; }

    void draw(Canvas c) {
        MoviePlayback film = v.film();
        float W = ClassicView.REF_W, H = ClassicView.REF_H;
        if (v.hole()) {
            // around the picture and never on it: nothing else would cover the white window there
            int[] p = film.frame();
            v.fill(c, Theme.FILM_BG, 0, 0, W, p[1]);
            v.fill(c, Theme.FILM_BG, 0, p[3], W, H);
            v.fill(c, Theme.FILM_BG, 0, p[1], p[0], p[3]);
            v.fill(c, Theme.FILM_BG, p[2], p[1], W, p[3]);
        } else {
            v.fill(c, Theme.FILM_BG, 0, 0, W, H);
        }
        if (film.movie() != movie) return;               // closed: this slides away
        if (!film.pictureOn()) {
            Paint p = v.type(Theme.REGULAR, Theme.T_META, Theme.FILM_FG);
            String t = film.playing() ? "Opening…" : "Paused";
            c.drawText(t, (W - p.measureText(t)) / 2, ClassicView.mid(p, Theme.TITLE_H, STRIP - Theme.TITLE_H), p);
            if (choice()) {                              // the one place where the hold can be found out
                p = v.type(Theme.REGULAR, Theme.T_SMALL, Theme.FILM_FG);
                t = "Hold the centre for audio and subtitles";
                c.drawText(t, (W - p.measureText(t)) / 2, ClassicView.mid(p, (Theme.TITLE_H + STRIP) / 2 + 18, 20), p);
            }
        } else {
            text.draw(v, c, film.lines(), shown() ? STRIP - 4 : H - 6);
        }
        if (!shown()) return;
        v.fill(c, th().bg, 0, STRIP, W, H);
        float cy = (STRIP + H) / 2;
        if (volume()) PlayRows.volume(v, c, cy); else PlayRows.progress(v, c, cy, film.positionMs(), film.lengthMs(), scrubbing());
    }
}

/**
 * The subtitles over a movie: white, each line on a black plate as wide as its text. That can be read over snow, over
 * night and on a screen seen from below, and needs no outline. They are wrapped once, when the text changes.
 */
final class SubtitleText {
    private static final float WIDTH = 448, PAD = 8;     // longest line; plate on each side of it
    private static final float LINE_H = 28, SMALL_H = 23;
    private static final int LARGE = 3, MOST = 4;        // more lines than LARGE are set smaller, more than MOST are cut

    private String[] from;                               // what `lines` was made of: another array = another text
    private final List<String> lines = new ArrayList<String>();
    private float size, height;

    /** text = null: nothing is said. bottom = where the last plate ends. */
    void draw(ClassicView v, Canvas c, String[] text, float bottom) {
        if (text == null) return;
        if (text != from) wrap(v, text);
        Paint p = v.type(Theme.REGULAR, size, Theme.FILM_FG);
        for (int i = 0; i < lines.size(); i++) {
            float w = (float) Math.ceil(p.measureText(lines.get(i))), x = (float) Math.floor((ClassicView.REF_W - w) / 2);
            float y = bottom - (lines.size() - i) * height;
            v.fill(c, Theme.FILM_BG, x - PAD, y, x + w + PAD, y + height);
            c.drawText(lines.get(i), x, ClassicView.mid(p, y, height), p);
        }
    }

    private void wrap(ClassicView v, String[] text) {
        from = text;
        size = Theme.T_ROW;
        height = LINE_H;
        fill(v.type(Theme.REGULAR, size, 0));
        if (lines.size() <= LARGE) return;
        size = Theme.T_META;
        height = SMALL_H;
        Paint p = v.type(Theme.REGULAR, size, 0);
        fill(p);
        if (lines.size() <= MOST) return;
        while (lines.size() > MOST) lines.remove(MOST);
        lines.set(MOST - 1, ClassicView.ellipsize(lines.get(MOST - 1) + "\u2026", p, WIDTH));
    }

    /** One line more than fits is enough to know that it does not. */
    private void fill(Paint p) {
        lines.clear();
        for (String s : from) TextScreen.wrap(s, p, WIDTH, lines, MOST + 1);
    }
}

/**
 * The audio tracks and the subtitles of the movie behind it, in one list; the ones in use carry the check mark, and
 * centre chooses. Subtitles change at once, the audio on the way back, because the movie is opened again for it.
 */
final class MovieOptionsScreen extends ListScreen {
    private final Movie movie;
    private final List<String> audio;

    MovieOptionsScreen(ClassicView v, Movie movie) {
        super(v, "Audio and Subtitles", false, movie.subs.isEmpty() ? FOOT : 0);
        this.movie = movie;
        audio = Movies.audio(movie.info);
        sel = audio.size() > 1 ? v.film().audio() : audio.size() + 1 + v.film().sub();       // one track: nothing to choose there
        scroll();
    }

    int count() { return audio.size() + 1 + movie.subs.size(); }

    /** Below the audio tracks: 0 = off, then the files. Negative = an audio track. */
    int subRow(int i) { return i - audio.size(); }

    boolean active(int i) { return subRow(i) < 0 ? i == v.film().audio() : subRow(i) - 1 == v.film().sub(); }

    boolean plays(int i) { return subRow(i) >= 0 || movie.info.audio.get(i).plays; }

    String label(int i) {
        int s = subRow(i);
        if (s < 0) return "Audio: " + audio.get(i);
        if (s == 0) return "Subtitles: Off";
        String name = movie.subs.get(s - 1).label;
        // a file that names no language: the only one is simply on
        if (name.startsWith(Movies.PLAIN)) name = movie.subs.size() == 1 ? "On" : "Unnamed" + name.substring(Movies.PLAIN.length());
        return "Subtitles: " + name;
    }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        int col = on ? th.selText() : th.fg, quiet = on ? SettingsScreen.selDim(th) : th.dim;
        float right = w - Theme.PAD_R;
        if (!plays(i)) {
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, quiet);
            float sw = p.measureText("Cannot play");
            c.drawText("Cannot play", right - sw, ClassicView.mid(p, y, Theme.ROW_H), p);
            right -= sw + MusicScreens.GAP;
        } else if (active(i)) {
            SettingsScreen.check(v, c, right, y + Theme.ROW_H / 2, col);
            right -= 14 + 12;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, plays(i) ? col : quiet);
        rowText(c, label(i), Theme.PAD_L, y, right - Theme.PAD_L, p, on);
    }

    Screen open() {
        if (!plays(sel)) v.toast("Cannot play this audio track");
        else if (subRow(sel) < 0) v.film().setAudio(sel);
        else v.film().setSub(subRow(sel) - 1);
        return null;
    }

    /** Play does what Menu does, and the movie plays. With the screen off it does nothing, as over the movie. */
    boolean playPause() {
        if (v.asleep()) return true;
        v.film().playAfter();
        v.pop();
        return true;
    }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
        if (movie.subs.isEmpty()) footer(c, "No subtitle files next to this movie", null);
    }
}
