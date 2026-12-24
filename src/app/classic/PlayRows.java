package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/** The row at the bottom of whatever plays, a song or a movie: how far it is, or the volume while the wheel sets it. */
final class PlayRows {
    private PlayRows() { }

    /** Elapsed, 4 px bar with a 3 px knob, remaining. length 0 = not known (yet). */
    static void progress(ClassicView v, Canvas c, float cy, int ms, int length, boolean scrub) {
        Theme th = v.th();
        int pos = Math.max(0, ms);
        boolean known = length > 0;                              // a file whose length the backend has not read yet
        if (known && pos > length) pos = length;
        float done = known ? pos / (float) length : 0;
        int len = length / 1000, el = pos / 1000;
        Paint p = v.type(Theme.REGULAR, 16, th.fg);
        // h:mm:ss from one hour up (audiobooks), the way the lists write the same length
        String a = Library.clock(el), b = known ? (len > el ? "-" : "") + Library.clock(len - el) : "-:--";
        float aw = p.measureText(a), bw = p.measureText(b), base = ClassicView.mid(p, cy - 10, 20);
        c.drawText(a, 18, base, p);
        c.drawText(b, ClassicView.REF_W - 18 - bw, base, p);
        float l = 18 + aw + 12, rr = ClassicView.REF_W - 18 - bw - 12, k = l + (rr - l) * done;
        float knob = scrub ? 16 : 8;                             // scrub mode: the knob doubles in height
        v.fill(c, th.hair, l, cy - Theme.BAR / 2, rr, cy + Theme.BAR / 2);
        v.fill(c, th.fg, l, cy - Theme.BAR / 2, k, cy + Theme.BAR / 2);
        v.fill(c, th.fg, k - 1, cy - knob, k - 1 + Theme.KNOB, cy + knob);
    }

    /** Same row while the wheel sets the volume: label, bar, percent; a tick marks the volume limit. */
    static void volume(ClassicView v, Canvas c, float cy) {
        Theme th = v.th();
        int vol = v.playback().volumePercent(), limit = v.playback().limit();
        Paint p = v.type(Theme.STRONG, Theme.T_CAPS, th.dim);
        float aw = ClassicView.width("VOLUME", p, Theme.CAPS_TRACK);
        ClassicView.text(c, "VOLUME", 18, ClassicView.mid(p, cy - 10, 20), p, Theme.CAPS_TRACK);
        p = v.type(Theme.REGULAR, 16, th.fg);
        String b = String.valueOf(vol);
        float bw = p.measureText("100");                         // fixed, so the bar does not jump at 100
        c.drawText(b, ClassicView.REF_W - 18 - p.measureText(b), ClassicView.mid(p, cy - 10, 20), p);
        float l = 18 + aw + 12, rr = ClassicView.REF_W - 18 - bw - 12, k = l + (rr - l) * vol / 100f;
        v.fill(c, th.hair, l, cy - Theme.BAR / 2, rr, cy + Theme.BAR / 2);
        v.fill(c, th.fg, l, cy - Theme.BAR / 2, k, cy + Theme.BAR / 2);
        if (limit < 100) {
            float lx = l + (rr - l) * limit / 100f;
            v.fill(c, th.dim, lx, cy - 7, lx + Theme.HAIR, cy + 7);
        }
    }
}
