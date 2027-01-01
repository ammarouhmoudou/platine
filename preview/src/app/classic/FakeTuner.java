package app.classic;

/** Stands in for the FM chip in the crawler: does what it is told, and answers a scan when the test says so. */
final class FakeTuner implements Tuner {
    boolean playing, failed, cable = true;
    int at, plays, stops, stopScans;
    float volume = -1;
    Found asked;                                         // the scan that waits for its answer

    public void play(int tenths) { at = tenths; plays++; failed = false; playing = true; }
    public void stop() { playing = false; stops++; }
    public boolean playing() { return playing; }
    public boolean failed() { return failed; }
    public boolean cable() { return cable; }
    public void setVolume(float v01) { volume = v01; }
    public void scan(Found found) { asked = found; }
    public void stopScan() { stopScans++; }
    public void setOnChange(Runnable r) { }
    public void release() { stop(); }

    /** As on the Y1: the answer that the chip did not start comes later than play(). */
    void fail() { playing = false; failed = true; }
}
