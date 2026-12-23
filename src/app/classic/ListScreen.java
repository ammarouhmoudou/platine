package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/** A scrolling list of 40 px rows. The selected row is the inverted bar. */
abstract class ListScreen extends Screen {
    static final float FOOT = 42;       // height of the standard footer, see footer()

    // ---- wheel acceleration: a fast, steady turn in a long list moves several rows per click ----
    static final int ACCEL_MIN_ROWS = 48;   // shorter lists (six screens of rows) never speed up: every menu, most albums
    static final long ACCEL_GAP_MS = 80;    // a click this soon after the last one, the same way, counts as fast
    static final int ACCEL_RUN = 6;         // fast clicks in a row before the step doubles: 1, 2, 4, 8 ... rows per click
    static final int ACCEL_CROSS = 48;      // top speed: the whole list in about this many clicks (2,000 songs = 41 rows a click)
    static final long LETTER_MS = 700;      // the letter over an A-Z list stays this long after the last sped-up click

    int sel, first;
    private int run, lastDir;           // fast clicks in a row so far, and the way the last click went
    private long lastWheel;             // when it came, on the view's clock
    private long letterUntil;           // the letter shows until then
    private final Marquee marquee = new Marquee();      // the selected row's text when it is too long, see rowText()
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

    /**
     * Lists in A-Z order: the text row i is sorted by. Its first letter shows large over the list while the wheel
     * is sped up. null (the default) = the rows are in another order, so no letter is shown.
     */
    String sortKey(int i) { return null; }

    int visible() { return (int) ((ClassicView.REF_H - Theme.TITLE_H - foot) / Theme.ROW_H); }

    void wheel(int d) {
        long now = ClassicView.now();
        // a slow click, or one the other way, ends the run: a slow turn is one row per click, always
        run = d == lastDir && now - lastWheel <= ACCEL_GAP_MS ? run + 1 : 0;
        lastDir = d;
        lastWheel = now;
        if (count() == 0) return;
        int step = step(), was = sel;
        sel = Math.max(0, Math.min(count() - 1, sel + d * step));          // stops at the ends, no wrap
        scroll();
        if (sel != was) marquee.reset();
        if (step > 1 && sortKey(sel) != null) letterUntil = now + LETTER_MS;
    }

    /** Rows the click that just came moves: 1, unless the list is long and the wheel has been turning fast. */
    int step() {
        int n = count();
        if (n < ACCEL_MIN_ROWS) return 1;
        int top = Math.max(2, n / ACCEL_CROSS);
        return Math.min(top, 1 << Math.min(run / ACCEL_RUN, 16));
    }

    /** The letter to show over the list right now: the selected row's, in capitals; "#" for a digit or a sign. null = none. */
    String letter() {
        if (ClassicView.now() >= letterUntil || sel < 0 || sel >= count()) return null;
        String key = sortKey(sel);
        if (key == null) return null;
        key = Library.sortKey(key);                          // "Étoile" shows E, as it is sorted
        int cp = key.length() == 0 ? '#' : key.codePointAt(0);
        return Character.isLetter(cp) ? new String(Character.toChars(Character.toUpperCase(cp))) : "#";
    }

    /**
     * A row's main text from x, at most max wide: cut with "…" when it is longer. On the selected row a text that is
     * cut becomes a marquee (it rests, then slides left and comes round). Use it once per row, in row().
     */
    void rowText(Canvas c, String t, float x, float y, float max, Paint p, boolean on) {
        marquee.draw(c, t, x, y, max, p, sel, on && !v.still && v.top() == this);
    }

    /** Redraws only for what moves: one when the letter has to go, and the marquee's. A list at rest asks for none. */
    float selectedBottom() { return count() > 0 ? Theme.TITLE_H + (sel - first + 1) * Theme.ROW_H : 0; }

    int tickMs() {
        int letter = (int) Math.max(0, letterUntil - ClassicView.now()), text = marquee.tickMs();
        return letter == 0 ? text : text == 0 ? letter : Math.min(letter, text);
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
        marquee.begin();
        for (int k = 0; k < visible(); k++) {
            int i = first + k;
            if (i >= count()) break;
            float y = Theme.TITLE_H + k * Theme.ROW_H;
            boolean on = i == sel;
            if (on) v.fill(c, th.selFill(), 0, y, w, y + Theme.ROW_H);
            row(c, i, y, w, on);
        }
        marquee.end();
        if (split) {
            float x = Theme.SPLIT_X, top = Theme.TITLE_H;
            c.save();
            c.clipRect(x, top, ClassicView.REF_W, ClassicView.REF_H);
            v.fill(c, th.bg, x, top, ClassicView.REF_W, ClassicView.REF_H);
            pane(c);
            c.restore();
            v.fill(c, th.hair, x, top, x + Theme.HAIR, ClassicView.REF_H);
        }
        String letter = letter();
        if (letter != null) letterBox(c, letter, w);
    }

    /** The letter in a solid square in the colours of the selection bar, centred on the rows. */
    private void letterBox(Canvas c, String letter, float w) {
        Theme th = th();
        float L = Theme.LETTER_BOX, e = Theme.LETTER_EDGE;
        float x = (w - L) / 2, y = Theme.TITLE_H + (ClassicView.REF_H - Theme.TITLE_H - foot - L) / 2;
        v.fill(c, th.bg, x - e, y - e, x + L + e, y + L + e);
        v.fill(c, th.selFill(), x, y, x + L, y + L);
        Paint p = v.type(Theme.STRONG, Theme.T_LETTER, th.selText());
        c.drawText(letter, x + (L - p.measureText(letter)) / 2, ClassicView.mid(p, y, L), p);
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
