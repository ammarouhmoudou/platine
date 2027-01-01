package app.classic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The queue and the transport: what plays now, what plays next. Pure Java, shared by the Y1 and the emulator.
 * Sound comes from the host's Player; songs without a file (the demo) and hosts without a player run on SilentPlayer.
 *
 * Shuffle (off | songs | albums) and repeat (off | one | all) are prefs, read each time the next song is picked,
 * so changing them in Settings acts on the queue that is already playing.
 * Session keeps the queue and the place in it over a restart.
 */
final class Playback {

    static final int RESTART_MS = 3000;          // "previous" restarts the song when it is further in than this
    static final int VOLUME_STEP = 5;            // percent per wheel detent

    private final ClassicView v;
    private final SilentPlayer silent;
    private final Session session;
    private Player real;                         // the host's player, once seen
    private Player active;                       // the one holding the current song

    private List<Library.Song> queue = new ArrayList<Library.Song>();
    private int[] order = new int[0];            // play order: indexes into queue
    private int at = -1;                         // position in order; -1 = nothing loaded
    private String orderedFor = "off";           // shuffle pref the order was built for
    private boolean failed;                      // the player said that the loaded song's file cannot be played
    private boolean afterFailed;                 // the one loaded before it could not be played: see unopened()

    // One "song ended" per backend: an end reported late by the backend that no longer holds the song is ignored.
    private final Runnable silentEnded = new Runnable() {
        public void run() { if (active == silent) advance(true); }
    };
    private final Runnable realEnded = new Runnable() {
        public void run() {
            if (real == null || active != real) return;
            if (failed) skip(); else advance(true);
        }
    };
    // Said for every such song, also one that is skipped: picked by hand, it would otherwise just not start.
    private final Runnable realUnplayable = new Runnable() {
        public void run() {
            if (real == null || active != real || !hasSong()) return;
            failed = true;
            v.toast("Cannot play " + current().title);
        }
    };

    Playback(ClassicView v) {
        this.v = v;
        silent = new SilentPlayer(v);
        silent.setOnCompletion(silentEnded);
        session = new Session(v, this);
    }

    /** The host's player (null = none). Asked each time: the host may only have one after it started. */
    private Player real() {
        Player host = v.hostPlayer();
        if (host != real) {
            if (real != null) { real.setOnCompletion(null); real.setOnUnplayable(null); }
            real = host;
            if (real != null) { real.setOnCompletion(realEnded); real.setOnUnplayable(realUnplayable); }
        }
        return real;
    }

    // ---- queue ----

    /** Replaces the queue and starts playing queue[index]. */
    void play(List<Library.Song> songs, int index) { set(songs, index, true, 0); }

    /** Loads queue[index] paused at positionMs: for the PNG preview. */
    void cue(List<Library.Song> songs, int index, int positionMs) { set(songs, index, false, positionMs); }

    /**
     * Picks up where the last run left off, paused: sound never starts by itself. The view calls it with every library
     * it is given. The first ones can hold only a part of the music, while the player is still indexing it: so this
     * tries again, and fills up the queue it brought back, until somebody plays something. Nothing is written before that.
     */
    void resume(Library lib) {
        if (lib.demo || hasSong() && session.keeping()) return;
        Session.Saved was = session.read(lib);
        if (was == null) return;
        boolean loaded = hasSong();              // brought back from a smaller library: the same song, only its queue grows
        queue = was.queue;
        order = was.order;
        orderedFor = was.mode;
        at = was.at;
        reorder();                               // only when Shuffle was changed since it was saved
        if (!loaded) open(false, was.ms);
        changed();
    }

    private void set(List<Library.Song> songs, int index, boolean autoplay, int positionMs) {
        if (songs == null || songs.isEmpty()) return;
        queue = new ArrayList<Library.Song>(songs);
        int first = Math.max(0, Math.min(queue.size() - 1, index));
        orderedFor = mode();
        order = build(orderedFor, first);
        at = "off".equals(orderedFor) ? first : 0;
        session.queueChanged();
        load(autoplay, positionMs);
    }

