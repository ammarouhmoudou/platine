package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.List;

/** What Tuner and Scan share: the frequency in large type and the dial under it. */
final class RadioFace {
    static final float DIAL_Y = Theme.TITLE_H + 222;

    private RadioFace() { }

    /** Frequency and unit, centred together on one baseline. */
    static void frequency(ClassicView v, Canvas c, int tenths) {
        Theme th = v.th();
        float top = Theme.TITLE_H;
        String f = Radio.freq(tenths);
        Paint p = v.type(Theme.STRONG, Theme.T_CAPS, th.dim);
        float uw = ClassicView.width("MHz", p, Theme.CAPS_TRACK);
        p = v.type(Theme.LIGHT, Theme.T_FREQ, th.fg);
        float fw = ClassicView.width(f, p, Theme.FREQ_TRACK);
        float x = (ClassicView.REF_W - fw - 6 - uw) / 2, base = ClassicView.mid(p, top + 18, Theme.T_FREQ);
        ClassicView.text(c, f, x, base, p, Theme.FREQ_TRACK);
        p = v.type(Theme.STRONG, Theme.T_CAPS, th.dim);
        ClassicView.text(c, "MHz", x + fw + 6, base, p, Theme.CAPS_TRACK);
    }

    /** The two centred lines under the frequency: a strong one (may be null) and a small dim caption. */
    static void lines(ClassicView v, Canvas c, String strong, String caption) {
        Theme th = v.th();
        float top = Theme.TITLE_H;
        Paint p;
        if (strong != null) {
            p = v.type(Theme.STRONG, 24, th.fg);
            c.drawText(strong, (ClassicView.REF_W - p.measureText(strong)) / 2, ClassicView.mid(p, top + 128, 28.8f), p);
        }
        p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
        c.drawText(caption, (ClassicView.REF_W - p.measureText(caption)) / 2, ClassicView.mid(p, top + 164, 18), p);
    }

    /** x of a frequency (tenths of MHz, may be fractional) on the dial: 2 px per 0.1 MHz. */
    static float x(float tenths) { return 44 + (tenths - 880) * 2; }

    /** Dial 87.5-108 MHz: 20 px per MHz, minor tick every 0.5, major every 1, label every 4; needle at `tenths`. */
    static void dial(ClassicView v, Canvas c, float tenths) {
        Theme th = v.th();
        float dx = 34, dy = DIAL_Y;
        for (int i = 0; i <= 41; i++) v.fill(c, th.dim, dx + 10 * i, dy, dx + 10 * i + 1, dy + 12);
        for (int i = 0; i <= 20; i++) v.fill(c, th.fg, dx + 9 + 20 * i, dy, dx + 11 + 20 * i, dy + 22);
        Paint p = v.type(Theme.REGULAR, 14, th.dim);
        for (int mhz = 88; mhz <= 108; mhz += 4) {
            String l = String.valueOf(mhz);
            float lx = dx + 10 + (mhz - 88) * 20;
            c.drawText(l, lx - p.measureText(l) / 2, ClassicView.mid(p, dy + 30, 16.8f), p);
        }
        float nx = x(tenths);
        v.fill(c, th.fg, nx - 1, dy - 10, nx - 1 + Theme.KNOB, dy + 30);
    }
}

/** Radio > Tuner: the frequency in large type over a dial; the wheel tunes in 0.1 MHz steps. */
final class TunerScreen extends Screen {
    TunerScreen(ClassicView v) { super(v, "Radio"); }

    void wheel(int d) { v.radio().tune(v.radio().tuned() + d); }

    void draw(Canvas c) {
        int tuned = v.radio().tuned();
        RadioFace.frequency(v, c, tuned);
        RadioFace.lines(v, c, Radio.stationAt(tuned), "Paris, " + Radio.FREQ.length + " stations found");
        RadioFace.dial(v, c, tuned);
    }
}

/** Radio > Stations: frequency + name; centre tunes, holding the centre hides a station from the list. */
final class StationsScreen extends ListScreen {
    final List<Integer> list = new ArrayList<Integer>();   // indexes into Radio.FREQ, hidden ones left out

