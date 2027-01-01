package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings. Every row shows its current value on the right and leads to one of the reusable pieces below:
 * ChoiceScreen (one of several, check mark), ChecklistScreen (show / hide rows), SliderScreen (a percentage),
 * TextScreen (About, Controls, Legal), ConfirmScreen (Reset). The rows only write prefs: ClassicView applies what it owns
 * (theme, brightness, backlight, volume limit) and reads the rest live (clicker, shuffle, repeat).
 */
final class SettingsScreen extends MenuScreen {
    static final String VERSION = "0.1";        // keep in step with android:versionName in AndroidManifest.xml

    // label shown / value saved, per choice
    private static final String[] SHUFFLE = {"Off", "Songs", "Albums"}, SHUFFLE_V = {"off", "songs", "albums"};
    private static final String[] REPEAT = {"Off", "One", "All"}, REPEAT_V = {"off", "one", "all"};
    private static final String[] BACKLIGHT = {"Always On", "10 Seconds", "30 Seconds", "60 Seconds"},
            BACKLIGHT_V = {"always", "10", "30", "60"};
    // generic preset names; saved as the label ("Off" is the default)
    private static final String[] EQ = {"Off", "Flat", "Acoustic", "Bass Booster", "Bass Reducer", "Classical", "Dance",
            "Electronic", "Hip-Hop", "Jazz", "Loudness", "Lounge", "Pop", "Rock", "Small Speakers", "Spoken Word",
            "Treble Booster", "Treble Reducer", "Vocal Booster"};
    private static final String[] LANGUAGE = {"English"};

    /**
     * EQ and Sound Check only save a value (prefs "eq" and "soundcheck"): nothing reads it, on the Y1 or in the
     * emulator, so choosing "Rock" or turning Sound Check on changes nothing you can hear. A setting that does
     * nothing does not belong in Settings: the two rows stay out until a player applies them (on the Y1 that is
     * AndroidPlayer, per song). true brings them back as they were, with their "applied later" captions.
     */
    static final boolean SHOW_UNWIRED_SOUND_ROWS = false;

    SettingsScreen(final ClassicView v) {
        super(v, "Settings", false);
        add(Item.does("Theme", () -> v.setTheme(v.th().next(), true)).value(() -> v.th().name));
        add(Item.opens("About", () -> new AboutScreen(v)));
        add(Item.opens("Controls", () -> new ControlsScreen(v)));
        add(choice(v, "Shuffle", "shuffle", null, SHUFFLE, SHUFFLE_V, null));
        add(choice(v, "Repeat", "repeat", null, REPEAT, REPEAT_V, null));
        add(Item.opens("Main Menu", () -> new ChecklistScreen(v, "Main Menu", "mainmenu.hidden", Menus.MAIN, "Settings")));
        add(Item.opens("Music Menu", () -> new ChecklistScreen(v, "Music Menu", "musicmenu.hidden", Menus.MUSIC, null)));
        add(Item.opens("Volume Limit", () -> new SliderScreen(v, "Volume Limit", "volumeLimit", 20, 100, 5,
                "The wheel cannot raise the volume above this")).value(() -> v.intPref("volumeLimit", 100) + "%"));
        add(choice(v, "Backlight", "backlight", null, BACKLIGHT, BACKLIGHT_V, "Dims after this long, then goes off"));
        add(Item.opens("Brightness", () -> new SliderScreen(v, "Brightness", "brightness", 10, 100, 10,
                "The screen follows as you turn the wheel")).value(() -> v.intPref("brightness", 100) + "%"));
        if (SHOW_UNWIRED_SOUND_ROWS) {
            add(choice(v, "EQ", "eq", null, EQ, EQ, "Applied to the sound later"));
            add(toggle(v, "Sound Check", "soundcheck", "Sound Check on: applied to the sound later"));
        }
        add(toggle(v, "Clicker", "clicker", null));
        add(choice(v, "Language", "language", "English", LANGUAGE, LANGUAGE, "English is the only language for now"));
        add(Item.opens("Legal", () -> new LegalScreen(v)));
        add(Item.opens("Reset Settings", () -> new ConfirmScreen(v, "Reset Settings", "Reset all settings?",
                "Theme, menus, sound and radio go back to their defaults\n"
                        + "On-The-Go is cleared\nYour music is not touched",
                "Reset", () -> {
                    String best = v.pref(OrbitGame.BEST);        // a score is not a setting: it stays
                    v.clearPrefs();
                    if (best != null && best.length() > 0) v.setPref(OrbitGame.BEST, best);
                    v.home();
                    v.toast("Settings reset");
                })));
    }

