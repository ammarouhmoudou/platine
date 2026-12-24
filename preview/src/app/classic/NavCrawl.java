package app.classic;

import android.graphics.Canvas;
import android.view.View;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Proof that you can go everywhere: walks every row of every menu from the main menu, in both looks, with the demo
 * library, the real one, an empty one and a player that is still reading its music. On each screen it draws, turns the wheel, presses centre, holds, presses
 * the transport buttons and Menu. It fails (exit code 1) on any exception, on a menu row that does nothing and on a
 * screen it cannot leave. The tree of screens is printed once.
 *
 * After the walk come the checks: short paths played button by button where the walk cannot tell right from wrong
 * (see checks()).
 *
 *   java -cp <classes> app.classic.NavCrawl [music folder] [--shots <folder>]
 *
 * --shots: also saves a picture of every screen it meets (demo library only, both looks): one PNG each, plus contact
 * sheets of nine, in the folder given. For looking at the whole app at once. The checks add theirs as <look>-checks-*.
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
        libs.add(null); names.add("music still being read");     // no library yet: the view is told to wait for one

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
                        if (libs.get(li) == null) v.startReading(); else v.setLibrary(libs.get(li));
                        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
                        v.back();                        // ends the boot screen
                        try { visit(0, "main"); } catch (RuntimeException e) { fail("main", e); }
                        v.release();
                        if (shooting) sheets(t.name.toLowerCase());
                        System.out.println(names.get(li) + ", " + t.name + ": " + screens + " screens, " + rows
                                + " rows, " + (fails.size() - before) + " problems");
                    }
                }
                for (Theme t : Theme.ALL) {
                    int before = fails.size();
                    shooting = shots != null;
                    checked = 0;
                    try { checks(t); } catch (RuntimeException e) { fail("checks", e); }
                    v.release();
                    if (shooting) sheets(t.name.toLowerCase() + "-checks");
                    System.out.println("checks, " + t.name + ": " + checked + " checked, " + (fails.size() - before) + " problems");
                }
                return null;
            }
        }).get();

        if (View.crash != null) fail("timer", View.crash);     // a posted runnable threw: no button press saw it
        for (String f : fails) System.out.println("FAIL " + f);
        System.out.println(fails.isEmpty() ? "NavCrawl OK" : "NavCrawl: " + fails.size() + " problems");
        System.exit(fails.isEmpty() ? 0 : 1);
    }

    static void fail(String path, Throwable e) {
        StackTraceElement[] st = e.getStackTrace();
        fails.add(path + ": " + e + (st.length > 0 ? " at " + st[0] : ""));
    }

    static void draw() { v.onDraw(canvas); }

    /** Keeps a picture of the screen at rest: the slide ended, no toast. */
    static void shot(String label) {
        if (!shooting) return;
        v.settleForPreview();
        snap(label);
    }

    /** Keeps a picture of the screen as it is now, toast included. */
    static void snap(String label) {
        if (!shooting) return;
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

    // ---- checks: paths where pressing every row is not enough, because the result has to be right ----

    static int checked;

    static void check(boolean ok, String what) {
        checked++;
        if (!ok) fails.add("check: " + what);
    }

    /** A fresh player past its boot screen, with two songs that have files (demo songs cannot go in a playlist). */
    static void fresh(Theme t) {
        if (v != null) v.release();
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        a.add("First Song").source = "crawl/first.mp3";
        a.add("Second Song").source = "crawl/second.mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.setLibrary(Library.of(albums));
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
    }

    /** Presses the row called `label` of the menu on top. */
    static void press(String label) {
        Screen s = v.top();
        if (s instanceof MenuScreen) {
            MenuScreen m = (MenuScreen) s;
            for (int i = 0; i < m.items.size(); i++) {
                if (!m.items.get(i).label.equals(label)) continue;
                m.sel = i; m.scroll(); draw();
                v.select(); draw();
                return;
            }
        }
        fails.add("check: no row \"" + label + "\" on " + name(s));
    }

    static void checks(Theme t) {
        clearPlaylist(t);
        holdMenu(t);
        settings(t);
        reading(t);
        unplayable(t);
        try { longLists(t); accents(t); marquee(t); controls(t); toastPlace(t); searchHold(t); } finally { ClassicView.runClockForPreview(); }
    }

    /** The least a host can be: settings in memory, and the emulator's player with no browser page behind it. */
    static final class PlayerHost implements Host {
        final java.util.Map<String, String> prefs = new java.util.HashMap<String, String>();
        final WebPlayer player;
        PlayerHost(Library l) { player = new WebPlayer(l); }
        public String getPref(String key, String def) { String s = prefs.get(key); return s == null ? def : s; }
        public void putPref(String key, String value) { prefs.put(key, value); }
        public void clearPrefs() { prefs.clear(); }
        public Player player() { return player; }
        public void setBrightness(int percent) { }
        public void setKeepScreenOn(boolean on) { }
        public void click() { }

        /** What the page reports about the song and seek it was last given: this file does not play. */
        void refuse() { say(true); }
        /** The same, for a song that is coming out. */
        void sound() { say(false); }
        private void say(boolean failed) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("&g=(\\d+)&p=\\d+&sg=(\\d+)").matcher(player.command());
            if (!m.find()) throw new IllegalStateException(player.command());
            player.report(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), 0, 0, !failed, false, failed);
        }
    }

    /**
     * A file that cannot be played: the song is named in a toast, the queue goes on to the next one, and after three
     * in a row it stops. The emulator's player follows the same rule as the Y1's, which only runs on the device.
     */
    static void unplayable(Theme t) {
        if (v != null) v.release();
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        for (int i = 1; i <= 5; i++) a.add("Song " + i).source = "crawl/" + i + ".mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        Library l = Library.of(albums);
        PlayerHost h = new PlayerHost(l);
        v = new ClassicView(null);
        v.setHost(h);
        v.setTheme(t, false);
        v.setLibrary(l);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        Playback pb = v.playback();

        pb.play(a.songs, 0);
        h.sound();
        check(v.toastForPreview() == null, "a song that plays: no toast");
        pb.next();
        h.refuse();
        check("Cannot play Song 2".equals(v.toastForPreview()), "a file that cannot be played: a toast names the song");
        check(pb.current() == a.songs.get(2) && pb.playing(), "and the next song starts");
        snap("A song that cannot be played: the toast");
        h.sound();
        check("Cannot play Song 2".equals(v.toastForPreview()), "the toast stays when the next song plays");

        v.settleForPreview();
        pb.play(a.songs, 4);
        h.refuse();
        check("Cannot play Song 5".equals(v.toastForPreview()), "the last song of the queue cannot be played: a toast says so too");
        check(pb.current() == a.songs.get(0) && !pb.playing(), "and the queue is back at its first song, stopped");

        v.settleForPreview();
        h.refuse();
        check(v.toastForPreview() == null, "a file that fails while nothing should play: no toast yet");
        pb.toggle();                                     // Play by hand: three more tries
        h.refuse(); h.refuse();
        check(pb.current() == a.songs.get(2) && pb.playing(), "two bad files in a row: still going on");
        h.refuse();
        check(pb.current() == a.songs.get(2) && !pb.playing() && "Cannot play Song 3".equals(v.toastForPreview()),
                "three in a row: it stops there, and the toast names the last one");
    }

    /** Draws with the toast up, then without it: true when the selected row of the list on top is the same in both. */
    static boolean selectedRowClear() {
        ListScreen l = (ListScreen) v.top();
        int[] with = rowPixels(l.sel - l.first);
        v.settleForPreview();
        return java.util.Arrays.equals(with, rowPixels(l.sel - l.first));
    }

    /**
     * The toast is a solid bar in the colours of the selection. It sits at the bottom of the screen, and moves to the
     * top when the selected row is the bottom one of a full list (where the selection stays while scrolling down), so
     * the row that was just held can still be read.
     */
    static void toastPlace(Theme t) {
        if (v != null) v.release();
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        for (int i = 1; i <= 12; i++) a.add("Song " + (i < 10 ? "0" : "") + i).source = "crawl/" + i + ".mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.setLibrary(Library.of(albums));
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        ClassicView.stepClockForPreview(0);
        int bottom = (int) (ClassicView.REF_H - Theme.TITLE_H);

        press("Music"); press("Songs");
        ListScreen songs = (ListScreen) v.top();
        int last = songs.visible() - 1;
        check(songs.count() == 12 && last == 7, "Songs: twelve songs, eight rows on screen");
        v.settleForPreview();

        turn(+1, last - 1, 200);                         // the row above the bottom one: clear of the bottom strip
        v.hold(); draw();
        check("Added to On-The-Go".equals(v.toastForPreview()) && v.toastTop() == bottom, "held above the bottom row: the toast is at the bottom");
        check(selectedRowClear(), "and the selected row shows whole");

        v.hold(); draw();                                // "Already in On-The-Go", at the bottom again
        turn(+1, 1, 200); draw();
        check(songs.sel == last && v.toastForPreview() != null && v.toastTop() == 0, "the wheel goes on to the bottom row: the toast moves to the top");
        check(selectedRowClear(), "and the selected row shows whole");

        v.hold(); draw();
        check("Added to On-The-Go".equals(v.toastForPreview()) && v.toastTop() == 0, "held on the bottom row: the toast is at the top");
        snap("Songs, the centre held on the bottom row: the toast at the top");
        int[] up = pixels();
        check(selectedRowClear(), "and the song that was added can be read under no bar but its own");
        int[] rest = pixels();
        boolean topOnly = true;
        for (int i = (int) Theme.TITLE_H * ClassicView.REF_W; i < up.length; i++) if (up[i] != rest[i]) { topOnly = false; break; }
        check(topOnly && !java.util.Arrays.equals(up, rest), "at the top the toast covers the title bar and no row");

        v.hold(); draw();
        turn(+1, 4, 200); draw();                        // the list scrolls, the selection stays on the bottom row
        check(songs.sel == 11 && songs.sel - songs.first == last && v.toastForPreview() != null && v.toastTop() == 0,
                "scrolling down with a toast up: it stays at the top");
        check(selectedRowClear(), "and the selected row shows whole");

        v.hold(); draw();
        turn(-1, 1, 200); draw();
        check(v.toastTop() == bottom && selectedRowClear(), "one row up, the toast is back at the bottom, clear of the selection");
        v.holdMenu();
    }

    /**
     * The centre held on a result of Search: a song or a whole album goes to On-The-Go, an artist does nothing.
     * Only six results fit under the letters, so the bottom one is lower than its number says: the toast must still
     * keep clear of it.
     */
    static void searchHold(Theme t) {
        if (v != null) v.release();
        List<Library.Album> albums = new ArrayList<Library.Album>();
        for (int i = 1; i <= 7; i++) {
            Library.Album a = new Library.Album("Album " + i, "Abe", "2026");
            a.add("Two " + i).source = "crawl/" + i + "-2.mp3";
            a.add("Three " + i).source = "crawl/" + i + "-3.mp3";
            albums.add(a);
        }
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.setLibrary(Library.of(albums));
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        ClassicView.stepClockForPreview(0);
        int bottom = (int) (ClassicView.REF_H - Theme.TITLE_H);

        press("Music"); press("Search");
        Screen search = v.top();
        v.select();                                      // writes "A": the artist, then the seven albums
        v.wheel(-1); v.select();                         // "Results": the focus moves into the list
        v.settleForPreview(); draw();
        v.hold(); draw();
        check(v.top() == search && OnTheGo.sources(v).isEmpty() && v.toastForPreview() == null, "Search: the centre held on an artist does nothing");

        turn(+1, 4, 200); draw();
        v.hold(); draw();
        check(OnTheGo.sources(v).size() == 2 && "Added 2 songs to On-The-Go".equals(v.toastForPreview()),
                "Search: the centre held on an album adds all its songs, and a toast says so");
        check(v.toastTop() == bottom, "Search: held on the fifth result, the toast is at the bottom");

        turn(+1, 1, 200);
        v.hold(); draw();
        check(OnTheGo.sources(v).size() == 4 && v.toastTop() == 0, "Search: held on the bottom result, the toast is at the top");
        snap("Search, the centre held on the bottom result, an album: the toast at the top");
        int[] with = rowPixels(7);                       // the sixth result is where the eighth row of a list is
        v.settleForPreview();
        check(java.util.Arrays.equals(with, rowPixels(7)), "Search: and the album that was added shows whole");

        v.hold(); draw();
        check(OnTheGo.sources(v).size() == 4 && "Already in On-The-Go".equals(v.toastForPreview()), "Search: held again, nothing is added twice");
        v.back(); draw();
        check(v.top() == search && v.toastTop() == bottom, "Search: back on the letters, the toast is at the bottom");
        v.holdMenu();
    }

    /** Draws, and returns every pixel of the screen. */
    static int[] pixels() {
        draw();
        return img.getRGB(0, 0, ClassicView.REF_W, ClassicView.REF_H, null, 0, ClassicView.REF_W);
    }

    /**
     * Settings > Controls says what each button does. The page scrolls to its end and stops, and what it says is
     * played here button by button, except the lines other checks already play (Menu, the fast turn of the wheel).
     */
    static void controls(Theme t) {
        fresh(t);
        Screen main = v.top();
        ClassicView.stepClockForPreview(0);
        press("Settings"); press("Controls");
        Screen page = v.top();
        check(page instanceof ControlsScreen, "Settings > Controls opens the page");
        v.settleForPreview();
        int[] top = pixels(), was = top;
        shot("Controls, the top of the page");
        int pages = 1;
        for (; pages < 12; pages++) {
            for (int i = 0; i < 7; i++) v.wheel(+1);     // 280 px: a screen of text less two lines, so none is skipped
            int[] now = pixels();
            if (java.util.Arrays.equals(was, now)) break;
            was = now;
            shot("Controls, page " + (pages + 1));
        }
        check(pages > 1 && pages < 12, "the page is longer than the screen, and the wheel stops at its end (" + pages + " screens)");
        for (int i = 0; i < 7 * pages; i++) v.wheel(-1);
        check(java.util.Arrays.equals(top, pixels()), "the wheel brings it back to the top");
        v.select(); v.hold(); v.settleForPreview();
        check(v.top() == page && java.util.Arrays.equals(top, pixels()), "the centre does nothing on it, pressed or held");
        v.back(); draw();
        check(v.top() instanceof SettingsScreen, "Menu goes back to Settings");
        v.holdMenu();

        // Play / Pause: with nothing loaded it starts all the songs; then it pauses and plays
        Playback pb = v.playback();
        check(!pb.hasSong(), "a fresh player has nothing loaded");
        v.playPause(); draw();
        check(pb.playing() && pb.size() == 2 && pb.index() == 0, "Play with nothing loaded starts all the songs, from the first");
        v.playPause(); draw();
        check(pb.hasSong() && !pb.playing(), "Play again pauses");
        v.playPause(); draw();
        check(pb.playing(), "and once more plays on");

        // Next / Previous
        v.next(); draw();
        check(pb.index() == 1, "Next goes to the next song");
        ClassicView.stepClockForPreview(Playback.RESTART_MS + 2000);
        v.previous(); draw();
        check(pb.index() == 1 && pb.positionMs() < 1000, "Previous, further in than 3 seconds, goes to the start of the song");
        ClassicView.stepClockForPreview(Playback.RESTART_MS - 2000);
        v.previous(); draw();
        check(pb.index() == 0, "Previous in the first 3 seconds goes to the song before");

        // Now Playing: wheel = volume; centre, then wheel = through the song
        press("Now Playing");
        check(v.top() instanceof NowPlayingScreen, "Now Playing is on");
        v.setPref("volume", "50");
        v.wheel(+1); draw();
        check(pb.volumePercent() == 50 + Playback.VOLUME_STEP, "Now Playing: the wheel sets the volume");
        int at = pb.positionMs();
        v.select(); v.wheel(+1); draw();
        check(pb.positionMs() == at + NowPlayingScreen.SCRUB_STEP_MS && pb.volumePercent() == 50 + Playback.VOLUME_STEP,
                "Now Playing: after the centre, a click of the wheel moves 5 seconds through the song");
        v.select(); v.wheel(+1); draw();
        check(pb.volumePercent() == 50 + 2 * Playback.VOLUME_STEP, "the centre again: the wheel is the volume again");
        v.select();
        ClassicView.stepClockForPreview(NowPlayingScreen.SCRUB_MS);
        at = pb.positionMs();
        v.wheel(-1); draw();
        check(pb.positionMs() == at && pb.volumePercent() == 50 + Playback.VOLUME_STEP, "or 3 seconds without a turn: the volume again");
        v.holdMenu();

        // the centre held: a song, an album in a list, On-The-Go, Stations, Search, the stopwatch
        // each of them says what it did in a toast, which stays up long enough to be read
        check(ClassicView.TOAST_MS >= 1500 && ClassicView.TOAST_MS <= 3000, "a toast stays between 1.5 and 3 seconds");
        press("Music"); press("Songs");
        ClassicView.stepClockForPreview(ClassicView.SLIDE_MS); draw();    // the slide has ended: the picture shows Songs
        check(v.toastForPreview() == null, "no toast before anything is held");
        v.hold(); draw();
        check(OnTheGo.sources(v).size() == 1, "the centre held on a song adds it to On-The-Go");
        check("Added to On-The-Go".equals(v.toastForPreview()), "and a toast says so");
        snap("Songs, the centre held on a song: the toast");
        v.wheel(+1); draw();
        check("Added to On-The-Go".equals(v.toastForPreview()), "the toast stays while the wheel goes on to the next song");
        v.wheel(-1);
        v.hold(); draw();
        check(OnTheGo.sources(v).size() == 1, "held again, the song is not added twice");
        check("Already in On-The-Go".equals(v.toastForPreview()), "and the toast says it is already there");
        v.back();
        press("Albums");
        v.hold(); draw();
        check(v.top() instanceof AlbumsScreen && OnTheGo.sources(v).size() == 2, "held on an album in a list: all its songs are in On-The-Go");
        check("Added to On-The-Go".equals(v.toastForPreview()), "the toast counts only the song that was missing");
        v.back();
        press("Playlists"); press(OnTheGo.NAME);
        v.hold(); draw();
        check(OnTheGo.sources(v).size() == 1, "held in On-The-Go: the song leaves the playlist");
        check("Removed from On-The-Go".equals(v.toastForPreview()), "and a toast says so");
        v.holdMenu();

        press("Radio"); press("Stations");
        int hidden = v.radio().hiddenCount();
        v.hold(); draw();
        check(v.radio().hiddenCount() == hidden + 1, "held in Stations: the station is hidden");
        v.holdMenu();

        press("Music"); press("Search");
        v.settleForPreview();
        int[] empty = pixels();
        v.select();
        check(!java.util.Arrays.equals(empty, pixels()), "Search: the centre writes a letter");
        v.hold(); v.settleForPreview();
        check(java.util.Arrays.equals(empty, pixels()), "Search: the centre held deletes it");
        v.holdMenu();

        press("Extras"); press("Stopwatch");
        v.hold();                                        // whatever an earlier run left in it
        v.select(); draw();
        check(StopwatchScreen.running(), "the stopwatch runs");
        v.hold(); draw();
        check(!StopwatchScreen.running() && StopwatchScreen.elapsedMs() == 0, "held on the stopwatch: back to zero");
        v.holdMenu();

        // Screen Lock: every button is ignored until the centre is held
        press("Extras"); press("Screen Lock");
        Screen lock = v.top();
        boolean playing = pb.playing();
        int song = pb.index(), volume = pb.volumePercent();
        v.wheel(+1); v.select(); v.playPause(); v.next(); v.previous(); v.back(); draw();
        check(v.top() == lock && pb.playing() == playing && pb.index() == song && pb.volumePercent() == volume,
                "Screen Lock ignores the wheel, the centre, Menu and the transport buttons");
        v.hold(); draw();
        check(v.top() != lock, "and opens when the centre is held");
        v.holdMenu();
        check(home(main), "back on the main menu");
    }

    /** A machine that only remembers what the view told it, to see that a setting gets as far as the host. */
    static final class Recorder implements Host {
        final java.util.Map<String, String> prefs = new java.util.HashMap<String, String>();
        int brightness = -1, clicks;
        boolean keepOn;
        public String getPref(String key, String def) { String val = prefs.get(key); return val == null ? def : val; }
        public void putPref(String key, String value) { prefs.put(key, value); }
        public void clearPrefs() { prefs.clear(); }
        public Player player() { return null; }
        public void setBrightness(int percent) { brightness = percent; }
        public void setKeepScreenOn(boolean on) { keepOn = on; }
        public void click() { clicks++; }
    }

    static boolean hasRow(String label) {
        if (!(v.top() instanceof MenuScreen)) return false;
        for (Item it : ((MenuScreen) v.top()).items) if (it.label.equals(label)) return true;
        return false;
    }

    /**
     * Every row of Settings that holds a value changes something: the look, the queue, the menus, the volume, or
     * what the host is told (brightness, keep the screen on, the wheel's tick). The one exception is Language, which
     * has a single choice, English, so there is nothing for it to change. EQ and Sound Check, which nothing
     * reads, are not offered. What the Y1 then does with the host's calls is MainActivity's part, not checked here.
     */
    static void settings(Theme t) {
        if (v != null) v.release();
        Recorder host = new Recorder();
        host.prefs.put("theme", t.name);
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        for (int i = 1; i <= 12; i++) a.add("Song " + (i < 10 ? "0" : "") + i).source = "crawl/" + i + ".mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        v = new ClassicView(null);
        v.setHost(host);
        v.setLibrary(Library.of(albums));
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        Screen main = v.top();
        List<Library.Song> all = v.lib().allSongs();
        Playback pb = v.playback();
        check(v.th() == t && host.brightness == 100 && host.keepOn, "a fresh player: the saved look, full brightness, the screen kept on");

        // the wheel's tick, with Clicker on (the default)
        int clicks = host.clicks;
        v.wheel(+1); v.wheel(-1);
        check(host.clicks == clicks + 2, "Clicker on: every click of the wheel ticks");

        press("Settings");
        Screen settings = v.top();
        check(hasRow("EQ") == SettingsScreen.SHOW_UNWIRED_SOUND_ROWS && hasRow("Sound Check") == SettingsScreen.SHOW_UNWIRED_SOUND_ROWS,
                "EQ and Sound Check change nothing: Settings does not offer them");
        check(hasRow("Volume Limit") && hasRow("Backlight") && hasRow("Brightness") && hasRow("Clicker"), "the rows that do something are there");

        press("Clicker");
        clicks = host.clicks;
        v.wheel(+1); v.wheel(-1);
        check("off".equals(v.pref("clicker")) && host.clicks == clicks, "Clicker off: the wheel is silent");
        shot("Settings, the rows around Clicker");
        press("Clicker");
        check("on".equals(v.pref("clicker")), "Clicker on again");

        press("Theme");
        check(v.th() != t && v.th().name.equals(host.prefs.get("theme")), "Theme changes the look and saves it");
        press("Theme");
        check(v.th() == t, "Theme again: the first look is back");

        press("Brightness");
        v.wheel(-1); draw();
        check(host.brightness == 90, "Brightness: the host is told at every click");
        v.wheel(+1); v.back();

        press("Backlight");
        v.wheel(+1); v.select(); draw();
        check("10".equals(v.pref("backlight")) && !host.keepOn, "Backlight 10 Seconds: the screen is no longer kept on");
        v.wheel(-1); v.select(); draw();
        check("always".equals(v.pref("backlight")) && host.keepOn, "Backlight Always On: the screen is kept on");
        v.back();

        v.setPref("volume", "80");
        press("Volume Limit");
        for (int i = 0; i < 8; i++) v.wheel(-1);
        draw();
        check(pb.limit() == 60 && pb.volumePercent() == 60, "Volume Limit 60%: a volume of 80 comes down to it");
        pb.volumeBy(+4);
        check(pb.volumePercent() == 60, "and the volume cannot be raised above it");
        for (int i = 0; i < 8; i++) v.wheel(+1);
        v.back();
        check(v.top() == settings && pb.limit() == 100, "Volume Limit back at 100%");

        // Repeat: Next on the last song stops at the top of the queue, or goes round
        pb.play(all, all.size() - 1);
        v.next();
        check(pb.index() == 0 && !pb.playing(), "Repeat Off: after the last song the queue is back at its top, stopped");
        press("Repeat");
        v.wheel(+1); v.wheel(+1); v.select(); v.back();
        pb.play(all, all.size() - 1);
        v.next();
        check("all".equals(v.pref("repeat")) && pb.index() == 0 && pb.playing(), "Repeat All: after the last song the first one plays");
        v.setPref("repeat", "off");

        // Shuffle: the queue that is playing takes the new order, and gives it back
        pb.play(all, 0);
        press("Shuffle");
        v.wheel(+1); v.select(); v.back();
        List<Library.Song> heard = new ArrayList<Library.Song>();
        heard.add(pb.current());
        for (int i = 1; i < all.size(); i++) { v.next(); heard.add(pb.current()); }
        check("songs".equals(v.pref("shuffle")) && new HashSet<Library.Song>(heard).size() == all.size() && !heard.equals(all),
                "Shuffle Songs: every song once, not in the order of the list");
        v.setPref("shuffle", "off");
        int at = all.indexOf(pb.current());
        check(pb.index() == at, "Shuffle Off: the queue is in list order again, on the same song");
        pb.clear();

        // Main Menu: a row that is unchecked leaves the menu; Settings cannot be unchecked
        press("Main Menu");
        v.select(); draw();                              // "Music", the first row
        for (int i = 0; i < 6; i++) v.wheel(+1);         // "Settings"
        v.select(); draw();
        check("Music".equals(v.pref("mainmenu.hidden")), "Main Menu: Music is hidden, Settings always stays");
        v.holdMenu(); draw();
        check(home(main) && !hasRow("Music") && hasRow("Settings"), "the main menu no longer lists Music");
        press("Settings"); press("Main Menu");
        v.select();
        v.holdMenu(); draw();
        check(home(main) && hasRow("Music"), "checked again, Music is back");

        // Music Menu: the same for the rows of Music, where no row is fixed
        String gone = Menus.MUSIC[0], kept = Menus.MUSIC[1];
        press("Music");
        Screen music = v.top();
        check(hasRow(gone) && hasRow(kept), "the Music menu lists " + gone + " and " + kept);
        v.holdMenu();
        press("Settings"); press("Music Menu");
        v.select(); draw();                              // the first row
        check(gone.equals(v.pref("musicmenu.hidden")), "Music Menu: " + gone + " is hidden");
        v.holdMenu(); draw();
        press("Music");
        check(v.top().getClass() == music.getClass() && !hasRow(gone) && hasRow(kept), "the Music menu no longer lists " + gone);
        v.holdMenu();
        press("Settings"); press("Music Menu");
        v.select();
        check("".equals(v.pref("musicmenu.hidden")), "checked again, nothing is hidden");
        v.holdMenu(); draw();
        press("Music");
        check(hasRow(gone), "and " + gone + " is back in the Music menu");
        v.holdMenu(); draw();

        // Language holds a value too, but has one choice: choosing it leaves every setting as it was
        java.util.Map<String, String> saved = new java.util.HashMap<String, String>(host.prefs);
        press("Settings"); press("Language");
        check(v.top() instanceof ChoiceScreen && ((ChoiceScreen) v.top()).count() == 1, "Language offers one choice");
        v.select(); draw();
        saved.put("language", "English");
        check(saved.equals(host.prefs), "choosing it changes no other setting");
        v.holdMenu(); draw();
        check(home(main), "back on the main menu");

        // Reset Settings puts all of it back
        v.setPref("clicker", "off");
        v.setPref("brightness", "40");
        check(host.brightness == 40, "a saved brightness reaches the host");
        press("Settings"); press("Reset Settings");
        v.wheel(+1); v.select(); draw();
        check(home(main) && "on".equals(v.pref("clicker")) && host.brightness == 100 && v.th() == Theme.DEFAULT,
                "Reset Settings: defaults again, and the host is told");
    }

    /** Draws, and returns the pixels under the title bar. */
    static int[] body() {
        draw();
        int top = (int) Theme.TITLE_H;
        return img.getRGB(0, top, ClassicView.REF_W, ClassicView.REF_H - top, null, 0, ClassicView.REF_W);
    }

    /** Opens Music > `row` from the main menu and returns what shows under the title bar, at rest. */
    static int[] musicBody(String row) {
        v.home();
        press("Music"); press(row);
        v.settleForPreview();
        return body();
    }

    /**
     * While the host is still reading the music, the player has nothing to list and says so: the demo albums do not
     * stand in, the lists do not claim that the player is empty, and nothing plays. The wait ends with the music that
     * was found, or with the demo when there is none.
     */
    static void reading(Theme t) {
        if (v != null) v.release();
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.startReading();
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        check(v.reading() && !v.lib().demo && v.lib().albums.isEmpty(), "while the music is read, the demo does not stand in for it");
        v.settleForPreview();
        shot("main menu while the music is read, on Music");
        v.playPause(); draw();
        check(!v.playback().hasSong(), "Play starts nothing while the music is read");
        press("Shuffle Songs");
        check(v.top() instanceof NowPlayingScreen && !v.playback().hasSong(), "Shuffle Songs has nothing to shuffle yet");
        shot("Now Playing while the music is read");

        int[] songs = musicBody("Songs");
        check(v.top() instanceof ListScreen && ((ListScreen) v.top()).count() == 0, "Songs lists nothing yet");
        shot("Songs while the music is read");
        int[] albums = musicBody("Albums"), artists = musicBody("Artists"), flow = musicBody("Album Flow");
        shot("Album Flow while the music is read");
        check(java.util.Arrays.equals(songs, albums) && java.util.Arrays.equals(songs, artists) && java.util.Arrays.equals(songs, flow),
                "Songs, Albums, Artists and Album Flow all show the same line while the music is read");
        v.home();
        press("Music"); press("Playlists");
        shot("Playlists while the music is read");
        press(OnTheGo.NAME);
        shot("On-The-Go while the music is read");
        v.home();
        press("Music"); press("Search");
        v.select(); v.settleForPreview(); draw();        // writes "A"
        shot("Search while the music is read");
        v.home();
        press("Settings"); press("About");
        shot("About while the music is read");
        v.home();
        for (int i = 0; i < Menus.MAIN.length; i++) v.wheel(-1);
        for (int i = 0; i < 7; i++) v.wheel(+1);         // "Shuffle Songs"
        v.settleForPreview();
        shot("main menu while the music is read, on Shuffle Songs");

        // the read found nothing and it is over: a player with no music says so in other words
        v.setLibrary(new Library(new ArrayList<Library.Album>(), null, false));
        v.back();
        check(!v.reading(), "a library that arrives ends the wait");
        int[] none = musicBody("Songs");
        check(!java.util.Arrays.equals(songs, none), "an empty player does not look like one that is still reading");
        check(!java.util.Arrays.equals(none, musicBody("Albums")), "and names what is missing on each screen");

        // the read ends with music: the lists fill in
        v.startReading();
        v.back();
        check(v.reading() && java.util.Arrays.equals(songs, musicBody("Songs")), "a new wait shows the same line again");
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        a.add("First Song").source = "crawl/first.mp3";
        a.add("Second Song").source = "crawl/second.mp3";
        List<Library.Album> found = new ArrayList<Library.Album>();
        found.add(a);
        v.setLibrary(Library.of(found));
        check(!v.reading() && v.depth() == 1, "the music arrives: the wait is over, back on the main menu");
        musicBody("Songs");
        check(((ListScreen) v.top()).count() == 2, "and Songs lists it");
        Screen top = v.top();
        v.doneReading();
        check(v.top() == top && !v.lib().demo, "the end of a read that found nothing more leaves the music that is shown");

        // the read ends with nothing at all: the demo library, as on a player that never had music
        v.startReading();
        v.doneReading();
        check(!v.reading() && v.lib().demo && v.depth() == 1, "nothing found: the demo library is shown, from the main menu");

        // music that is read again under Screen Lock leaves the player locked
        press("Extras"); press("Screen Lock");
        Screen lock = v.top();
        check(lock instanceof ScreenLockScreen, "Extras > Screen Lock locks the player");
        v.setLibrary(Library.of(found));
        check(v.top() == lock && v.depth() == 2 && !v.lib().demo, "music that arrives under Screen Lock leaves it locked");
        v.wheel(+1); v.select(); v.back(); v.playPause();
        check(v.top() == lock && !v.playback().hasSong(), "and the buttons are still ignored");
        v.startReading();
        check(v.top() == lock, "a new read under Screen Lock leaves it locked too");
        v.setLibrary(Library.of(found));
        boolean locked = v.top() == lock && v.depth() == 2;
        v.hold();
        check(locked && v.depth() == 1 && v.top() instanceof MenuScreen, "holding the centre then unlocks, onto the main menu");
        musicBody("Songs");
        check(((ListScreen) v.top()).count() == 2, "with the new music in its lists");

        // the same under the boot mark: it is not started over, and the first button still ends it
        v.release();
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        Screen boot = v.top();
        v.startReading();
        check(boot instanceof BootScreen && v.top() == boot, "the boot mark is not started over when the read begins");
        v.setLibrary(Library.of(found));
        check(v.top() == boot && v.depth() == 2, "nor when the music arrives during it");
        v.back();
        check(v.depth() == 1 && v.top() instanceof MenuScreen, "and the first button still ends it");
        musicBody("Songs");
        check(((ListScreen) v.top()).count() == 2, "onto a main menu that lists the music");

        // any other screen is thrown away by new music, and is told so first: a game that is cut short keeps its best score
        v.home();
        press("Extras"); press("Games"); press("Orbit");
        Screen game = v.top();
        v.select(); draw();                              // starts the game
        boolean played = game instanceof OrbitGame && v.intPref(OrbitGame.BEST, 0) == 0;
        try {
            ClassicView.stepClockForPreview(0);
            for (int i = 0; i < 40; i++) { ClassicView.stepClockForPreview(33); draw(); }                // rings appear
            for (int i = 0; i < 24; i++) { ClassicView.stepClockForPreview(33); v.wheel(+1); }           // a full turn catches one
            v.setLibrary(Library.of(found));
        } finally {
            ClassicView.runClockForPreview();
        }
        check(played && v.intPref(OrbitGame.BEST, 0) > 0 && v.depth() == 1,
                "new music during a game goes back to the main menu and keeps the best score made in it");
    }

    /** Clear Playlist asks first: Cancel (highlighted first) and Menu keep the songs, only "Clear Playlist" empties it. */
    static void clearPlaylist(Theme t) {
        fresh(t);
        List<String> two = new ArrayList<String>();
        two.add("crawl/first.mp3");
        two.add("crawl/second.mp3");
        OnTheGo.save(v, two);
        press("Music"); press("Playlists"); press(OnTheGo.NAME);
        Screen list = v.top();
        check(list instanceof OnTheGoScreen && ((OnTheGoScreen) list).count() == 3, "On-The-Go lists two songs and Clear Playlist");
        if (!(list instanceof OnTheGoScreen)) return;
        OnTheGoScreen otg = (OnTheGoScreen) list;

        otg.sel = otg.count() - 1; otg.scroll(); draw();
        shot("On-The-Go, Clear Playlist highlighted");
        v.select(); draw();
        check(v.top() instanceof ConfirmScreen, "Clear Playlist opens the question");
        check(OnTheGo.sources(v).size() == 2, "nothing is cleared before the answer");
        shot("Clear Playlist, the question");
        v.select(); draw();                              // Cancel is the row highlighted first
        check(v.top() == list && OnTheGo.sources(v).size() == 2 && otg.count() == 3, "Cancel keeps the playlist");

        v.select(); draw();
        v.back(); draw();
        check(v.top() == list && OnTheGo.sources(v).size() == 2, "Menu on the question keeps the playlist");

        v.select(); draw();
        v.wheel(+1); draw();
        shot("Clear Playlist, the action highlighted");
        v.select(); draw();
        check(v.top() == list, "after clearing, back on On-The-Go");
        check(OnTheGo.sources(v).isEmpty() && otg.count() == 0, "Clear Playlist empties the playlist");
        shot("On-The-Go after Clear Playlist");
    }

    static boolean home(Screen main) { return v.top() == main && v.depth() == 1; }

    /** Draws, and returns the pixels of list row k (0 = the first row under the title bar). */
    static int[] rowPixels(int k) {
        draw();
        return img.getRGB(0, (int) (Theme.TITLE_H + k * Theme.ROW_H), ClassicView.REF_W, (int) Theme.ROW_H, null, 0, ClassicView.REF_W);
    }

    /**
     * A title too long for its row: selected, it rests cut, then moves and comes round, and after Marquee.LAPS it
     * rests for good with the redraw timer stopped. Not selected, it stays cut. A row that fits never asks for a redraw.
     */
    static void marquee(Theme t) {
        final String longA = "A Title Far Too Long For One Row Of The List, With An End Nobody Ever Got To Read";
        final String longB = "Another Title Far Too Long For One Row, Which Stays Cut While It Is Not Selected";
        if (v != null) v.release();
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        String[] titles = {"A Short One", longA, longB, "B Short"};      // already A-Z: Songs lists them in this order
        for (int i = 0; i < titles.length; i++) a.add(titles[i]).source = "crawl/" + i + ".mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.setLibrary(Library.of(albums));
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        ClassicView.stepClockForPreview(0);
        int pause = (int) Marquee.PAUSE_MS;

        press("Music"); press("Songs");
        Screen songs = v.top();
        v.settleForPreview(); draw();
        check(songs.tickMs() == 0 && v.tickForPreview() == 0, "a selected row that fits: no redraw is asked for");

        turn(+1, 1, 200);
        v.settleForPreview();
        int[] rest = rowPixels(1), cut = rowPixels(2);
        check(songs.tickMs() == pause && v.tickForPreview() == pause, "a selected row that is cut rests first: one redraw, when the rest ends");
        shot("Songs, a long title selected: at rest");

        ClassicView.stepClockForPreview(pause + 2000);
        int[] moved = rowPixels(1);
        check(!java.util.Arrays.equals(rest, moved), "after the rest the selected title has moved");
        check(java.util.Arrays.equals(cut, rowPixels(2)), "the long title under it, not selected, stays cut");
        check(songs.tickMs() == Marquee.TICK_MS && v.tickForPreview() == Marquee.TICK_MS, "while it moves, a redraw per pixel");
        shot("Songs, the long title two seconds into its move");

        float w = v.type(Theme.REGULAR, Theme.T_ROW, 0).measureText(longA);
        ClassicView.stepClockForPreview((long) ((w - 150) * 1000 / Marquee.PX_S) - 2000);
        shot("Songs, the long title coming round");

        ClassicView.stepClockForPreview(Marquee.LAPS * (pause + (long) ((w + Marquee.GAP) * 1000 / Marquee.PX_S)));
        check(java.util.Arrays.equals(rest, rowPixels(1)), "after its laps the title rests cut, as it started");
        check(songs.tickMs() == 0 && v.tickForPreview() == 0, "and the redraw timer is stopped");

        turn(+1, 2, 200); draw();
        check(songs.tickMs() == 0 && v.tickForPreview() == 0, "on to a row that fits: nothing to redraw");
        turn(-1, 1, 200); draw();
        ClassicView.stepClockForPreview(500); draw();
        check(songs.tickMs() == pause - 500, "back on a long title: its rest starts over");
        v.select(); draw();
        check(v.top() instanceof NowPlayingScreen, "the long title plays");
        v.back(); v.settleForPreview(); draw();
        check(v.top() == songs && songs.tickMs() == pause, "coming back to the list, the rest starts over again");

        v.home();
        press("Music"); press("Search");
        Screen search = v.top();
        v.select(); draw();                              // writes "A": the three titles that start with it come first
        v.wheel(-1); v.select();                         // "Results": the focus moves into the list
        v.settleForPreview(); draw();
        check(search.tickMs() == 0, "Search: the first result fits");
        turn(+1, 1, 200); draw();
        check(search.tickMs() == pause, "Search: a long result rests first");
        ClassicView.stepClockForPreview(pause + 2000); draw();
        check(search.tickMs() == Marquee.TICK_MS, "Search: then it moves");
        shot("Search, a long result two seconds into its move");
        v.back(); draw();
        check(v.top() == search && search.tickMs() == 0, "Search: back on the letters nothing moves");
    }

    static final int PER_LETTER = 80;                    // songs under each letter of the big library

    /** A fresh player with 2,080 songs: 26 artists A-Z with one album each, 80 songs under every letter. */
    static void freshBig(Theme t) {
        if (v != null) v.release();
        List<Library.Album> albums = new ArrayList<Library.Album>();
        for (char ch = 'A'; ch <= 'Z'; ch++) {
            Library.Album a = new Library.Album(ch + " Sides", ch + " Band", "2026");
            for (int i = 1; i <= PER_LETTER; i++) a.add(ch + " Side " + (i < 10 ? "0" : "") + i).source = "crawl/" + ch + "/" + i + ".mp3";
            albums.add(a);
        }
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.setLibrary(Library.of(albums));
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
    }

    /** n clicks of the wheel one way, `gap` ms apart. The clock is stopped: time passes only here. */
    static void turn(int d, int n, long gap) {
        for (int i = 0; i < n; i++) {
            ClassicView.stepClockForPreview(gap);
            v.wheel(d);
        }
    }

    /**
     * The wheel in long lists: a slow turn is one row per click, a fast one speeds up until 2,080 songs are crossed
     * in well under a hundred clicks, and it is back to one row the moment the turn slows down or goes the other way.
     * Short menus, the volume and the tuner take one step per click however fast the wheel turns.
     */
    static void longLists(Theme t) {
        final long slow = 200, fast = 20;
        freshBig(t);
        Screen main = v.top();
        ClassicView.stepClockForPreview(0);
        press("Music"); press("Songs");
        check(v.top() instanceof ListScreen && ((ListScreen) v.top()).count() == 26 * PER_LETTER, "Songs lists the 2,080 songs");
        if (!(v.top() instanceof ListScreen)) return;
        ListScreen songs = (ListScreen) v.top();
        int n = songs.count();

        turn(+1, 40, slow); draw();
        check(songs.sel == 40, "forty slow clicks down are forty rows");
        turn(-1, 40, slow); draw();
        check(songs.sel == 0, "forty slow clicks up are forty rows");
        turn(+1, ListScreen.ACCEL_RUN, fast); draw();
        check(songs.sel == ListScreen.ACCEL_RUN, "the first fast clicks are still one row each");
        check(songs.letter() == null && songs.tickMs() == 0, "no letter before the wheel speeds up");
        turn(+1, 1, fast);
        check(songs.sel == ListScreen.ACCEL_RUN + 2, "then the step doubles");
        check("A".equals(songs.letter()), "and the letter of the selected row shows");
        int clicks = ListScreen.ACCEL_RUN + 1;
        while (songs.sel < n / 2 && clicks < 500) { turn(+1, 1, fast); clicks++; }
        draw();
        String initial = ((MusicScreens.SongList) songs).songs.get(songs.sel).title.substring(0, 1);
        check(songs.sel > PER_LETTER && initial.equals(songs.letter()), "half way down, the letter follows the selected row");
        check(songs.tickMs() > 0 && songs.tickMs() <= ListScreen.LETTER_MS, "one redraw is due, for when the letter goes");
        shot("Songs, a fast turn: the letter of the selected row");
        while (songs.sel < n - 1 && clicks < 500) { turn(+1, 1, fast); clicks++; }
        draw();
        check(songs.sel == n - 1 && clicks < 100, "a fast turn crosses 2,080 songs in under 100 clicks (took " + clicks + ")");
        check(songs.first == n - songs.visible(), "the last screen of rows shows at the end");
        turn(+1, 3, fast); draw();
        check(songs.sel == n - 1 && "Z".equals(songs.letter()), "the list stops at its end, under Z");
        ClassicView.stepClockForPreview(ListScreen.LETTER_MS); draw();
        check(songs.letter() == null && songs.tickMs() == 0, "the wheel stopped: the letter goes, and nothing redraws after it");
        shot("Songs, the wheel stopped: the letter is gone");
        turn(-1, 1, fast);
        check(songs.sel == n - 2, "the first click the other way is one row");
        turn(-1, 5 * ListScreen.ACCEL_RUN, fast);
        int at = songs.sel;
        check(at < n - 2 - 5 * ListScreen.ACCEL_RUN, "a fast turn up speeds up too");
        turn(-1, 1, slow); draw();
        check(songs.sel == at - 1, "the turn slows down: one row again at once");
        while (songs.sel > 0 && clicks < 1000) { turn(-1, 1, fast); clicks++; }
        turn(-1, 3, fast); draw();
        check(songs.sel == 0 && songs.first == 0, "the list stops at its top");

        v.home();
        press("Music");
        ListScreen music = (ListScreen) v.top();
        music.sel = 0; music.scroll();
        turn(+1, ListScreen.ACCEL_RUN + 1, fast); draw();
        check(music.sel == ListScreen.ACCEL_RUN + 1, "a short menu never speeds up");
        press("Artists");
        ListScreen artists = (ListScreen) v.top();
        turn(+1, 2 * ListScreen.ACCEL_RUN, fast); draw();
        check(artists.count() == 26 && artists.sel == 2 * ListScreen.ACCEL_RUN, "26 artists: one row per click however fast");
        check(artists.letter() == null, "and no letter");

        v.home();
        press("Music"); press("Albums");
        v.select(); draw();                              // "A Sides": 80 songs in track order
        ListScreen album = (ListScreen) v.top();
        turn(+1, 3 * ListScreen.ACCEL_RUN, fast); draw();
        check(album.count() == PER_LETTER && album.sel > 3 * ListScreen.ACCEL_RUN, "the 80 songs of one album speed up too");
        check(album.letter() == null && album.tickMs() == 0, "with no letter: they are in track order");

        v.home();
        press("Music"); press("Songs");
        v.select(); draw();
        check(v.top() instanceof NowPlayingScreen, "a song plays");
        v.setPref("volume", "10");
        turn(+1, 2 * ListScreen.ACCEL_RUN, fast); draw();
        check(v.playback().volumePercent() == 10 + 2 * ListScreen.ACCEL_RUN * Playback.VOLUME_STEP, "the volume moves one step per click");

        v.home();
        press("Radio"); press("Tuner");
        v.radio().tune(900);
        turn(+1, 2 * ListScreen.ACCEL_RUN, fast); draw();
        check(v.top() instanceof TunerScreen && v.radio().tuned() == 900 + 2 * ListScreen.ACCEL_RUN, "the tuner moves 0.1 MHz per click");
        v.holdMenu();
        check(home(main), "back on the main menu");
    }

    /**
     * Accented names sit next to their base letter in the A-Z lists, not after Z, and the large letter over a
     * fast turn is the base letter too ("Éclair" is under E).
     */
    static void accents(Theme t) {
        check("ca ira".equals(Library.sortKey(" Ça ira ")) && "oeuvre".equals(Library.sortKey("Œuvre")) && "AC/DC".equalsIgnoreCase(Library.sortKey("AC/DC")),
                "a name is sorted by its letters without accents, punctuation kept");
        if (v != null) v.release();
        List<Library.Album> albums = new ArrayList<Library.Album>();
        String[][] d = { {"Zebra", "Zed", "Zoo"}, {"Étoile", "Émile", "Éclair"}, {"Eau", "Angèle", "Fa"}, {"Ça ira", "Çelik", "Dune"}, {"Apple", "Àlex", "Àbc"} };
        for (String[] r : d) {
            Library.Album a = new Library.Album(r[0], r[1], "2026");
            for (int i = 1; i <= 20; i++) {
                Library.Song s = a.add(r[2] + " " + (i < 10 ? "0" : "") + i);
                s.source = "crawl/" + r[0] + "/" + i + ".mp3";
                s.genre = r[0].equals("Zebra") ? "Zouk" : r[0].equals("Eau") ? "Électro" : "Classique";
            }
            albums.add(a);
        }
        Collections.sort(albums, new Comparator<Library.Album>() {       // as the two readers hand them over
            public int compare(Library.Album a, Library.Album b) { return Library.A_Z.compare(a.title, b.title); }
        });
        Library lib = Library.of(albums);
        StringBuilder got = new StringBuilder();
        for (Library.Album a : albums) got.append(a.title).append('|');
        check("Apple|Ça ira|Eau|Étoile|Zebra|".equals(got.toString()), "albums: Ça ira after Apple, Étoile after Eau, Zebra last (got " + got + ")");
        check("[Àlex, Angèle, Çelik, Émile, Zed]".equals(lib.artists().toString()), "artists: accented names next to their base letter (got " + lib.artists() + ")");
        check("[Classique, Électro, Zouk]".equals(lib.genres().toString()), "genres too (got " + lib.genres() + ")");
        List<Library.Song> all = lib.allSongs();
        check(all.size() == 100 && all.get(0).title.equals("Àbc 01") && all.get(20).title.equals("Dune 01") && all.get(40).title.equals("Éclair 01")
                && all.get(60).title.equals("Fa 01") && all.get(99).title.equals("Zoo 20"), "songs: Àbc, Dune, Éclair, Fa, Zoo");

        v = new ClassicView(null);
        v.setTheme(t, false);
        v.setLibrary(lib);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        Screen main = v.top();
        ClassicView.stepClockForPreview(0);
        press("Music"); press("Albums");
        check(v.top() instanceof ListScreen && ((ListScreen) v.top()).sortKey(1) != null, "Albums still counts as A-Z with an accented title in it");
        v.home();
        press("Music"); press("Songs");
        if (!(v.top() instanceof ListScreen)) { check(false, "Songs opens a list"); return; }
        ListScreen songs = (ListScreen) v.top();
        int clicks = 0;
        while (songs.sel < 40 && clicks < 200) { turn(+1, 1, 20); clicks++; }
        draw();
        check(songs.sel >= 40 && songs.sel < 60 && "E".equals(songs.letter()), "a fast turn onto Éclair shows E (row " + songs.sel + ", letter " + songs.letter() + ")");
        v.holdMenu();
        check(home(main), "back on the main menu");
    }

    /**
     * Menu held goes to the main menu from anywhere, and a short press is still one screen back. A screen that keeps
     * Menu for itself keeps it: Screen Lock stays shut, the result list of Search goes back to its letters.
     */
    static void holdMenu(Theme t) {
        fresh(t);
        Screen main = v.top();
        v.holdMenu(); draw();
        check(home(main), "Menu held on the main menu stays there");

        press("Music"); press("Playlists"); press(OnTheGo.NAME);
        check(v.depth() == 4, "Music > Playlists > On-The-Go is three screens deep");
        v.back(); draw();
        check(v.depth() == 3 && v.top() instanceof PlaylistsScreen, "a short press goes back one screen");
        press(OnTheGo.NAME);
        v.holdMenu(); draw();
        check(home(main), "Menu held three screens deep goes to the main menu");
        shot("main menu after Menu held in On-The-Go");

        press("Music"); press("Songs");
        v.select(); draw();
        check(v.top() instanceof NowPlayingScreen && v.playback().playing(), "a song plays");
        v.holdMenu(); draw();
        check(home(main) && v.playback().playing(), "Menu held on Now Playing goes to the main menu, the song plays on");

        press("Extras"); press("Screen Lock");
        Screen lock = v.top();
        check(lock instanceof ScreenLockScreen, "Screen Lock is on");
        v.holdMenu(); draw();
        check(v.top() == lock, "Menu held does not open Screen Lock");
        shot("Screen Lock after Menu held");
        v.back(); draw();
        check(v.top() == lock, "Menu does not open Screen Lock");
        v.hold(); draw();
        check(v.top() != lock && v.depth() == 2, "holding the centre still unlocks");
        v.holdMenu(); draw();
        check(home(main), "Menu held after unlocking goes to the main menu");

        press("Music"); press("Search");
        Screen search = v.top();
        v.select(); draw();                              // writes "A": it is in "Crawl" and in "Nav"
        v.wheel(-1); v.select(); draw();                 // "Results": the focus moves into the list
        v.holdMenu(); draw();
        check(v.top() == search, "Menu held in the result list of Search goes back to the letters");
        v.holdMenu(); draw();
        check(home(main), "Menu held on the letters of Search goes to the main menu");

        press("Extras"); press("Games"); press("Orbit");
        check(v.top() instanceof OrbitGame, "Orbit is on");
        v.select(); draw();                              // starts a game
        v.holdMenu(); draw();
        check(home(main), "Menu held in a game goes to the main menu");

        v.setPref("clicker", "off");                     // not the default: a reset would turn it back on
        press("Settings"); press("Reset Settings");
        check(v.top() instanceof ConfirmScreen, "the reset question is on");
        v.holdMenu(); draw();
        check(home(main) && "off".equals(v.pref("clicker")), "Menu held on a question goes to the main menu and resets nothing");

        v.release();
        v = new ClassicView(null);                       // still on its boot screen
        v.setTheme(t, false);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.holdMenu(); draw();
        check(v.depth() == 1 && !(v.top() instanceof BootScreen), "Menu held during the boot screen ends it");
    }
}
