package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Music > Search. There is no keyboard, so the query is written with the wheel:
 * line 1 is the query with a caret, line 2 a strip of letters (A-Z, 0-9, space, then "Results"), the rest the live results.
 *
 * Strip: the wheel moves along it (it is a ring, so "Results" is also one step left of A), centre adds the letter,
 * holding the centre deletes the last one. "Results" moves the focus into the list: the wheel scrolls, centre opens an
 * album or an artist or plays a song, holding adds a song to On-The-Go, Menu goes back to the strip.
 */
final class SearchScreen extends Screen {
    static final int MAX_QUERY = 24, MAX_RESULTS = 50, ROWS = 6;
    static final float QUERY_Y = Theme.TITLE_H, STRIP_Y = QUERY_Y + Theme.ROW_H, LIST_Y = STRIP_Y + Theme.ROW_H;   // rows on the list grid
    static final float CELL = 30;                                // width of one letter of the strip

    private static final String KEYS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 ";
    private static final int RESULTS = KEYS.length();            // strip position of "Results", after the keys
    private static final String RESULTS_LABEL = "Results";

    private static final int ARTIST = 0, ALBUM = 1, SONG = 2;    // also the order inside one rank
    private static final String[] KIND = {"Artist", "Album", "Song"};

    /** One thing that can be found. */
    private static final class Entry {
        final int kind;
        final String label, key;         // key = the label as fold() writes it
        final Object ref;                // artist name, Library.Album or Library.Song
        int rank;                        // how well it matched the last query (0 is best)

        Entry(int kind, String label, Object ref) {
            this.kind = kind; this.label = label; this.ref = ref;
            key = fold(label);
        }
    }

    private static final Comparator<Entry> ORDER = new Comparator<Entry>() {
        public int compare(Entry a, Entry b) {
            if (a.rank != b.rank) return a.rank - b.rank;
            if (a.kind != b.kind) return a.kind - b.kind;
            return a.label.compareToIgnoreCase(b.label);
        }
    };

    private final StringBuilder query = new StringBuilder();
    private int key;                     // position on the strip
    private boolean inList;              // the focus: false = strip, true = result list
    private int sel, first;              // result list
    private List<Entry> index;           // everything searchable, built at the first search
    private final List<Entry> hits = new ArrayList<Entry>();
    private int total;                   // matches found; hits holds the first MAX_RESULTS
    private final Marquee marquee = new Marquee();               // the selected result when it is too long for its row

    SearchScreen(ClassicView v) { super(v, "Search"); }

    // ---- matching ----

    /**
     * What a name is compared by: lower case, accents removed, punctuation read as a space (apostrophes dropped),
     * because the strip can only write A-Z, 0-9 and space. "Harder, Better" -> "harder better", "Voilà" -> "voila".
     */
    static String fold(String s) {
        String d = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        boolean gap = false;
        for (int i = 0; i < d.length(); i++) {
            char ch = d.charAt(i);
            int t = Character.getType(ch);
            if (t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK) continue;    // the accent of a decomposed letter
            if (ch == '\'' || ch == '’' || ch == '`') continue;
            if (!Character.isLetterOrDigit(ch)) { gap = true; continue; }
            if (gap && b.length() > 0) b.append(' ');
            gap = false;
            ch = Character.toLowerCase(ch);
            switch (ch) {                                        // letters that have no accent to take off
                case 'ø': b.append('o'); break;             // o with stroke
                case 'đ': b.append('d'); break;             // d with stroke
                case 'ð': b.append('d'); break;             // eth
                case 'ł': b.append('l'); break;             // l with stroke
                case 'ı': b.append('i'); break;             // dotless i
                case 'ß': b.append("ss"); break;            // sharp s
                case 'æ': b.append("ae"); break;
                case 'œ': b.append("oe"); break;
                case 'þ': b.append("th"); break;            // thorn
                default: b.append(ch);
            }
        }
        return b.toString();
    }

    /** 0 = the name starts with the query, 1 = one of its words does, 2 = it is somewhere inside, -1 = no match. */
    private static int rank(String key, String q) {
        int at = key.indexOf(q);
        if (at < 0) return -1;
        if (at == 0) return 0;
        return key.indexOf(" " + q) >= 0 ? 1 : 2;
    }

    private List<Entry> buildIndex() {
        List<Entry> l = new ArrayList<Entry>();
        if (v.emptyLibrary) return l;
        Library lib = v.lib();
        for (String a : lib.artists()) l.add(new Entry(ARTIST, a, a));
        for (Library.Album a : lib.albums) l.add(new Entry(ALBUM, Library.label(a.title), a));
        for (Library.Song s : lib.allSongs()) l.add(new Entry(SONG, Library.label(s.title), s));
        return l;
    }

    /** The query changed: find again, best matches first, and start the list from the top. */
    private void search() {
        hits.clear();
        total = 0;
        sel = first = 0;
        marquee.reset();
        String q = fold(query.toString());
        if (q.length() == 0) return;
        if (index == null) index = buildIndex();
        for (Entry e : index) {
            int r = rank(e.key, q);
            if (r < 0) continue;
            e.rank = r;
            hits.add(e);
        }
        total = hits.size();
        Collections.sort(hits, ORDER);
        if (total > MAX_RESULTS) hits.subList(MAX_RESULTS, total).clear();
    }