    /** A row that opens a ChoiceScreen and shows the label of the saved value. */
    private static Item choice(final ClassicView v, final String row, final String key, final String def,
                               final String[] labels, final String[] values, final String caption) {
        return Item.opens(row, () -> new ChoiceScreen(v, row, key, def, labels, values, caption))
                .value(() -> ChoiceScreen.label(ChoiceScreen.saved(v, key, def), labels, values));
    }

    /** An On / Off row: centre flips it. `note` is toasted when it goes on (for a setting that is only stored). */
    static Item toggle(final ClassicView v, String row, final String key, final String note) {
        return Item.does(row, () -> {
            boolean on = !"on".equals(v.pref(key));
            v.setPref(key, on ? "on" : "off");
            if (on && note != null) v.toast(note);
        }).value(() -> "on".equals(v.pref(key)) ? "On" : "Off");
    }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
    }

    /** The mark of the active row: two strokes, 14 x 10, its right edge on `right`, centred on cy. */
    static void check(ClassicView v, Canvas c, float right, float cy, int color) {
        v.stroke(color, Theme.CHEVRON);
        v.sp.setStrokeJoin(Paint.Join.MITER);
        Path p = v.path();
        p.moveTo(right - 14, cy);
        p.lineTo(right - 9, cy + 5);
        p.lineTo(right, cy - 5);
        c.drawPath(p, v.sp);
    }

    /** Quieter text on the selection bar (solid, no translucency), as the "Hold to hide" hint of Stations. */
    static int selDim(Theme th) { return ClassicView.mix(th.selFill(), th.selText(), 0.72f); }
}

/** One value out of a few: the saved one carries the check mark; centre selects and stays. */
final class ChoiceScreen extends ListScreen {
    private final String key, def, caption;
    private final String[] labels, values;

    /** def = null reads the key with the view's central default; caption = small dim line at the bottom, or null. */
    ChoiceScreen(ClassicView v, String title, String key, String def, String[] labels, String[] values, String caption) {
        super(v, title, false, caption == null ? 0 : FOOT);
        this.key = key; this.def = def; this.labels = labels; this.values = values; this.caption = caption;
        sel = Math.max(0, active());
        scroll();
    }

    static String saved(ClassicView v, String key, String def) { return def == null ? v.pref(key) : v.pref(key, def); }

    /** The label of a saved value; the raw value when it is not one of the choices. */
    static String label(String value, String[] labels, String[] values) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return labels[i];
        return value;
    }

    private int active() {
        String now = saved(v, key, def);
        for (int i = 0; i < values.length; i++) if (values[i].equals(now)) return i;
        return -1;
    }

    int count() { return labels.length; }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        int col = on ? th.selText() : th.fg;
        float right = w - Theme.PAD_R;
        if (i == active()) {
            SettingsScreen.check(v, c, right, y + Theme.ROW_H / 2, col);
            right -= 14 + 12;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, col);
        rowText(c, labels[i], Theme.PAD_L, y, right - Theme.PAD_L, p, on);
    }

    Screen open() {
        v.setPref(key, values[sel]);
        return null;
    }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
        if (caption != null) footer(c, caption, null);
    }
}

/**
 * Rows of a menu that can be shown or hidden: a check mark = shown. Saves the hidden labels as a comma list.
 * `locked` (or null) is a row that always stays.
 */
