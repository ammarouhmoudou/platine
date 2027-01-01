package app.classic;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The whole launcher, drawn on one Canvas in two looks: Noir and Blanc (see Theme).
 *
 * Coordinates are board pixels at the Y1's real 480x360.
 * onDraw scales once (s = 1 on the device), so every value can be checked against the board.
 *
 * This class is the frame: the screen stack, the buttons, the slide between screens, the title bar, the toast,
 * the settings store (prefs) and the drawing kit. The screens themselves are the Screen classes next to it
 * (Menus wires every menu row to its screen); the music is in Library, the queue in Playback, FM in Radio.
 */
public class ClassicView extends View {

    static final int REF_W = 480, REF_H = 360;
    static final long SLIDE_MS = 180, BOOT_MS = 1200;
    static final long TOAST_MS = 2000;               // every toast stays this long: 1.2 s was gone before the line was read
    static final int DIM_PERCENT = 10;               // backlight level once the idle time has passed

    /** Settings and their values on a fresh player. Read with pref(key); every value is a string. */
    static final String[][] DEFAULTS = {
            {"theme", Theme.DEFAULT.name}, {"shuffle", "off"}, {"repeat", "off"}, {"volume", "60"}, {"volumeLimit", "100"},
            {"clicker", "on"}, {"brightness", "100"}, {"backlight", "30"}, {"eq", "Off"},
            {"soundcheck", "off"}, {"mainmenu.hidden", ""}, {"musicmenu.hidden", ""}, {"radio.tuned", "1051"},
            {"radio.hidden", ""}, {"radio.found", ""},
            {"otg", ""}, {MoviePlayback.AUDIO, ""}, {MoviePlayback.SUBS, MoviePlayback.OFF} };

    private float s = 1f;
    private Theme th = Theme.DEFAULT;
    private Host host;
    private final Map<String, String> memory = new HashMap<String, String>();   // prefs when there is no host
    private float battery = 0.79f;
    private boolean transportMark = true;            // preview hook, see hideTransportForPreview()

