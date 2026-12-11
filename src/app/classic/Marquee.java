package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * The main text of the selected row when it is too long for the row: it rests cut with "…" like any other row,
 * then slides left slowly and comes round again. Every other row stays cut.
 *
 * A screen keeps one Marquee: begin() before it draws its rows, draw() for each row's text, end() after them, and
 * its tickMs() passed on in Screen.tickMs(), which is what makes the view redraw while the text moves. A text that
 * fits asks for no redraw at all, and one that moves stops after LAPS: a player left on a long title must not
 * redraw all night.
 */
final class Marquee {
    static final long PAUSE_MS = 1200;      // rest before the text moves, and again each time it has come round
    static final float PX_S = 30;           // speed; the text moves by whole pixels, so the letters stay sharp
    static final int TICK_MS = 33;          // one redraw per pixel at that speed
    static final float GAP = 56;            // empty stretch between the end of the text and its start coming round
    static final int LAPS = 3;              // times round, then the text rests cut and the redraws stop

    private int row = -1;                   // the row the text is on,
    private String text;                    // the text itself (null = nothing to move),
    private long since;                     // and when it was first drawn there, on the view's clock
    private float width;                    // its full width; 0 = the last draw had no text too long

    /** Before the rows are drawn. */
    void begin() { width = 0; }

    /** After the rows: when the selected row fits, the marquee is forgotten and starts from its rest next time. */
    void end() { if (width == 0) text = null; }

    /** The selection moved: nothing to redraw for until the next draw has seen the new row. */
    void reset() { width = 0; text = null; }

    /**
     * Draws t from x in the row box (y, y + ROW_H), at most max wide. live = this is the selected row of the screen
     * on top, the one text that may move; `at` is its index, so the same title one row further starts over.
     */
    void draw(Canvas c, String t, float x, float y, float max, Paint p, int at, boolean live) {
        float base = ClassicView.mid(p, y, Theme.ROW_H);
        float off = live ? offset(t, p.measureText(t), max, at) : 0;
        if (off <= 0) {
            c.drawText(ClassicView.ellipsize(t, p, max), x, base, p);
            return;
        }
        c.save();
        c.clipRect(x, y, x + max, y + Theme.ROW_H);
        c.drawText(t, x - off, base, p);
        c.drawText(t, x - off + width + GAP, base, p);          // its start, coming round
        c.restore();
    }

    /** How far the text has moved left by now, in pixels. 0 = at rest: it fits, it pauses, or it has done its laps. */
    private float offset(String t, float w, float max, int at) {
        if (w <= max) return 0;
        long now = ClassicView.now();
        if (at != row || !t.equals(text)) { row = at; text = t; since = now; }
        width = w;
        long in = now - since, lap = lapMs();
        if (in >= LAPS * lap) return 0;
        in %= lap;
        return in <= PAUSE_MS ? 0 : (float) Math.floor((in - PAUSE_MS) * PX_S / 1000f);
    }

    /** One time round: the rest, then the text and the gap after it at PX_S. */
    private long lapMs() { return PAUSE_MS + (long) Math.ceil((width + GAP) * 1000f / PX_S); }

    /** For Screen.tickMs(): the time left of a rest, TICK_MS while the text moves, 0 when nothing will move. */
    int tickMs() {
        if (width == 0) return 0;
        long in = ClassicView.now() - since, lap = lapMs();
        if (in >= LAPS * lap) return 0;
        in %= lap;
        return in < PAUSE_MS ? (int) (PAUSE_MS - in) : TICK_MS;
    }
}
