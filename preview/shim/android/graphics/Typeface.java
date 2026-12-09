package android.graphics;

import java.awt.Font;
import java.io.File;

/**
 * Desktop stand-in. The Y1 draws with Roboto (Light / Regular / Bold, Android 4.2).
 * Roboto is not on this PC, so the preview uses Segoe UI Light / Regular / Bold: close metrics, not identical glyphs.
 */
public class Typeface {
    public static final int NORMAL = 0, BOLD = 1;
    public static final Typeface SANS_SERIF = create("sans-serif", NORMAL), DEFAULT = SANS_SERIF;
    final Font font;
    private Typeface(Font f) { font = f; }

    public static Typeface create(String family, int style) {
        String file = "segoeui.ttf";
        if ("sans-serif-light".equals(family)) file = "segoeuil.ttf";
        else if (style == BOLD) file = "segoeuib.ttf";
        try {
            return new Typeface(Font.createFont(Font.TRUETYPE_FONT, new File("C:/Windows/Fonts/" + file)));
        } catch (Exception e) {
            return new Typeface(new Font(Font.SANS_SERIF, style == BOLD ? Font.BOLD : Font.PLAIN, 12));
        }
    }
    public static Typeface create(Typeface base, int style) { return create("sans-serif", style); }
}