final class ChecklistScreen extends ListScreen {
    private final String key, locked;
    private final String[] labels;
    private final boolean[] hidden;

    ChecklistScreen(ClassicView v, String title, String key, String[] labels, String locked) {
        super(v, title, false, FOOT);
        this.key = key; this.labels = labels; this.locked = locked;
        hidden = new boolean[labels.length];
        String[] saved = v.pref(key).split(",");
        for (int i = 0; i < labels.length; i++) {
            if (labels[i].equals(locked)) continue;
            for (String h : saved) if (h.trim().equals(labels[i])) hidden[i] = true;
        }
    }

    int count() { return labels.length; }

    private int shown() {
        int n = 0;
        for (boolean h : hidden) if (!h) n++;
        return n;
    }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        boolean fixed = labels[i].equals(locked);
        int col = on ? th.selText() : th.fg, quiet = on ? SettingsScreen.selDim(th) : th.dim;
        float right = w - Theme.PAD_R;
        if (!hidden[i]) {
            SettingsScreen.check(v, c, right, y + Theme.ROW_H / 2, fixed ? quiet : col);
            right -= 14 + 12;
        }
        if (on) {
            Paint h = v.type(Theme.REGULAR, Theme.T_SMALL, quiet);
            String hint = fixed ? "Always shown" : hidden[i] ? "Hidden" : "";
            float hw = h.measureText(hint);
            c.drawText(hint, right - hw, ClassicView.mid(h, y, Theme.ROW_H), h);
            if (hw > 0) right -= hw + 8;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, hidden[i] ? quiet : col);
        rowText(c, labels[i], Theme.PAD_L, y, right - Theme.PAD_L, p, on);
    }

    Screen open() {
        if (labels.length == 0) return null;
        if (labels[sel].equals(locked)) {
            v.toast(locked + " always stays");
            return null;
        }
        hidden[sel] = !hidden[sel];
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < labels.length; i++) {
            if (!hidden[i]) continue;
            if (b.length() > 0) b.append(',');
            b.append(labels[i]);
        }
        v.setPref(key, b.toString());
        return null;
    }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
        footer(c, shown() + " of " + labels.length + " shown", "Centre shows or hides");
    }
}

/** A percentage on a bar: the wheel changes it and it is saved (so applied) at every detent; centre goes back. */
final class SliderScreen extends Screen {
    private final String key, caption;
    private final int min, max, step;

    SliderScreen(ClassicView v, String title, String key, int min, int max, int step, String caption) {
        super(v, title);
        this.key = key; this.min = min; this.max = max; this.step = step; this.caption = caption;
    }

    private int value() { return Math.max(min, Math.min(max, v.intPref(key, max))); }

    void wheel(int d) {
        int now = value(), next = Math.max(min, Math.min(max, now + d * step));
        if (next != now) v.setPref(key, String.valueOf(next));
    }

    Screen open() {
        v.pop();
        return null;
    }

    void draw(Canvas c) {
        Theme th = th();
        int val = value();
        float top = Theme.TITLE_H, size = 72, track = -2;
        // the number and its unit, centred together on one baseline (as the tuner's frequency)
        String n = String.valueOf(val);
        Paint p = v.type(Theme.STRONG, Theme.T_CAPS, th.dim);
        float uw = p.measureText("%");
        p = v.type(Theme.LIGHT, size, th.fg);
        float nw = ClassicView.width(n, p, track);
        float x = (ClassicView.REF_W - nw - 6 - uw) / 2, base = ClassicView.mid(p, top + 44, size);
        ClassicView.text(c, n, x, base, p, track);
        p = v.type(Theme.STRONG, Theme.T_CAPS, th.dim);
        c.drawText("%", x + nw + 6, base, p);

        // 4 px bar, 3 px knob, the two ends labelled
        float l = 60, r = ClassicView.REF_W - 60, cy = top + 176;
        float k = l + (r - l) * (val - min) / (float) (max - min);
        v.fill(c, th.hair, l, cy - Theme.BAR / 2, r, cy + Theme.BAR / 2);
        v.fill(c, th.fg, l, cy - Theme.BAR / 2, k, cy + Theme.BAR / 2);
        v.fill(c, th.fg, k - 1, cy - 8, k - 1 + Theme.KNOB, cy + 8);
        p = v.type(Theme.REGULAR, 14, th.dim);
        String a = String.valueOf(min), b = String.valueOf(max);
        c.drawText(a, l - p.measureText(a) / 2, ClassicView.mid(p, cy + 16, 16.8f), p);
        c.drawText(b, r - p.measureText(b) / 2, ClassicView.mid(p, cy + 16, 16.8f), p);

        if (caption != null) {
            p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
            String t = ClassicView.ellipsize(caption, p, ClassicView.REF_W - 32);
            c.drawText(t, (ClassicView.REF_W - p.measureText(t)) / 2, ClassicView.mid(p, top + 258, 18), p);
        }
    }
}

