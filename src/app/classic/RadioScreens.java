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

    /** Dial 87.5-108 MHz: 20 px per MHz, minor tick every 0.5, major every 1, label every 4; needle at `tenths`, NaN = none. */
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
        if (Float.isNaN(tenths)) return;
        float nx = x(tenths);
        v.fill(c, th.fg, nx - 1, dy - 10, nx - 1 + Theme.KNOB, dy + 30);
    }
}

/**
 * Radio > Tuner: the frequency in large type over a dial; the wheel tunes in 0.1 MHz steps. Opening it starts the
 * radio. The centre lends the wheel to the volume for a moment, the other way round from Now Playing, because here
 * the wheel is the dial.
 */
final class TunerScreen extends Screen {
    static final long VOLUME_MS = 3000;
    private long volumeUntil;

    TunerScreen(ClassicView v) { super(v, "Radio"); }

    private boolean volume() { return ClassicView.now() < volumeUntil; }

    void onShow() { if (!v.radio().on()) v.radio().play(); }
    void onHide() { volumeUntil = 0; }

    void wheel(int d) {
        if (volume()) {
            v.playback().volumeBy(d);
            volumeUntil = ClassicView.now() + VOLUME_MS;
        } else {
            v.radio().tune(v.radio().tuned() + d);
        }
    }

    Screen open() {
        if (v.radio().real()) volumeUntil = volume() ? 0 : ClassicView.now() + VOLUME_MS;
        return null;
    }

    /** Here Play is always the radio's, also when a song was played last. */
    boolean playPause() {
        if (!v.radio().real()) return false;
        v.radio().toggle();
        return true;
    }

    int tickMs() { return volume() ? 250 : 0; }

    /** What the radio is doing, in one line. */
    private String state() {
        Tuner t = v.hostTuner();
        if (t == null) return "Demo: no tuner here";
        if (t.failed()) return "The radio did not start. Press play to try again";
        if (!t.cable()) return "Plug in headphones: the cable is the antenna";
        return t.playing() ? "Playing" : "Paused";
    }

    void draw(Canvas c) {
        int tuned = v.radio().tuned();
        RadioFace.frequency(v, c, tuned);
        RadioFace.lines(v, c, v.radio().stationAt(tuned), state());
        RadioFace.dial(v, c, tuned);
        if (volume()) {
            PlayRows.volume(v, c, 336);
        } else if (v.radio().real()) {
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th().dim);
            String hint = "Centre, then wheel: volume";
            c.drawText(hint, (ClassicView.REF_W - p.measureText(hint)) / 2, ClassicView.mid(p, 327, 18), p);
        }
    }
}

/** Radio > Stations: frequency + name; centre plays, holding the centre hides a station from the list. */
final class StationsScreen extends ListScreen {
    private List<Integer> list = new ArrayList<Integer>();     // frequencies, hidden ones left out

    StationsScreen(ClassicView v) {
        super(v, "Stations", false, FOOT);
        rebuild();
        sel = Math.max(0, list.indexOf(v.radio().tuned()));
        first = sel - 5;                                    // tuned station sits low, like on the board
        scroll();
    }

    void rebuild() { list = v.radio().shown(); }

    int count() { return list.size(); }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        int f = list.get(i), col = on ? th.selText() : th.fg;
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
        c.drawText(Radio.freq(f), Theme.PAD_L, base, p);
        String name = v.radio().stationAt(f);
        rowText(c, name == null ? "MHz" : name, Theme.PAD_L + 82, y, right - Theme.PAD_L - 82, p, on);
    }

    Screen open() {
        if (list.isEmpty()) { v.radio().showAll(); rebuild(); scroll(); return null; }   // the way out of an empty list
        v.radio().tune(list.get(sel));
        return new TunerScreen(v);
    }

    void hold() {
        if (list.isEmpty()) return;
        v.radio().hide(list.get(sel));
        rebuild();
        scroll();
    }

    void empty(Canvas c) { EmptyScreen.paint(v, c, "You hid them all", "Every station is hidden\nPress the centre to show them all"); }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
        int n = v.radio().stations().length;
        footer(c, v.radio().scanned() ? n + (n == 1 ? " station found" : " stations found") : n + " Paris stations, not scanned",
                v.radio().hiddenCount() > 0 ? v.radio().hiddenCount() + " hidden" : null);
    }
}

