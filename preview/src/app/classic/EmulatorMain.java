package app.classic;

import android.graphics.Canvas;
import android.view.View;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Browser emulator for the launcher. Runs the real ClassicView (compiled against preview/shim) on a desktop
 * "UI thread" and serves it on http://127.0.0.1:8794/ :
 *   GET /            the page with the device and its click wheel (preview/web/emulator.html)
 *   GET /frame       a PNG of the screen, or 204 when the page already has it (?have=<X-Frame of the picture it
 *                    shows>, ?force=1, ?scale=1|2)
 *   GET /key?k=...   up, down, select, hold, back, holdmenu, play, next, prev, pause, resume, reboot
 *   GET /audio/<n>   file number n of the scanned library (byte ranges, so the browser can seek)
 *   GET /report?...  the page's audio element: where it is, how long the song is, whether it ended
 *   GET /video/<n>   movie number n, while it is the open one
 *   GET /film?...    the page's video element, as /report
 * Settings are kept in prefs.properties under -Dclassic.home (.emulator), the stand-in for SharedPreferences.
 *
 * Sound: the page plays the real files in one audio element. The replies to /frame, /key and /report all carry
 * the current order in the X-Audio header (see command()); WebPlayer is the Player behind it. With the demo
 * library there is no player and songs run on the view's silent clock.
 * Movies: the same, with a video element behind the canvas, the X-Video header (see film()) and WebVideo. While a movie
 * shows, the picture of the screen is see-through where the movie is.
 *
 * Several pages can be open at once (two tabs): each says who it is (?pg=) and which picture it has, so every one
 * of them gets every picture, and only one of them, the owner, makes the sound (see seen()).
 */
public class EmulatorMain {
    static final int W = ClassicView.REF_W, H = ClassicView.REF_H;
    static final long ID = System.currentTimeMillis();   // names this run: a page left open notices the restart
    static File root, prefsFile;
    static final Properties prefs = new Properties();
    static ClassicView view;
    static final int OWNER_GONE_MS = 3000;           // a hidden tab still asks about once a second: well above that
    static Library library;                          // scanned once at start
    static WebPlayer player;                         // null with the demo library
    static final WebVideo video = new WebVideo();
    static File movies;                              // the folder with movies, null = none

    // read and written on the UI thread only
    static int brightness = 100, clicks, rev;
    static String lastOrder = "", lastFilm = "";
    static int filmRev;
    static int frameNo;                              // number of the picture the screen shows now (X-Frame)
    static int oldPageHas = -1;                      // the picture last sent to a page that does not say which it has
    static String owner = "";                        // the page that plays the sound; "" = none, or a page without a name
    static long ownerSeen;                           // when the owner last asked for anything

    /** The last PNG sent, so a second page showing the same picture does not make it be drawn and packed again. */
    static final class Shot {
        final int no, scale;
        final byte[] png;
        Shot(int no, int scale, byte[] png) { this.no = no; this.scale = scale; this.png = png; }
    }
    static volatile Shot shot;