    /** Every song in the library, in random order, whatever the shuffle setting says. */
    void shuffleAll() {
        List<Library.Song> all = new ArrayList<Library.Song>(v.lib().allSongs());
        if (all.isEmpty()) return;
        Collections.shuffle(all);
        queue = all;
        orderedFor = mode();
        order = identity(all.size());            // the list itself is shuffled
        at = 0;
        session.queueChanged();
        load(true);
    }

    /**
     * Stops and unloads the queue (the library was replaced). What is saved stays, with the place up to now: a song that
     * is missing may only be missing until the player has indexed its music again, and then resume() finds it.
     */
    void clear() {
        if (active != null) active.pause();
        session.write();
        session.stop();
        queue = new ArrayList<Library.Song>();
        order = new int[0];
        at = -1;
        changed();
    }

    /**
     * The library was read again: keep the queue and its order when the loaded song is still in it (same files, new
     * Song objects); the player is not touched, so the song goes on. Otherwise clear().
     */
    void carry(Library next) {
        Library.Song cur = current();
        if (cur == null || next.bySource(cur.source) == null) { clear(); return; }
        List<Library.Song> q = new ArrayList<Library.Song>();
        int[] now = new int[queue.size()];           // where each song sits in the queue that is left; -1 = its file is gone
        for (int i = 0; i < now.length; i++) {
            Library.Song n = next.bySource(queue.get(i).source);
            now[i] = n == null ? -1 : q.size();
            if (n != null) q.add(n);
        }
        int song = now[order[at]];
        queue = q;
        order = left(order, now, q.size());
        at = indexOf(order, song);
        session.queueChanged();
        changed();
    }

    /** A play order without the songs that are gone. now = where each song of the old queue sits in the new one, or -1. */
    static int[] left(int[] order, int[] now, int size) {
        int[] o = new int[size];
        int k = 0;
        for (int i : order) if (now[i] >= 0) o[k++] = now[i];
        return o;
    }

    static int indexOf(int[] order, int song) {
        for (int i = 0; i < order.length; i++) if (order[i] == song) return i;
        return -1;
    }

    /** The shuffle pref, reduced to the three values the order knows. */
    private String mode() {
        String m = v.pref("shuffle");
        return "songs".equals(m) || "albums".equals(m) ? m : "off";
    }

    private static int[] identity(int n) {
        int[] o = new int[n];
        for (int i = 0; i < n; i++) o[i] = i;
        return o;
    }

    /**
     * Play order for a shuffle mode. off: the queue as it is. songs: `first`, then the rest at random.
     * albums: first's album from `first` on, then the other albums at random, then the songs of first's album
     * that come before it. Each album plays in album order, whatever the order of the queue (Songs is A-Z).
     */
    private int[] build(String mode, int first) {
        int n = queue.size();
        if ("songs".equals(mode)) {
            List<Integer> rest = new ArrayList<Integer>();
            for (int i = 0; i < n; i++) if (i != first) rest.add(i);
            Collections.shuffle(rest);
            int[] o = new int[n];
            o[0] = first;
            for (int i = 1; i < n; i++) o[i] = rest.get(i - 1);
            return o;
        }
        if ("albums".equals(mode)) {
            Library.Album mine = queue.get(first).album;
            List<Library.Album> others = new ArrayList<Library.Album>();
            for (Library.Song s : queue) if (s.album != mine && !others.contains(s.album)) others.add(s.album);
            Collections.shuffle(others);
            List<Integer> own = albumOrder(mine);
            int from = Math.max(0, own.indexOf(Integer.valueOf(first)));
            int[] o = new int[n];
            int k = 0;
            for (int i = from; i < own.size(); i++) o[k++] = own.get(i);
            for (Library.Album a : others) for (int i : albumOrder(a)) o[k++] = i;
            for (int i = 0; i < from; i++) o[k++] = own.get(i);
            return o;
        }
        return identity(n);
    }

