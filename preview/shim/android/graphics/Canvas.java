package android.graphics;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayDeque;
import java.util.Deque;

/** Desktop stand-in for android.graphics.Canvas, drawing into a Java2D Graphics2D. */
public class Canvas {
    private final Graphics2D g;
    private final int w, h;
    private final Deque<Object[]> saved = new ArrayDeque<Object[]>();

    public Canvas(Graphics2D g, int w, int h) {
        this.g = g; this.w = w; this.h = h;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    public int save() { saved.push(new Object[]{ g.getTransform(), g.getClip() }); return saved.size(); }
    public void restore() { Object[] s = saved.pop(); g.setTransform((AffineTransform) s[0]); g.setClip((Shape) s[1]); }
    public void translate(float dx, float dy) { g.translate(dx, dy); }
    public void scale(float sx, float sy) { g.scale(sx, sy); }
    public void rotate(float deg) { g.rotate(Math.toRadians(deg)); }
    public void rotate(float deg, float px, float py) { g.rotate(Math.toRadians(deg), px, py); }
    public boolean clipRect(float l, float t, float r, float b) { g.clip(new Rectangle2D.Float(l, t, r - l, b - t)); return true; }

    public void drawColor(int c) {
        AffineTransform t = g.getTransform();
        g.setTransform(new AffineTransform());
        g.setColor(new java.awt.Color(c, true));
        g.fillRect(0, 0, w, h);
        g.setTransform(t);
    }

    private void paintShape(Shape s, Paint p) {
        g.setColor(new java.awt.Color(p.color, true));
        if (p.style == Paint.Style.STROKE) {
            int cap = p.cap == Paint.Cap.ROUND ? BasicStroke.CAP_ROUND : p.cap == Paint.Cap.SQUARE ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT;
            int join = p.join == Paint.Join.ROUND ? BasicStroke.JOIN_ROUND : p.join == Paint.Join.BEVEL ? BasicStroke.JOIN_BEVEL : BasicStroke.JOIN_MITER;
            g.setStroke(new BasicStroke(Math.max(p.strokeWidth, 1f), cap, join));
            g.draw(s);
        } else {
            g.fill(s);
        }
    }

    public void drawRect(float l, float t, float r, float b, Paint p) { paintShape(new Rectangle2D.Float(l, t, r - l, b - t), p); }
    public void drawRect(RectF r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        paintShape(new RoundRectangle2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, rx * 2, ry * 2), p);
    }
    public void drawCircle(float cx, float cy, float rad, Paint p) { paintShape(new Ellipse2D.Float(cx - rad, cy - rad, rad * 2, rad * 2), p); }
    public void drawOval(RectF r, Paint p) { paintShape(new Ellipse2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top), p); }
    public void drawPath(Path path, Paint p) { paintShape(path.p, p); }

    /** Android always strokes a line, whatever the paint's style. */
    public void drawLine(float x0, float y0, float x1, float y1, Paint p) {
        Paint.Style old = p.style;
        p.style = Paint.Style.STROKE;
        paintShape(new Line2D.Float(x0, y0, x1, y1), p);
        p.style = old;
    }

    /** Android angles: degrees, 0 = 3 o'clock, positive = clockwise (Java2D counts the other way). */
    public void drawArc(RectF r, float startAngle, float sweepAngle, boolean useCenter, Paint p) {
        if (Math.abs(sweepAngle) >= 360) { drawOval(r, p); return; }
        int type = useCenter ? Arc2D.PIE : p.style == Paint.Style.STROKE ? Arc2D.OPEN : Arc2D.CHORD;
        paintShape(new Arc2D.Float(r.left, r.top, r.right - r.left, r.bottom - r.top, -startAngle, -sweepAngle, type), p);
    }
    public void drawBitmap(Bitmap b, Rect src, RectF dst, Paint p) {
        Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        AffineTransform t = g.getTransform();
        g.translate(dst.left, dst.top);
        g.scale((dst.right - dst.left) / (double) (src.right - src.left), (dst.bottom - dst.top) / (double) (src.bottom - src.top));
        g.drawImage(b.img, 0, 0, src.right - src.left, src.bottom - src.top, src.left, src.top, src.right, src.bottom, null);
        g.setTransform(t);
        if (old != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
    }

    public void drawText(String s, int start, int end, float x, float y, Paint p) { drawText(s.substring(start, end), x, y, p); }

    public void drawText(String s, float x, float y, Paint p) {
        g.setColor(new java.awt.Color(p.color, true));
        g.setFont(p.font());
        g.drawString(s, x, y);
    }
}