    public static void main(String[] args) throws Exception {
        root = new File(args.length > 0 ? args[0] : ".").getCanonicalFile();
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8794;
        HttpServer http;                                 // the port first: no use reading the music when it is taken
        try {
            http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        } catch (IOException e) {
            System.err.println("Port " + port + " cannot be used, is an emulator already running on it? (" + e.getMessage() + ")");
            System.exit(1);
            return;
        }
        File home = new File(System.getProperty("classic.home", new File(root, ".emulator").getPath()));
        prefsFile = new File(home, "prefs.properties");
        loadPrefs(new File(home, "theme.txt"));
        String music = args.length > 2 ? args[2] : System.getenv("CLASSIC_MUSIC");
        File dir = new File(music != null ? music : System.getProperty("user.home") + "/Music/Y1-backup/Music");
        library = dir.isDirectory() ? Id3Scanner.library(dir) : Library.demo();
        if (!library.demo) player = new WebPlayer(library);
        System.out.println(library.demo ? "No MP3s in " + dir + ": demo library, no sound"
                : library.albums.size() + " albums, " + library.allSongs().size() + " songs, "
                + library.audiobooks.size() + " audiobooks from " + dir.getParentFile());
        String films = System.getProperty("classic.movies");
        movies = films != null ? new File(films) : new File(dir.getAbsoluteFile().getParentFile(), "Movies");
        if (films == null && !movies.isDirectory()) movies = null;
        System.out.println(movies == null ? "No movies: no folder Movies next to the music folder" : "Movies from " + movies);
        ui(() -> { boot(); return null; });

        // a song can stay half-sent for minutes while the browser has buffered enough: one thread per request
        http.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "http");
            t.setDaemon(true);
            return t;
        }));
        http.createContext("/", local(EmulatorMain::page));
        http.createContext("/frame", local(EmulatorMain::frame));
        http.createContext("/key", local(EmulatorMain::key));
        http.createContext("/audio/", local(EmulatorMain::audio));
        http.createContext("/report", local(EmulatorMain::report));
        http.createContext("/video/", local(EmulatorMain::video));
        http.createContext("/film", local(EmulatorMain::film));
        http.start();
        System.out.println("Platine emulator on http://127.0.0.1:" + port + "/");
    }

    /** Power on: a fresh view, like the Activity's onCreate. Whatever was playing stops. */
    static void boot() throws IOException {
        if (view != null) {
            // the stopwatch counts in static fields; on the device a restart is a new process and it reads 00:00.0
            new StopwatchScreen(view).hold();
            view.onDetachedFromWindow();
            view.release();
        }
        if (player != null) player.stop();
        view = new ClassicView(null);
        view.setHost(HOST);
        view.setBattery(0.79f);
        view.setLibrary(library);
        view.onSizeChanged(W * 2, H * 2, 0, 0);          // frame() sets the size each page asks for
        view.onAttachedToWindow();
        frameNo++;                                       // a new screen, whatever the pages are showing
    }

    // ---- the machine the view runs on ----

    static final Host HOST = new Host() {
        public String getPref(String key, String def) { return prefs.getProperty(key, def); }
        public void putPref(String key, String value) { prefs.setProperty(key, value); savePrefs(); }
        public void clearPrefs() { prefs.clear(); savePrefs(); }
        public Player player() { return player; }
        public VideoPlayer video() { return video; }
        public Tuner tuner() { return null; }
        public void setBrightness(int percent) { brightness = Math.max(0, Math.min(100, percent)); }
        public void setKeepScreenOn(boolean on) { }          // the page is always lit; the dim itself comes through setBrightness
        public void click() { clicks++; }
        public File[] movieFolders() {
            if (movies == null) return new File[0];
            return movies.isDirectory() ? new File[]{ movies } : null;       // null: it was on a drive that is gone
        }
        public void background(Runnable work, Runnable then) {
            ClassicView v = view;                            // Restart replaces it: the answer still goes to the old one
            Thread t = new Thread(() -> {
                try { work.run(); } catch (Throwable e) { e.printStackTrace(); View.crash = e; return; }
                v.post(then);
            }, "background");
            t.setDaemon(true);
            t.start();
        }
    };

    /**
     * What the page has to do, as a query string in the X-Audio header of every reply:
     *   i  this run of the server        r  goes up each time anything below changes (an older reply is ignored)
     *   n  file number, -1 = none        g  load number: a new one means "load n again", even the same song
     *   p  1 = play, 0 = pause           sg, s  seek number and target in ms: a new sg means "jump to s"
     *   v  volume 0-100                  b  screen brightness 10-100
     *   c  wheel ticks so far            t  position now, ms (where a page that just opened picks the song up)
     *   o  the page that plays the sound (its pg); every other page stays silent
     * UI thread only.
     */
    static String command() {
        String order = (player != null ? player.command() : WebPlayer.NONE) + "&b=" + brightness + "&c=" + clicks + "&o=" + owner;
        if (!order.equals(lastOrder)) { lastOrder = order; rev++; }
        return "i=" + ID + "&r=" + rev + "&" + order + "&t=" + (player != null ? player.positionMs() : 0);
    }

    /** The same for the page's video element, in the X-Video header: i, r, o and t as above, the rest from WebVideo. */
    static String film() {
        String order = video.command() + "&o=" + owner;
        if (!order.equals(lastFilm)) { lastFilm = order; filmRev++; }
        return "i=" + ID + "&r=" + filmRev + "&" + order + "&t=" + video.positionMs();
    }

    /** Both orders, for tell(). UI thread only. */
    static String[] orders() { return new String[]{ command(), film() }; }

    static void tell(HttpExchange x, String[] orders) {
        x.getResponseHeaders().set("X-Audio", orders[0]);
        x.getResponseHeaders().set("X-Video", orders[1]);
    }

    /**
     * Who a request comes from: the name the page gave itself when it loaded; "" for a page from before pages
     * had names (still open in a tab) or anything that does not look like one.
     */
    static String pg(HttpExchange x) {
        String s = query(x, "pg");
        return s != null && s.matches("[a-z0-9]{1,16}") ? s : "";
    }

    /**
     * Decides which page plays the sound: two pages playing the same song are heard as an echo, and both would
     * report where the song is. The owner stays the owner while it keeps asking; a page where a key is pressed
     * takes over at once; when the owner has gone (tab closed), the next page that asks takes over. A page
     * without a name cannot be told what to do, so it never takes the sound from one that has a name.
     * UI thread only, before command().
     */
    static void seen(String pg, boolean pressed) {
        long now = System.nanoTime() / 1000000L;
        boolean gone = owner.isEmpty() || now - ownerSeen > OWNER_GONE_MS;
        if (!pg.equals(owner) && (gone || (pressed && !pg.isEmpty()))) owner = pg;
        if (pg.equals(owner)) ownerSeen = now;
    }

    /** oldTheme: where the theme alone was kept before there were other settings. */
    static void loadPrefs(File oldTheme) throws IOException {
        if (prefsFile.exists()) {
            try (InputStream in = new FileInputStream(prefsFile)) {
                prefs.load(in);
            } catch (IOException | IllegalArgumentException e) {
                // edited by hand: a backslash-u that is not an escape (a Windows path) makes the whole file unreadable
                System.err.println("Settings not read, starting from the defaults (" + prefsFile + "): " + e);
                prefs.clear();
            }
        } else if (oldTheme.exists()) {
            prefs.setProperty("theme", new String(Files.readAllBytes(oldTheme.toPath()), StandardCharsets.UTF_8).trim());
        }
    }

    static void savePrefs() {
        try {
            prefsFile.getParentFile().mkdirs();
            try (OutputStream out = new FileOutputStream(prefsFile)) { prefs.store(out, "Platine emulator settings"); }
        } catch (IOException e) { e.printStackTrace(); }
    }

    static <T> T ui(Callable<T> c) {
        try { return View.UI.submit(c).get(); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    // ---- http ----

    /**
     * Only answers a browser that asked for this machine by a local name. The socket is already bound to
     * 127.0.0.1; this also turns away a web page that points its own domain at 127.0.0.1 to read the files.
     */
    static HttpHandler local(HttpHandler h) {
        return x -> {
            String host = String.valueOf(x.getRequestHeaders().getFirst("Host")).toLowerCase();
            int end = host.startsWith("[") ? host.indexOf(']') + 1 : host.indexOf(':');
            if (end > 0) host = host.substring(0, end);
            boolean ok = host.equals("127.0.0.1") || host.equals("localhost") || host.equals("[::1]") || host.endsWith(".localhost");
            if (!ok) { send(x, 403, null, null); return; }
            try {
                h.handle(x);
            } catch (RuntimeException e) {
                e.printStackTrace();
                try { send(x, 500, "text/plain; charset=utf-8", cause(e).getBytes(StandardCharsets.UTF_8)); }
                catch (IOException | RuntimeException late) { x.close(); }     // the answer had already started
            }
        };
    }

    /** The exception at the bottom of e on one line, with the place in the app it came from: what the page shows. */
    static String cause(Throwable e) {
        while (e.getCause() != null && e.getCause() != e) e = e.getCause();
        String s = e.toString().replaceAll("\\s+", " ");
        if (s.length() > 200) s = s.substring(0, 200) + "\u2026";
        for (StackTraceElement f : e.getStackTrace()) {
            if (f.getClassName().startsWith("app.classic.")) return s + " at " + f.getFileName() + ":" + f.getLineNumber();
        }
        return s;
    }

    static String query(HttpExchange x, String key) {
        String q = x.getRequestURI().getRawQuery();
        if (q == null) return null;
        for (String kv : q.split("&")) {
            int i = kv.indexOf('=');
            if (i > 0 && kv.substring(0, i).equals(key)) return kv.substring(i + 1);
        }
        return null;
    }

    /** A number from the query string; def when it is missing or not one. */
    static long number(HttpExchange x, String key, long def) {
        String s = query(x, key);
        if (s == null || !s.matches("-?\\d{1,15}")) return def;
        return Long.parseLong(s);
    }

    static void send(HttpExchange x, int code, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Cache-Control", "no-store");
        if (type != null) x.getResponseHeaders().set("Content-Type", type);
        x.sendResponseHeaders(code, body == null ? -1 : body.length);
        if (body != null) try (OutputStream o = x.getResponseBody()) { o.write(body); }
        x.close();
    }

    static void page(HttpExchange x) throws IOException {
        if (!x.getRequestURI().getPath().equals("/")) { send(x, 404, null, null); return; }
        // -Dclassic.web: the snapshot emulator.ps1 made (or preview/web itself with -Live, then edits show on reload)
        byte[] html = Files.readAllBytes(new File(System.getProperty("classic.web", new File(root, "preview/web").getPath()), "emulator.html").toPath());
        send(x, 200, "text/html; charset=utf-8", html);
    }

    /**
     * Each page says which picture it shows (have = the X-Frame it last drew) and gets the current one when that
     * is another. One shared "changed" flag would give a picture to whichever page asked first and leave the
     * others on a stale screen.
     */
    static void frame(HttpExchange x) throws IOException {
        boolean force = "1".equals(query(x, "force"));
        int want = "1".equals(query(x, "scale")) ? 1 : 2;
        boolean named = query(x, "have") != null;
        long have = number(x, "have", -1);
        String pg = pg(x);
        Throwable timer = View.crash;                        // a timer of the app threw since the last picture: say it once
        if (timer != null) { View.crash = null; throw new RuntimeException(timer); }
        Object[] r = ui(() -> {
            seen(pg, false);
            if (view.dirty) { view.dirty = false; frameNo++; }
            Object pic = null;                               // null = the page has it; else the PNG, or the image to pack
            if (force || (named ? have : oldPageHas) != frameNo) {
                if (!named) oldPageHas = frameNo;
                Shot last = shot;
                if (last != null && last.no == frameNo && last.scale == want) pic = last.png;
                else {
                    pic = picture(view, want);
                }
            }
            return new Object[]{ pic, view.th().name, orders(), frameNo };
        });
        x.getResponseHeaders().set("X-Theme", (String) r[1]);
        tell(x, (String[]) r[2]);
        x.getResponseHeaders().set("X-Frame", String.valueOf(r[3]));
        if (r[0] == null) { send(x, 204, null, null); return; }
        byte[] png;
        if (r[0] instanceof byte[]) png = (byte[]) r[0];
        else {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write((BufferedImage) r[0], "png", out);
            png = out.toByteArray();
            shot = new Shot((Integer) r[3], want, png);
        }
        send(x, 200, "image/png", png);
    }

    /**
     * The screen, see-through where a movie shows. Any screen that may have such a hole gets an image that can hold one:
     * view.hole() still says no before the first picture after a slide, because it is onDraw() that ends the slide.
     */
    static BufferedImage picture(ClassicView view, int scale) {
        view.onSizeChanged(W * scale, H * scale, 0, 0);      // only the drawing scale: pages can differ
        BufferedImage img = new BufferedImage(W * scale, H * scale, view.top().seeThrough() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        view.onDraw(new Canvas(g, img.getWidth(), img.getHeight()));
        g.dispose();
        return img;
    }

    static void key(HttpExchange x) throws IOException {
        String k = String.valueOf(query(x, "k"));
        String pg = pg(x);
        String[] order = ui(() -> {
            seen(pg, true);                                  // the page being used is the one that sounds
            switch (k) {
                case "up": view.wheel(-1); break;
                case "down": view.wheel(+1); break;
                case "select": view.select(); break;
                case "hold": view.hold(); break;
                case "back": view.back(); break;
                case "holdmenu": view.holdMenu(); break;
                case "play": view.playPause(); break;
                case "next": view.next(); break;
                case "prev": view.previous(); break;
                // the keyboard's media keys say which way they want it
                case "pause": if (view.sounding()) view.playPause(); break;
                case "resume": if (!view.sounding()) view.playPause(); break;
                case "reboot": boot(); break;
                default: break;
            }
            return orders();
        });
        tell(x, order);                                    // so the page acts on it without waiting for a frame
        send(x, 204, null, null);
    }

    // ---- sound ----

    /**
     * What the page's audio element is doing (i, g, sg as in command(); pos, dur in ms; play, ended, err = 1).
     * Only the page that owns the sound is believed.
     */
    static void report(HttpExchange x) throws IOException {
        long id = number(x, "i", -1);
        int g = (int) number(x, "g", -1), sg = (int) number(x, "sg", -1);
        int pos = (int) Math.max(0, Math.min(Integer.MAX_VALUE, number(x, "pos", 0)));
        int dur = (int) Math.max(0, Math.min(Integer.MAX_VALUE, number(x, "dur", 0)));
        boolean moving = number(x, "play", 0) == 1, ended = number(x, "ended", 0) == 1, failed = number(x, "err", 0) == 1;
        String pg = pg(x);
        String[] order = ui(() -> {
            seen(pg, false);
            // i: a page that was open before this run restarted still talks about the old run's songs
            if (player != null && id == ID && pg.equals(owner)
                    && player.report(g, sg, pos, dur, moving, ended, failed)) view.playbackChanged();
            return orders();
        });
        tell(x, order);                                    // a song that just ended: the next one is already in it
        send(x, 204, null, null);
    }

    /** What the page's video element is doing: as /report, and w, h = the size of the movie, a = its audio track, pic = 1 once it shows. */
    static void film(HttpExchange x) throws IOException {
        long id = number(x, "i", -1);
        int g = (int) number(x, "g", -1), sg = (int) number(x, "sg", -1), w = (int) number(x, "w", 0), h = (int) number(x, "h", 0);
        int a = (int) number(x, "a", 0);
        int pos = (int) Math.max(0, Math.min(Integer.MAX_VALUE, number(x, "pos", 0)));
        int dur = (int) Math.max(0, Math.min(Integer.MAX_VALUE, number(x, "dur", 0)));
        boolean pic = number(x, "pic", 0) == 1, moving = number(x, "play", 0) == 1;
        boolean ended = number(x, "ended", 0) == 1, failed = number(x, "err", 0) == 1;
        String pg = pg(x);
        String[] order = ui(() -> {
            seen(pg, false);
            if (id == ID && pg.equals(owner)) video.report(g, sg, pos, dur, w, h, a, pic, moving, ended, failed);
            return orders();
        });
        tell(x, order);
        send(x, 204, null, null);
    }

    private static final Pattern RANGE = Pattern.compile("bytes=(\\d{0,18})-(\\d{0,18})");

    /**
     * The byte range a Range header asks for: {first, last}; null = no header or one we do not serve (several
     * ranges, another unit): the whole file goes out; {-1} = outside the file (416).
     */
    static long[] range(String header, long len) {
        if (header == null) return null;
        Matcher m = RANGE.matcher(header.trim());
        if (!m.matches()) return null;
        String a = m.group(1), b = m.group(2);
        long first, last;
        if (a.isEmpty()) {                               // "-500": the last 500 bytes
            if (b.isEmpty()) return null;
            long n = Long.parseLong(b);
            if (n == 0 || len == 0) return new long[]{ -1 };
            first = Math.max(0, len - n);
            last = len - 1;
        } else {
            first = Long.parseLong(a);
            last = b.isEmpty() ? len - 1 : Math.min(len - 1, Long.parseLong(b));
            if (!b.isEmpty() && Long.parseLong(b) < first) return null;   // not a range at all
            if (first >= len) return new long[]{ -1 };
        }
        return new long[]{ first, last };
    }

    private static String videoType(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".mkv") ? "video/x-matroska" : n.endsWith(".webm") ? "video/webm" : n.endsWith(".3gp") ? "video/3gpp" : "video/mp4";
    }

    private static String audioType(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".m4a") || n.endsWith(".m4b") ? "audio/mp4" : n.endsWith(".ogg") ? "audio/ogg"
                : n.endsWith(".flac") ? "audio/flac" : n.endsWith(".wav") ? "audio/wav" : "audio/mpeg";
    }

    /** /audio/<n>: the number is looked up in the scanned library; no path ever comes from the request. */
    static void audio(HttpExchange x) throws IOException {
        String tail = x.getRequestURI().getPath().substring("/audio/".length());
        File f = player != null && tail.matches("\\d{1,7}") ? player.file(Integer.parseInt(tail)) : null;
        serve(x, f, f == null ? null : audioType(f.getName()));
    }

    /** /video/<n>: the open movie, and nothing else (see WebVideo.file). */
    static void video(HttpExchange x) throws IOException {
        String tail = x.getRequestURI().getPath().substring("/video/".length());
        File f = tail.matches("\\d{1,7}") ? video.file(Integer.parseInt(tail)) : null;
        serve(x, f, f == null ? null : videoType(f.getName()));
    }

    /** Sends a file, or the piece of it that was asked for. null = there is none. */
    static void serve(HttpExchange x, File f, String type) throws IOException {
        boolean head = x.getRequestMethod().equals("HEAD");
        if (!head && !x.getRequestMethod().equals("GET")) { send(x, 405, null, null); return; }
        if (f == null || !f.isFile()) { send(x, 404, null, null); return; }
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            long len = in.length();
            long[] r = range(x.getRequestHeaders().getFirst("Range"), len);
            x.getResponseHeaders().set("Accept-Ranges", "bytes");
            if (r != null && r[0] < 0) {
                x.getResponseHeaders().set("Content-Range", "bytes */" + len);
                send(x, 416, null, null);
                return;
            }
            long first = r == null ? 0 : r[0], count = r == null ? len : r[1] - r[0] + 1;
            x.getResponseHeaders().set("Cache-Control", "no-store");     // the same number is another file after a rescan
            x.getResponseHeaders().set("Content-Type", type);
            if (r != null) x.getResponseHeaders().set("Content-Range", "bytes " + r[0] + "-" + r[1] + "/" + len);
            if (head || count == 0) {
                x.getResponseHeaders().set("Content-Length", String.valueOf(count));
                x.sendResponseHeaders(r != null ? 206 : 200, -1);
                return;
            }
            x.sendResponseHeaders(r != null ? 206 : 200, count);
            byte[] buf = new byte[65536];
            in.seek(first);
            try (OutputStream o = x.getResponseBody()) {
                while (count > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, count));
                    if (n < 0) break;
                    o.write(buf, 0, n);
                    count -= n;
                }
            } catch (IOException gone) {
                // the browser drops the connection whenever it seeks or changes file: not an error
            }
        } finally {
            x.close();
        }
    }
}
