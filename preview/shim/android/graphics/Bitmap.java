package android.graphics;

import java.awt.image.BufferedImage;

/** Desktop stand-in: wraps a BufferedImage. wrap() is desktop-only (the emulator's ID3 reader uses it). */
public final class Bitmap {
    final BufferedImage img;
    private Bitmap(BufferedImage img) { this.img = img; }
    public static Bitmap wrap(BufferedImage img) { return img == null ? null : new Bitmap(img); }
    public int getWidth() { return img.getWidth(); }
    public int getHeight() { return img.getHeight(); }
}
