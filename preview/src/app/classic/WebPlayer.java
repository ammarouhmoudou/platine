package app.classic;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PC emulator only: the Player whose sound comes out of the browser page. This side only keeps the orders
 * (which song, playing or not, seek, volume); EmulatorMain sends them to the page with every reply, the page's
 * one audio element obeys and reports back where it is about four times a second.
 *
 * Between two reports the position is extrapolated from the clock, and only while the page says sound is really
 * coming out: a page that is closed, blocked by the browser's autoplay rule or still buffering does not move.
 * Every method runs on the UI thread (android.view.View.UI), report() included.
 */
final class WebPlayer implements Player {

    /** The order when there is no player (demo library): nothing loaded. */
    static final String NONE = "n=-1&g=0&p=0&sg=0&s=0&v=100";
    static final int STALE_MS = 1500;                // no report for this long: stop guessing, the page is gone
    static final int MAX_ERRORS = 3;                 // unplayable files skipped in a row before giving up (as AndroidPlayer)

    private final List<File> files = new ArrayList<File>();              // /audio/<n> serves files.get(n)
    private final Map<String, Integer> byPath = new HashMap<String, Integer>();

    private int song = -1;                           // index in files; -1 = nothing loaded
    private int gen;                                 // +1 per load, so the page reloads even the same song
    private int seekGen, seekMs;                     // +1 per seek (a load counts as a seek to 0)
    private boolean playing;                         // what the launcher asked for
    private float volume = 1f;
    private Runnable done, unplayable;

    private int pos, duration;                       // ms, as last reported (duration 0 = the page does not know yet)
    private long at;                                 // when pos was true
    private boolean moving;                          // the page says the song is advancing
    private int errors;                              // files in a row the browser could not play
    private boolean bad;                             // the page has given the loaded file up

    /** Every file of the scanned library gets a number; the page only ever names a number. */
    WebPlayer(Library lib) {
        for (Library.Album a : lib.albums) for (Library.Song s : a.songs) add(s);
        for (Library.Song s : lib.audiobooks) add(s);
    }

    private void add(Library.Song s) {
        if (s.source == null || byPath.containsKey(s.source)) return;
        byPath.put(s.source, files.size());
        files.add(new File(s.source));
    }

    /** The scanned file behind /audio/n, or null. */
    File file(int n) { return n >= 0 && n < files.size() ? files.get(n) : null; }
    int count() { return files.size(); }

    private static long now() { return System.nanoTime() / 1000000L; }

    // ---- Player (called by Playback) ----

    public void load(Library.Song s, boolean autoplay) {
        Integer n = s == null || s.source == null ? null : byPath.get(s.source);
        song = n == null ? -1 : n;
        gen++;
        seekGen++;
        seekMs = 0;
        pos = 0;
        duration = 0;
        moving = false;
        bad = false;
        playing = autoplay && song >= 0;
    }

    public void play() {
        if (song < 0 || playing) return;
        errors = 0;                                  // asked by hand: the file gets another try
        if (bad) {                                   // the page only opens it again for a new load, at the same place
            bad = false;
            gen++;
            seekGen++;
            seekMs = pos;
        }
        playing = true;
        moving = false;                              // until the page confirms
        at = now();
    }

    public void pause() {
        if (!playing) return;
        pos = positionMs();
        playing = false;
    }

    public void rest() { pause(); }              // a paused audio element is in nobody's way

    public void seekTo(int ms) {
        if (song < 0) return;
        seekGen++;
        seekMs = Math.max(0, ms);
        pos = seekMs;
        at = now();
        moving = false;
    }

    public int positionMs() {
        int p = pos;
        if (playing && moving) p += (int) Math.min(STALE_MS, now() - at);
        return duration > 0 ? Math.min(duration, p) : p;
    }

    public int durationMs() { return duration; }
    public boolean isPlaying() { return playing; }
    public void setVolume(float v01) { volume = Math.max(0f, Math.min(1f, v01)); }
    public float volume() { return volume; }
    public void setOnCompletion(Runnable r) { done = r; }
    public void setOnUnplayable(Runnable r) { unplayable = r; }
    public void release() { stop(); done = null; unplayable = null; }

    /** Unloads the song: the page goes quiet. The emulator calls it when the device "restarts". */
    void stop() {
        song = -1;
        gen++;
        seekGen++;
        seekMs = 0;
        pos = 0;
        duration = 0;
        playing = false;
        moving = false;
    }

    // ---- the page ----

    /** The order for the page; it only changes when the launcher asks for something. */
    String command() {
        return "n=" + song + "&g=" + gen + "&p=" + (playing ? 1 : 0) + "&sg=" + seekGen + "&s=" + seekMs
                + "&v=" + Math.round(volume * 100);
    }

    /**
     * What the page's audio element says. g and sg name the load and the seek it is talking about: a report that
     * left before the page heard of a newer song or seek is dropped. Returns true when what the launcher shows
     * changed apart from the position (length now known, stopped, song ended, unplayable file skipped).
     */
    boolean report(int g, int sg, int posMs, int durMs, boolean isMoving, boolean ended, boolean failed) {
        if (g != gen || song < 0) return false;
        boolean changed = false;
        if (durMs > 0 && durMs != duration) { duration = durMs; changed = true; }
        if (failed) {
            // The browser cannot play this file. Like the device: when it was meant to play, Playback goes on to the
            // next one, but not for ever through a folder of unplayable files; otherwise show it stopped.
            moving = false;
            bad = true;
            if (!playing) return changed;
            playing = false;
            if (unplayable != null) unplayable.run();    // first: done loads the next song
            if (++errors < MAX_ERRORS && done != null) done.run();
            return true;
        }
        if (sg != seekGen) return changed;           // the page has not done the last seek yet
        if (ended) {
            if (!playing) return changed;            // already handled, or the launcher paused meanwhile
            playing = false;
            moving = false;
            pos = duration > 0 ? duration : Math.max(pos, posMs);
            if (done != null) done.run();            // Playback loads what comes next
            return true;
        }
        pos = Math.max(0, posMs);
        at = now();
        moving = isMoving;
        if (isMoving) errors = 0;                    // sound is coming out: this one plays
        return changed;
    }
}