/**
 * Read-only text: "label ... value" rows, headings, wrapped paragraphs and small dim notes. The wheel scrolls one
 * row (40 px) per detent when the text is taller than the screen.
 */
class TextScreen extends Screen {
    private static final int PAIR = 0, LINE = 1, NOTE = 2, GAP = 3, HEAD = 4;
    private static final float STEP = Theme.ROW_H, LINE_H = 26, NOTE_H = 21, HEAD_H = 30, BOTTOM = 12;
    private static final float WIDTH = ClassicView.REF_W - Theme.PAD_L - Theme.PAD_R;

    private static final class Block {
        final int kind; final String a, b; final float h;
        Block(int kind, String a, String b, float h) { this.kind = kind; this.a = a; this.b = b; this.h = h; }
    }

    private final List<Block> blocks = new ArrayList<Block>();
    private float height;                       // of all the blocks
    private float off;                          // scrolled by this many pixels

    TextScreen(ClassicView v, String title) { super(v, title); }

    private TextScreen put(int kind, String a, String b, float h) {
        blocks.add(new Block(kind, a, b, h));
        height += h;
        return this;
    }

    /** A 40 px row: label on the left, dim value on the right. */
    TextScreen pair(String label, String value) { return put(PAIR, label, value, Theme.ROW_H); }

    /** A heading over the paragraphs that follow: one line in strong body type. */
    TextScreen head(String text) { return put(HEAD, text, null, HEAD_H); }

    /** A paragraph in body type, wrapped to the screen. */
    TextScreen para(String text) {
        for (String line : wrap(text, v.type(Theme.REGULAR, Theme.T_META, 0))) put(LINE, line, null, LINE_H);
        return this;
    }

    /** A paragraph in small dim type. */
    TextScreen note(String text) {
        for (String line : wrap(text, v.type(Theme.REGULAR, Theme.T_SMALL, 0))) put(NOTE, line, null, NOTE_H);
        return this;
    }

    TextScreen gap(float h) { return put(GAP, null, null, h); }

    private static List<String> wrap(String text, Paint p) {
        List<String> out = new ArrayList<String>();
        wrap(text, p, WIDTH, out, Integer.MAX_VALUE);
        return out;
    }

    /**
     * Greedy word wrap, added to `out` until that holds `most` lines. A word wider than the line (a folder path, or a
     * sentence in a language without spaces) is cut, after a separator when there is one.
     */
    static void wrap(String text, Paint p, float max, List<String> out, int most) {
        String line = "";
        for (String word : text.split(" ")) {
            while (p.measureText(word) > max) {
                if (line.length() > 0) {
                    out.add(line);
                    line = "";
                }
                if (out.size() >= most) return;
                int n = fits(word, p, max);
                int cut = Math.max(word.lastIndexOf('/', n - 1), word.lastIndexOf('\\', n - 1)) + 1;
                if (cut > 1) n = cut;
                out.add(word.substring(0, n));
                word = word.substring(n);
            }
            String t = line.length() == 0 ? word : line + " " + word;
            if (p.measureText(t) <= max) {
                line = t;
            } else {
                out.add(line);
                line = word;
            }
            if (out.size() >= most) return;
        }
        if (line.length() > 0) out.add(line);
    }

