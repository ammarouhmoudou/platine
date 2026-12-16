package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Extras > Games > Orbit, a game made for the wheel.
 *
 * A marker sits on a ring of 24 stops and follows the wheel, one stop per detent. Rings appear on the track and close
 * in on their stop: bring the marker there before a ring has closed and it scores a point. A ring that closes costs
 * one of three lives. Rings close faster as the score climbs, then come two and three at a time.
 *
 * Centre starts, pauses and plays again; Menu leaves. Best score in pref orbit.best.
 * The game clock only runs while the screen is drawn, so a stalled frame never costs a life.
 */
final class OrbitGame extends Screen {
    static final String BEST = "orbit.best";

    static final int STOPS = 24, LIVES = 3;
    static final float CX = 240, CY = 197, R = 132;         // the track
    static final float MARKER = 8, OPEN = 24, CLOSED = 9;   // marker radius; a ring closes from OPEN to CLOSED
    static final int FRAME_MS = 33;
    static final long GLIDE_MS = 90, HIT_MS = 280, MISS_MS = 320, OVER_GUARD_MS = 600, STALL_MS = 2000;

    private static final int READY = 0, PLAY = 1, PAUSED = 2, OVER = 3;

    private static final class Ring {
        int stop;
        float born, life;               // game clock, ms
    }

    private final List<Ring> rings = new ArrayList<Ring>();
    private final Random rnd = new Random();
    private int state = READY;
    private int pos;                    // marker position in stops; unbounded, so it can glide across the top
    private int score, lives = LIVES, best;
    private boolean record;             // this game beat the best score
    private float clock, nextRing;      // game clock (ms, runs only in PLAY) and when the next ring may appear
    private long last;                  // when the last step ran (ClassicView.now)

    // small flat effects, timed on the real clock, not the game clock, so they finish after the game has stopped
    private float glideFrom;
    private long glideStart, hitAt, missAt, overAt;
    private int hitStop, missStop;
    private float hitRadius;

    OrbitGame(ClassicView v) {
        super(v, "Orbit");
        best = v.intPref(BEST, 0);
        glideFrom = pos;
    }

    // ---- input ----

    void wheel(int d) {
        step();
        long t = ClassicView.now();
        glideFrom = shown(t);
        glideStart = t;
        pos += d;
        if (state == PLAY) reach();
    }

    Screen open() {
        step();
        if (state == READY) start();
        else if (state == PLAY) state = PAUSED;
        else if (state == PAUSED) { state = PLAY; last = ClassicView.now(); }
        else if (ClassicView.now() - overAt > OVER_GUARD_MS) start();   // a press meant for the game does not restart it
        return null;
    }

    /** Leaving (Menu, or the screen is thrown away by new music): pause, and keep a best score made so far. */
    void onHide() {
        if (state == PLAY) state = PAUSED;
        keepBest();
    }

    int tickMs() {
        long t = ClassicView.now();
        if (state == PLAY && t - last > STALL_MS) state = PAUSED;   // nobody is drawing (emulator page closed)
        boolean moving = t < glideStart + GLIDE_MS || t < hitAt + HIT_MS || t < missAt + MISS_MS;
        return state == PLAY || moving ? FRAME_MS : 0;
    }

    // ---- rules ----

    private void start() {
        rings.clear();
        score = 0;
        lives = LIVES;
        record = false;
        clock = 0;
        nextRing = 500;
        last = ClassicView.now();
        state = PLAY;
    }

    private int stop() { return ((pos % STOPS) + STOPS) % STOPS; }

    /** Advances the game clock: rings that have closed cost a life, new ones appear. */
    private void step() {
        long t = ClassicView.now(), dt = t - last;
        last = t;
        if (state != PLAY) return;
        if (dt < 0 || dt > 250) dt = FRAME_MS;      // a stall (the slide, a slow frame) is not played time
        clock += dt;
        for (int i = rings.size() - 1; i >= 0; i--) {
            Ring g = rings.get(i);
            if (clock < g.born + g.life) continue;
            rings.remove(i);
            missStop = g.stop;
            missAt = t;
            if (--lives <= 0) { over(t); return; }
            nextRing = Math.max(nextRing, clock + 600);     // a breath after a miss
        }
        if (rings.size() < atOnce() && clock >= nextRing) appear();
    }

    /** The marker arrived on a stop: every ring there is caught. */
    private void reach() {
        int at = stop();
        for (int i = rings.size() - 1; i >= 0; i--) {
            Ring g = rings.get(i);
            if (g.stop != at) continue;
            hitRadius = radius(g);
            hitStop = at;
            hitAt = ClassicView.now();
            rings.remove(i);
            score++;
            if (score > best) record = true;
            if (rings.isEmpty()) nextRing = Math.min(nextRing, clock + 220);   // keep the rhythm: no waiting on an empty track
        }
    }

    private void over(long t) {
        rings.clear();
        state = OVER;
        overAt = t;
        keepBest();
    }

    private void keepBest() {
        if (score <= best) return;
        best = score;
        v.setPref(BEST, String.valueOf(best));
    }

    // The ramp: one ring at a time, then two from 8 points and three from 24; closing time from 3.6 s down to 1.7 s.
    private int atOnce() { return score < 8 ? 1 : score < 24 ? 2 : 3; }

