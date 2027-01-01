package app.classic;

import android.graphics.Canvas;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Renders the real ClassicView (compiled against the desktop stand-ins in preview/shim) to PNGs:
 * one 480x360 file per screen and theme, plus a side-by-side sheet. Output: design/preview/.
 */
public class PreviewMain {
    static final String[] SCREENS = {"boot", "main-menu", "album-flow", "now-playing", "radio-tuner", "stations", "settings"};
    static final String[] LABELS = {"Boot", "Main menu", "Album flow", "Now playing", "Radio tuner", "Stations", "Settings (theme switch)"};

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "design/preview");
        out.mkdirs();
        int W = ClassicView.REF_W, H = ClassicView.REF_H, pad = 40, gap = 28, head = 22;
        BufferedImage sheet = new BufferedImage(pad * 2 + W * 2 + 60, pad + 40 + SCREENS.length * (H + gap + head) + pad - gap, BufferedImage.TYPE_INT_RGB);
        Graphics2D sg = sheet.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        sg.setColor(new Color(0x5C5C58));
        sg.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        Font label = new Font("Segoe UI", Font.BOLD, 15);

        for (int ti = 0; ti < Theme.ALL.length; ti++) {
            Theme t = Theme.ALL[ti];
            int x0 = pad + ti * (W + 60);
            sg.setFont(new Font("Segoe UI", Font.BOLD, 24));
            sg.setColor(Color.WHITE);
            sg.drawString(t.name, x0, pad + 18);
            for (int si = 0; si < SCREENS.length; si++) {
                ClassicView v = new ClassicView(null);
                v.setTheme(t, false);
                v.setBattery(0.79f);
                // the board's state: "Digital Love" (Discovery, 3 of 14) paused 31% in, no play / pause mark
                Library.Album discovery = v.lib().albums.get(1);
                v.playback().cue(discovery.songs, 2, 92380);
                for (int f : new int[]{ 982, 1035, 1039 }) v.radio().hide(f);     // the board has three stations hidden
                v.hideTransportForPreview();
                v.stillForPreview();
                v.onSizeChanged(W, H, 0, 0);
                v.showForPreview(SCREENS[si]);
                BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                v.onDraw(new Canvas(g, W, H));
                g.dispose();
                ImageIO.write(img, "png", new File(out, t.name.toLowerCase() + "-" + SCREENS[si] + ".png"));

                int y = pad + 40 + si * (H + gap + head);
                sg.setFont(label);
                sg.setColor(new Color(0xE8E8E4));
                sg.drawString(LABELS[si], x0, y + 15);
                sg.setColor(new Color(0x0B0B0D));
                sg.fillRect(x0 - 6, y + head - 6, W + 12, H + 12);
                sg.drawImage(img, x0, y + head, null);
            }
        }
        sg.dispose();
        ImageIO.write(sheet, "png", new File(out, "sheet-noir-blanc.png"));
        System.out.println("wrote " + out.getAbsolutePath());
    }
}
