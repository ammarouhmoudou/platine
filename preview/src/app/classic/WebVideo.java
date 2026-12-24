package app.classic;

import java.io.File;

/**
 * PC emulator only: the VideoPlayer whose picture is a video element behind the canvas of the browser page. It works as
 * WebPlayer does: this side keeps the orders, EmulatorMain sends them with every reply, the page obeys and reports.
 * What the browser can decode says nothing about the Y1.
 * Every method runs on the UI thread, except file().
 */
final class WebVideo implements VideoPlayer {
    private Listener listener;
    private int run;                                 // number of the movie; it only goes up
    private volatile Opened open;                    // null = none

    private static final class Opened {
        final int run, audio, first;                 // audio track asked for, and the one that plays by itself
        final File file;
        final MovieFile info;
        Opened(int run, Movie m, int audio) {
            this.run = run; this.audio = audio;
            file = m.file;
            info = m.info;
            first = Movies.first(info);
        }

        /** The page counts only the tracks that play; 0 = leave it alone. */
        int track() {
            int n = 0;
            for (int i = 0; i < audio; i++) if (info.audio.get(i).plays) n++;
            return n;
        }
    }

    private int seekGen, seekMs;                     // +1 per jump; opening counts as one
    private boolean playing;                         // what the launcher asked for
    private float volume = 1f;
    private int[] place = { 0, 0, ClassicView.REF_W, ClassicView.REF_H };
    private int pos;                                 // ms, as last reported
    private long at;                                 // when pos was true
    private boolean ready, shown, moving;            // the page has read its header, shows it, plays it

    /** The file behind /video/n: only the one that is open, and no path ever comes from the request. */
    File file(int n) {
        Opened m = open;
        return m != null && m.run == n ? m.file : null;
    }

    private static long now() { return System.nanoTime() / 1000000L; }

    // ---- VideoPlayer (called by MoviePlayback) ----

    public void setListener(Listener l) { listener = l; }

    public int open(Movie m, int startMs, int audio) {
        open = new Opened(++run, m, audio);
        ready = shown = false;
        playing = true;
        seekTo(startMs);
        return run;
    }

    public void play() { if (open != null) playing = true; }

    public void pause() {
        pos = positionMs();
        playing = moving = false;
    }

    public void seekTo(int ms) {
        seekGen++;
        seekMs = pos = Math.max(0, ms);
        moving = false;
    }

    public int positionMs() {
        return pos + (playing && moving ? (int) Math.min(WebPlayer.STALE_MS, now() - at) : 0);
    }

    public boolean isPlaying() { return open != null && playing; }
    public void setVolume(float v01) { volume = v01; }
    public void place(int left, int top, int right, int bottom) { place = new int[]{ left, top, right, bottom }; }

    public void close() {
        open = null;
        playing = moving = false;
    }

    // ---- the page ----

    /**
     * The order for the page: g the movie (0 = none), p 1 = play, sg and s number and target of the last jump (ms),
     * v volume 0-100, a audio track (0 = the first one that plays), x where the picture goes on the screen (left, top,
     * right, bottom).
     */
    String command() {
        return "g=" + (open == null ? 0 : run) + "&p=" + (playing ? 1 : 0) + "&sg=" + seekGen + "&s=" + seekMs + "&v=" + Math.round(volume * 100)
                + "&a=" + (open == null ? 0 : open.track())
                + "&x=" + place[0] + "," + place[1] + "," + place[2] + "," + place[3];
    }

    /**
     * What the page's video element says. g and sg name the movie and the jump it is talking about, as in WebPlayer.
     * durMs is 0 until the header is read; track = the audio track it plays, 0 when it could not change; picture = a
     * frame is on the page.
     */
    void report(int g, int sg, int posMs, int durMs, int width, int height, int track, boolean picture, boolean isMoving, boolean ended, boolean failed) {
        if (open == null || g != run) return;
        if (failed) { listener.failed(g, REFUSED); return; }
        if (durMs <= 0) return;
        if (!ready) {
            ready = true;
            listener.opened(g, durMs, width, height, track == open.track() ? open.audio : open.first);
            if (open == null || g != run) return;
        }
        if (picture && !shown) { shown = true; listener.picture(g); }
        if (sg != seekGen) return;                   // the page has not done the last jump yet
        pos = posMs;                                 // first: MoviePlayback asks where the movie has ended
        at = now();
        moving = isMoving;
        if (ended && playing) listener.ended(g);
    }
}