    private void appear() {
        int far = score < 3 ? 7 : STOPS / 2, here = stop(), stopAt = -1, dist = 0;
        for (int tries = 0; tries < 40 && stopAt < 0; tries++) {
            dist = 3 + rnd.nextInt(far - 2);                // 3 .. far stops away, either way round
            int s = (((here + (rnd.nextBoolean() ? dist : -dist)) % STOPS) + STOPS) % STOPS;
            boolean free = true;
            for (Ring g : rings) {
                int gap = Math.abs(g.stop - s);
                if (Math.min(gap, STOPS - gap) < 3) free = false;   // rings never touch each other
            }
            if (free) stopAt = s;
        }
        if (stopAt < 0) { nextRing = clock + 200; return; }
        Ring g = new Ring();
        g.stop = stopAt;
        g.born = clock;
        // fair: a far ring, or one that appears while others are still open, gets more time
        g.life = Math.max(1700, 3600 - 50 * score) + 70 * dist + 500 * rings.size();
        rings.add(g);
        nextRing = clock + Math.max(500, 1200 - 15 * score);
    }

    private float radius(Ring g) {
        float age = Math.max(0f, Math.min(1f, (clock - g.born) / g.life));
        return OPEN - (OPEN - CLOSED) * age;
    }

    // ---- drawing ----

    /** Where the marker is drawn, in stops: it glides to its stop instead of jumping. */
    private float shown(long t) {
        float k = (t - glideStart) / (float) GLIDE_MS;
        if (k >= 1f || k < 0f) return pos;
        k = 1f - (1f - k) * (1f - k);
        return glideFrom + (pos - glideFrom) * k;
    }

    private static float px(float stops, float rad) { return CX + rad * (float) Math.sin(stops * 2 * Math.PI / STOPS); }
    private static float py(float stops, float rad) { return CY - rad * (float) Math.cos(stops * 2 * Math.PI / STOPS); }

    void draw(Canvas c) {
        step();
        Theme th = th();
        long t = ClassicView.now();

        // the track: a thin circle with a dot on each stop; it flashes once when a ring is lost
        boolean lost = t < missAt + MISS_MS && (t - missAt) / 80 % 2 == 0;
        v.stroke(lost ? th.fg : th.hair, 2);
        c.drawCircle(CX, CY, R, v.sp);
        for (int i = 0; i < STOPS; i++) v.circle(c, th.dim, px(i, R), py(i, R), i % 6 == 0 ? 3 : 2);

        // the rings: an outline closing in on its stop, the stop itself marked in the foreground colour
        for (Ring g : rings) {
            float x = px(g.stop, R), y = py(g.stop, R);
            v.circle(c, th.bg, x, y, radius(g));
            v.stroke(th.fg, 3);
            c.drawCircle(x, y, radius(g), v.sp);
            v.circle(c, th.fg, x, y, 3);
        }

        // a ring just caught opens out and fades to the background (solid colours, no translucency)
        if (t < hitAt + HIT_MS) {
            float k = (t - hitAt) / (float) HIT_MS;
            v.stroke(ClassicView.mix(th.fg, th.bg, k), 3);
            // the top and bottom stops are close to the title bar and the screen edge: the ring stops short of them
            float hy = py(hitStop, R), room = Math.min(hy - Theme.TITLE_H, ClassicView.REF_H - hy) - 1.5f;
            c.drawCircle(px(hitStop, R), hy, Math.min(hitRadius + 14 * k, room), v.sp);
        }

        // the marker
        float m = shown(t);
        v.circle(c, th.bg, px(m, R), py(m, R), MARKER + 3);
        v.circle(c, th.fg, px(m, R), py(m, R), MARKER);

        if (state == READY) {
            line(c, "Catch the rings", Theme.STRONG, Theme.T_ROW, th.fg, CY - 58, 28);
            line(c, "Turn the wheel to reach", Theme.REGULAR, Theme.T_SMALL, th.dim, CY - 24, 20);
            line(c, "a ring before it closes", Theme.REGULAR, Theme.T_SMALL, th.dim, CY - 4, 20);
            caps(c, "CENTRE TO START", th.fg, CY + 30);
            if (best > 0) caps(c, "BEST " + best, th.dim, CY + 54);
            return;
        }

        // the score in the middle of the track, lives under it
        String n = String.valueOf(score);
        float size = 72, w = ExtrasKit.width(v, n, size);
        ExtrasKit.digits(v, c, n, CX - w / 2 - 1.5f, CY - 52, size, th.fg);
        if (state == OVER) {
            caps(c, record ? "GAME OVER" : "SKILL ISSUE", th.dim, CY - 76);     // a joke; a record is spared
            if (record || best > 0) caps(c, record ? "NEW BEST" : "BEST " + best, record ? th.fg : th.dim, CY + 30);
            line(c, "Centre to play again", Theme.REGULAR, Theme.T_SMALL, th.dim, CY + 54, 20);
            return;
        }
        for (int i = 0; i < LIVES; i++) {
            float x = CX + (i - (LIVES - 1) / 2f) * 20, y = CY + 38;
            if (i < lives) {
                v.circle(c, th.fg, x, y, 5);
            } else {
                v.stroke(th.dim, 1.5f);
                c.drawCircle(x, y, 4.25f, v.sp);
            }
        }
        if (state == PAUSED) {
            caps(c, "PAUSED", th.dim, CY - 76);
            line(c, "Centre to go on", Theme.REGULAR, Theme.T_SMALL, th.dim, CY + 54, 20);
        } else if (record || best > 0) {
            caps(c, record ? "NEW BEST" : "BEST " + best, th.dim, CY + 58);
        }
    }

    private void line(Canvas c, String s, int weight, float size, int color, float top, float h) {
        Paint p = v.type(weight, size, color);
        c.drawText(s, CX - p.measureText(s) / 2, ClassicView.mid(p, top, h), p);
    }

    private void caps(Canvas c, String s, int color, float top) {
        ExtrasKit.caps(v, c, s, CX - ExtrasKit.capsWidth(v, s) / 2, ClassicView.mid(v.type(Theme.STRONG, Theme.T_CAPS, color), top, 17), color);
    }
}
