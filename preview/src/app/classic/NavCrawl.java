package app.classic;

import android.graphics.Canvas;
import android.view.View;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Proof that you can go everywhere: walks every row of every menu from the main menu, in both looks, with the demo
 * library, the real one and an empty one. On each screen it draws, turns the wheel, presses centre, holds, presses
 * the transport buttons and Menu. It fails (exit code 1) on any exception, on a menu row that does nothing and on a
 * screen it cannot leave. The tree of screens is printed once.
 *
 *   java -cp <classes> app.classic.NavCrawl [music folder] [--shots <folder>]
 *
 * --shots: also saves a picture of every screen it meets (demo library only, both looks): one PNG each, plus contact
 * sheets of nine, in the folder given. For looking at the whole app at once.
 */
public class NavCrawl {
    static final List<String> fails = new ArrayList<String>();
    static final BufferedImage img = new BufferedImage(ClassicView.REF_W, ClassicView.REF_H, BufferedImage.TYPE_INT_RGB);
    static final Canvas canvas;
    static {
        Graphics2D g = img.createGraphics();
        canvas = new Canvas(g, img.getWidth(), img.getHeight());
    }

    static File shots;                                   // --shots folder, or null
    static boolean shooting;                             // this run is being photographed
    static final List<BufferedImage> tiles = new ArrayList<BufferedImage>();
    static final List<String> labels = new ArrayList<String>();

    static ClassicView v;
    static Set<String> seen;
    static boolean print;
    static int screens, rows;

    public static void main(String[] args) throws Exception {
        String music = null;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--shots") && i + 1 < args.length) shots = new File(args[++i]);
            else music = args[i];
        }
        File dir = new File(music != null ? music : System.getProperty("user.home") + "/Music/Y1-backup/Music");
        final List<Library> libs = new ArrayList<Library>();
        final List<String> names = new ArrayList<String>();
        libs.add(Library.demo()); names.add("demo library");
        if (dir.isDirectory()) { libs.add(Id3Scanner.library(dir)); names.add("real library"); }
        else System.out.println("no music folder at " + dir + ": the real library is skipped");
        libs.add(new Library(new ArrayList<Library.Album>(), null, false)); names.add("empty library");

        View.UI.submit(new Callable<Void>() {
            public Void call() {
                for (int li = 0; li < libs.size(); li++) {
                    for (Theme t : Theme.ALL) {
                        print = li == 0 && t == Theme.ALL[0];
                        shooting = shots != null && li == 0;
                        seen = new HashSet<String>();
                        screens = 0; rows = 0;
                        int before = fails.size();
                        v = new ClassicView(null);
                        v.setTheme(t, false);
                        v.setLibrary(libs.get(li));
                        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
                        v.back();                        // ends the boot screen
                        try { visit(0, "main"); } catch (RuntimeException e) { fail("main", e); }
                        v.release();
                        if (shooting) sheets(t.name.toLowerCase());
                        System.out.println(names.get(li) + ", " + t.name + ": " + screens + " screens, " + rows
                                + " rows, " + (fails.size() - before) + " problems");
                    }
                }
                return null;
            }
        }).get();