    // ---- buttons ----

    void wheel(int d) {
        if (!inList) {
            int n = RESULTS + 1;
            key = ((key + d) % n + n) % n;
            return;
        }
        int n = sel + d;
        if (n < 0 || n >= hits.size()) return;
        sel = n;
        marquee.reset();
        if (sel < first) first = sel;
        if (sel >= first + ROWS) first = sel - ROWS + 1;
    }

    Screen open() {
        if (inList) return hits.isEmpty() ? null : open(hits.get(sel));
        if (key == RESULTS) {
            if (hits.isEmpty()) v.toast(query.length() == 0 ? "Choose a letter first" : v.reading() ? MusicScreens.READING : "No results");
            else inList = true;
            return null;
        }
        char ch = KEYS.charAt(key);
        boolean spaceNow = ch == ' ' && (query.length() == 0 || query.charAt(query.length() - 1) == ' ');
        if (spaceNow || query.length() >= MAX_QUERY) return null;    // no leading or double space
        query.append(ch);
        search();
        return null;
    }

    private Screen open(Entry e) {
        if (e.kind == ALBUM) return new AlbumSongsScreen(v, (Library.Album) e.ref);
        if (e.kind == ARTIST) return artist((String) e.ref);
        // a song: the queue is the songs that were found, in the order shown
        List<Library.Song> songs = new ArrayList<Library.Song>();
        int at = 0;
        for (Entry h : hits) {
            if (h.kind != SONG) continue;
            if (h == e) at = songs.size();
            songs.add((Library.Song) h.ref);
        }
        v.playback().play(songs, at);
        return new NowPlayingScreen(v);
    }

    /** An artist that was found: straight to the album when there is only one, else the same screen as Music > Artists. */
    private Screen artist(String name) {
        List<Library.Album> albums = v.lib().albumsBy(name);
        if (albums.isEmpty()) return null;
        if (albums.size() == 1) return new AlbumSongsScreen(v, albums.get(0));
        return new MusicScreens.ArtistAlbums(v, name);
    }

    void hold() {
        if (inList) {
            if (!hits.isEmpty() && hits.get(sel).kind == SONG) OnTheGo.add(v, (Library.Song) hits.get(sel).ref);
            return;
        }
        if (query.length() == 0) return;
        query.deleteCharAt(query.length() - 1);
        search();
    }

    /** Menu in the list goes back to the strip; Menu on the strip leaves the screen. */
    boolean back() {
        if (!inList) return false;
        inList = false;
        return true;
    }

    int tickMs() { return marquee.tickMs(); }

    // ---- drawing ----

    void draw(Canvas c) {
        queryLine(c);
        strip(c);
        results(c);
    }

    /** Line 1: the query and its caret; on the right, how many things match. */
    private void queryLine(Canvas c) {
        Theme th = th();
        float right = ClassicView.REF_W - Theme.PAD_R;
        if (query.length() > 0 && !v.reading()) {             // "0 results" would be a count of music not read yet
            String n = total > MAX_RESULTS ? MAX_RESULTS + " of " + total : total == 1 ? "1 result" : total + " results";
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
            float nw = p.measureText(n);
            c.drawText(n, right - nw, ClassicView.mid(p, QUERY_Y, Theme.ROW_H), p);
            right -= nw + 16;
        }
        float x = Theme.PAD_L;
        if (query.length() == 0) {
            Paint p = v.type(Theme.REGULAR, Theme.T_ROW, th.dim);
            c.drawText("Songs, albums, artists", x + 10, ClassicView.mid(p, QUERY_Y, Theme.ROW_H), p);
        } else {
            Paint p = v.type(Theme.REGULAR, Theme.T_ROW, th.fg);
            String q = query.toString();
            float max = right - 6 - x;
            // too long for the line: keep the end, where the caret is
            for (int cut = 1; p.measureText(q) > max && cut < query.length(); cut++) q = "…" + query.substring(cut);
            c.drawText(q, x, ClassicView.mid(p, QUERY_Y, Theme.ROW_H), p);
            x += p.measureText(q) + 2;
        }
        v.fill(c, inList ? th.dim : th.fg, x, QUERY_Y + 9, x + 2, QUERY_Y + Theme.ROW_H - 9);
    }

    private float cellWidth(int i) {
        if (i != RESULTS) return CELL;
        return v.type(Theme.REGULAR, Theme.T_ROW, 0).measureText(RESULTS_LABEL) + 28;
    }

