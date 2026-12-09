package android.graphics;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
public class Path {
    public enum Direction { CW, CCW }
    final Path2D.Float p = new Path2D.Float();
    public void moveTo(float x, float y) { p.moveTo(x, y); }
    public void lineTo(float x, float y) { p.lineTo(x, y); }
    public void quadTo(float x1, float y1, float x2, float y2) { p.quadTo(x1, y1, x2, y2); }
    public void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3) { p.curveTo(x1, y1, x2, y2, x3, y3); }
    public void addCircle(float x, float y, float radius, Direction dir) { p.append(new Ellipse2D.Float(x - radius, y - radius, radius * 2, radius * 2), false); }
    public void addRect(float l, float t, float r, float b, Direction dir) { p.append(new Rectangle2D.Float(l, t, r - l, b - t), false); }
    public void close() { p.closePath(); }
    public void reset() { p.reset(); }
    public void rewind() { p.reset(); }
}