        for (String f : fails) System.out.println("FAIL " + f);
        System.out.println(fails.isEmpty() ? "NavCrawl OK" : "NavCrawl: " + fails.size() + " problems");
        System.exit(fails.isEmpty() ? 0 : 1);
    }

    static void fail(String path, Throwable e) {
        StackTraceElement[] st = e.getStackTrace();
        fails.add(path + ": " + e + (st.length > 0 ? " at " + st[0] : ""));
    }

    static void draw() { v.onDraw(canvas); }

    /** Keeps a picture of the screen as it is now. */
    static void shot(String label) {
        if (!shooting) return;
        v.settleForPreview();
        draw();
        BufferedImage copy = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        copy.getGraphics().drawImage(img, 0, 0, null);
        tiles.add(copy);
        labels.add(label);
    }

    /** Writes the pictures of one look: a PNG each and contact sheets of nine (3 x 3, true size). */
    static void sheets(String theme) {
        try {
            shots.mkdirs();
            int W = ClassicView.REF_W, H = ClassicView.REF_H, pad = 12, head = 24, cols = 3, per = 9;
            for (int i = 0; i < tiles.size(); i++) {
                String file = String.format("%s-%02d-%s.png", theme, i + 1, labels.get(i).replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", ""));
                javax.imageio.ImageIO.write(tiles.get(i), "png", new File(shots, file));
            }
            for (int k = 0; k * per < tiles.size(); k++) {
                BufferedImage sheet = new BufferedImage(pad + cols * (W + pad), pad + 3 * (H + head + pad), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = sheet.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(new java.awt.Color(0x5C5C58));
                g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
                g.setFont(new java.awt.Font("Segoe UI", java.awt.Font.BOLD, 14));
                for (int j = 0; j < per && k * per + j < tiles.size(); j++) {
                    int x = pad + (j % cols) * (W + pad), y = pad + (j / cols) * (H + head + pad);
                    g.setColor(java.awt.Color.WHITE);
                    g.drawString((k * per + j + 1) + ". " + labels.get(k * per + j), x, y + 16);
                    g.drawImage(tiles.get(k * per + j), x, y + head, null);
                }
                g.dispose();
                javax.imageio.ImageIO.write(sheet, "png", new File(shots, String.format("sheet-%s-%02d.png", theme, k + 1)));
            }
            System.out.println(tiles.size() + " pictures of the " + theme + " look in " + shots);
        } catch (java.io.IOException e) {
            fails.add("shots: " + e);
        }
        tiles.clear();
        labels.clear();
    }

    static String name(Screen s) { return s.getClass().getSimpleName() + " \"" + s.title + "\""; }

    /** Back to the screen that was on top when the stack was d deep. false = it is gone (e.g. Reset went home). */
    static boolean restore(Screen s, int d, String path) {
        // the checklists in Settings hide menu rows as the crawl presses them: show every row again
        v.setPref("mainmenu.hidden", "");
        v.setPref("musicmenu.hidden", "");
        for (int k = 0; k < 12 && v.depth() > d; k++) {
            if (k == 6) v.hold();                        // Screen Lock only opens on a hold
            v.back();
        }
        if (v.depth() > d) { fails.add(path + ": cannot leave " + name(v.top())); v.home(); }
        return v.top() == s;
    }

    static void visit(int depth, String path) {
        Screen s = v.top();
        int d = v.depth();
        screens++;
        if (print) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < depth; i++) b.append("  ");
            System.out.println(b + name(s));
        }
        draw();
        if (depth > 7 || !seen.add(name(s))) return;
        shot(name(s));

        // every button once, drawing in between
        try {
            v.wheel(+1); v.wheel(+1); v.wheel(+1); draw();
            v.wheel(-1); v.wheel(-1); v.wheel(-1); v.wheel(-1); draw();
            v.playPause(); draw(); v.next(); draw(); v.previous(); draw(); v.playPause(); draw();
            if (!restore(s, d, path)) return;
            v.hold(); draw();
            if (!restore(s, d, path)) return;
        } catch (RuntimeException e) { fail(path + " (buttons)", e); if (!restore(s, d, path)) return; }

        if (s instanceof ListScreen) {
            ListScreen ls = (ListScreen) s;
            int n = ls.count();
            for (int i = 0; i < n && i < ls.count(); i++) {
                if (n > 30 && i >= 10 && i < n - 2) continue;       // long song lists: first ten rows and the last two
                rows++;
                String label = "row " + i;
                try {
                    ls.sel = i; ls.scroll(); draw();
                    Item it = null;
                    String before = null;
                    if (ls instanceof MenuScreen) {
                        it = ((MenuScreen) ls).items.get(i);
                        label = it.label;
                        before = it.value == null ? null : it.value.get();
                    }
                    Theme theme = v.th();
                    v.select(); draw();
                    if (v.top() != s) {
                        if (v.depth() > d) visit(depth + 1, path + " > " + label);
                        if (!restore(s, d, path + " > " + label)) return;
                    } else if (it != null && it.action == null) {
                        String after = it.value == null ? null : it.value.get();
                        boolean changed = theme != v.th() || (after != null && !after.equals(before));
                        if (!changed) fails.add(path + " > " + label + ": the row does nothing");
                    }
                } catch (RuntimeException e) {
                    fail(path + " > " + label, e);
                    if (!restore(s, d, path)) return;
                }
            }
            return;
        }

        // not a list: centre may open something, or act in place
        try {
            for (int k = 0; k < 3; k++) {
                v.select(); draw();
                if (v.top() != s) {
                    if (v.depth() > d) visit(depth + 1, path + " > centre");
                    if (!restore(s, d, path + " > centre")) return;
                }
                v.wheel(+1); draw();
            }
            shot(name(s) + " after centre x3, wheel x3");
            v.back(); draw();
        } catch (RuntimeException e) { fail(path + " (centre)", e); }
        restore(s, d, path);
    }
}
