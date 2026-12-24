package app.classic;

import java.util.ArrayList;
import java.util.List;

/**
 * What was playing, kept over a restart: the queue, its play order, the song and the place in it. Playback says what
 * happens to the queue; this class decides when that is worth a write, and reads it back at the next start.
 *
 * Two prefs, because a queue can hold thousands of songs and the place in it changes all the time:
 *   resume.queue   first line: the shuffle mode the order was made for, then the order as indexes into the queue (left
 *                  out when the songs play as listed). Then the songs' sources, one per line, as On-The-Go keeps its own.
 *   resume.at      "index ms hash": the position in the play order, the place in the song, and hashCode() of the song's
 *                  source. The two prefs do not reach the disk together, and the hash tells when they do not match.
 *
 * Songs without a file (the demo) are never kept, and what was kept before stays while they play.
 */
final class Session {

    static final String QUEUE = "resume.queue", AT = "resume.at";
    static final int EVERY_MS = 30000;           // while playing, and after a scrub: the longest a change waits to be saved

    private final ClassicView v;
    private final Playback pb;
    private boolean on;                          // what is loaded is being kept
    private boolean queueChanged, moved;         // since the last write: the queue or its order; the song
    private boolean wasPlaying, timed;           // timed = `later` is waiting

    private final Runnable later = new Runnable() {
        public void run() {
            timed = false;
            write();
            if (pb.playing()) arm();
        }
    };

    Session(ClassicView v, Playback pb) {
        this.v = v;
        this.pb = pb;
    }

    // ---- keeping ----

    /** What is loaded is being kept. false = nothing is, or only what read() brought back and nobody has touched yet. */
    boolean keeping() { return on; }

    /** What is loaded is worth keeping from here on (a song was loaded, Play was pressed, the place was moved). */
    void begin() {
        if (pb.current().source == null) { stop(); return; }
        if (!on) queueChanged = true;            // nothing of it has been written yet
        on = true;
    }

    /** Another song was loaded, or the same one again. */
    void loaded() { begin(); moved = true; }

    /** The queue or its order is not what it was. */
    void queueChanged() { queueChanged = true; }

    /**
     * Playback changed in some way. A new song, a new queue and a pause are written at once; the rest (a scrub, the
     * time that goes by) waits for the timer. Never called from a redraw.
     */
    void changed() {
        if (!on) return;
        boolean playing = pb.playing();
        if (queueChanged || moved || wasPlaying && !playing) write();
        wasPlaying = playing;
        arm();
    }

    private void arm() {
        if (timed) return;
        timed = true;
        v.postDelayed(later, EVERY_MS);
    }

    /** Writes what differs from what is saved. The queue is only put together again when it changed. */
    void write() {
        if (!on || pb.unopened()) return;
        if (queueChanged) store(QUEUE, pb.queueText());
        store(AT, pb.index() + " " + pb.positionMs() + " " + pb.current().source.hashCode());
        queueChanged = false;
        moved = false;
    }

    private void store(String key, String value) {
        if (!value.equals(v.pref(key))) v.storePref(key, value);
    }

    /** Keeps nothing more until the next begin(). What is saved stays. */
    void stop() {
        on = false;
        wasPlaying = false;
        timed = false;
        v.removeCallbacks(later);
    }

    static String text(String mode, int[] order, List<Library.Song> queue) {
        StringBuilder b = new StringBuilder(mode);
        boolean listed = true;
        for (int i = 0; i < order.length; i++) if (order[i] != i) listed = false;
        if (!listed) for (int i : order) b.append(' ').append(i);
        for (Library.Song s : queue) {
            b.append('\n');
            // a name with a line break would be read as two songs: its line stays empty, like a file that is gone
            if (s.source != null && s.source.indexOf('\n') < 0) b.append(s.source);
        }
        return b.toString();
    }

    // ---- reading it back ----

    /** A saved queue, with the songs of the library as it is now. */
    static final class Saved {
        String mode;
        final List<Library.Song> queue = new ArrayList<Library.Song>();
        int[] order;
        int at, ms;
    }

    /**
     * What was kept, or null: nothing saved, saved text that makes no sense, or a current song that is not in the
     * library any more (starting on its neighbour, at 0:00, would not be where anybody left off). Other songs that are
     * gone are left out of the queue, and the rest keeps its order.
     */
    Saved read(Library lib) {
        String[] place = v.pref(AT).split(" "), lines = v.pref(QUEUE).split("\n", -1), head = lines[0].split(" ");
        int n = lines.length - 1;
        if (place.length != 3 || n < 1 || head.length != 1 && head.length != n + 1) return null;
        Saved s = new Saved();
        s.mode = head[0];
        if (!s.mode.equals("off") && !s.mode.equals("songs") && !s.mode.equals("albums")) return null;
        int[] order = new int[n];
        int at, hash;
        try {
            at = Integer.parseInt(place[0]);
            s.ms = Math.max(0, Integer.parseInt(place[1]));
            hash = Integer.parseInt(place[2]);
            boolean[] seen = new boolean[n];     // every song exactly once
            for (int i = 0; i < n; i++) {
                int k = head.length == 1 ? i : Integer.parseInt(head[i + 1]);
                if (k < 0 || k >= n || seen[k]) return null;
                seen[k] = true;
                order[i] = k;
            }
        } catch (NumberFormatException e) {
            return null;
        }
        if (at < 0 || at >= n || lines[order[at] + 1].hashCode() != hash) return null;

        int[] now = new int[n];                  // where each saved song sits in the queue that is left; -1 = gone
        for (int i = 0; i < n; i++) {
            Library.Song song = lib.bySource(lines[i + 1]);
            now[i] = song == null ? -1 : s.queue.size();
            if (song != null) s.queue.add(song);
        }
        if (now[order[at]] < 0) return null;
        s.order = Playback.left(order, now, s.queue.size());
        s.at = Playback.indexOf(s.order, now[order[at]]);
        return s;
    }
}