    /** How many letters of a word go in `max`, one at least: by halving, and no letter is parted from its accent. */
    private static int fits(String word, Paint p, float max) {
        int lo = 0, hi = word.length(), n = 0;
        while (lo < hi) {
            int m = (lo + hi + 1) / 2;
            if (p.measureText(word, 0, m) > max) hi = m - 1; else lo = m;
        }
        for (int end = ClassicView.glyphEnd(word, 0); n == 0 || end <= lo; end = ClassicView.glyphEnd(word, end)) {
            n = end;
            if (n == word.length()) break;
        }
        return n;
    }

    private float view() { return ClassicView.REF_H - Theme.TITLE_H; }
    private float maxOff() { return Math.max(0, height + BOTTOM - view()); }

    void wheel(int d) { off = Math.max(0, Math.min(maxOff(), off + d * STEP)); }

    void draw(Canvas c) {
        Theme th = th();
        off = Math.min(off, maxOff());
        float y = Theme.TITLE_H - off, right = ClassicView.REF_W - Theme.PAD_R;
        for (Block b : blocks) {
            if (y + b.h > Theme.TITLE_H && y < ClassicView.REF_H) {
                if (b.kind == PAIR) {
                    Paint p = v.type(Theme.REGULAR, Theme.T_ROW, th.fg);
                    float lw = p.measureText(b.a), base = ClassicView.mid(p, y, b.h);
                    c.drawText(b.a, Theme.PAD_L, base, p);
                    p = v.type(Theme.REGULAR, Theme.T_ROW, th.dim);
                    String val = ClassicView.ellipsize(b.b, p, right - Theme.PAD_L - lw - 16);
                    c.drawText(val, right - p.measureText(val), base, p);
                } else if (b.kind == HEAD) {
                    Paint p = v.type(Theme.STRONG, Theme.T_META, th.fg);
                    c.drawText(ClassicView.ellipsize(b.a, p, WIDTH), Theme.PAD_L, ClassicView.mid(p, y, b.h), p);
                } else if (b.kind == LINE) {
                    Paint p = v.type(Theme.REGULAR, Theme.T_META, th.fg);
                    c.drawText(b.a, Theme.PAD_L, ClassicView.mid(p, y, b.h), p);
                } else if (b.kind == NOTE) {
                    Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
                    c.drawText(b.a, Theme.PAD_L, ClassicView.mid(p, y, b.h), p);
                }
            }
            y += b.h;
        }
        // same scrollbar as the lists, only when there is more than one screen of text
        if (maxOff() > 0) {
            float t = Theme.TITLE_H + 5, bt = ClassicView.REF_H - 6, h = bt - t, all = height + BOTTOM;
            v.r.set(472, t, 477, bt);
            v.fp.setColor(th.hair);
            c.drawRoundRect(v.r, 2.5f, 2.5f, v.fp);
            v.r.set(472, t + h * off / all, 477, t + h * (off + view()) / all);
            v.fp.setColor(th.dim);
            c.drawRoundRect(v.r, 2.5f, 2.5f, v.fp);
        }
    }
}

/** Settings > About: what this is and what is on the player, read when the screen opens. */
final class AboutScreen extends TextScreen {
    AboutScreen(ClassicView v) {
        super(v, "About");
        Library lib = v.lib();
        boolean none = v.emptyLibrary || lib.albums.isEmpty();
        pair("Platine", "Version " + SettingsScreen.VERSION);
        pair("By", LegalScreen.AUTHOR);
        boolean reading = v.reading();              // nothing is counted yet: "0" would be wrong
        pair("Albums", reading ? "…" : String.valueOf(none ? 0 : lib.albums.size()));
        pair("Songs", reading ? "…" : String.valueOf(none ? 0 : lib.songCount()));
        if (!none && !lib.audiobooks.isEmpty()) pair("Audiobooks", String.valueOf(lib.audiobooks.size()));
        pair("Theme", v.th().name);
        pair("Screen", ClassicView.REF_W + " x " + ClassicView.REF_H);
        pair("Library", reading ? "Being read" : lib.demo ? "Demo" : "Your music");
        gap(6);
        if (reading) {
            note("The music on this player is still being read. The lists fill in when that is done.");
        } else if (lib.demo) {
            note("Demo library: example titles with abstract covers. Nothing is playable until music is found on the player.");
        } else {
            String dir = folder(lib);
            note(dir.length() == 0 ? "Read from the music files on this player." : "Read from " + dir);
        }
    }