    /**
     * The queue's songs of one album (indexes into queue), in the album's own order. Not by trackNo: some files
     * have none, while album.songs is already the order the album is listed in. null = loose files, in queue order.
     */
    private List<Integer> albumOrder(final Library.Album a) {
        List<Integer> g = new ArrayList<Integer>();
        for (int i = 0; i < queue.size(); i++) if (queue.get(i).album == a) g.add(i);
        if (a == null || g.size() < 2) return g;
        final int[] place = new int[queue.size()];
        for (int i : g) {
            int at = a.songs.indexOf(queue.get(i));
            place[i] = at < 0 ? Integer.MAX_VALUE : at;
        }
        Collections.sort(g, new Comparator<Integer>() {
            public int compare(Integer x, Integer y) {
                int px = place[x], py = place[y];
                if (px != py) return px < py ? -1 : 1;
                return x.compareTo(y);                // the same song queued twice (On-The-Go): queue order
            }
        });
        return g;
    }

    /** The shuffle setting changed since the order was built: rebuild it around the current song. */
    private void reorder() {
        String mode = mode();
        if (mode.equals(orderedFor) || at < 0) return;
        int cur = order[at];
        orderedFor = mode;
        order = build(mode, cur);
        at = "off".equals(mode) ? cur : 0;
        session.queueChanged();
    }

    /** Settings > Shuffle was changed (the view calls this): "n OF m" follows the new order without waiting for a skip. */
    void shuffleChanged() {
        if (!hasSong() || mode().equals(orderedFor)) return;
        reorder();
        changed();
    }

    // ---- transport ----

    void toggle() {
        if (!hasSong()) return;
        if (active.isPlaying()) {
            active.pause();
        } else {
            v.radio().leave();
            failed = false;                      // asked by hand: the file gets another try
            active.play();
            session.begin();
        }
        changed();
    }

    /** A movie or the radio takes over: pauses as the button does, so that the place is saved, and frees the player. Play goes on from there. */
    void rest() {
        if (!hasSong()) return;
        if (active.isPlaying()) toggle();
        active.rest();
    }

    /** The Next button. On a queue of one (an audiobook) it would only rewind to 0:00 and stop: the place is kept. */
    void next() {
        if (!hasSong()) return;
        if (order.length == 1 && !"all".equals(v.pref("repeat"))) return;
        advance(false);
    }

    /** Back to the start of the song when more than 3 s in, else to the song before. */
    void previous() {
        if (!hasSong()) return;
        reorder();
        if (positionMs() > RESTART_MS || (at == 0 && !"all".equals(v.pref("repeat")))) {
            active.seekTo(0);
            session.begin();
            changed();
            return;
        }
        boolean go = playing();
        at = at > 0 ? at - 1 : order.length - 1;
        load(go);
    }

    /** auto = the song ended by itself (repeat one applies, and playing continues). */
    private void advance(boolean auto) {
        if (!hasSong()) return;
        boolean go = auto || playing();
        String repeat = v.pref("repeat");
        if (auto && "one".equals(repeat)) { load(true); return; }
        reorder();
        if (at + 1 < order.length) {
            at++;
        } else if ("all".equals(repeat)) {
            // a new round, a new order; shuffled songs do not open with the song that just closed the last round
            if ("songs".equals(orderedFor) && order.length > 1) {
                int first = order[(int) (Math.random() * (order.length - 1))];    // any but the last one played
                order = build(orderedFor, first);
            } else if ("albums".equals(orderedFor)) {
                order = build(orderedFor, order[0]);
            }
            session.queueChanged();
            at = 0;
        } else {
            at = 0;                              // end of the queue: back to the top, stopped
            go = false;
        }
        load(go);
    }

