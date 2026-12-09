package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/** A scrolling list of 40 px rows. The selected row is the inverted bar. */
abstract class ListScreen extends Screen {
    static final float FOOT = 42;       // height of the standard footer, see footer()

    int sel, first;
    final boolean split;                // list on the left 240 px, pane on the right (see pane())
    final float foot;                   // space kept free under the rows (FOOT for the standard footer)

    ListScreen(ClassicView v, String title, boolean split, float foot) {
        super(v, title);
        this.split = split; this.foot = foot;
    }

    ListScreen(ClassicView v, String title) { this(v, title, false, 0); }

    abstract int count();

    /** Draw row i in the box (0, y, w, y + 40). The selection bar is already painted when `on`. */
    abstract void row(Canvas c, int i, float y, float w, boolean on);

    /** Split lists: draw the right pane (x from Theme.SPLIT_X; already clipped and cleared). */
    void pane(Canvas c) { }

    /** Drawn instead of the rows when count() is 0, e.g. EmptyScreen.paint(v, c, headline, hint). */
    void empty(Canvas c) { }

    int visible() { return (int) ((ClassicView.REF_H - Theme.TITLE_H - foot) / Theme.ROW_H); }

    void wheel(int d) {
        int n = sel + d;
        if (n < 0 || n >= count()) return;      // stops at the ends, no wrap
        sel = n;
        scroll();
    }

    /** Keeps sel inside the list and on screen. Call it after the content changed. */
    void scroll() {
        int vis = visible();
        if (sel >= count()) sel = Math.max(0, count() - 1);
        if (sel < first) first = sel;
        if (sel >= first + vis) first = sel - vis + 1;
        first = Math.max(0, Math.min(first, count() - vis));
    }

    void draw(Canvas c) {
        Theme th = th();
        float w = split ? Theme.SPLIT_X : ClassicView.REF_W;
        if (count() == 0) empty(c);
        for (int k = 0; k < visible(); k++) {
            int i = first + k;
            if (i >= count()) break;
            float y = Theme.TITLE_H + k * Theme.ROW_H;
            boolean on = i == sel;
            if (on) v.fill(c, th.selFill(), 0, y, w, y + Theme.ROW_H);
            row(c, i, y, w, on);
        }
        if (split) {
            float x = Theme.SPLIT_X, top = Theme.TITLE_H;
            c.save();
            c.clipRect(x, top, ClassicView.REF_W, ClassicView.REF_H);
            v.fill(c, th.bg, x, top, ClassicView.REF_W, ClassicView.REF_H);
            pane(c);
            c.restore();
            v.fill(c, th.hair, x, top, x + Theme.HAIR, ClassicView.REF_H);
        }
    }

    /** Scrollbar on the right edge, only when the list is longer than the screen: hairline track, dim thumb (solid). */
    void scrollbar(Canvas c) {
        Theme th = th();
        int n = count(), vis = visible();
        if (n <= vis) return;
        float t = Theme.TITLE_H + 5, b = ClassicView.REF_H - foot - 6, h = b - t;
        v.r.set(472, t, 477, b);
        v.fp.setColor(th.hair);
        c.drawRoundRect(v.r, 2.5f, 2.5f, v.fp);
        v.r.set(472, t + h * first / n, 477, t + h * (first + vis) / n);
        v.fp.setColor(th.dim);
        c.drawRoundRect(v.r, 2.5f, 2.5f, v.fp);
    }

    /** The standard footer (construct the list with foot = FOOT): a hairline, small dim text left and right. */
    void footer(Canvas c, String left, String right) {
        Theme th = th();
        float ft = ClassicView.REF_H - FOOT;
        v.fill(c, th.hair, 14, ft, ClassicView.REF_W - 14, ft + Theme.HAIR);
        Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
        float base = ClassicView.mid(p, ft + 1, 41);
        if (left != null) c.drawText(left, 14, base, p);
        if (right != null) c.drawText(right, ClassicView.REF_W - 14 - p.measureText(right), base, p);
    }
}
