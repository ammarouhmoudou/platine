package app.classic;

import android.graphics.Canvas;

/**
 * Power on: the Platine mark, alone on the screen (design/brand/platine-mark.svg, chosen 3 Dec 2026): the wheel ring,
 * the centre button filled in, and one notch through the ring at half past five. The view removes it after BOOT_MS
 * or at the first button.
 *
 * While it loads the mark spins: two turns that slow down and come to rest exactly on the logo's own angle as the
 * boot ends (ease-out cubic). At t = 0 it already sits on that angle, so a still picture is the logo.
 */
final class BootScreen extends Screen {
    // the SVG's 200-unit box scaled to a 120 px ring: r 76 -> 54, stroke 16 -> 11.5, button r 18 -> 13, notch 7 -> 5
    static final float CX = 240, CY = 180, R = 54, STROKE = 11.5f, BUTTON = 13, NOTCH = 5, NOTCH_DEG = 165;

    static final int TURNS = 2;

    private final long born = ClassicView.now();     // the wall clock can jump while the player starts

    BootScreen(ClassicView v) { super(v, ""); }

    /** 60 frames a second while it spins, then static. */
    int tickMs() { return progress() < 1f ? 16 : 0; }

    private float progress() {
        if (v.still) return 1f;
        return Math.max(0f, Math.min(1f, (ClassicView.now() - born) / (float) ClassicView.BOOT_MS));
    }

    /** The notch's angle now: NOTCH_DEG minus what is left of the turns, eased so it settles instead of stopping dead. */
    private float angle() {
        float left = 1f - progress();
        return NOTCH_DEG - 360f * TURNS * left * left * left;
    }

    boolean titleBar() { return false; }

    void draw(Canvas c) {
        Theme th = th();
        v.stroke(th.fg, STROKE);
        c.drawCircle(CX, CY, R, v.sp);
        v.circle(c, th.fg, CX, CY, BUTTON);
        // the notch: a radial cut in the background colour (flat background, so painting over is exact)
        c.save();
        c.rotate(angle(), CX, CY);
        v.fill(c, th.bg, CX - NOTCH / 2, CY - R - STROKE, CX + NOTCH / 2, CY - R + STROKE);
        c.restore();
    }
}
