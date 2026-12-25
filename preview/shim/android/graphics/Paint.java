package android.graphics;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.text.Bidi;

/** Desktop stand-in for android.graphics.Paint (Android conventions: ascent() negative, sizes in px). */
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }

    static final FontRenderContext FRC = new FontRenderContext(null, true, true);

    int color = 0xFF000000;
    Style style = Style.FILL;
    float strokeWidth = 0, textSize = 12;
    Cap cap = Cap.BUTT;
    Join join = Join.MITER;
    Typeface typeface = Typeface.SANS_SERIF;

    public Paint() { }
    public Paint(int flags) { }

    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setAlpha(int a) { color = (a << 24) | (color & 0xFFFFFF); }
    public void setAntiAlias(boolean b) { }
    public void setStyle(Style s) { style = s; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public void setStrokeCap(Cap c) { cap = c; }
    public void setStrokeJoin(Join j) { join = j; }
    public void setTextSize(float s) { textSize = s; }
    public float getTextSize() { return textSize; }
    public Typeface setTypeface(Typeface t) { typeface = t; return t; }

    Font font() { return typeface.font.deriveFont(textSize); }
    public float measureText(String s) { return text(null, s, 0, 0); }

    /** Draws s from x on (g null = only measures) and returns its width, changing font where the typeface has no glyph. */
    float text(Graphics2D g, String s, float x, float y) {
        Font own = font();
        if (own.canDisplayUpTo(s) < 0) return run(g, own, s, x, y);
        // right to left: cut into runs, its words would come out in the wrong order
        if (Bidi.requiresBidi(s.toCharArray(), 0, s.length())) return run(g, typeface.fontFor(s).deriveFont(textSize), s, x, y);
        float w = 0;
        for (int i = 0, n; i < s.length(); i = n) {
            Font f = typeface.fontFor(s.codePointAt(i));
            n = i;
            while (n < s.length() && typeface.fontFor(s.codePointAt(n)) == f) n += Character.charCount(s.codePointAt(n));
            w += run(g, f.deriveFont(textSize), s.substring(i, n), x + w, y);
        }
        return w;
    }

    private static float run(Graphics2D g, Font f, String s, float x, float y) {
        if (g != null) { g.setFont(f); g.drawString(s, x, y); }
        return (float) f.getStringBounds(s, FRC).getWidth();
    }

    public float measureText(String s, int start, int end) { return measureText(s.substring(start, end)); }
    private LineMetrics lm() { return font().getLineMetrics("Hg", FRC); }
    public float ascent() { return -lm().getAscent(); }
    public float descent() { return lm().getDescent(); }
}