    /** Line 2: the strip. The chosen item sits in the middle, inverted; the others run off both edges. */
    private void strip(Canvas c) {
        Theme th = th();
        int n = RESULTS + 1;
        float bottom = STRIP_Y + Theme.ROW_H, mid = ClassicView.REF_W / 2f;
        v.fill(c, th.hair, 0, STRIP_Y - Theme.HAIR, ClassicView.REF_W, STRIP_Y);
        v.fill(c, th.hair, 0, bottom - Theme.HAIR, ClassicView.REF_W, bottom);   // inside the strip: the first result starts right below
        c.save();
        c.clipRect(0, STRIP_Y, ClassicView.REF_W, bottom);
        float w = cellWidth(key), l = mid - w / 2;
        cell(c, key, l, w, true);
        float x = l + w;
        for (int k = 1; k < n && x < ClassicView.REF_W; k++) {
            int i = (key + k) % n;
            float cw = cellWidth(i);
            cell(c, i, x, cw, false);
            x += cw;
        }
        x = l;
        for (int k = 1; k < n && x > 0; k++) {
            int i = ((key - k) % n + n) % n;
            float cw = cellWidth(i);
            x -= cw;
            cell(c, i, x, cw, false);
        }
        c.restore();
    }

    private void cell(Canvas c, int i, float x, float w, boolean chosen) {
        Theme th = th();
        boolean on = chosen && !inList;                           // one inverted bar on the screen: in the list it is the row
        if (on) v.fill(c, th.selFill(), x, STRIP_Y, x + w, STRIP_Y + Theme.ROW_H);
        int col = on ? th.selText() : chosen || !inList ? th.fg : th.dim;
        if (chosen && inList) v.fill(c, th.fg, x + 14, STRIP_Y + Theme.ROW_H - 3, x + w - 14, STRIP_Y + Theme.ROW_H);
        if (i < RESULTS && KEYS.charAt(i) == ' ') {
            // space: a flat tray, drawn (the Y1's font has no glyph for it)
            float cx = x + w / 2, by = STRIP_Y + 27;
            v.fill(c, col, cx - 8, by - 2, cx + 8, by);
            v.fill(c, col, cx - 8, by - 7, cx - 6, by);
            v.fill(c, col, cx + 6, by - 7, cx + 8, by);
            return;
        }
        String t = i == RESULTS ? RESULTS_LABEL : KEYS.substring(i, i + 1);
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, col);
        c.drawText(t, x + (w - p.measureText(t)) / 2, ClassicView.mid(p, STRIP_Y, Theme.ROW_H), p);
    }

    /** Below: what matches, or what to do when nothing is listed. */
    private void results(Canvas c) {
        Theme th = th();
        if (hits.isEmpty()) {
            if (query.length() == 0) message(c, null, "Turn the wheel to choose a letter", "Centre adds it, hold deletes the last one");
            else if (v.reading()) message(c, MusicScreens.READING, "Nothing can be found before it is done", null);
            else message(c, "No results", "Hold the centre button to delete a letter", null);
            return;
        }
        boolean bar = hits.size() > ROWS;
        marquee.begin();
        for (int k = 0; k < ROWS; k++) {
            int i = first + k;
            if (i >= hits.size()) break;
            Entry e = hits.get(i);
            float y = LIST_Y + k * Theme.ROW_H, right = ClassicView.REF_W - Theme.PAD_R;
            boolean on = inList && i == sel;
            if (on) v.fill(c, th.selFill(), 0, y, ClassicView.REF_W, y + Theme.ROW_H);
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, on ? ClassicView.mix(th.selFill(), th.selText(), 0.72f) : th.dim);
            float kw = p.measureText(KIND[e.kind]);
            c.drawText(KIND[e.kind], right - kw, ClassicView.mid(p, y, Theme.ROW_H), p);
            p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
            marquee.draw(c, e.label, Theme.PAD_L, y, right - kw - 12 - Theme.PAD_L, p, i, on && !v.still && v.top() == this);
        }
        marquee.end();
        if (bar) {
            // same scrollbar as the lists: hairline track, dim thumb
            float t = LIST_Y + 5, b = ClassicView.REF_H - 6, h = b - t;
            v.r.set(472, t, 477, b);
            v.fp.setColor(th.hair);
            c.drawRoundRect(v.r, 2.5f, 2.5f, v.fp);
            v.r.set(472, t + h * first / hits.size(), 477, t + h * (first + ROWS) / hits.size());
            v.fp.setColor(th.dim);
            c.drawRoundRect(v.r, 2.5f, 2.5f, v.fp);
        }
    }

    /** A headline (or none) and up to two dim lines, centred in the result area: the empty state of this screen. */
    private void message(Canvas c, String headline, String line1, String line2) {
        Theme th = th();
        int lines = line2 == null ? 1 : 2;
        float h = (headline == null ? 0 : 28 + 8) + lines * 20;
        float y = LIST_Y + (ClassicView.REF_H - LIST_Y - h) / 2;
        if (headline != null) {
            Paint p = v.type(Theme.STRONG, Theme.T_ROW, th.fg);
            c.drawText(headline, (ClassicView.REF_W - p.measureText(headline)) / 2, ClassicView.mid(p, y, 28), p);
            y += 28 + 8;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th.dim);
        c.drawText(line1, (ClassicView.REF_W - p.measureText(line1)) / 2, ClassicView.mid(p, y, 20), p);
        if (line2 != null) c.drawText(line2, (ClassicView.REF_W - p.measureText(line2)) / 2, ClassicView.mid(p, y + 20, 20), p);
    }
}
