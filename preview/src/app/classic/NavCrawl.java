package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Proxy;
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
 * (see checks()). Those of Videos are in MovieChecks, FilmChecks, SubtitleChecks and ChoiceChecks; they list small files written to a temporary folder.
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
                        release("main");
                        if (shooting) sheets(t.name.toLowerCase());
                        System.out.println(names.get(li) + ", " + t.name + ": " + screens + " screens, " + rows
                                + " rows, " + (fails.size() - before) + " problems");
                    }
                }
                try { MovieChecks.files(); } catch (Exception e) { fail("movie files", e); }
                System.out.println("movie files: " + checked + " checked, " + fails.size() + " problems so far");
                for (Theme t : Theme.ALL) {
                    int before = fails.size();
                    shooting = shots != null;
                    checked = 0;
                    try { checks(t); } catch (RuntimeException e) { fail("checks", e); }
                    release("checks");
                    if (shooting) sheets(t.name.toLowerCase() + "-checks");
                    System.out.println("checks, " + t.name + ": " + checked + " checked, " + (fails.size() - before) + " problems");
                }
                MovieChecks.clean();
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

    /** Lets the view go. It saves on the way out, and if that throws, the problems found so far must still be printed. */
    static void release(String path) {
        try { v.release(); } catch (RuntimeException e) { fail(path + " (release)", e); }
    }

    static void draw() {
        if (v.top().seeThrough()) testPicture();
        v.onDraw(canvas);
    }

    static BufferedImage behind;                         // what the movie shows, cut to its shape; null = the test picture

    /** Stands in for the movie behind the view: greys with a border and a cross, and stripes where no movie should be. */
    private static void testPicture() {
        Graphics2D g = img.createGraphics();
        int W = img.getWidth(), H = img.getHeight();
        for (int x = 0; x < W; x += 8) { g.setColor(new java.awt.Color(x % 16 == 0 ? 0xE0E0E0 : 0x404040)); g.fillRect(x, 0, 8, H); }
        int[] p = v.film().frame();
        int w = p[2] - p[0], h = p[3] - p[1];
        if (behind != null) {
            g.drawImage(behind, p[0], p[1], p[2], p[3], 0, 0, w, h, null);
            g.dispose();
            return;
        }
        for (int i = 0; i < 8; i++) {
            int grey = 40 + i * 25;
            g.setColor(new java.awt.Color(grey, grey, grey));
            g.fillRect(p[0] + w * i / 8, p[1], w - w * i / 8, h);
        }
        g.setColor(java.awt.Color.WHITE);
        g.drawRect(p[0], p[1], w - 1, h - 1);
        g.drawLine(p[0], p[1], p[2] - 1, p[3] - 1);
        g.drawLine(p[0], p[3] - 1, p[2] - 1, p[1]);
        g.dispose();
    }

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
        timers(t);
        radio(t);
        sources();
        glyphs();
        longTitle(t);
        MovieChecks.screens(t);
        try { longLists(t); longTracks(t); accents(t); marquee(t); controls(t); toastPlace(t); searchHold(t); } finally { ClassicView.runClockForPreview(); }
    }

    /** The least a host can be: settings in memory, and the emulator's player with no browser page behind it. */
    static final class PlayerHost implements Host {
        final java.util.Map<String, String> prefs = new java.util.HashMap<String, String>();
        final WebPlayer player;
        final FakeVideo video = new FakeVideo(prefs);
        private final Player heard;                      // `player`, but rest() is written down among the orders to the movie player
        FakeTuner tuner;                                 // null = no FM chip
        File[] movies = {};
        int writes, queueWrites;                         // of the saved session: its place, its queue
        PlayerHost(Library l) {
            player = new WebPlayer(l);
            heard = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{ Player.class }, (p, m, a) -> {
                if (m.getName().equals("rest")) video.orders.add("rest");
                return m.invoke(player, a);
            });
        }
        public String getPref(String key, String def) { String s = prefs.get(key); return s == null ? def : s; }
        public void putPref(String key, String value) {
            prefs.put(key, value);
            if (key.equals(Session.AT)) writes++;
            if (key.equals(Session.QUEUE)) queueWrites++;
        }
        public void clearPrefs() { prefs.clear(); }
        public Player player() { return heard; }
        public VideoPlayer video() { return video; }
        public Tuner tuner() { return tuner; }
        public void setBrightness(int percent) { }
        public void setKeepScreenOn(boolean on) { }
        public void click() { }
        public File[] movieFolders() { return movies; }
        public void background(Runnable work, Runnable then) { work.run(); then.run(); }

        /** What the page reports about the song and seek it was last given: this file does not play. */
        void refuse() { say(0, false, false, true); }
        /** The same, for a song that is coming out. */
        void sound() { say(0, true, false, false); }
        /** The song is at ms, and stands there until the next report: the real time that goes by does not count. */
        void at(int ms) { say(ms, false, false, false); }
        void end() { say(0, false, true, false); }
        /** The number of the load the page was last told about. */
        int load() { return Integer.parseInt(player.command().replaceAll(".*&g=(\\d+)&.*", "$1")); }
        private void say(int ms, boolean moving, boolean ended, boolean failed) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("&g=(\\d+)&p=\\d+&sg=(\\d+)").matcher(player.command());
            if (!m.find()) throw new IllegalStateException(player.command());
            player.report(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), ms, 0, moving, ended, failed);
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
        check(pb.current() == a.songs.get(4) && !pb.playing(), "with no song after it, it stays there, stopped");
        v.setPref("repeat", "one");
        pb.play(a.songs, 1);
        h.sound();                                       // it plays, then breaks off: not the second bad one in a row
        h.refuse();
        check(pb.current() == a.songs.get(1) && !pb.playing(), "Repeat One: the same");
        pb.toggle();
        h.sound();
        h.end();
        check(pb.current() == a.songs.get(1) && pb.playing(), "Play by hand, and this time it plays: its end is an ordinary one again");
        v.setPref("repeat", "all");
        pb.play(a.songs, 4);
        h.sound();
        h.refuse();
        check(pb.current() == a.songs.get(0) && pb.playing(), "Repeat All: after the last one comes the first");
        v.setPref("repeat", "off");

        pb.cue(a.songs, 0, 0);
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

    /** What happens with no button pressed. Time stands still here and passes only through View.advance(). */
    static void timers(Theme t) {
        View.manualTime(ClassicView::now, ClassicView::stepClockForPreview);
        try {
            timerOrder(t);
            songEnds(t);
            scanEnds(t);
            bootEnds(t);
            restarts(t);
        } finally {
            View.realTime();
            ClassicView.runClockForPreview();
            release("timers");                           // its timers were dropped: nothing may think it still runs
        }
    }

    /** A player with the demo library, whose songs run on SilentPlayer, still on its boot screen. */
    static void demoPlayer(Theme t) {
        if (v != null) v.release();
        v = new ClassicView(null);
        v.setTheme(t, false);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
    }

    /** The song that is loaded is queue[index], from its start. */
    static boolean atStart(int index) {
        Playback pb = v.playback();
        return pb.index() == index && pb.positionMs() == 0;
    }

    /** View.advance() itself, which every check below stands on: what is due runs in order, each at its own time. */
    static void timerOrder(Theme t) {
        demoPlayer(t);
        v.back();                                        // ends the boot screen, which redraws on a timer
        final long start = ClassicView.now();
        final StringBuilder ran = new StringBuilder();
        String[] names = {"c", "a", "b", "d"};
        int[] due = {30, 10, 30, 20};
        for (int i = 0; i < names.length; i++) {
            final String name = names[i];
            v.postDelayed(() -> ran.append(name).append(ClassicView.now() - start).append(' '), due[i]);
        }
        View.advance(25);
        check(ran.toString().equals("a10 d20 ") && ClassicView.now() == start + 25, "timers: only what is due runs (" + ran + ")");
        View.advance(25);
        check(ran.toString().equals("a10 d20 c30 b30 "), "timers run by their time, then as they were posted, each at its own time (" + ran + ")");
    }

    /** A song that ends by itself: the next one starts, or what Repeat says instead. A paused song does not end. */
    static void songEnds(Theme t) {
        demoPlayer(t);
        v.back();                                        // ends the boot screen
        Playback pb = v.playback();
        List<Library.Song> songs = v.lib().allSongs();
        int last = songs.size() - 1;

        pb.play(songs, 0);
        int length = pb.durationMs();
        check(length > 0 && last > 1, "the demo has songs with a length");
        View.advance(length - 1);
        check(pb.index() == 0 && pb.playing() && pb.positionMs() == length - 1, "a demo song plays up to its last moment");
        View.advance(1);
        check(atStart(1) && pb.playing(), "it ends, and the next one starts by itself");

        length = pb.durationMs();
        View.advance(length / 2);
        v.playPause();
        View.advance(2L * length);
        check(pb.index() == 1 && !pb.playing() && pb.positionMs() == length / 2, "a paused song stays where it is and does not end");
        v.playPause();
        View.advance(length - length / 2);
        check(atStart(2) && pb.playing(), "played on, it ends after what was left of it");
        pb.play(songs, 0);
        View.advance(pb.durationMs() + 5000);
        check(pb.index() == 1 && pb.positionMs() == 5000, "the next one starts at the moment the last one ends");

        v.setPref("repeat", "one");
        pb.play(songs, 0);
        length = pb.durationMs();
        View.advance(length);
        check(atStart(0) && pb.playing(), "Repeat One: the song that ends starts again");
        View.advance(length);
        check(atStart(0) && pb.playing(), "and again");

        v.setPref("repeat", "all");
        pb.play(songs, last);
        View.advance(pb.durationMs());
        check(atStart(0) && pb.playing(), "Repeat All: the last song ends and the first one plays");

        v.setPref("repeat", "off");
        pb.play(songs, last);
        View.advance(pb.durationMs());
        check(atStart(0) && !pb.playing(), "Repeat Off: the last song ends and the queue is back at its top, stopped");
        View.advance(2L * pb.durationMs());
        check(atStart(0) && !pb.playing(), "and it stays stopped");
    }

    /** Radio > Scan: the sweep, a moment on the full count, then Stations in its place. Menu cancels it. */
    static void scanEnds(Theme t) {
        demoPlayer(t);
        v.back();                                        // ends the boot screen
        press("Radio");
        Screen radio = v.top();
        press("Scan");
        Screen scan = v.top();
        check(scan instanceof ScanScreen, "Radio > Scan is on");
        View.advance(ScanScreen.SWEEP_MS / 2);
        int[] half = body();
        View.advance(ScanScreen.SWEEP_MS / 2);
        int[] full = body();
        View.advance(ScanScreen.REST_MS - 1);
        check(v.top() == scan && !java.util.Arrays.equals(half, full) && java.util.Arrays.equals(full, body()),
                "the scan sweeps the band, then its full count stays up");
        View.advance(1);
        draw();
        check(v.top() instanceof StationsScreen && ((ListScreen) v.top()).count() == Radio.FREQ.length && v.radio().hiddenCount() == 0,
                "the scan is over: Stations lists what there is");
        v.back(); draw();
        check(v.top() == radio, "and Menu goes back to Radio, not to the scan");

        press("Scan");
        View.advance(ScanScreen.SWEEP_MS / 2);
        v.back();
        View.advance(ScanScreen.SWEEP_MS + ScanScreen.REST_MS);
        check(v.top() == radio, "Menu during a scan cancels it: Stations does not open later");
    }

    /** The radio with a tuner behind it: what plays, who has the buttons, what a scan leaves. The chip itself is the Y1's. */
    static void radio(Theme t) {
        if (v != null) v.release();
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        for (int i = 1; i <= 3; i++) a.add("Song " + i).source = "crawl/" + i + ".mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        Library l = Library.of(albums);
        PlayerHost h = new PlayerHost(l);
        FakeTuner fm = h.tuner = new FakeTuner();
        v = new ClassicView(null);
        v.setHost(h);
        v.setTheme(t, false);
        v.setLibrary(l);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        Playback pb = v.playback();
        check(!fm.playing && fm.volume == 0.6f, "the radio is silent at start, and knows the volume");

        pb.play(a.songs, 0);
        h.sound();
        press("Radio");
        check(!hasRow("Show All Stations") && !fm.playing && pb.playing(), "the Radio menu starts nothing, and nothing is hidden on a fresh player");
        press("Stations");
        ListScreen list = (ListScreen) v.top();
        list.sel = 0;
        v.select(); draw();
        check(v.top() instanceof TunerScreen && fm.playing && fm.at == 878 && !pb.playing(), "the centre on a station plays it, and the music stops");
        v.settleForPreview(); snap("The radio plays");
        v.wheel(+1);
        check(fm.at == 879 && fm.playing, "the wheel tunes what is heard");
        v.select(); draw();
        v.settleForPreview(); snap("The radio: the wheel sets the volume");
        v.wheel(+1);
        check(fm.at == 879 && pb.volumePercent() == 65 && fm.volume == 0.65f, "after the centre, the wheel sets the radio's volume");
        v.select();
        v.wheel(-1);
        check(fm.at == 878, "and after another press it tunes again");
        v.next();
        check(fm.at == 890, "Next goes to the next station");
        v.previous(); v.previous();
        check(fm.at == 1071, "Previous goes back, and round the end");

        v.playPause();
        check(!fm.playing && !pb.playing() && !v.sounding(), "Play stops the radio, and the music does not start");
        v.playPause();
        check(fm.playing && fm.at == 1071 && v.sounding(), "and starts it again on the same station");
        v.holdMenu();
        check(fm.playing, "it goes on in the main menu");
        v.next();
        check(fm.at == 878, "where Next is still the radio's");
        v.playPause(); v.playPause();
        check(fm.playing && !pb.playing(), "and so is Play");
        v.stop();
        check(!fm.playing, "the Stop key stops it");
        v.stop();
        check(!fm.playing && !pb.playing(), "and never starts it");

        press("Now Playing");
        v.playPause();
        check(pb.playing() && !fm.playing && !v.radio().active(), "on Now Playing, Play is the song's");
        h.sound();
        v.holdMenu();
        v.playPause();
        check(!pb.playing() && !fm.playing, "from then on the buttons are the music's again");
        press("Radio"); press("Tuner");
        check(fm.playing, "opening the tuner starts the radio");
        pb.play(a.songs, 1);
        check(!fm.playing && pb.playing(), "a song that is picked stops the radio");
        v.playPause();
        fm.playing = false;                              // silenced for a moment by another app's sound
        int stops = fm.stops;
        pb.play(a.songs, 1);
        check(fm.stops > stops, "a radio that is only silenced is stopped too, or it would come back over the song");
        v.playPause();
        check(fm.playing && !pb.playing(), "on the tuner, Play is the radio's");

        v.settleForPreview();                            // not in the middle of the slide
        int[] fine = body();
        fm.cable = false; draw();
        check(!java.util.Arrays.equals(fine, body()), "no headphones: the tuner says so");
        v.settleForPreview(); snap("The radio without headphones");
        fm.cable = true;
        fm.fail(); v.radioChanged(); draw();
        check(!java.util.Arrays.equals(fine, body()) && !v.sounding(), "a chip that does not start: the tuner says so");
        v.settleForPreview(); snap("The radio did not start");
        v.playPause();
        check(fm.playing && !fm.failed, "and Play tries again");

        // a scan: cancelled, impossible, empty, in Paris, somewhere else
        v.back();
        press("Scan");
        v.settleForPreview(); snap("The scan listens");
        Tuner.Found late = fm.asked;
        v.back(); draw();
        check(fm.stopScans == 1, "Menu stops the scan");
        late.stations(new int[]{ 900 });
        check(!v.radio().scanned() && !(v.top() instanceof StationsScreen), "and its late answer changes nothing");
        press("Scan");
        fm.asked.stations(null); draw();
        check("The radio did not start".equals(v.toastForPreview()) && v.top() instanceof MenuScreen, "a scan that cannot be done says so");
        press("Scan");
        fm.asked.stations(new int[]{ }); draw();
        check(!v.radio().scanned() && v.top() instanceof MenuScreen, "a scan that hears nothing leaves the list as it was");
        press("Scan");
        fm.asked.stations(new int[]{ 1051, 878, 878, 0, 5000, 933 }); draw();
        check(v.top() instanceof StationsScreen && ((ListScreen) v.top()).count() == 3, "a scan ends on its stations: once each, inside the band");
        v.settleForPreview(); snap("Stations after a scan");
        check("878,933,1051".equals(h.prefs.get("radio.found")), "low to high, and saved");
        check("FIP".equals(v.radio().stationAt(1051)) && v.radio().stationAt(933) == null, "with their names in Paris");
        ((ListScreen) v.top()).sel = 1;
        v.hold(); draw();
        check(v.radio().hiddenCount() == 1 && v.radio().shown().size() == 2, "a station that was found can be hidden");
        v.radio().tune(878);
        v.next();
        check(fm.at == 1051, "and Next passes over it");
        v.back();
        press("Scan");
        fm.asked.stations(new int[]{ 878, 893, 921, 988, 1004 }); draw();
        check(v.radio().stationAt(878) == null && v.radio().hiddenCount() == 0, "where most stations are others, none gets a Paris name");
        v.radio().load();
        check(v.radio().stations().length == 5, "and all of it is read back after a restart");
        v.holdMenu();
        check(fm.playing, "a scan leaves the radio on");
        v.release();
        check(!fm.playing, "and it is off when the view goes");
    }

    /** The boot mark spins, comes to rest and leaves by itself after BOOT_MS. */
    static void bootEnds(Theme t) {
        demoPlayer(t);
        Screen boot = v.top();
        View.advance(ClassicView.BOOT_MS / 4);
        int[] spinning = body();
        View.advance(ClassicView.BOOT_MS - ClassicView.BOOT_MS / 4 - 1);
        int[] rest = body();
        check(boot instanceof BootScreen && v.top() == boot, "the boot mark is up until BOOT_MS");
        v.stillForPreview();
        check(!java.util.Arrays.equals(spinning, rest) && java.util.Arrays.equals(rest, body()), "it spins, and is at rest when its time is over");
        View.advance(1);
        draw();
        check(v.depth() == 1 && v.top() instanceof MenuScreen, "then it leaves by itself, onto the main menu");
    }

    // ---- picking up where the last run left off ----

    /** `count` songs of 3:20 and an audiobook with no known length, read afresh: new objects each time, without the songs `gone`. */
    static Library music(int count, Integer... gone) {
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        for (int i = 1; i <= count; i++) {
            if (java.util.Arrays.asList(gone).contains(i)) continue;
            Library.Song s = a.add("Song " + (i < 10 ? "0" : "") + i);
            s.source = "crawl/" + i + ".mp3";
            s.lengthMs = 200000;
        }
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        Library.Song book = new Library.Song("Book", null);
        book.source = "crawl/book.mp3";
        List<Library.Song> books = new ArrayList<Library.Song>();
        books.add(book);
        return new Library(albums, books, false);
    }

    /** The launcher starts again with the settings of h, as the emulator's Restart button does it. l = null: still reading. */
    static void restart(Theme t, PlayerHost h, Library l) {
        if (v != null) v.release();
        h.player.stop();
        v = new ClassicView(null);
        v.setHost(h);
        v.setTheme(t, false);
        if (l == null) v.startReading(); else v.setLibrary(l);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
    }

    /** The same after the battery died: nothing could be saved on the way out. */
    static void cut(Theme t, PlayerHost h, Library l) {
        java.util.Map<String, String> disk = new java.util.HashMap<String, String>(h.prefs);
        v.release();
        h.prefs.clear();
        h.prefs.putAll(disk);
        restart(t, h, l);
    }

    /** What is loaded, e.g. "crawl/3.mp3, 3 of 5, 95000 paused". Paused also means that the page is told so. */
    static String loaded(PlayerHost h) {
        Playback pb = v.playback();
        boolean page = h.player.command().contains("&p=1&");
        if (page != pb.playing()) return "the page and the launcher disagree";
        if (!pb.hasSong()) return "nothing";
        return pb.current().source + ", " + (pb.index() + 1) + " of " + pb.size() + ", " + pb.positionMs() + (page ? " playing" : " paused");
    }

    static void loaded(PlayerHost h, String want, String what) {
        String got = loaded(h);
        check(got.equals(want), what + (got.equals(want) ? "" : " (want " + want + ", got " + got + ")"));
    }

    /** The sources in the order they play, read from what Session saves. */
    static List<String> playOrder() {
        String[] lines = v.playback().queueText().split("\n", -1), head = lines[0].split(" ");
        List<String> l = new ArrayList<String>();
        for (int i = 1; i < lines.length; i++) l.add(lines[head.length == 1 ? i : Integer.parseInt(head[i]) + 1]);
        return l;
    }

    /** "crawl/12.mp3" is song 12. */
    static int number(String source) { return Integer.parseInt(source.substring(6, source.length() - 4)); }

    /** Now Playing, which is on top, and the main menu with its Now Playing row selected: pixels, at rest. */
    static int[][] nowPlaying() {
        int[][] two = new int[2][];
        v.settleForPreview();
        two[0] = body();
        snap("Now Playing, a paused song");
        v.back();
        v.settleForPreview();
        two[1] = body();
        snap("Main menu, a paused song");
        return two;
    }

    static void restarts(Theme t) {
        resumesPaused(t);
        resumesShuffled(t);
        resumesWithSongsGone(t);
        resumesOddQueue(t);
        resumesUnreadable(t);
        resumesFromGarbage(t);
        resumesAfterReset(t);
        resumesLater(t);
        resumeWaits(t);
        resumeWrites(t);
    }

    /** The song, the place and the queue are back, silent; Play goes on from there. Also when the power just went. */
    static void resumesPaused(Theme t) {
        Library l = music(5);
        PlayerHost h = new PlayerHost(l);
        restart(t, h, l);
        loaded(h, "nothing", "a player that never played anything starts with nothing loaded");
        v.playback().play(l.albums.get(0).songs, 2);
        h.at(95000);
        press("Now Playing");
        v.playPause();
        int[][] before = nowPlaying();
        v.playPause();
        h.writes = h.queueWrites = 0;
        restart(t, h, music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 95000 paused", "a restart in the middle of a song: same song, same place, paused");
        check(v.playback().durationMs() == 200000, "with its length");
        check(h.writes == 0 && h.queueWrites == 0, "the pause had saved it all: the restart writes nothing, on the way out or in");
        check(home(v.top()) && v.toastForPreview() == null, "on the main menu, with nothing said");
        press("Now Playing");
        int[][] after = nowPlaying();
        check(java.util.Arrays.equals(before[0], after[0]), "Now Playing looks as it did when the song was paused");
        check(java.util.Arrays.equals(before[1], after[1]) && !java.util.Arrays.equals(before[0], before[1]), "and so does its row in the main menu");
        View.advance(10L * Session.EVERY_MS);
        loaded(h, "crawl/3.mp3, 3 of 5, 95000 paused", "it does not start by itself later either");
        v.playPause();
        loaded(h, "crawl/3.mp3, 3 of 5, 95000 playing", "Play goes on from there");
        v.next();
        loaded(h, "crawl/4.mp3, 4 of 5, 0 playing", "and Next goes to the song that followed");

        cut(t, h, music(5));
        loaded(h, "crawl/4.mp3, 4 of 5, 0 paused", "no goodbye: a new song was saved when it started");
        v.playPause();
        h.at(29000);
        View.advance(Session.EVERY_MS);
        h.at(41000);
        cut(t, h, music(5));
        loaded(h, "crawl/4.mp3, 4 of 5, 29000 paused", "no goodbye while playing: back at the last half minute");
        v.playPause();
        h.at(52000);
        v.playPause();
        cut(t, h, music(5));
        loaded(h, "crawl/4.mp3, 4 of 5, 52000 paused", "no goodbye after a pause: the place of the pause");
        v.playPause();
        h.at(63000);
        v.paused();
        cut(t, h, music(5));
        loaded(h, "crawl/4.mp3, 4 of 5, 63000 paused", "no goodbye after the screen went off: the place it had then");
        v.playback().seekBy(5000);
        View.advance(Session.EVERY_MS);
        cut(t, h, music(5));
        loaded(h, "crawl/4.mp3, 4 of 5, 68000 paused", "a scrub while paused is saved half a minute later");

        v.playback().play(v.lib().albums.get(0).songs, 4);
        h.end();
        cut(t, h, music(5));
        loaded(h, "crawl/1.mp3, 1 of 5, 0 paused", "the end of the queue: back at its top, as it was left");

        v.playback().play(v.lib().audiobooks, 0);
        h.at(5 * 3600000);
        restart(t, h, music(5));
        loaded(h, "crawl/book.mp3, 1 of 1, 18000000 paused", "an audiobook, five hours in");

        // the file does not open: no toast and no skip until somebody presses Play
        v.playback().play(v.lib().albums.get(0).songs, 1);
        h.at(70000);
        restart(t, h, music(5));
        h.refuse();
        loaded(h, "crawl/2.mp3, 2 of 5, 70000 paused", "a file that cannot be read at the start: the song and the place stay");
        check(v.toastForPreview() == null, "and nothing is said about it");
        v.playPause();
        h.refuse();
        check("Cannot play Song 02".equals(v.toastForPreview()), "Play on it: the toast");
        loaded(h, "crawl/3.mp3, 3 of 5, 0 playing", "and the next song");

        // a host without a player: the soundless clock starts where the song was
        v.release();
        Recorder bare = new Recorder();
        for (int run = 0; run < 2; run++) {
            v = new ClassicView(null);
            v.setHost(bare);
            v.setLibrary(music(5));
            if (run == 0) { v.playback().play(v.lib().albums.get(0).songs, 1); View.advance(95000); }
            else View.advance(500000);
            Playback pb = v.playback();
            check(pb.index() == 1 && pb.positionMs() == 95000 && pb.playing() == (run == 0), "no player: run " + (run + 1) + " is 95 s into the second song");
            v.release();
        }
    }

    /** With Shuffle on the songs still to come are the same ones, in the same order. */
    static void resumesShuffled(Theme t) {
        Library l = music(40);
        PlayerHost h = new PlayerHost(l);
        for (String mode : new String[]{"songs", "albums"}) {
            restart(t, h, l);
            v.setPref("shuffle", mode);
            v.playback().play(l.albums.get(0).songs, 7);
            v.next(); v.next(); v.next();
            List<String> order = playOrder();
            String now = loaded(h);
            restart(t, h, music(40));
            loaded(h, now.replace("playing", "paused"), "Shuffle " + mode + ": the same song, and the same n OF m");
            check(playOrder().equals(order) && v.playback().index() == 3, "Shuffle " + mode + ": the order is not shuffled again");
            List<String> walked = new ArrayList<String>(order.subList(0, 3));
            for (int i = 3; i < 40; i++) { walked.add(v.playback().current().source); v.next(); }
            check(walked.equals(order), "Shuffle " + mode + ": Next goes through the songs that were still to come");
        }

        v.setPref("shuffle", "songs");
        v.playback().play(v.lib().albums.get(0).songs, 7);
        v.next();
        String source = v.playback().current().source;
        h.at(30000);
        restart(t, h, music(40));
        v.setPref("shuffle", "off");
        int listed = number(source);
        loaded(h, source + ", " + listed + " of 40, 30000 paused", "Shuffle off after a restart: the queue as it was listed");

        v.setPref("shuffle", "songs");
        restart(t, h, null);
        v.setPref("shuffle", "off");
        v.setLibrary(music(40));
        loaded(h, source + ", " + listed + " of 40, 30000 paused", "Shuffle changed before the music was read: the queue follows the setting");

        v.playback().shuffleAll();
        v.next();
        List<String> order = playOrder();
        restart(t, h, music(40));
        check(playOrder().equals(order) && v.playback().index() == 1, "Shuffle Songs: its own order is back too");

        // the order also changes without a new queue: music read again, and a new round with Repeat All
        v.setPref("shuffle", "songs");
        v.playback().play(v.lib().albums.get(0).songs, 7);
        v.next(); v.next();
        order = playOrder();
        int behind = number(order.get(0)), ahead = number(order.get(9));
        v.setLibrary(music(40, behind, ahead));
        order.remove(9); order.remove(0);
        check(playOrder().equals(order) && v.playback().index() == 1, "music read again: the songs that are left keep their order");
        v.setLibrary(music(41, behind, ahead));
        check(playOrder().equals(order) && v.playback().index() == 1, "a new file does not shuffle them again either");
        restart(t, h, music(40));
        check(playOrder().equals(order), "then a restart: still that order");
        v.setPref("repeat", "all");
        for (int i = v.playback().index(); i < 38; i++) v.next();
        order = playOrder();
        loaded(h, order.get(0) + ", 1 of 38, 0 paused", "Repeat All: a new round has begun");
        restart(t, h, music(40));
        check(playOrder().equals(order), "a new round, then a restart: the order of the new round");
    }

    /** Files that went while the player was off. */
    static void resumesWithSongsGone(Theme t) {
        Library l = music(6);
        PlayerHost h = new PlayerHost(l);
        restart(t, h, l);
        v.playback().play(l.albums.get(0).songs, 3);
        h.at(80000);
        restart(t, h, music(6, 2, 6));
        loaded(h, "crawl/4.mp3, 3 of 4, 80000 paused", "two other songs are gone: the queue closes up around the one that was loaded");
        v.playPause();
        restart(t, h, music(6));
        loaded(h, "crawl/4.mp3, 3 of 4, 80000 paused", "and once it has played, it stays that way");

        v.setPref("shuffle", "songs");
        v.playback().play(v.lib().albums.get(0).songs, 0);
        v.next(); v.next();
        List<String> order = playOrder();
        int before = number(order.get(0)), after = number(order.get(4));
        restart(t, h, music(6, before, after));
        order.remove(4); order.remove(0);
        check(playOrder().equals(order), "shuffled: the songs that are left keep their order");
        loaded(h, order.get(1) + ", 2 of 4, 0 paused", "and the count follows");

        v.setPref("shuffle", "off");
        restart(t, h, music(6));
        v.playback().play(v.lib().albums.get(0).songs, 3);
        h.at(80000);
        restart(t, h, music(6, 4));
        loaded(h, "nothing", "the song that was loaded is gone: nothing is loaded in its place");
        restart(t, h, music(6));
        loaded(h, "crawl/4.mp3, 4 of 6, 80000 paused", "but it was not forgotten: it is back when the file is");
    }

    /** A song that is queued twice, and one whose name has a line break: only that one cannot be kept. */
    static void resumesOddQueue(Theme t) {
        Library[] l = {music(5), music(5)};
        for (Library one : l) one.albums.get(0).songs.get(3).source = "crawl/line\nbreak.mp3";
        PlayerHost h = new PlayerHost(l[0]);
        restart(t, h, l[0]);
        List<Library.Song> songs = l[0].albums.get(0).songs, queue = new ArrayList<Library.Song>();
        for (int i : new int[]{3, 0, 1, 0, 2}) queue.add(songs.get(i));
        v.playback().play(queue, 3);
        h.at(40000);
        restart(t, h, l[1]);
        loaded(h, "crawl/1.mp3, 3 of 4, 40000 paused", "a queue with the same song twice: back on the second one");
        check(playOrder().equals(java.util.Arrays.asList("crawl/1.mp3", "crawl/2.mp3", "crawl/1.mp3", "crawl/3.mp3")),
                "both are kept, and only the song with a line break in its name is gone");
    }

    /** A file that cannot be read when it should play, say because the storage is away: the place survives it. */
    static void resumesUnreadable(Theme t) {
        PlayerHost h = new PlayerHost(music(5));
        restart(t, h, music(5));
        v.playback().play(v.lib().audiobooks, 0);
        h.at(5 * 3600000);
        String book = "crawl/book.mp3, 1 of 1, 18000000 paused";
        restart(t, h, music(5));
        v.playPause();
        h.refuse();
        loaded(h, book, "an audiobook that cannot be read when Play is pressed: it stays, at its place");
        restart(t, h, music(5));
        loaded(h, book, "and is there after a restart");
        v.playPause();
        h.at(5 * 3600000);
        h.refuse();
        loaded(h, book, "the same when it breaks off while it plays");
        int g = h.load();
        v.playPause();
        check(h.load() != g && h.player.command().contains("&s=18000000&"), "Play has the page open the file again, at that place");
        cut(t, h, music(5));
        loaded(h, book, "and nothing was lost when the power goes");

        v.playback().play(v.lib().albums.get(0).songs, 1);
        h.at(70000);
        restart(t, h, music(5));
        v.playPause();
        h.refuse(); h.refuse(); h.refuse();
        loaded(h, "crawl/4.mp3, 4 of 5, 0 paused", "three songs that cannot be read");
        View.advance(2L * Session.EVERY_MS);
        v.paused();
        restart(t, h, music(5));
        loaded(h, "crawl/2.mp3, 2 of 5, 70000 paused", "none of them takes the place of the one that could");
        v.playPause();
        h.refuse();
        h.at(3000);
        View.advance(Session.EVERY_MS);
        cut(t, h, music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 3000 paused", "a song that plays after a bad one does");
    }

    /** Saved text that is damaged: the player starts, silent, and works. */
    static void resumesFromGarbage(Theme t) {
        PlayerHost h = new PlayerHost(music(5));
        // a fixed text, not one the shuffle just made: a failure can then be played again
        String hash = String.valueOf("crawl/3.mp3".hashCode()), at = "0 95000 " + hash;
        String songs = "\ncrawl/1.mp3\ncrawl/2.mp3\ncrawl/3.mp3\ncrawl/4.mp3\ncrawl/5.mp3", queue = "songs 2 0 4 1 3" + songs;
        h.prefs.put("shuffle", "songs");
        h.prefs.put(Session.QUEUE, queue);
        h.prefs.put(Session.AT, at);
        restart(t, h, music(5));
        loaded(h, "crawl/3.mp3, 1 of 5, 95000 paused", "the saved text, whole");
        check(v.playback().queueText().equals(queue), "is what would be saved again");
        v.release();
        String[][] bad = {{queue, ""}, {"", at}, {queue, "x"}, {queue, " "}, {queue, "0 95000"}, {queue, "-1 0 " + hash}, {queue, "5 0 " + hash},
                {queue, "0 95000 1"}, {queue, "0 99999999999 " + hash}, {queue, at + " 1"}, {"off", at}, {"\n", at}, {"\n\n\n\n\n", at}, {" " + songs, at},
                {"loud" + songs, at}, {"songs 2 1" + songs, at}, {"songs 2 2 2 2 2" + songs, at}, {"songs 2 0 1 3 5" + songs, at},
                {"songs 2 0 1 3 -4" + songs, at}, {"songs 2 a b c d" + songs, at}, {queue.replace("crawl", "other"), at}};
        int wrong = 0;
        String first = "";                               // the first text that went wrong
        for (String[] b : bad) {
            h.prefs.put(Session.QUEUE, b[0]);
            h.prefs.put(Session.AT, b[1]);
            restart(t, h, music(5));
            if (!loaded(h).equals("nothing") && wrong++ == 0) first = quoted(b);
            v.release();
        }
        check(wrong == 0, "damaged saved text: nothing is loaded (" + wrong + " of " + bad.length + " wrong" + first + ")");

        h.prefs.put(Session.QUEUE, queue);
        h.prefs.put(Session.AT, "0 -95000 " + hash);
        restart(t, h, music(5));
        loaded(h, "crawl/3.mp3, 1 of 5, 0 paused", "a place before the start of the song is its start");
        v.release();

        // any character changed, taken out or doubled: whatever comes of it, nothing throws and nothing sounds
        java.util.Random dice = new java.util.Random(17);
        wrong = 0;
        int back = 0;
        for (int i = 0; i < 400; i++) {
            String[] text = {queue, at};
            StringBuilder b = new StringBuilder(text[i % 2]);
            for (int k = dice.nextInt(3); k >= 0 && b.length() > 0; k--) {
                int p = dice.nextInt(b.length());
                switch (dice.nextInt(3)) {
                    case 0: b.setCharAt(p, " \n-0129x".charAt(dice.nextInt(8))); break;
                    case 1: b.deleteCharAt(p); break;
                    default: b.insert(p, b.charAt(p));
                }
            }
            text[i % 2] = b.toString();
            h.prefs.put(Session.QUEUE, text[0]);
            h.prefs.put(Session.AT, text[1]);
            try {
                restart(t, h, music(5));
                draw();
                String got = loaded(h);
                if (!got.equals("nothing")) back++;
                boolean ok = got.equals("nothing") || got.endsWith(" paused");
                v.playPause(); v.next(); v.previous(); draw();
                if ((!ok || !v.playback().hasSong()) && wrong++ == 0) first = quoted(text);
            } catch (RuntimeException e) {
                if (wrong++ == 0) first = quoted(text) + ": " + e;
            }
            release("damaged text");                     // before the next text is put in: it saves on the way out
        }
        check(wrong == 0, "400 random damages: the player starts silent and Play works (" + wrong + " wrong" + first + ")");
        check(back > 0 && back < 400, "some of them still bring a song back, some do not (" + back + ")");
    }

    /** ", first: ..." with the two saved texts on one line. */
    static String quoted(String[] text) { return ", first: \"" + (text[0] + "\" and \"" + text[1]).replace("\n", "\\n") + "\""; }

    /** Reset Settings: what is playing is not a setting, so it is still there after a restart. */
    static void resumesAfterReset(Theme t) {
        PlayerHost h = new PlayerHost(music(5));
        restart(t, h, music(5));
        v.playback().play(v.lib().albums.get(0).songs, 2);
        h.at(20000);
        reset();
        check(!h.prefs.containsKey("volume"), "Reset Settings: the settings are gone");
        loaded(h, "crawl/3.mp3, 3 of 5, 20000 playing", "but the music plays on");
        h.at(50000);
        View.advance(Session.EVERY_MS);
        cut(t, h, music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 50000 paused", "and is kept as before");
        reset();
        loaded(h, "crawl/3.mp3, 3 of 5, 50000 paused", "a reset before Play is pressed: the song stays loaded");
        cut(t, h, music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 50000 paused", "and is there at the next start");

        v.setPref("shuffle", "songs");
        v.next(); v.next();
        String source = v.playback().current().source;
        reset();
        cut(t, h, music(5));
        loaded(h, source + ", " + number(source) + " of 5, 0 paused", "Shuffle goes back to off with the reset, and the queue with it");
    }

    /** Settings > Reset Settings > Reset. */
    static void reset() {
        v.setPref("volume", "35");
        press("Settings"); press("Reset Settings");
        v.wheel(+1); v.select(); draw();
    }

    /** The music index can be read while it is being built: what is missing from it now may be there a moment later. */
    static void resumesLater(Theme t) {
        PlayerHost h = new PlayerHost(music(40));
        restart(t, h, music(40));
        v.playback().play(v.lib().albums.get(0).songs, 30);
        h.at(95000);
        String whole = "crawl/31.mp3, 31 of 40, 95000 paused";
        restart(t, h, music(10));
        loaded(h, "nothing", "a start with ten of forty songs, and not the one that was loaded: nothing yet");
        v.setLibrary(music(40));
        loaded(h, whole, "then the rest arrives, and it is back");

        restart(t, h, music(40, 1, 2, 3, 40));
        loaded(h, "crawl/31.mp3, 28 of 36, 95000 paused", "a start with a part of the songs: what there is of the queue");
        View.advance(2L * Session.EVERY_MS);
        int g = h.load();
        v.setLibrary(music(40));
        loaded(h, whole, "the rest arrives: the whole queue is back");
        check(h.load() == g, "and the song itself was not loaded a second time");
        restart(t, h, music(40, 1, 2, 3, 40));
        restart(t, h, music(40));
        loaded(h, whole, "a queue that was cut short at a start is not saved that way");

        // the index is emptied and built again while a book is loaded, then while one plays
        v.playback().play(v.lib().audiobooks, 0);
        h.at(5 * 3600000);
        v.playPause();
        String book = "crawl/book.mp3, 1 of 1, 18000000 paused";
        v.setLibrary(new Library(null, null, false));
        loaded(h, "nothing", "all the music goes: nothing is loaded");
        v.setLibrary(music(40));
        loaded(h, book, "it comes back, and the book with it, at its place");
        v.playPause();
        h.at(5 * 3600000 + 9000);
        v.setLibrary(new Library(null, null, false));
        restart(t, h, music(40));
        loaded(h, book.replace("18000000", "18009000"), "a book that was playing: back at the next start, at its last second");

        // a song that is played after the queue was emptied is saved every half minute, by one timer
        v.playPause();
        View.advance(Session.EVERY_MS / 3);
        v.setLibrary(new Library(null, null, false));
        v.setLibrary(music(40));
        v.playback().play(v.lib().albums.get(0).songs, 1);
        h.writes = 0;
        for (int s = 1; s <= 59; s++) { h.at(s * 1000); View.advance(1000); }
        check(h.writes == 1, "a new song after an emptied queue: one write in 59 seconds (" + h.writes + ")");
        cut(t, h, music(40));
        loaded(h, "crawl/2.mp3, 2 of 40, 30000 paused", "and that one is what the next start finds");
    }

    /** Only real music brings the session back, and never over something else. */
    static void resumeWaits(Theme t) {
        Library l = music(5);
        PlayerHost h = new PlayerHost(l);
        restart(t, h, l);
        v.playback().play(l.albums.get(0).songs, 2);
        h.at(95000);

        restart(t, h, null);
        loaded(h, "nothing", "while the music is being read, nothing is loaded");
        v.playPause();
        v.setLibrary(music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 95000 paused", "it is there with the music");

        restart(t, h, null);
        v.doneReading();
        loaded(h, "nothing", "the demo library does not bring it up");
        v.playPause();
        check(v.playback().playing() && v.playback().silent(), "a demo song plays instead");
        View.advance(2L * Session.EVERY_MS);
        v.setLibrary(music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 95000 paused", "a demo song is not kept in its place: the real music arrives and it is back");

        v.setLibrary(music(5));
        loaded(h, "crawl/3.mp3, 3 of 5, 95000 paused", "music read again: it stays loaded");
        v.playback().play(v.lib().albums.get(0).songs, 0);
        h.at(7000);
        v.setLibrary(music(5));
        loaded(h, "crawl/1.mp3, 1 of 5, 7000 playing", "music read again after something else was started: that goes on");
        restart(t, h, music(5));
        loaded(h, "crawl/1.mp3, 1 of 5, 7000 paused", "and that is what the next start finds");
    }

    /** How often the saved session is written: flash memory wears, and a write must never come from a redraw. */
    static void resumeWrites(Theme t) {
        Library l = music(5);
        PlayerHost h = new PlayerHost(l);
        restart(t, h, l);
        press("Now Playing");
        v.playback().play(l.albums.get(0).songs, 0);
        check(h.writes == 1 && h.queueWrites == 1, "a new queue: one write of the queue, one of the place");
        h.writes = h.queueWrites = 0;
        for (int s = 1; s <= 60; s++) { h.at(s * 1000); draw(); View.advance(1000); }
        check(h.writes == 2 && h.queueWrites == 0, "a minute of playing: two writes of the place, none of the queue (" + h.writes + ", " + h.queueWrites + ")");
        for (int i = 0; i < 300; i++) draw();
        turn(+1, 5, 20);
        check(h.writes == 2 && h.queueWrites == 0, "300 redraws and the volume: none");
        v.next();
        check(h.writes == 3 && h.queueWrites == 0, "the next song: one of the place, none of the queue");
        v.playPause();
        h.writes = 0;
        for (int s = 1; s <= 600; s++) { draw(); View.advance(1000); }
        check(h.writes == 0 && h.queueWrites == 0, "ten minutes paused: none");
        v.select();
        turn(+1, 20, 200);
        check(h.writes == 0, "twenty clicks of a scrub: none yet");
        View.advance(Session.EVERY_MS);
        check(h.writes == 1 && h.queueWrites == 0, "then one for all of them");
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

    /** Every text the screen shows now, one after the other. Spaced text (titles, small labels) comes letter by letter. */
    static String said() {
        final StringBuilder b = new StringBuilder();
        Graphics2D g = img.createGraphics();
        v.onDraw(new Canvas(g, img.getWidth(), img.getHeight()) {
            public void drawText(String s, float x, float y, android.graphics.Paint p) {
                b.append(s.length() > 1 ? "|" + s + "|" : s);
                super.drawText(s, x, y, p);
            }
        });
        g.dispose();
        return b.toString();
    }

    static void says(String text, String what) {
        String got = said();
        check(got.contains(text), what + (got.contains(text) ? "" : " (no \"" + text + "\" in " + got + ")"));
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
        final FakeVideo video = new FakeVideo(prefs);
        public VideoPlayer video() { return video; }
        public Tuner tuner() { return null; }
        public void setBrightness(int percent) { brightness = percent; }
        public void setKeepScreenOn(boolean on) { keepOn = on; }
        public void click() { clicks++; }

        // Reading runs straight away, unless it is held back: then answer() lets one piece of it happen at a time.
        File[] movies = {};                              // null = the storage is not ready
        boolean holding;
        final List<Runnable[]> held = new ArrayList<Runnable[]>();
        int looks;                                       // for movies
        public File[] movieFolders() { looks++; return movies; }
        public void background(Runnable work, Runnable then) {
            if (holding) held.add(new Runnable[]{ work, then }); else { work.run(); then.run(); }
        }
        void answer() {
            Runnable[] next = held.remove(0);
            next[0].run();
            next[1].run();
        }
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
        check(v.th() == t && host.brightness == 100 && !host.keepOn, "a fresh player: the saved look, full brightness, the screen may go off by itself");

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
        check("30".equals(v.pref("backlight")), "a fresh player: the screen goes off after 30 seconds");
        v.wheel(+1); v.select(); draw();
        check("60".equals(v.pref("backlight")) && host.keepOn, "Backlight 60 Seconds: kept on until it dims, the system alone would wait 30");
        v.wheel(-1); v.wheel(-1); v.select(); draw();
        check("10".equals(v.pref("backlight")) && !host.keepOn, "Backlight 10 Seconds: the screen is not kept on");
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

    static final int TEN_HOURS = 36000000;

    /** Loads queue[index] and starts a new scrub on Now Playing, which is on top. */
    static void scrub(List<Library.Song> queue, int index) {
        v.playback().play(queue, index);
        ClassicView.stepClockForPreview(NowPlayingScreen.SCRUB_MS);      // the scrub before is over
        v.select();
    }

    /**
     * The wheel while scrubbing: 5 seconds per slow click, and a fast turn speeds up until ten hours are crossed in
     * under a hundred clicks. A short track and one with no known length stay at 5 seconds, and so does the volume at
     * its own step. The songs run on the emulator's player with no page behind it: they only move when the wheel does.
     */
    static void longTracks(Theme t) {
        final long slow = 200, fast = 20;
        final int five = NowPlayingScreen.SCRUB_STEP_MS, run = ListScreen.ACCEL_RUN, top = TEN_HOURS / ListScreen.ACCEL_CROSS;
        if (v != null) v.release();
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        int[] lengths = {TEN_HOURS, TEN_HOURS, ListScreen.ACCEL_CROSS * five, 0};
        for (int i = 0; i < lengths.length; i++) {
            Library.Song s = a.add("Track " + (i + 1));
            s.source = "crawl/" + i + ".mp3";
            s.lengthMs = lengths[i];
        }
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        Library l = Library.of(albums);
        v = new ClassicView(null);
        v.setHost(new PlayerHost(l));
        v.setTheme(t, false);
        v.setLibrary(l);
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        ClassicView.stepClockForPreview(0);
        Playback pb = v.playback();
        pb.play(a.songs, 0);
        press("Now Playing");
        check(v.top() instanceof NowPlayingScreen && pb.durationMs() == TEN_HOURS, "a track of ten hours is on Now Playing");

        // slow, both ways
        scrub(a.songs, 0);
        turn(+1, 20, slow);
        check(pb.positionMs() == 20 * five, "ten hours: twenty slow clicks are 5 seconds each");
        turn(-1, 20, slow);
        check(pb.positionMs() == 0, "and as much back");

        // fast: the step doubles every ACCEL_RUN clicks, up to its top, and stays there to the end of the track
        int clicks = 0, wrong = 0, reached = 0;
        int stop = TEN_HOURS - NowPlayingScreen.SCRUB_END_MS;
        while (pb.positionMs() < stop && clicks < 500) {
            int at = pb.positionMs(), want = Math.min(top, five << Math.min(clicks / run, 16));
            turn(+1, 1, fast);
            clicks++;
            if (pb.positionMs() != Math.min(stop, at + want)) wrong++;
            if (want == top) reached++;
            if (clicks == 60) { draw(); snap("Now Playing, a fast scrub through ten hours"); }
        }
        check(wrong == 0, "a fast turn: 5 seconds for " + run + " clicks, then twice that, up to the top speed (" + wrong + " clicks off)");
        check(reached > 1 && clicks < 100, "it crosses ten hours in under 100 clicks (took " + clicks + ", " + reached + " at top speed)");
        turn(+1, 20, fast); draw();
        check(pb.positionMs() == stop && pb.index() == 0, "and stops half a minute before the end, however long the wheel turns on");
        turn(+1, 2, slow);
        check(pb.positionMs() == stop + 2 * five, "slow clicks go on from there");
        turn(+1, 2 * run, fast);
        check(pb.positionMs() == stop + 2 * five, "a fast turn there goes no further, and never jumps back");
        turn(+1, 1, slow); turn(+1, 2 * run, fast);
        check(pb.positionMs() == stop + 3 * five, "nor does another one after a pause, but for its first click");
        turn(+1, 6, slow); draw();
        check(pb.positionMs() == TEN_HOURS - 1000 && pb.index() == 0, "and stop one second before it, on the same track");

        // the other way, and slowing down
        int at = pb.positionMs();
        turn(-1, 1, fast);
        check(pb.positionMs() == at - five, "the first click the other way is 5 seconds");
        turn(-1, 5 * run, fast);
        check(pb.positionMs() < at - five - 5 * run * five, "a fast turn back speeds up too");
        at = pb.positionMs();
        turn(-1, 1, slow);
        check(pb.positionMs() == at - five, "the turn slows down: 5 seconds again at once");
        turn(-1, 100, fast);
        check(pb.positionMs() == 0, "the start of the track stops it");

        // a new scrub, also one after leaving the screen, and a new track: each begins with a slow turn
        turn(+1, 3 * run, fast);
        v.select(); v.select();
        at = pb.positionMs();
        turn(+1, 1, fast);
        check(pb.positionMs() == at + five, "a new scrub begins at 5 seconds, however fast the wheel still turns");
        turn(+1, 3 * run, fast);
        v.back();
        press("Now Playing");
        v.select();
        at = pb.positionMs();
        turn(+1, 1, fast);
        check(pb.positionMs() == at + five, "so does one after leaving the screen");
        turn(+1, 3 * run, fast);
        v.next();
        turn(+1, 1, fast);
        check(pb.index() == 1 && pb.positionMs() == five, "and the next track, when it comes in the middle of a turn");

        // tracks that never speed up
        scrub(a.songs, 2);
        turn(+1, ListScreen.ACCEL_CROSS - 1, fast);
        check(pb.positionMs() == (ListScreen.ACCEL_CROSS - 1) * five, "4 minutes: 5 seconds per click however fast");
        scrub(a.songs, 3);
        turn(+1, 5 * run, fast); draw();
        check(pb.durationMs() == 0 && pb.positionMs() == 5 * run * five, "a track of unknown length: the same");

        // the volume: one step per click, and the scrub after it begins at 5 seconds
        pb.play(a.songs, 0);
        ClassicView.stepClockForPreview(NowPlayingScreen.SCRUB_MS);
        v.setPref("volume", "10");
        turn(+1, 2 * run, fast);
        check(pb.volumePercent() == 10 + 2 * run * Playback.VOLUME_STEP && pb.positionMs() == 0, "the volume does not speed up in a long track");
        v.select();
        turn(+1, run, fast);
        check(pb.positionMs() == run * five, "and turning it fast does not speed up the scrub that follows");
        v.holdMenu();
    }

    /** The emulator draws the letters Segoe UI lacks from another font: two of them used to be the same empty box. */
    static void glyphs() {
        String[][] scripts = { {java.awt.Font.SANS_SERIF, "日", "本"}, {"Malgun Gothic", "한", "글"} };
        for (String[] s : scripts) {
            if (new java.awt.Font(s[0], 0, 12).canDisplayUpTo(s[1] + s[2]) >= 0) System.out.println("no font for " + s[0] + " letters on this PC: not checked");
            else check(!java.util.Arrays.equals(ink(s[1]), ink(s[2])), "two letters of another script are not the same box (" + s[0] + ")");
        }
        Paint p = new Paint();
        p.setTextSize(20);
        float parts = p.measureText("Live ") + p.measureText("日本") + p.measureText(" 2026");
        check(Math.abs(p.measureText("Live 日本 2026") - parts) < 1, "a title in two fonts is as wide as its parts");
    }

    private static int[] ink(String s) {
        BufferedImage b = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        Paint p = new Paint();
        p.setTextSize(24);
        new Canvas(g, 40, 40).drawText(s, 4, 30, p);
        g.dispose();
        return b.getRGB(0, 0, 40, 40, null, 0, 40);
    }

    /** A long artist name in the title bar uses the whole bar, up to the play mark, and never touches it. */
    static void longTitle(Theme t) {
        fresh(t);
        String name = "The Very Long Orchestra of the Second Conservatory of Somewhere";
        v.playback().play(v.lib().allSongs(), 0);
        MusicScreens.ArtistAlbums s = new MusicScreens.ArtistAlbums(v, name);
        check(name.equals(s.title), "an artist's screen keeps the whole name, the title bar cuts it");
        v.push(s);
        v.settleForPreview();
        draw();
        int[] px = pixels();
        int last = 0, mark = 443 - 17;                   // where the play mark starts, left of the battery
        for (int y = 0; y < (int) Theme.TITLE_H; y++)
            for (int x = 0; x < mark; x++) if (px[y * ClassicView.REF_W + x] != px[0]) last = Math.max(last, x);
        check(v.playback().hasSong() && last > 380 && last < mark - 8, "a long title runs up to the play mark and stops before it (last ink at " + last + ")");
        snap("A long artist name in the title bar");
        v.holdMenu();
    }

    /** Library.bySource(): what On-The-Go and the queue are found by after the music is read again. */
    static void sources() {
        Library.Album a = new Library.Album("Crawl", "Nav", "2026");
        Library.Song second = a.add("B Song"), first = a.add("A Song"), bare = a.add("No File");
        second.source = first.source = "crawl/same.mp3";
        List<Library.Album> albums = new ArrayList<Library.Album>();
        albums.add(a);
        List<Library.Song> books = new ArrayList<Library.Song>();
        Library l = new Library(albums, books, false);
        Library.Song late = a.add("Late Song"), copy = new Library.Song("Copy", null), book = new Library.Song("Book", null);
        late.source = copy.source = "crawl/late.mp3";
        book.source = "crawl/book.mp3";
        books.add(copy); books.add(book);
        check(l.bySource("crawl/same.mp3") == first, "two songs with one source: the first in A-Z order is found");
        check(l.bySource("crawl/late.mp3") == late && l.bySource("crawl/book.mp3") == book,
                "songs and audiobooks added before the first lookup are found, a song before an audiobook");
        check(bare.source == null && l.bySource(null) == null && l.bySource("crawl/none.mp3") == null, "no source, or one that is gone, finds nothing");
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

        // the keys of a headset or a remote are buttons too: the song that plays goes on, at the same volume
        Playback pb = v.playback();
        int song = pb.index(), loud = pb.volumePercent();
        v.stop(); draw();
        check(pb.playing(), "Stop does nothing under Screen Lock");
        v.volumeKey(+1); v.volumeKey(-1); v.volumeKey(-1); draw();
        check(pb.volumePercent() == loud, "nor do the volume keys");
        v.playPause(); v.next(); draw();
        check(pb.playing() && pb.index() == song && v.top() == lock, "nor Play and Next");
        v.hold(); draw();
        check(v.top() != lock && v.depth() == 2, "holding the centre still unlocks");
        v.volumeKey(-1); draw();
        check(pb.volumePercent() == loud - Playback.VOLUME_STEP, "unlocked, the volume keys work again");
        v.volumeKey(+1); draw();
        check(pb.volumePercent() == loud, "both ways");
        v.stop(); draw();
        check(!pb.playing() && pb.hasSong(), "and Stop pauses the song");
        v.stop(); draw();
        check(!pb.playing(), "a second Stop does not start it again");
        v.playPause(); draw();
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
