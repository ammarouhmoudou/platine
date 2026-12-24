package app.classic;

/**
 * How long the wheel has been turning fast one way, and what a click is worth for it. Long lists and the scrub of
 * songs and movies keep one each, so all speed up by the same rule: a slow turn is always the smallest step, a fast and
 * steady one doubles it every ListScreen.ACCEL_RUN clicks, up to a top the screen gives.
 */
final class WheelTurn {
    private int run, lastDir;           // fast clicks in a row so far, and the way the last click went
    private long last;                  // when it came, on the view's clock

    /** The wheel moved one click. A slow click, or one the other way, ends the run. */
    void click(int d) {
        long now = ClassicView.now();
        run = d == lastDir && now - last <= ListScreen.ACCEL_GAP_MS ? run + 1 : 0;
        lastDir = d;
        last = now;
    }

    /** The next click counts as the first of a slow turn, however soon it comes. */
    void reset() { run = 0; lastDir = 0; }

    /** The click that just came followed the one before quickly, the same way. */
    boolean fast() { return run > 0; }

    /** What the click that just came is worth: base, then 2, 4, 8 ... times base, never above top. */
    int step(int base, int top) {
        return top <= base ? base : Math.min(top, base << Math.min(run / ListScreen.ACCEL_RUN, 16));
    }

    /**
     * What the click that just came is worth, in ms, in a song or a movie that is at `at`. The rule of the long lists: 5 s,
     * doubling while the wheel turns fast, up to the whole length in about ACCEL_CROSS clicks (ten hours = 12.5 minutes a
     * click). What 5 s a click already crosses in that many (4 minutes), or has no known length yet, never speeds up.
     */
    int scrub(int d, int length, int at) {
        int top = length / ListScreen.ACCEL_CROSS, ms = step(NowPlayingScreen.SCRUB_STEP_MS, top);
        // At full speed the end comes in no time, and a track that ends is left: an audiobook would lose its place.
        // Only slow clicks go on into the last half minute, so also not the first ones of another fast turn.
        if (d > 0 && fast() && top > NowPlayingScreen.SCRUB_STEP_MS) ms = Math.max(0, Math.min(ms, length - NowPlayingScreen.SCRUB_END_MS - at));
        return d * ms;
    }
}
