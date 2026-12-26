package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

// Extras: Stopwatch, Notes, Screen Lock, Games. No clock and no alarm: setting the time on the Y1 is a chore, so
// everything that needs the time of day was dropped (3 Dec 2026). The stopwatch only measures elapsed time.
// Its face shares one layout with the radio tuner: a big light number, a line under it, a thin line across.

/** What the Extras screens share: big numerals that do not jitter, the sweep line. */
final class ExtrasKit {
    private ExtrasKit() { }

    static final float BIG = Theme.T_FREQ;              // the tuner's number size
    static final float BIG_TOP = Theme.TITLE_H + 18;    // and its line box
    static final float LINE_L = 34, LINE_R = 446;       // the tuner dial's span

    private static float track(float size) { return size * Theme.FREQ_TRACK / Theme.T_FREQ; }

    // widest digit per text size, measured once: the faces measure 30 to 70 strings a frame otherwise
    private static final float[] cellSize = new float[4], cellWidth = new float[4];
    private static int cells;

    private static float cell(Paint p) {
        float size = p.getTextSize();
        for (int i = 0; i < cells; i++) if (cellSize[i] == size) return cellWidth[i];
        float w = 0;
        for (char ch = '0'; ch <= '9'; ch++) w = Math.max(w, p.measureText(String.valueOf(ch)));
        if (cells < cellSize.length) { cellSize[cells] = size; cellWidth[cells++] = w; }
        return w;
    }

    /** Width of digits(): every digit takes the widest digit's cell, so a changing digit never pushes its neighbours. */
    static float width(ClassicView v, String s, float size) {
        Paint p = v.type(Theme.LIGHT, size, 0);
        float cell = cell(p), tr = track(size), w = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            w += (ch >= '0' && ch <= '9' ? cell : p.measureText(String.valueOf(ch))) + tr;
        }
        return w;
    }

    /** Light numerals from x in the line box (top, size). Returns the x after them. */
    static float digits(ClassicView v, Canvas c, String s, float x, float top, float size, int color) {
        Paint p = v.type(Theme.LIGHT, size, color);
        float cell = cell(p), tr = track(size), base = ClassicView.mid(p, top, size);
        for (int i = 0; i < s.length(); i++) {
            String ch = s.substring(i, i + 1);
            float w = p.measureText(ch);
            if (ch.charAt(0) >= '0' && ch.charAt(0) <= '9') {
                c.drawText(ch, x + (cell - w) / 2, base, p);
                x += cell + tr;
            } else {
                c.drawText(ch, x, base, p);
                x += w + tr;
            }
        }
        return x;
    }

    static float capsWidth(ClassicView v, String s) {
        return ClassicView.width(s, v.type(Theme.STRONG, Theme.T_CAPS, 0), Theme.CAPS_TRACK) - Theme.CAPS_TRACK;
    }

    static void caps(ClassicView v, Canvas c, String s, float x, float base, int color) {
        Paint p = v.type(Theme.STRONG, Theme.T_CAPS, color);
        ClassicView.text(c, s, x, base, p, Theme.CAPS_TRACK);
    }

    /** One line centred on cx in the box (top, h). */
    static void centred(ClassicView v, Canvas c, String s, int weight, float size, int color, float cx, float top, float h) {
        Paint p = v.type(weight, size, color);
        String t = ClassicView.ellipsize(s, p, ClassicView.REF_W - 32);
        c.drawText(t, cx - p.measureText(t) / 2, ClassicView.mid(p, top, h), p);
    }

    /** The thin line across: a hairline, the part already swept in the foreground colour, a needle at the edge. */
    static void sweep(ClassicView v, Canvas c, float y, float done) {
        Theme th = v.th();
        float x = LINE_L + (LINE_R - LINE_L) * Math.max(0f, Math.min(1f, done));
        v.fill(c, th.hair, LINE_L, y, LINE_R, y + Theme.HAIR);
        v.fill(c, th.fg, LINE_L, y, x, y + Theme.HAIR);
        v.fill(c, th.fg, x - 1, y - 7, x - 1 + Theme.KNOB, y + 8);
    }

    static String two(int n) { return n < 10 ? "0" + n : String.valueOf(n); }
}

/**
 * Extras > Stopwatch: mm:ss.t in large type. Centre starts and stops, holding the centre resets, the wheel does nothing.
 * The count lives in static fields, so it keeps running while other screens are open (until the player restarts).
 */
final class StopwatchScreen extends Screen {
    private static long startedAt;      // wall clock of the last start; 0 = stopped
    private static long banked;         // ms counted before the last start

    StopwatchScreen(ClassicView v) { super(v, "Stopwatch"); }

    static boolean running() { return startedAt != 0; }

    static long elapsedMs() {
        long ms = banked + (running() ? System.currentTimeMillis() - startedAt : 0);
        return Math.max(0, ms);             // the wall clock was set back while it ran
    }

