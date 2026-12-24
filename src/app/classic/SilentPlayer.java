package app.classic;

import android.view.View;

/**
 * A clock with no sound. Used by the PNG preview, for the demo library (its songs have no file) and when the
 * host gives no player, so that Now Playing and the queue still move.
 */
final class SilentPlayer implements Player {

    static final int UNKNOWN_MS = 240000;        // a song with no known length runs 4:00

    private final View timer;                    // only for postDelayed / removeCallbacks (the UI thread)
    private int base, duration;                  // position when the clock last stopped
    private long since;                          // when it last started
    private boolean playing;
    private float volume = 1f;
    private Runnable done;

    private final Runnable end = new Runnable() {
        public void run() {
            if (!playing) return;
            playing = false;
            base = duration;
            if (done != null) done.run();
        }
    };

    SilentPlayer(View timer) { this.timer = timer; }

    public void load(Library.Song s, boolean autoplay) {
        pause();
        duration = s.lengthMs > 0 ? s.lengthMs : UNKNOWN_MS;
        base = 0;
        if (autoplay) play();
    }

    public void play() {
        if (playing || duration <= 0) return;
        if (base >= duration) base = 0;
        since = ClassicView.now();
        playing = true;
        timer.postDelayed(end, duration - base);
    }

    public void pause() {
        if (!playing) return;
        base = positionMs();
        playing = false;
        timer.removeCallbacks(end);
    }

    public void rest() { pause(); }              // there is nothing to let go of

    public void seekTo(int ms) {
        boolean was = playing;
        pause();
        base = Math.max(0, Math.min(duration, ms));
        if (was) play();
    }

    public int positionMs() {
        return playing ? (int) Math.min(duration, base + Math.max(0, ClassicView.now() - since)) : base;
    }

    public int durationMs() { return duration; }
    public boolean isPlaying() { return playing; }
    public void setVolume(float v01) { volume = v01; }
    public float volume() { return volume; }
    public void setOnCompletion(Runnable r) { done = r; }
    public void setOnUnplayable(Runnable r) { }  // no file, so nothing that can fail
    public void release() { pause(); duration = 0; base = 0; }
}
