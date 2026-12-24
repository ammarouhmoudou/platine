package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * Now Playing: cover, title / artist / album, "n OF m", and the progress row.
 * Wheel = volume (the progress row shows the volume for 2 s). Centre = scrub: the knob grows, the wheel moves
 * 5 s per detent, more when it is turned fast in a long track (see wheel()); centre again or 3 s without a turn
 * leaves. Nothing loaded = an empty state.
 */
final class NowPlayingScreen extends Screen {
    static final long VOLUME_MS = 2000, SCRUB_MS = 3000;
    static final int SCRUB_STEP_MS = 5000;   // a slow click, always
    static final int SCRUB_END_MS = 30000;   // a sped-up scrub stops this long before the end of the track

    private long volumeUntil, scrubUntil;
    private final WheelTurn turn = new WheelTurn();     // clicks of the scrub only: the volume does not count
    private Library.Song scrubbed;                      // the song the last of them moved through

    NowPlayingScreen(ClassicView v) { super(v, "Now Playing"); }

    // on the view's own clock: with the wall clock, a date set back left the volume row up for as long as the jump
    private boolean scrubbing() { return ClassicView.now() < scrubUntil; }
    private boolean volume() { return ClassicView.now() < volumeUntil; }

    /**
     * A scrub click follows the rule of the long lists: 5 s, doubling while the wheel turns fast, up to the whole track
     * in about ACCEL_CROSS clicks (ten hours = 12.5 minutes a click). A track that 5 s a click already crosses in that
     * many (4 minutes), or whose length is not known yet, never speeds up.
     */
    void wheel(int d) {
        Playback pb = v.playback();
        if (!pb.hasSong()) return;
        if (scrubbing()) {
            // another song came in the middle of a turn: the speed was for the length of the one before
            if (pb.current() != scrubbed) turn.reset();
            scrubbed = pb.current();
            turn.click(d);
            int top = pb.durationMs() / ListScreen.ACCEL_CROSS, step = turn.step(SCRUB_STEP_MS, top);
            // At full speed the end comes in no time, and a track that ends is left: an audiobook would lose its place.
            // Only slow clicks go on into the last half minute, so also not the first ones of another fast turn.
            if (d > 0 && turn.fast() && top > SCRUB_STEP_MS) step = Math.max(0, Math.min(step, pb.durationMs() - SCRUB_END_MS - pb.positionMs()));
            pb.seekBy(d * step);
            scrubUntil = ClassicView.now() + SCRUB_MS;
        } else {
            pb.volumeBy(d);
            volumeUntil = ClassicView.now() + VOLUME_MS;
        }
    }

    Screen open() {
        if (!v.playback().hasSong()) return null;
        if (scrubbing()) {
            scrubUntil = 0;
        } else {
            scrubUntil = ClassicView.now() + SCRUB_MS;
            volumeUntil = 0;
            turn.reset();                                        // also after leaving the screen: onHide() ends the scrub
        }
        return null;
    }

    void onHide() { scrubUntil = 0; volumeUntil = 0; }

    // 4 redraws a second while the time moves or an overlay has to expire
    int tickMs() {
        Playback pb = v.playback();
        return pb.hasSong() && (pb.playing() || scrubbing() || volume()) ? 250 : 0;
    }

    void draw(Canvas c) {
        Theme th = th();
        Playback pb = v.playback();
        Library.Song song = pb.current();
        if (song == null) {
            if (v.lib().allSongs().isEmpty()) MusicScreens.nothing(v, c, "It's too quiet in here", "There is no music on the player yet");
            else EmptyScreen.paint(v, c, "It's too quiet in here", "Nothing playing: pick a song in Music\nor choose Shuffle Songs");
            return;
        }
        float top = Theme.TITLE_H;
        v.cover(c, song.album, 16, top + 16, 196);

        float x = 232, w = ClassicView.REF_W - 16 - x, y = top + 20;
        Paint p = v.type(Theme.STRONG, Theme.T_TITLE, th.fg);
        c.drawText(ClassicView.ellipsize(song.title, p, w), x, ClassicView.mid(p, y, 28.75f), p);
        y += 28.75f + 9;
        p = v.type(Theme.REGULAR, Theme.T_META, th.fg);
        c.drawText(ClassicView.ellipsize(song.artist, p, w), x, ClassicView.mid(p, y, 21.6f), p);
        y += 21.6f + 9;
        if (song.album != null && song.album.title.length() > 0) {
            p = v.type(Theme.REGULAR, Theme.T_META, th.dim);
            c.drawText(ClassicView.ellipsize(song.album.title, p, w), x, ClassicView.mid(p, y, 21.6f), p);
            y += 21.6f;
        }
        y += 12;                                                 // a loose file has no album line: the count moves up
        p = v.type(Theme.STRONG, Theme.T_CAPS, th.dim);
        ClassicView.text(c, (pb.index() + 1) + " OF " + pb.size(), x, ClassicView.mid(p, y, 16.8f), p, Theme.CAPS_TRACK);
        // a song on the soundless clock says so (the board previews hide it with the play mark)
        if (pb.silent() && v.transportMark()) {
            y += 16.8f + 10;
            p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
            c.drawText(song.source == null ? "Demo song: no sound" : "No sound here", x, ClassicView.mid(p, y, 18), p);
        }

        if (volume()) volumeRow(c, pb); else progressRow(c, pb);
    }

    /** Elapsed, 4 px bar with a 3 px knob, remaining. */
    private void progressRow(Canvas c, Playback pb) {
        Theme th = th();
        float cy = 332;
        int ms = pb.durationMs(), pos = Math.max(0, pb.positionMs());
        boolean known = ms > 0;                                  // a file whose length the backend has not read yet
        if (known && pos > ms) pos = ms;
        float done = known ? pos / (float) ms : 0;
        int len = ms / 1000, el = pos / 1000;
        Paint p = v.type(Theme.REGULAR, 16, th.fg);
        // h:mm:ss from one hour up (audiobooks), the way the lists write the same length
        String a = Library.clock(el), b = known ? (len > el ? "-" : "") + Library.clock(len - el) : "-:--";
        float aw = p.measureText(a), bw = p.measureText(b), base = ClassicView.mid(p, cy - 10, 20);
        c.drawText(a, 18, base, p);
        c.drawText(b, ClassicView.REF_W - 18 - bw, base, p);
        float l = 18 + aw + 12, rr = ClassicView.REF_W - 18 - bw - 12, k = l + (rr - l) * done;
        float knob = scrubbing() ? 16 : 8;                       // scrub mode: the knob doubles in height
        v.fill(c, th.hair, l, cy - Theme.BAR / 2, rr, cy + Theme.BAR / 2);
        v.fill(c, th.fg, l, cy - Theme.BAR / 2, k, cy + Theme.BAR / 2);
        v.fill(c, th.fg, k - 1, cy - knob, k - 1 + Theme.KNOB, cy + knob);
    }

    /** Same row while the wheel sets the volume: label, bar, percent; a tick marks the volume limit. */
    private void volumeRow(Canvas c, Playback pb) {
        Theme th = th();
        float cy = 332;
        int vol = pb.volumePercent(), limit = pb.limit();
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