    StationsScreen(ClassicView v) {
        super(v, "Stations", false, FOOT);
        rebuild();
        for (int i = 0; i < list.size(); i++) if (Radio.FREQ[list.get(i)] == v.radio().tuned()) sel = i;
        first = sel - 5;                                    // tuned station sits low, like on the board
        scroll();
    }

    void rebuild() {
        list.clear();
        for (int i = 0; i < Radio.FREQ.length; i++) if (!v.radio().isHidden(Radio.FREQ[i])) list.add(i);
    }

    int count() { return list.size(); }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        int st = list.get(i), col = on ? th.selText() : th.fg;
        float right = w - Theme.PAD_R;
        if (on) {
            Paint h = v.type(Theme.REGULAR, Theme.T_SMALL, ClassicView.mix(th.selFill(), th.selText(), 0.72f));
            String hint = "Hold to hide";
            float hw = h.measureText(hint);
            c.drawText(hint, right - hw, ClassicView.mid(h, y, Theme.ROW_H), h);
            right -= hw + 8;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, col);
        float base = ClassicView.mid(p, y, Theme.ROW_H);
        c.drawText(Radio.freq(Radio.FREQ[st]), Theme.PAD_L, base, p);
        c.drawText(ClassicView.ellipsize(Radio.STATION[st], p, right - Theme.PAD_L - 82), Theme.PAD_L + 82, base, p);
    }

    Screen open() {
        if (list.isEmpty()) { v.radio().showAll(); rebuild(); scroll(); return null; }   // the way out of an empty list
        v.radio().tune(Radio.FREQ[list.get(sel)]);
        return new TunerScreen(v);
    }

    void hold() {
        if (list.isEmpty()) return;
        v.radio().hide(Radio.FREQ[list.get(sel)]);
        rebuild();
        scroll();
    }

    void empty(Canvas c) { EmptyScreen.paint(v, c, "You hid them all", "Every station is hidden\nPress the centre to show them all"); }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
        footer(c, Radio.FREQ.length + " found in Paris", v.radio().hiddenCount() + " hidden");
    }
}

/**
 * Radio > Scan. A demo until the FM chip is driven: the needle sweeps the band once and counts the example stations
 * it passes, then the screen gives way to Stations. Nothing is tuned, shown or hidden by it. Menu cancels.
 */
final class ScanScreen extends Screen {
    static final long SWEEP_MS = 4000, REST_MS = 400;   // the sweep, then the full count stays up for a moment
    long start;                                         // when this sweep began

    private final Runnable done = new Runnable() {
        public void run() { if (v.top() == ScanScreen.this) v.replace(new StationsScreen(v)); }
    };

    ScanScreen(ClassicView v) { super(v, "Scan"); }

    // every time the screen comes on top the sweep starts over; leaving it (Menu) cancels the hand-over
    void onShow() {
        start = ClassicView.now();
        v.removeCallbacks(done);
        v.postDelayed(done, SWEEP_MS + REST_MS);
    }

    void onHide() { v.removeCallbacks(done); }

    int tickMs() { return ClassicView.now() - start < SWEEP_MS + REST_MS ? 33 : 0; }

    void draw(Canvas c) {
        Theme th = th();
        float t = Math.max(0f, Math.min(1f, (ClassicView.now() - start) / (float) SWEEP_MS));
        float at = Radio.MIN + t * (Radio.MAX - Radio.MIN);     // fractional, so the needle glides
        int found = 0;
        for (int f : Radio.FREQ) if (f <= at) found++;

        RadioFace.frequency(v, c, Math.round(at));
        RadioFace.lines(v, c, found + (found == 1 ? " station found" : " stations found"), "Demo scan: no tuner yet");
        RadioFace.dial(v, c, at);
        // a mark over the dial for each station the needle has passed
        float y = RadioFace.DIAL_Y - 9;
        for (int f : Radio.FREQ) {
            if (f > at) break;
            float x = RadioFace.x(f);
            v.fill(c, th.fg, x - 1, y, x + 2, y + 3);
        }
    }
}
