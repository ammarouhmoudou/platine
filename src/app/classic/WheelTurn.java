package app.classic;

/**
 * How long the wheel has been turning fast one way, and what a click is worth for it. Long lists and the scrub of
 * Now Playing keep one each, so both speed up by the same rule: a slow turn is always the smallest step, a fast and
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
}