    Screen open() {
        if (running()) { banked = elapsedMs(); startedAt = 0; }
        else startedAt = System.currentTimeMillis();
        return null;
    }

    void hold() { startedAt = 0; banked = 0; }

    int tickMs() { return running() ? 100 : 0; }

    void draw(Canvas c) {
        Theme th = th();
        float top = Theme.TITLE_H, cx = ClassicView.REF_W / 2f;
        long ms = elapsedMs(), t = ms / 100, min = t / 600;
        String main, tail;
        if (min < 100) {
            main = ExtrasKit.two((int) min) + ":" + ExtrasKit.two((int) (t / 10 % 60));
            tail = "." + t % 10;
        } else {                            // past 99:59.9 the tenths give their place to the hours
            main = min / 60 + ":" + ExtrasKit.two((int) (min % 60)) + ":" + ExtrasKit.two((int) (t / 10 % 60));
            tail = "";
        }
        float size = ExtrasKit.BIG, w = ExtrasKit.width(v, main + tail, size);
        float x = (ClassicView.REF_W - w) / 2 - 2;
        x = ExtrasKit.digits(v, c, main, x, ExtrasKit.BIG_TOP, size, th.fg);
        ExtrasKit.digits(v, c, tail, x, ExtrasKit.BIG_TOP, size, th.dim);

        boolean run = running();
        String state = run ? "Running" : ms == 0 ? "Ready" : "Stopped";
        String hint = run ? "Centre to stop" : ms == 0 ? "Centre to start" : "Centre to go on  ·  Hold to reset";
        ExtrasKit.centred(v, c, state, Theme.STRONG, 24, th.fg, cx, top + 128, 28.8f);
        ExtrasKit.centred(v, c, hint, Theme.REGULAR, Theme.T_SMALL, th.dim, cx, top + 164, 18);

        // the current minute as a line that fills from left to right
        float y = top + 232;
        ExtrasKit.sweep(v, c, y, (ms % 60000) / 60000f);
        Paint p = v.type(Theme.REGULAR, 14, th.dim);
        for (int s = 0; s <= 60; s += 15) {
            String l = String.valueOf(s);
            float lx = ExtrasKit.LINE_L + (ExtrasKit.LINE_R - ExtrasKit.LINE_L) * s / 60f;
            c.drawText(l, lx - p.measureText(l) / 2, ClassicView.mid(p, y + 20, 16.8f), p);
        }
    }
}

/** Extras > Notes: reading text files is not built. The headline is a joke. */
final class NotesScreen extends EmptyScreen {
    NotesScreen(ClassicView v) { super(v, "Notes", "Who puts notes in here?", "It's a music player\nNotes are not built"); }
}

/**
 * Extras > Screen Lock: the wheel ring and one line, full screen. Every button is ignored until the centre is held,
 * so the player can ride in a pocket. A press that was ignored lights the line up for a moment.
 */
final class ScreenLockScreen extends Screen {
    static final long NUDGE_MS = 900;
    private long nudgeUntil;

    ScreenLockScreen(ClassicView v) { super(v, "Screen Lock"); }

    boolean titleBar() { return false; }

    private boolean ignored() { nudgeUntil = ClassicView.now() + NUDGE_MS; return true; }

    void wheel(int d) { ignored(); }
    Screen open() { ignored(); return null; }
    boolean back() { return ignored(); }
    boolean playPause() { return ignored(); }
    boolean next() { return ignored(); }
    boolean previous() { return ignored(); }
    boolean stopKey() { return ignored(); }
    boolean volumeKey(int d) { return ignored(); }

    void hold() { if (v.top() == this) v.pop(); }

    int tickMs() { return ClassicView.now() < nudgeUntil ? 100 : 0; }

    void draw(Canvas c) {
        Theme th = th();
        boolean nudge = ClassicView.now() < nudgeUntil;
        float cx = ClassicView.REF_W / 2f, cy = 160;
        // the boot mark, with the centre button filled in: that is the one to hold
        v.stroke(th.fg, Theme.RING);
        c.drawCircle(cx, cy, 46 - Theme.RING / 2f, v.sp);
        v.circle(c, th.fg, cx, cy, 16);
        ExtrasKit.centred(v, c, "Hold centre to unlock", nudge ? Theme.STRONG : Theme.REGULAR, Theme.T_META,
                nudge ? th.fg : th.dim, cx, 238, 21.6f);
        ExtrasKit.centred(v, c, "Locked. Hands off.", Theme.REGULAR, Theme.T_SMALL, th.dim, cx, 266, 18);
    }
}

/** Extras > Games: one game for now. The row shows the best score once there is one. */
final class GamesScreen extends MenuScreen {
    GamesScreen(final ClassicView v) {
        super(v, "Games", false);
        add(Item.opens("Orbit", () -> new OrbitGame(v)).value(() -> {
            int best = v.intPref(OrbitGame.BEST, 0);
            return best > 0 ? "Best " + best : null;
        }));
    }
}
