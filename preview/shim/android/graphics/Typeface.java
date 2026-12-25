package android.graphics;

import java.awt.Font;
import java.io.File;

/**
 * Desktop stand-in. The Y1 draws with Roboto (Light / Regular / Bold, Android 4.2).
 * Roboto is not on this PC, so the preview uses Segoe UI Light / Regular / Bold: close metrics, not identical glyphs.
 * What Segoe UI has no glyph for comes from Java's own sans-serif (Japanese, Chinese, emoji), then from Malgun Gothic
 * (Korean, which Java leaves out), as Android falls back to its other fonts. Which of these the Y1 has is not known.
 */
public class Typeface {
    public static final int NORMAL = 0, BOLD = 1;
    public static final Typeface SANS_SERIF = create("sans-serif", NORMAL), DEFAULT = SANS_SERIF;
    final Font font;
    private final Font[] others;                     // for the characters that font does not have, first hit wins
    private Typeface(Font f, int style) {
        font = f;
        int s = style == BOLD ? Font.BOLD : Font.PLAIN;
        others = new Font[]{ new Font(Font.SANS_SERIF, s, 12), new Font("Malgun Gothic", s, 12) };   // a missing font becomes Java's default one
    }

    /** The font that draws this character: the typeface's own when it can. */
    Font fontFor(int codePoint) {
        if (font.canDisplay(codePoint)) return font;
        for (Font f : others) if (f.canDisplay(codePoint)) return f;
        return font;
    }

    /** The font for a whole text that cannot be cut into runs. */
    Font fontFor(String s) {
        for (Font f : others) if (f.canDisplayUpTo(s) < 0) return f;
        return others[0];
    }

    public static Typeface create(String family, int style) {
        String file = "segoeui.ttf";
        if ("sans-serif-light".equals(family)) file = "segoeuil.ttf";
        else if (style == BOLD) file = "segoeuib.ttf";
        try {
            return new Typeface(Font.createFont(Font.TRUETYPE_FONT, new File("C:/Windows/Fonts/" + file)), style);
        } catch (Exception e) {
            return new Typeface(new Font(Font.SANS_SERIF, style == BOLD ? Font.BOLD : Font.PLAIN, 12), style);
        }
    }
    public static Typeface create(Typeface base, int style) { return create("sans-serif", style); }
}