    private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);   // text
    final Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);           // fills
    final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);           // strokes, set up by stroke()
    private final Typeface[] faces = {                           // Theme.LIGHT, REGULAR, STRONG
            Typeface.create("sans-serif-light", Typeface.NORMAL),
            Typeface.create("sans-serif", Typeface.NORMAL),
            Typeface.create("sans-serif", Typeface.BOLD) };
    final RectF r = new RectF();                                 // scratch rectangle for drawRoundRect and friends

    private final Deque<Screen> stack = new ArrayDeque<Screen>();
    private Screen leaving;                          // screen sliding out, or null
    private int slideDir;                            // +1 deeper, -1 back
    private long slideStart;
    private String toast;                            // one-line message over the bottom (or top) of the screen, or null
    private int tickEvery;                           // period the redraw timer runs at (0 = stopped)
    private boolean dimmed;

    // Music: real albums when found (MediaStore on the Y1, MP3 tags in the PC emulator), else the Daft Punk demo.
    private Library lib = Library.demo();
    private final Radio radio;
    private final Playback playback;
    private final Movies movies;
    private final MoviePlayback film;
    private Library waiting;                         // new music that came during a movie, see setLibrary()
    int flow = -1;                                   // album last centred in Album Flow; -1 = not browsed yet
    boolean emptyLibrary;                            // demo: a player with no music on it
    private boolean reading;                         // the host is reading the music for the first time, see startReading()

    public ClassicView(Context c) {
        super(c);
        setFocusable(true);
        setFocusableInTouchMode(true);
        radio = new Radio(this);
        playback = new Playback(this);
        movies = new Movies(this);
        film = new MoviePlayback(this);
        start();
    }

    /** Power on: settings read, main menu under the boot mark. */
    private void start() {
        removeCallbacks(endBoot);
        stack.clear();
        leaving = null;
        th = Theme.byName(pref("theme"));
        radio.load();
        film.load();
        stack.push(Menus.main(this));
        stack.push(new BootScreen(this));
        postDelayed(endBoot, BOOT_MS);
        changed();                                   // also starts the boot screen's redraw timer (the spin)
    }

    /** Call right after the constructor: the saved settings come from the host. */
    void setHost(Host h) {
        host = h;
        start();
        applyHost();
        playback.applyVolume();
    }

    Host host() { return host; }
    Player hostPlayer() { return host == null ? null : host.player(); }
    Tuner hostTuner() { return host == null ? null : host.tuner(); }
    VideoPlayer hostVideo() { return host == null ? null : host.video(); }

    void setBattery(float level) { battery = Math.max(0f, Math.min(1f, level)); invalidate(); }

    /**
     * New lists send the player back to the main menu, which would cut a movie off. So music that arrives during one
     * waits until the main menu is on top again: nothing that shows the old lists can be opened before that.
     */
    void setLibrary(Library l) {
        if (film.isOpen() || waiting != null) { waiting = l; return; }
        reading = false;
        swapLibrary(l);
        movies.refresh();                            // new music often comes with new movies, in the same copy
    }

    /**
     * The host starts reading the music, which can take a moment (the Y1's media index). Until setLibrary() or
     * doneReading() there is nothing to list, and that is not "no music": the music screens say
     * "Reading your music…" (MusicScreens.nothing) and the demo is not shown as if it were on the player.
     */
    void startReading() {
        reading = true;
        swapLibrary(new Library(null, null, false));
    }

    /** The read is over and found nothing to show: the demo library, as on a player that never had music. */
    void doneReading() { if (reading && waiting == null) setLibrary(Library.demo()); }

    /** The main menu is on top again: shows the music that came during a movie, with the same row selected. */
    private void takeWaiting() {
        if (waiting == null || stack.size() > 1) return;
        Library l = waiting;
        int row = ((ListScreen) stack.peek()).sel;
        waiting = null;
        setLibrary(l);
        ListScreen menu = (ListScreen) stack.peek();
        menu.sel = row;
        menu.scroll();
    }

    boolean reading() { return reading; }

    private void swapLibrary(Library l) {
        lib = l;
        flow = -1;
        playback.carry(l);                           // the queue held songs of the old library
        playback.resume(l);                          // until something is played: where the last run left off
        // The boot mark and Screen Lock do not show the library, so they stay on top as they are: the mark keeps
        // spinning from where it was, and a locked player stays locked when its music is read again.
        Screen top = stack.peek();
        boolean keep = top instanceof BootScreen || top instanceof ScreenLockScreen;
        if (top != null && !keep) top.onHide();
        stack.clear();                               // lists built from the old library are stale
        leaving = null;
        stack.push(Menus.main(this));
        if (keep) stack.push(top); else stack.peek().onShow();
        changed();
    }

    /** Stops timers and pauses audio. The emulator calls it before it builds a fresh view ("reboot"). */
    void release() {
        film.close();                                // first: it may still ask for a redraw or a timer
        radio.leave();
        removeCallbacks(ticker);
        removeCallbacks(endBoot);
        removeCallbacks(clearToast);
        removeCallbacks(dim);
        tickEvery = 0;
        playback.release();
        movies.release();
    }

    // ---- what the screens work with ----

    Theme th() { return th; }
    Library lib() { return lib; }
    Playback playback() { return playback; }
    Radio radio() { return radio; }
    Movies movies() { return movies; }
    MoviePlayback film() { return film; }
    Screen top() { return stack.peek(); }
    int depth() { return stack.size(); }

    /** Album of the song that is loaded when it is in the library, else the first album; null with no albums. */
    Library.Album currentAlbum() {
        Library.Song cur = playback.current();
        if (cur != null && cur.album != null && lib.albums.contains(cur.album)) return cur.album;
        return lib.albums.isEmpty() ? null : lib.albums.get(0);
    }

    // ---- settings store: strings by key, kept by the host (in memory without one) ----

    /** The saved value, or the default from DEFAULTS ("" for a key that has none). */
    String pref(String key) {
        for (String[] d : DEFAULTS) if (d[0].equals(key)) return pref(key, d[1]);
        return pref(key, "");
    }

    String pref(String key, String def) {
        String val = host != null ? host.getPref(key, def) : memory.get(key);
        return val == null ? def : val;
    }

    /** pref(key) as a number; def when it is not one. */
    int intPref(String key, int def) {
        try { return Integer.parseInt(pref(key).trim()); } catch (NumberFormatException e) { return def; }
    }

    /** Saves, and applies at once what the view itself owns: theme, brightness, backlight, volume. */
    void setPref(String key, String value) {
        storePref(key, value);
        if (key.equals("theme")) {
            th = Theme.byName(pref("theme"));
        } else if (key.equals("brightness") || key.equals("backlight")) {
            applyHost();
        } else if (key.equals("volume") || key.equals("volumeLimit")) {
            playback.applyVolume();
        } else if (key.equals("shuffle")) {
            playback.shuffleChanged();                // the queue that is playing takes the new order at once
        }
        invalidate();
    }

    /** Saves and nothing more: for what no screen shows (Session), so that it costs no redraw. */
    void storePref(String key, String value) {
        if (host != null) host.putPref(key, value); else memory.put(key, value);
    }

    /** Reset Settings: everything back to DEFAULTS. What was playing, and where movies were left, is no setting: it is saved again. */
    void clearPrefs() {
        String queue = pref(Session.QUEUE), at = pref(Session.AT);
        if (host != null) host.clearPrefs(); else memory.clear();
        if (at.length() > 0) { storePref(Session.QUEUE, queue); storePref(Session.AT, at); }
        film.saveAgain();
        th = Theme.byName(pref("theme"));
        radio.load();
        applyHost();
        playback.applyVolume();
        playback.shuffleChanged();
        invalidate();
    }

    /** save = false only shows the look (previews); save = true is what Settings > Theme does. */
    void setTheme(Theme t, boolean save) {
        if (save) { setPref("theme", t.name); return; }
        th = t;
        invalidate();
    }

    private int brightness() { return Math.max(10, Math.min(100, intPref("brightness", 100))); }

    private boolean watched;                         // a movie was playing when the host was last told about the screen

    /** A movie that plays keeps the screen on and bright, whatever Backlight says. */
    private void applyHost() {
        watched = film.playing();
        if (host == null) return;
        dimmed = false;
        host.setBrightness(brightness());
        keepOn();
        woke();
    }

    /**
     * Without this the system puts the screen out by itself, on the Y1 after 30 seconds without a button. Backlight 60
     * Seconds therefore holds it until it dims.
     */
    private void keepOn() {
        host.setKeepScreenOn(watched || "always".equals(pref("backlight")) || intPref("backlight", 0) > 30 && !dimmed);
    }

    // Backlight 10 | 30 | 60: dim after that many seconds without a button; any button brings it back.
    private final Runnable dim = new Runnable() {
        public void run() {
            if (host == null) return;
            dimmed = true;
            host.setBrightness(Math.min(DIM_PERCENT, brightness()));
            keepOn();
        }
    };

    private void woke() {
        if (host == null) return;
        if (dimmed) { dimmed = false; host.setBrightness(brightness()); keepOn(); }
        removeCallbacks(dim);
        int after = intPref("backlight", 0);         // "always" is not a number: never dims
        if (after > 0 && !film.playing()) postDelayed(dim, after * 1000L);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        s = Math.min(w / (float) REF_W, h / (float) REF_H);
    }

    // No clock anywhere: setting the time on the Y1 is a chore, so it would mostly be wrong.
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); arm(); }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        tickEvery = 0;
        super.onDetachedFromWindow();
    }

    private final Runnable endBoot = new Runnable() {
        public void run() {
            if (!(stack.peek() instanceof BootScreen)) return;
            stack.pop();
            stack.peek().onShow();
            changed();
        }
    };

    // ---- redraw timer for the top screen (Screen.tickMs) ----
    private final Runnable ticker = new Runnable() {
        public void run() {
            int ms = stack.peek().tickMs();
            invalidate();                            // also once after the screen went static, so its last state shows
            tickEvery = Math.max(0, ms);
            if (ms > 0) postDelayed(this, ms);
        }
    };

    private boolean asleep;                          // between paused() and resumed(): nobody is looking

    /** The screen went off: no redraw timer, no dimming. Music, and the timers that drive it, go on. */
    void paused() {
        asleep = true;
        film.park();                                 // no picture to look at: the decoder rests, the place is kept
        removeCallbacks(ticker);
        tickEvery = 0;
        removeCallbacks(dim);
        playback.keepNow();                          // the next thing may be the power switch
    }

    /** The screen is back: full brightness, the dim timer from zero, and the top screen's redraw timer again. */
    void resumed() {
        asleep = false;
        applyHost();
        if (stack.peek() instanceof MoviesScreen) movies.refresh();      // the cable may have come and gone meanwhile
        changed();
    }

    boolean asleep() { return asleep; }

    private void arm() {
        if (asleep) return;
        int ms = Math.max(0, stack.peek().tickMs());
        if (ms == tickEvery) return;
        removeCallbacks(ticker);
        tickEvery = ms;
        if (ms > 0) postDelayed(ticker, ms);
    }

    /** Something changed: redraw, and ask the top screen again how often it wants to be redrawn. */
    private void changed() {
        invalidate();
        arm();
    }

    /** Every change of the playback ends here (song, play / pause, seek), also one the host's player made by itself. */
    void playbackChanged() {
        playback.keep();
        changed();
    }

    /** The same for a movie: opened, played, paused, moved, gone. */
    void filmChanged() {
        if (film.playing() != watched) applyHost();
        changed();
    }

    /** The radio stopped or started by itself, or the headphones came or went. */
    void radioChanged() { changed(); }

    /** What plays, or would: the movie when one is open, then the radio, else the music. */
    boolean sounding() { return film.isOpen() ? film.playing() : radio.active() ? radio.on() : playback.playing(); }

    /**
     * The transport buttons belong to the radio: while it plays, and paused too, until something else is played.
     * On Now Playing a paused radio leaves them to the song that is on the screen.
     */
    private boolean radioKeys() { return radio.on() || radio.active() && !(stack.peek() instanceof NowPlayingScreen); }

    /** The list of movies, or what is known about them, is another one now. */
    void moviesChanged() {
        Screen top = stack.peek();
        if (top instanceof MoviesScreen) ((MoviesScreen) top).fill();
        if (top instanceof MoviesScreen || stack.size() == 1) changed();     // the main menu counts them in its pane
    }

    // ---- stack ----

    /** Slides to a new screen. */
    void push(Screen next) {
        Screen cur = stack.peek();
        if (cur != null) { startSlide(cur, +1); cur.onHide(); }
        stack.push(next);
        next.onShow();
        changed();
    }

    /** Slides back one screen. The main menu stays. */
    void pop() {
        if (stack.size() <= 1) return;
        Screen gone = stack.pop();
        startSlide(gone, -1);
        gone.onHide();
        stack.peek().onShow();
        changed();
        takeWaiting();
    }

    /** Swaps the top screen for another one (a scan that ends on its result list): Menu then skips the old one. */
    void replace(Screen next) {
        if (stack.size() <= 1) { push(next); return; }
        Screen gone = stack.pop();
        startSlide(gone, +1);
        gone.onHide();
        stack.push(next);
        next.onShow();
        changed();
    }

    /** Straight back to the main menu, no animation. */
    void home() {
        film.close();                                // also when another screen stands over it
        if (stack.size() <= 1) return;
        stack.peek().onHide();
        while (stack.size() > 1) stack.pop();
        leaving = null;
        stack.peek().onShow();
        changed();
        takeWaiting();
    }

    /**
     * A one-line message over the screen for TOAST_MS (where: see toastTop()), e.g. "Added to On-The-Go". The only
     * sign that a hold did something, and the only place an error is said, so every message gets the same full time.
     * A new one takes the place of the one that is up, and starts its own time.
     */
    void toast(String message) {
        toast = message;
        removeCallbacks(clearToast);
        postDelayed(clearToast, TOAST_MS);
        invalidate();
    }

    private final Runnable clearToast = new Runnable() {
        public void run() { toast = null; invalidate(); }
    };

    private void startSlide(Screen from, int dir) {
        leaving = from;
        slideDir = dir;
        slideStart = now();
    }

    private static long T0 = System.nanoTime();
    private static long stopped = -1;                // preview hook: the clock stands at this value, see stepClockForPreview()

    /**
     * Milliseconds for animations and timeouts. Not the wall clock: that one jumps when the date is set or synced,
     * and a glide measured across a jump backwards ran with a negative time. Starts near 0 and only goes up.
     */
    static long now() { return stopped >= 0 ? stopped : (System.nanoTime() - T0) / 1000000L; }

    /** Screen Lock is on top: buttons it ignores make no sound and do not bring the backlight back. */
    private boolean locked() { return stack.peek() instanceof ScreenLockScreen; }

    // ---- input (called by MainActivity / the emulator) ----

    void wheel(int d) {
        boolean locked = locked();
        if (!locked) woke();
        if (stack.peek() instanceof BootScreen) { endBoot.run(); return; }
        if (!locked && host != null && "on".equals(pref("clicker"))) host.click();
        stack.peek().wheel(d);
        changed();
    }

    void select() {
        if (!locked()) woke();
        if (stack.peek() instanceof BootScreen) { endBoot.run(); return; }
        Screen next = stack.peek().open();
        if (next != null) push(next);
        changed();
    }

    /** Long press on the centre button. */
    void hold() {
        woke();
        stack.peek().hold();
        changed();
    }

    /** The Menu button: the top screen may use it, otherwise one screen back. */
    boolean back() {
        if (!locked()) woke();
        if (stack.peek() instanceof BootScreen) { endBoot.run(); return true; }
        if (stack.peek().back()) { changed(); return true; }
        if (stack.size() <= 1) return false;
        pop();
        return true;
    }

    /**
     * Long press on the Menu button: straight to the main menu from anywhere. A screen that takes Menu for itself
     * (Screen Lock, the result list of Search) gets an ordinary press instead: the lock stays shut, the list
     * goes back to its letters.
     */
    void holdMenu() {
        if (!locked()) woke();
        if (stack.peek() instanceof BootScreen) { endBoot.run(); return; }
        if (stack.peek().back()) { changed(); return; }
        home();
    }

    // Transport buttons work on every screen; a screen that wants one for itself returns true. The music never answers
    // them while a movie is open.
    void playPause() {
        if (!locked()) woke();
        Screen cur = stack.peek();
        if (cur.playPause() || film.isOpen()) { changed(); return; }
        if (radioKeys()) { radio.toggle(); changed(); return; }
        if (playback.hasSong()) {
            playback.toggle();
        } else if (!(cur instanceof BootScreen) && !lib.allSongs().isEmpty()) {
            // nothing loaded yet: Play starts every song, from the top (at random when shuffle is on)
            int n = lib.allSongs().size();
            playback.play(lib.allSongs(), "off".equals(pref("shuffle")) ? 0 : (int) (Math.random() * n));
        }
        changed();
    }

    void next() {
        if (!locked()) woke();
        if (!stack.peek().next() && !film.isOpen()) { if (radioKeys()) radio.step(+1); else playback.next(); }
        changed();
    }

    void previous() {
        if (!locked()) woke();
        if (!stack.peek().previous() && !film.isOpen()) { if (radioKeys()) radio.step(-1); else playback.previous(); }
        changed();
    }

    /** The Stop key of a remote: pauses what plays, and never starts anything. */
    void stop() {
        if (!locked()) woke();
        if (!stack.peek().stopKey()) {
            if (film.isOpen()) { if (film.playing()) playPause(); }
            else if (radio.on()) radio.toggle();
            else if (playback.playing()) playback.toggle();
        }
        changed();
    }

    /** The volume keys of a remote: the same volume as the wheel on Now Playing, from any screen. d = -1 or +1. */
    void volumeKey(int d) {
        if (!locked()) woke();
        if (!stack.peek().volumeKey(d)) playback.volumeBy(d);
        changed();
    }

    // ---- drawing ----

    /** A movie shows through this view right now. Only at rest: a picture behind the view cannot slide along with it. */
    boolean hole() { return leaving == null && stack.peek().seeThrough(); }

    @Override
    protected void onDraw(Canvas c) {
        float t = (now() - slideStart) / (float) SLIDE_MS;
        if (t >= 1f || t < 0f) leaving = null;
        if (!hole()) c.drawColor(th.bg);             // every pixel: the view has no background, which would hide a movie
        c.save();
        c.scale(s, s);
        Screen cur = stack.peek();
        boolean sliding = leaving != null;
        if (sliding) {
            t = 1f - (1f - t) * (1f - t);                           // ease out
            float off = slideDir * (1f - t) * REF_W;
            body(c, leaving, off - slideDir * REF_W);
            body(c, cur, off);
        } else {
            body(c, cur, 0);
        }
        if (cur.titleBar()) titleBar(c, cur);
        if (toast != null) toastBar(c);
        c.restore();
        if (sliding) postInvalidateOnAnimation();
        arm();                                       // a list learns while it draws whether its selected row needs the marquee
    }

    private void body(Canvas c, Screen sc, float dx) {
        c.save();
        c.translate(dx, 0);
        c.clipRect(0, 0, REF_W, REF_H);
        sc.draw(c);
        c.restore();
    }

    /** Small uppercase label on the left; play / pause mark and battery on the right. No bar, no divider, no clock. */
    private void titleBar(Canvas c, Screen sc) {
        float h = Theme.TITLE_H;
        fill(c, th.bg, 0, 0, REF_W, h);

        // battery: 24x13 outline, nub, solid fill; right edge 10 px in (3 px left for the nub)
        float bx = 443, by = 10.5f, bw = 24, bh = 13, b = Theme.BATTERY;
        stroke(th.dim, b);
        r.set(bx + b / 2, by + b / 2, bx + bw - b / 2, by + bh - b / 2);
        c.drawRoundRect(r, 2f, 2f, sp);
        fill(c, th.dim, bx + bw + 0.5f, by + 3.5f, bx + bw + 3.5f, by + 9.5f);
        fill(c, th.fg, bx + b + 1, by + b + 1, bx + b + 1 + 19 * battery, by + bh - b - 1);

        float left = bx;                                 // left edge of what sits on the right

        // a song or a movie is loaded, or the radio is in use: play triangle, or two 3x10 bars when paused, left of the battery
        if (transportMark && (film.isOpen() || radio.active() || playback.hasSong())) {
            float mx = left - 8 - 9, my = h / 2 - 5;
            if (sounding()) {
                Path tri = path();
                tri.moveTo(mx, my);
                tri.lineTo(mx + 9, my + 5);
                tri.lineTo(mx, my + 10);
                tri.close();
                fp.setColor(th.dim);
                c.drawPath(tri, fp);
            } else {
                fill(c, th.dim, mx, my, mx + 3, my + 10);
                fill(c, th.dim, mx + 6, my, mx + 9, my + 10);
            }
            left = mx;
        }

        // the label takes what is left: a long album title is cut, never drawn under the mark
        Paint p = type(Theme.STRONG, Theme.T_CAPS, th.dim);
        float track = joined(sc.title) ? 0 : Theme.CAPS_TRACK;
        String label = ellipsize(sc.title.toUpperCase(Locale.US), p, left - 14 - Theme.PAD_L, track);
        text(c, label, Theme.PAD_L, mid(p, 0, h), p, track);
    }

    /** Arabic or Hebrew in it: letters that join, or run from right to left, cannot be drawn one by one with space between. */
    private static boolean joined(String t) {
        for (int i = 0; i < t.length(); i++) {
            byte d = Character.getDirectionality(t.charAt(i));
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
        }
        return false;
    }

    /** The toast: one inverted line across the bottom, or across the top (solid, like the selection bar). */
    private void toastBar(Canvas c) {
        float top = toastTop();
        fill(c, th.selFill(), 0, top, REF_W, top + Theme.TITLE_H);
        Paint p = type(Theme.REGULAR, Theme.T_META, th.selText());
        String t = ellipsize(toast, p, REF_W - 2 * Theme.PAD_L);
        c.drawText(t, (REF_W - p.measureText(t)) / 2, mid(p, top, Theme.TITLE_H), p);
    }

    /**
     * Where the toast goes: the bottom 34 px, unless the selected row of a list reaches down into them. The toast is
     * the same solid fill as the selection bar and would hide the very row that was held, so it then takes the place
     * of the title bar for its two seconds. Asked at every draw: the toast moves out of the way of the selection.
     */
    float toastTop() {
        float bottom = REF_H - Theme.TITLE_H;
        return stack.peek().selectedBottom() > bottom ? 0 : bottom;
    }

    /**
     * Pane preview: small caps label, one big light value, a dim caption, centred in the right pane of a split menu.
     * value = null leaves the value out (there is nothing to count yet): the label and the caption alone.
     */
    void paneCard(Canvas c, String label, String value, float size, String caption) {
        float cx = Theme.SPLIT_X + 120, top = Theme.TITLE_H;
        float big = value == null ? 0 : 10 + size;
        float h = 16.8f + big + 8 + 21.6f, y = top + (REF_H - top - h) / 2;
        Paint p = type(Theme.STRONG, Theme.T_CAPS, th.dim);
        text(c, label, cx - width(label, p, Theme.CAPS_TRACK) / 2, mid(p, y, 16.8f), p, Theme.CAPS_TRACK);
        y += 16.8f;
        if (value != null) {
            float track = size >= 60 ? -2 : -1;
            p = type(Theme.LIGHT, size, th.fg);
            text(c, value, cx - width(value, p, track) / 2, mid(p, y + 10, size), p, track);
        }
        y += big + 8;
        p = type(Theme.REGULAR, Theme.T_META, th.dim);
        c.drawText(caption, cx - p.measureText(caption) / 2, mid(p, y, 21.6f), p);
    }

    /** The 9 px ">" of a selected row, centred on (cx, cy). */
    void chevron(Canvas c, float cx, float cy, int color) {
        stroke(color, Theme.CHEVRON);
        sp.setStrokeJoin(Paint.Join.MITER);
        float a = 4.95f;
        Path ch = path();
        ch.moveTo(cx, cy - a);               // the board's 9 px box with a 2 px border, turned 45 degrees
        ch.lineTo(cx + a, cy);
        ch.lineTo(cx, cy + a);
        c.drawPath(ch, sp);
    }

    private final Path path = new Path();

    /** The one scratch Path, emptied: for a shape drawn right away (a new Path per frame costs a texture on 4.2). */
    Path path() { path.rewind(); return path; }

    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);

    /** An album's cover as an L x L square: its real art (centre-cropped), or its abstract shape. null = plain sleeve. */
    void cover(Canvas c, Library.Album al, float x, float y, float L) {
        if (al == null) { sleeve(c, x, y, L); return; }
        Bitmap art = al.art;
        if (art == null) { shape(c, al.shape, x, y, L); return; }
        int w = art.getWidth(), h = art.getHeight(), m = Math.min(w, h);
        src.set((w - m) / 2, (h - m) / 2, (w - m) / 2 + m, (h - m) / 2 + m);
        dst.set(x, y, x + L, y + L);
        c.drawBitmap(art, src, dst, bp);
    }

    /** No album (a loose file): a plain sleeve in the look's own colours, with the ring mark. */
    private void sleeve(Canvas c, float x, float y, float L) {
        fill(c, th.hair, x, y, x + L, y + L);
        float w = Math.max(1.5f, L * .03f), cx = x + L / 2, cy = y + L / 2;
        stroke(th.dim, w);
        c.drawCircle(cx, cy, L * .23f - w / 2, sp);
        c.drawCircle(cx, cy, L * .08f - w / 2, sp);
    }

    /**
     * Abstract sleeves (board classes c1-c8), flat colours only: used when an album has no art, and in the demo.
     * c8's soft gradient on the board is flattened here (TN panel).
     */
    private void shape(Canvas c, int id, float x, float y, float L) {
        c.save();
        c.clipRect(x, y, x + L, y + L);
        switch (id) {
            case 1:
                fill(c, 0xFF7A1F2B, x, y, x + L, y + L);
                circle(c, 0xFFE8D9C0, x + L * .5f, y + L * .5f, L * .1485f);
                break;
            case 2:
                fill(c, 0xFF17493A, x, y, x + L, y + L);
                c.rotate(28f, x + L / 2, y + L / 2);
                fill(c, 0xFF2F7D63, x + L / 2 - .1893f * L, y - L, x + L / 2 + .1082f * L, y + 2 * L);
                break;
            case 3: {
                fill(c, 0xFF1B2447, x, y, x + L, y + L);
                int k = 0xFF6B78AD;
                float a = (L - 2) * .12f, b = (L - 2) * .88f;
                fill(c, k, x + .12f * L, y + a, x + .88f * L, y + a + 2);
                fill(c, k, x + .12f * L, y + b, x + .88f * L, y + b + 2);
                fill(c, k, x + a, y + .12f * L, x + a + 2, y + .88f * L);
                fill(c, k, x + b, y + .12f * L, x + b + 2, y + .88f * L);
                break;
            }
            case 4:
                fill(c, 0xFF2A2D33, x, y, x + L, y + L);
                fill(c, 0xFFD2641F, x, y + .41f * L, x + L, y + .55f * L);
                fill(c, 0xFFF0A257, x, y + .55f * L, x + L, y + .575f * L);
                break;
            case 5:
                fill(c, 0xFF4A2250, x, y, x + L, y + L);
                circle(c, 0xFF8F4FA6, x + .62f * L, y + .62f * L, .0877f * L);
                circle(c, 0xFFD7A9E6, x + .36f * L, y + .40f * L, .0877f * L);
                break;
            case 6:
                fill(c, 0xFF8A5A12, x, y, x + L, y + L);
                fill(c, 0xFF0E0A04, x, y, x + L, y + .54f * L);
                break;
            case 7: {
                fill(c, 0xFF3A4150, x, y, x + L, y + L);
                float ly = y + (L - 2) * .48f;
                fill(c, 0xFFAEB6C8, x + .1f * L, ly, x + .9f * L, ly + 2);
                break;
            }
            default:
                fill(c, 0xFF196C60, x, y, x + L, y + L);
                fill(c, 0xFF0B3832, x, y + .63f * L, x + L, y + L);
                circle(c, 0xFFF3ECD2, x + .68f * L, y + .30f * L, .107f * L);
        }
        c.restore();
    }

    // ---- small helpers (the drawing kit) ----

    /** The one text paint, set to a weight (Theme.LIGHT / REGULAR / STRONG), a size and a colour. Use it before the next type() call. */
    Paint type(int weight, float size, int color) {
        tp.setTypeface(faces[weight]);
        tp.setTextSize(size);
        tp.setColor(color);
        return tp;
    }

    /** Baseline that centres the font's ascent+descent in a box, the way CSS centres a line box. */
    static float mid(Paint p, float top, float h) {
        return top + h / 2f - (p.ascent() + p.descent()) / 2f;
    }

    /** Letter-spaced text (Paint.setLetterSpacing needs API 21; the Y1 is API 17). Spacing follows every glyph, as in CSS. */
    static float width(String t, Paint p, float track) {
        if (track == 0) return p.measureText(t);
        float w = 0;
        for (int i = 0, n; i < t.length(); i = n) {
            n = glyphEnd(t, i);
            w += p.measureText(t, i, n) + track;
        }
        return w;
    }

    static void text(Canvas c, String t, float x, float base, Paint p, float track) {
        if (track == 0) { c.drawText(t, x, base, p); return; }
        for (int i = 0, n; i < t.length(); i = n) {
            n = glyphEnd(t, i);
            c.drawText(t, i, n, x, base, p);
            x += p.measureText(t, i, n) + track;
        }
    }

    /**
     * End of the glyph that starts at i: one code point plus the accents that sit on it. Spaced text is drawn glyph
     * by glyph, and half an emoji or an accent on its own (file names copied from a Mac) would show as a box.
     */
    static int glyphEnd(String t, int i) {
        int n = i + Character.charCount(t.codePointAt(i));
        while (n < t.length()) {
            int cp = t.codePointAt(n), type = Character.getType(cp);
            if (type != Character.NON_SPACING_MARK && type != Character.ENCLOSING_MARK && type != Character.COMBINING_SPACING_MARK) break;
            n += Character.charCount(cp);
        }
        return n;
    }

    /** A cut at n would split a surrogate pair: step back before it. */
    private static int whole(String t, int n) {
        return n > 0 && n < t.length() && Character.isHighSurrogate(t.charAt(n - 1)) ? n - 1 : n;
    }

    static String ellipsize(String t, Paint p, float max) {
        if (p.measureText(t) <= max) return t;
        String e = "…";
        // the longest start that fits with the ellipsis, by halving: a long title is measured about 7 times, not 80
        int lo = 0, hi = t.length();
        while (lo < hi) {
            int m = (lo + hi + 1) / 2;
            if (p.measureText(t.substring(0, m) + e) > max) hi = m - 1; else lo = m;
        }
        return t.substring(0, whole(t, lo)).trim() + e;
    }

    /** ellipsize() for letter-spaced text (see width / text). */
    static String ellipsize(String t, Paint p, float max, float track) {
        if (track == 0) return ellipsize(t, p, max);
        if (width(t, p, track) <= max) return t;
        String e = "…";
        // one pass, glyph by glyph; a space before the cut is dropped, so the width that counts ends on the last letter
        float room = max - (p.measureText(e) + track), w = 0;
        int cut = 0;
        for (int i = 0, n; i < t.length(); i = n) {
            n = glyphEnd(t, i);
            w += p.measureText(t, i, n) + track;
            if (n - i == 1 && t.charAt(i) <= ' ') continue;
            if (w > room) break;
            cut = n;
        }
        return t.substring(0, cut).trim() + e;
    }

    void fill(Canvas c, int color, float l, float t, float rr, float b) {
        fp.setColor(color);
        c.drawRect(l, t, rr, b, fp);
    }

    void circle(Canvas c, int color, float cx, float cy, float rad) {
        fp.setColor(color);
        c.drawCircle(cx, cy, rad, fp);
    }

    /** Sets up sp for an outline: then c.drawCircle / drawPath / drawRoundRect / drawLine(..., v.sp). */
    void stroke(int color, float w) {
        sp.setColor(color);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(w);
        sp.setStrokeCap(Paint.Cap.BUTT);
    }

    static int alpha(int color, float a) {
        return (Math.round(a * 255) << 24) | (color & 0xFFFFFF);
    }

    /** A solid colour between a and b (t = 0 is a): for a quieter text on the selection bar without translucency. */
    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    // ---- preview hooks (desktop render in preview/, also handy for tests) ----

    /** The PNG previews are compared with the board, which has no play / pause mark in the title bar. */
    void hideTransportForPreview() { transportMark = false; }
    boolean transportMark() { return transportMark; }

    /** Preview hook: animations show their resting frame (the boot mark does not spin), so pictures are stable. */
    boolean still;
    void stillForPreview() { still = true; }

    /** Jump straight to one of the board's screens, without animation. */
    void showForPreview(String id) {
        removeCallbacks(endBoot);
        stack.clear();
        leaving = null;
        stack.push(Menus.main(this));
        if (id.equals("boot")) stack.push(new BootScreen(this));
        else if (id.equals("album-flow")) stack.push(new AlbumFlowScreen(this));
        else if (id.equals("now-playing")) stack.push(new NowPlayingScreen(this));
        else if (id.equals("radio-tuner")) stack.push(new TunerScreen(this));
        else if (id.equals("stations")) stack.push(new StationsScreen(this));
        else if (id.equals("settings")) stack.push(new SettingsScreen(this));
        stack.peek().onShow();
        changed();
    }

    /** Preview hook: the toast that is up, or null. */
    String toastForPreview() { return toast; }

    /** Preview hook: end the slide and drop the toast now, so a picture shows the screen at rest. */
    void settleForPreview() {
        leaving = null;
        toast = null;
        removeCallbacks(clearToast);
        invalidate();
    }

    /**
     * Preview hook: stops the clock and moves it on by ms. From then on time only passes through this call, so a test
     * can space wheel clicks to the millisecond and look at an animation at a chosen moment.
     */
    static void stepClockForPreview(long ms) { stopped = now() + Math.max(0, ms); }

    /** Preview hook: the clock runs again, from where it stood (it never goes back). */
    static void runClockForPreview() {
        if (stopped < 0) return;
        T0 = System.nanoTime() - stopped * 1000000L;
        stopped = -1;
    }

    /** Preview hook: the period the redraw timer is set to, 0 when it is stopped. */
    int tickForPreview() { return tickEvery; }

    /** Preview hook: highlight row i of the current list. */
    void selectForPreview(int i) {
        if (stack.peek() instanceof ListScreen) { ListScreen l = (ListScreen) stack.peek(); l.sel = i; l.scroll(); }
        invalidate();
    }
}
