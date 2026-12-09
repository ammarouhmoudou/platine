package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/** Content that does not exist (yet): a centred headline and a dim hint. Never fake content. */
class EmptyScreen extends Screen {
    final String headline, hint;

    /** hint may hold several lines separated by "\n", or be "". */
    EmptyScreen(ClassicView v, String title, String headline, String hint) {
        super(v, title);
        this.headline = headline; this.hint = hint;
    }

    void draw(Canvas c) { paint(v, c, headline, hint); }

    /** The same empty state inside any other screen (an empty list, Now Playing with nothing loaded). */
    static void paint(ClassicView v, Canvas c, String headline, String hint) {
        Theme th = v.th();
        String[] lines = hint == null || hint.length() == 0 ? new String[0] : hint.split("\n");
        float h = 28 + (lines.length > 0 ? 8 + lines.length * 20 : 0);
        float y = Theme.TITLE_H + (ClassicView.REF_H - Theme.TITLE_H - h) / 2, max = ClassicView.REF_W - 32;
        Paint p = v.type(Theme.STRONG, Theme.T_ROW, th.fg);
        String t = ClassicView.ellipsize(headline, p, max);
        c.drawText(t, (ClassicView.REF_W - p.measureText(t)) / 2, ClassicView.mid(p, y, 28), p);
        y += 28 + 8;
        p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
        for (String line : lines) {
            t = ClassicView.ellipsize(line, p, max);
            c.drawText(t, (ClassicView.REF_W - p.measureText(t)) / 2, ClassicView.mid(p, y, 20), p);
            y += 20;
        }
    }
}