    /**
     * The file of the loaded song cannot be played: on to the next one. With no other song to go to it stays loaded,
     * stopped at its place, and Play tries it again: for an audiobook, "the end of the queue" would be its start.
     */
    private void skip() {
        String repeat = v.pref("repeat");
        boolean last = at + 1 >= order.length && !("all".equals(repeat) && order.length > 1);
        if (last || "one".equals(repeat)) changed(); else advance(true);
    }

    /**
     * The song before could not be played, and the file of this one has not opened yet either. Then nothing is saved:
     * when the whole storage is away every song fails, and the place that was saved is still the right one.
     */
    boolean unopened() { return afterFailed && active.durationMs() <= 0 && active.positionMs() <= 0; }

    private void load(boolean autoplay) { load(autoplay, 0); }

    private void load(boolean autoplay, int positionMs) {
        open(autoplay, positionMs);
        session.loaded();
        changed();
    }

    /** Hands the current song to its player. */
    private void open(boolean autoplay, int positionMs) {
        Library.Song s = current();
        if (autoplay) v.radio().leave();
        afterFailed = failed;
        failed = false;
        Player p = s.source != null && real() != null ? real : silent;
        if (active != null && active != p) active.pause();
        active = p;
        applyVolume();
        p.load(s, autoplay);
        if (positionMs > 0) p.seekTo(positionMs);
    }

    void seekBy(int ms) {
        if (!hasSong()) return;
        int d = durationMs();
        int max = d > 0 ? Math.max(0, d - 1000) : Integer.MAX_VALUE;   // length not known yet: the backend limits it
        active.seekTo(Math.max(0, Math.min(max, positionMs() + ms)));
        session.begin();
        changed();
    }

    // ---- volume: 0-100 in pref "volume", never above pref "volumeLimit" ----

    void volumeBy(int steps) {
        int vol = Math.max(0, Math.min(limit(), volumePercent() + steps * VOLUME_STEP));
        v.setPref("volume", String.valueOf(vol));            // the view calls applyVolume() back
    }

    /** Volume Limit, kept inside the slider's own range: a bad saved value must not mean 500 %, or silence for good. */
    int limit() { return Math.max(20, Math.min(100, v.intPref("volumeLimit", 100))); }

    int volumePercent() { return Math.max(0, Math.min(limit(), v.intPref("volume", 60))); }

    void applyVolume() {
        float f = volumePercent() / 100f;
        silent.setVolume(f);
        if (real() != null) real.setVolume(f);
        v.film().applyVolume();
        v.radio().applyVolume();
    }

    // ---- state ----

    Library.Song current() { return at < 0 ? null : queue.get(order[at]); }
    boolean hasSong() { return at >= 0; }
    boolean playing() { return hasSong() && active.isPlaying(); }
    /** The loaded song runs on the soundless clock (a demo song, or a host without a player). */
    boolean silent() { return hasSong() && active == silent; }
    /** Position of the current song in the play order (0-based), and how many songs the queue holds. */
    int index() { return at; }
    int size() { return queue.size(); }
    int positionMs() { return hasSong() ? active.positionMs() : 0; }

    /** The backend's length once it knows it, else the tagged one. */
    int durationMs() {
        if (!hasSong()) return 0;
        int d = active.durationMs();
        return d > 0 ? d : current().lengthMs;
    }

    /** Something about the playback changed, here or in the player itself (the view calls this). */
    void keep() { session.changed(); }
    /** The screen goes off: save the place now. */
    void keepNow() { session.write(); }
    /** The queue as Session saves it. */
    String queueText() { return Session.text(orderedFor, order, queue); }

    /**
     * The view is going away: save the place, then stop. The host's player is only paused; the host that made it
     * releases it.
     */
    void release() {
        session.write();
        session.stop();
        silent.release();
        if (real != null) { real.pause(); real.setOnCompletion(null); real.setOnUnplayable(null); real = null; }
        active = null;
        at = -1;
    }

    private void changed() { v.playbackChanged(); }
}