    /** The folder every song file sits under, "" when there is none (or no file paths at all). */
    private static String folder(Library lib) {
        String dir = null;
        List<Library.Song> all = new ArrayList<Library.Song>(lib.allSongs());
        all.addAll(lib.audiobooks);
        for (Library.Song s : all) {
            if (s.source == null) continue;
            String d = parent(s.source);
            if (dir == null) { dir = d; continue; }
            while (!(d.equals(dir) || d.startsWith(dir + "/") || d.startsWith(dir + "\\"))) {
                String up = parent(dir);
                if (up.equals(dir)) return "";
                dir = up;
            }
        }
        return dir == null ? "" : dir;
    }

    private static String parent(String path) {
        int i = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return i <= 0 ? path : path.substring(0, i);
    }
}

/**
 * Settings > Controls: what each button does, one heading per button. Every line says what the code does:
 * ClassicView (wheel, select, hold, back, holdMenu, playPause, next, previous) and the hold() of each screen.
 * A line here has to change with the code it describes; NavCrawl plays most of them (see its controls()).
 */
final class ControlsScreen extends TextScreen {
    ControlsScreen(ClassicView v) {
        super(v, "Controls");
        gap(4);
        head("Wheel");
        para("Moves through menus and lists, one row a click.");
        para("Turned fast in a long list, it speeds up. A to Z lists then show the letter you are at.");
        gap(10);
        head("Centre");
        para("Opens the row. On a song, plays it.");
        gap(10);
        head("Centre, held");
        para("On a song: adds it to " + OnTheGo.NAME + ".");
        para("On an album in a list: adds all its songs.");
        para("In " + OnTheGo.NAME + ": removes the song.");
        para("In Stations: hides the station.");
        para("On the letters of Search: deletes the last one.");
        para("On the stopwatch: back to zero.");
        para("On a movie in the list: forgets the place where you left it.");
        gap(10);
        head("Menu");
        para("Back one screen.");
        para("Held: straight to the main menu. The music keeps playing.");
        gap(10);
        head("Play / Pause");
        para("Plays or pauses, on any screen.");
        para("With nothing loaded, it starts all the songs.");
        gap(10);
        head("Next / Previous");
        para("Next: the next song.");
        para("Previous: the start of the song. In its first " + Playback.RESTART_MS / 1000 + " seconds: the song before.");
        gap(10);
        head("Now Playing");
        para("Wheel: volume.");
        para("Centre, then wheel: moves through the song, " + NowPlayingScreen.SCRUB_STEP_MS / 1000 + " seconds a click. "
                + "Turned fast in a long song, it speeds up. "
                + "Centre again to leave, or wait " + NowPlayingScreen.SCRUB_MS / 1000 + " seconds.");
        gap(10);
        head("Radio");
        para("Wheel: tunes. Centre, then wheel: volume. Centre again to tune, or wait " + TunerScreen.VOLUME_MS / 1000 + " seconds.");
        para("Next, Previous: the station after, the station before.");
        para("These and Play stay with the radio until a song or a movie is played.");
        gap(10);
        head("Movies");
        para("Wheel: volume.");
        para("Centre, then wheel: moves through the movie, as in Now Playing.");
        para("Next: " + MovieScreen.FORWARD_MS / 1000 + " seconds forward. Previous: " + MovieScreen.BACK_MS / 1000 + " seconds back.");
        para("Centre, held: audio and subtitles.");
        para("Menu: leaves the movie, and keeps your place.");
        gap(10);
        head("Screen Lock");
        para("In Extras. Every button is ignored until the centre is held.");
    }
}

