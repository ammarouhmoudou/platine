package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.List;

/** Album Flow: the covers in a flat row, the centre one large, neighbours smaller and faded. Centre opens the album. */
final class AlbumFlowScreen extends Screen {
    static final long GLIDE_MS = 240;
    // Layout by distance from the centre slot (0, 1, 2, 3 steps), from the board: offset, scale, fade.
    // Between steps every value is interpolated, so a cover glides and shrinks continuously.
    private static final float[] OFFSET = {0, 136, 232, 328};
    private static final float[] SCALE = {1.14f, 0.8f, 0.6f, 0.4f};
    private static final float[] FADE = {0, 0.34f, 0.68f, 1f};

    private int flow;             // album in the centre slot
    private float from;           // position the glide started at (can be fractional)
    private long start;

    AlbumFlowScreen(ClassicView v) {
        super(v, "Albums");
        // where it was left; the first time, on the album that is playing
        int at = v.flow >= 0 ? v.flow : Math.max(0, v.lib().albums.indexOf(v.currentAlbum()));
        flow = Math.max(0, Math.min(v.lib().albums.size() - 1, at));
        from = flow;
    }

    static String byline(Library.Album a) { return a.year.length() == 0 ? a.artist : a.artist + " · " + a.year; }

    /** Current position along the row: glides from `from` to `flow`, ease-out. */
    private float pos() {
        float t = (ClassicView.now() - start) / (float) GLIDE_MS;
        if (t >= 1f || t < 0f) return flow;       // t < 0 cannot happen on this clock; a position off the row must not either
        t = 1f - (1f - t) * (1f - t) * (1f - t);
        return from + (flow - from) * t;
    }

    void wheel(int d) {
        int n = Math.max(0, Math.min(v.lib().albums.size() - 1, flow + d));
        if (n == flow) return;
        from = pos();                 // a turn mid-glide continues from where the row is now
        flow = n;
        v.flow = n;
        start = ClassicView.now();
    }

    Screen open() {
        List<Library.Album> albums = v.lib().albums;
        return albums.isEmpty() ? null : new AlbumSongsScreen(v, albums.get(flow));
    }

    private static float at(float[] k, float a) {
        if (a >= 3) return k[3];
        int i = (int) a;
        return k[i] + (k[i + 1] - k[i]) * (a - i);
    }

    void draw(Canvas c) {
        Theme th = th();
        List<Library.Album> albums = v.lib().albums;
        if (albums.isEmpty()) { EmptyScreen.paint(v, c, "No albums", "Music you copy to the player shows here"); return; }
        float cx = 240, cy = Theme.TITLE_H + 118, pos = pos();
        if (pos != flow) v.postInvalidateOnAnimation();

        // farthest covers first, so the one nearest the centre is drawn on top
        int lo = Math.max(0, (int) Math.floor(pos) - 3), hi = Math.min(albums.size() - 1, (int) Math.ceil(pos) + 3);
        int[] order = new int[hi - lo + 1];
        for (int i = lo; i <= hi; i++) order[i - lo] = i;
        for (int a = 0; a < order.length; a++)
            for (int b = a + 1; b < order.length; b++)
                if (Math.abs(order[b] - pos) > Math.abs(order[a] - pos)) { int t = order[a]; order[a] = order[b]; order[b] = t; }

        for (int i : order) {
            float d = i - pos, a = Math.abs(d);
            if (a >= 3) continue;                                    // fully faded
            float size = 140 * at(SCALE, a);
            float x = cx + Math.signum(d) * at(OFFSET, a) - size / 2, y = cy - size / 2;
            v.cover(c, albums.get(i), x, y, size);
            float fade = at(FADE, a);
            if (fade > 0.004f) v.fill(c, ClassicView.alpha(th.bg, fade), x, y, x + size, y + size);
        }

        int near = Math.max(0, Math.min(albums.size() - 1, Math.round(pos)));
        Paint p = v.type(Theme.STRONG, 20, th.fg);
        String t = ClassicView.ellipsize(albums.get(near).title, p, 440);
        c.drawText(t, cx - p.measureText(t) / 2, ClassicView.mid(p, 280.8f, 24), p);
        p = v.type(Theme.REGULAR, 16, th.dim);
        t = ClassicView.ellipsize(byline(albums.get(near)), p, 440);
        c.drawText(t, cx - p.measureText(t) / 2, ClassicView.mid(p, 306.8f, 19.2f), p);

        // position: hairline track with a short solid thumb
        v.fill(c, th.hair, 176, 342, 304, 344);
        float tw = 128 * 0.14f, tx = albums.size() < 2 ? 176 : 176 + (128 - tw) * pos / (albums.size() - 1f);
        v.fill(c, th.fg, tx, 342, tx + tw, 344);
    }
}
