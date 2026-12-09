package android.graphics;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;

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
    public float measureText(String s) { return (float) font().getStringBounds(s, FRC).getWidth(); }
    public float measureText(String s, int start, int end) { return measureText(s.substring(start, end)); }
    private LineMetrics lm() { return font().getLineMetrics("Hg", FRC); }
    public float ascent() { return -lm().getAscent(); }
    public float descent() { return lm().getDescent(); }
}