/**
 * Settings > Legal, written in my own voice on purpose, with name and contact:
 * the tone stays. Every factual line in it is true: no frameworks, no libraries, one canvas, Android 4.2.
 */
final class LegalScreen extends TextScreen {
    static final String AUTHOR = "Ammar Ouhmoudou";
    static final String CONTACT = "linkedin.com/in/amm\u00e2r-ouhmoudou";

    LegalScreen(ClassicView v) {
        super(v, "Legal");
        gap(8);
        para("Platine is a project by " + AUTHOR + ". 17 years old. Antony, France.");
        note("Contact: " + CONTACT);
        gap(12);
        para("No frameworks. No libraries. One canvas. It runs on Android 4.2, a system from 2012. "
                + "It did not need to look this good. It does anyway.");
        gap(12);
        para("Not affiliated with any brand it may remind you of. The resemblance is called taste.");
        gap(12);
        para("Your music and its artwork belong to their owners. Platine only reads your files, and judges your "
                + "playlists in silence.");
        gap(12);
        para("The demo library and the radio station list are example data.");
        gap(12);
        para("Warranty: none. If it breaks, that is a skill issue.");
        gap(12);
        para("MIT License. All aura retained.");
        gap(12);
        note("Platine " + SettingsScreen.VERSION + " \u00b7 farming aura since 2026");
    }
}

/**
 * A question before something that cannot be undone: the message, then "Cancel" (highlighted first) and the action.
 * Cancel and Menu go back; the action row runs `action`, which decides where to go next.
 */
final class ConfirmScreen extends Screen {
    private final String headline, hint, yes;
    private final Runnable action;
    private int sel;                            // 0 = Cancel, 1 = the action

    /** hint may hold several lines separated by "\n". */
    ConfirmScreen(ClassicView v, String title, String headline, String hint, String yes, Runnable action) {
        super(v, title);
        this.headline = headline; this.hint = hint; this.yes = yes; this.action = action;
    }

    void wheel(int d) { sel = Math.max(0, Math.min(1, sel + d)); }

    Screen open() {
        if (sel == 1) action.run(); else v.pop();
        return null;
    }

    void draw(Canvas c) {
        Theme th = th();
        float rows = Theme.TITLE_H + 6 * Theme.ROW_H, max = ClassicView.REF_W - 32;
        // the message, centred in the space above the two rows
        String[] lines = hint == null || hint.length() == 0 ? new String[0] : hint.split("\n");
        float h = 28 + (lines.length > 0 ? 8 + lines.length * 20 : 0);
        float y = Theme.TITLE_H + (rows - Theme.TITLE_H - h) / 2;
        Paint p = v.type(Theme.STRONG, Theme.T_ROW, th.fg);
        String t = ClassicView.ellipsize(headline, p, max);
        c.drawText(t, (ClassicView.REF_W - p.measureText(t)) / 2, ClassicView.mid(p, y, 28), p);
        y += 28 + 8;
        p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
        for (String line : lines) {
            t = ClassicView.ellipsize(line, p, max);
            c.drawText(t, (ClassicView.REF_W - p.measureText(t)) / 2, ClassicView.mid(p, y, 20), p);
            y += 20;
        }

        v.fill(c, th.hair, 14, rows - Theme.HAIR, ClassicView.REF_W - 14, rows);
        for (int i = 0; i < 2; i++) {
            float ry = rows + i * Theme.ROW_H;
            boolean on = i == sel;
            if (on) v.fill(c, th.selFill(), 0, ry, ClassicView.REF_W, ry + Theme.ROW_H);
            p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
            c.drawText(i == 0 ? "Cancel" : yes, Theme.PAD_L, ClassicView.mid(p, ry, Theme.ROW_H), p);
        }
    }
}