/**
 * Radio > Scan. The tuner listens through the whole band and only answers at the end, so there is no needle to show on
 * the way: the screen says that it listens, then gives way to Stations. Menu cancels, and the list stays as it was.
 * Without a tuner it is a demo: the needle sweeps the band once and counts the example stations it passes; nothing is
 * tuned, shown or hidden by it.
 */
final class ScanScreen extends Screen {
    static final long SWEEP_MS = 4000, REST_MS = 400;   // the demo's sweep, then the full count stays up for a moment
    static final int DOT_MS = 400;
    private long start;                                 // when this sweep, or this scan, began
    private boolean listening;                          // the tuner is at it

    private final Runnable done = new Runnable() {
        public void run() { if (v.top() == ScanScreen.this) v.replace(new StationsScreen(v)); }
    };

    ScanScreen(ClassicView v) { super(v, "Scan"); }

    // every time the screen comes on top the scan starts over; leaving it (Menu) cancels the hand-over
    void onShow() {
        start = ClassicView.now();
        if (v.radio().real()) { listen(); return; }
        v.removeCallbacks(done);
        v.postDelayed(done, SWEEP_MS + REST_MS);
    }

    private void listen() {
        listening = true;
        v.radio().scan(new Radio.Then() {
            public void over(int stations) {
                listening = false;
                if (stations > 0) { done.run(); return; }
                v.toast(stations < 0 ? "The radio did not start" : "No station heard. Are the headphones in?");
                if (v.top() == ScanScreen.this) v.pop();
            }
        });
    }

    void onHide() {
        v.removeCallbacks(done);
        if (listening) { listening = false; v.radio().stopScan(); }
    }

    int tickMs() {
        if (v.radio().real()) return listening ? DOT_MS : 0;
        return ClassicView.now() - start < SWEEP_MS + REST_MS ? 33 : 0;
    }

    void draw(Canvas c) {
        if (v.radio().real()) { drawListening(c); return; }
        Theme th = th();
        float t = Math.max(0f, Math.min(1f, (ClassicView.now() - start) / (float) SWEEP_MS));
        float at = Radio.MIN + t * (Radio.MAX - Radio.MIN);     // fractional, so the needle glides
        int found = 0;
        for (int f : Radio.FREQ) if (f <= at) found++;

        RadioFace.frequency(v, c, Math.round(at));
        RadioFace.lines(v, c, found + (found == 1 ? " station found" : " stations found"), "Demo scan: no tuner here");
        RadioFace.dial(v, c, at);
        // a mark over the dial for each station the needle has passed
        float y = RadioFace.DIAL_Y - 9;
        for (int f : Radio.FREQ) {
            if (f > at) break;
            float x = RadioFace.x(f);
            v.fill(c, th.fg, x - 1, y, x + 2, y + 3);
        }
    }

    /** Three squares that fill up one after the other, for as long as it takes. */
    private void drawListening(Canvas c) {
        Theme th = th();
        int lit = (int) ((ClassicView.now() - start) / DOT_MS % 4);
        for (int i = 0; i < 3; i++) {
            float x = ClassicView.REF_W / 2f - 32 + i * 26;
            v.fill(c, i < lit ? th.fg : th.hair, x, Theme.TITLE_H + 78, x + 12, Theme.TITLE_H + 90);
        }
        RadioFace.lines(v, c, "Listening for stations", "This can take a while. Menu stops it");
        RadioFace.dial(v, c, Float.NaN);
    }
}
