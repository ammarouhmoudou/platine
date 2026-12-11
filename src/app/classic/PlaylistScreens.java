package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.List;

/**
 * The On-The-Go playlist: the one playlist built on the player itself, by holding the centre button on a song.
 * It is saved in pref "otg" as the songs' sources, one per line. A source the library does not know (the card
 * changed, the library is still loading) is skipped in the lists but kept in the pref.
 */
final class OnTheGo {
    static final String KEY = "otg", NAME = "On-The-Go";

    private OnTheGo() { }

    /** The saved sources, in playlist order. */
    static List<String> sources(ClassicView v) {
        List<String> l = new ArrayList<String>();
        for (String s : v.pref(KEY).split("\n")) if (s.length() > 0) l.add(s);
        return l;
    }

    static void save(ClassicView v, List<String> sources) {
        StringBuilder b = new StringBuilder();
        for (String s : sources) {
            if (b.length() > 0) b.append('\n');
            b.append(s);
        }
        v.setPref(KEY, b.toString());
    }

    /** The songs that are in the library right now. */
    static List<Library.Song> songs(ClassicView v) {
        List<Library.Song> l = new ArrayList<Library.Song>();
        if (v.emptyLibrary) return l;                               // the demo of a player with no music on it
        Library lib = v.lib();
        for (String src : sources(v)) {
            Library.Song s = lib.bySource(src);
            if (s != null) l.add(s);
        }
        return l;
    }

    /** Hold on a song: adds it at the end and says so. A song without a file (the demo) cannot be saved. */
    static void add(ClassicView v, Library.Song s) {
        if (s == null) return;
        if (s.source == null) { v.toast("Demo songs cannot be added"); return; }
        if (s.source.indexOf('\n') >= 0) { v.toast("This song cannot be added"); return; }   // would split in the pref
        List<String> l = sources(v);
        if (l.contains(s.source)) { v.toast("Already in " + NAME); return; }
        l.add(s.source);
        save(v, l);
        v.toast("Added to " + NAME);
    }
}

/** Music > Playlists: one playlist for now, On-The-Go, with its song count. */
final class PlaylistsScreen extends MenuScreen {
    private int songs;

    PlaylistsScreen(final ClassicView v) {
        super(v, "Playlists", false);
        // while the music is being read no saved song can be found yet: that is not a count of 0
        add(Item.opens(OnTheGo.NAME, () -> new OnTheGoScreen(v)).value(() -> v.reading() ? "..." : String.valueOf(songs)));
        songs = OnTheGo.songs(v).size();
    }

    // counted when the screen comes on top, not at every draw: each source is looked up in the whole library
    void onShow() { songs = OnTheGo.songs(v).size(); }

    void draw(Canvas c) {
        super.draw(c);
        footer(c, "Hold the centre button on a song to add it", null);
    }
}

/**
 * The On-The-Go playlist: centre plays from that song, holding the centre removes it; the last row empties the list,
 * after a question (ConfirmScreen): there is no way to get the list back.
 */
final class OnTheGoScreen extends ListScreen {
    private final List<Library.Song> songs = new ArrayList<Library.Song>();
    private final List<Integer> at = new ArrayList<Integer>();      // where each listed song sits in the saved sources

    OnTheGoScreen(ClassicView v) {
        super(v, OnTheGo.NAME, false, FOOT);
        rebuild();
    }

    private void rebuild() {
        songs.clear();
        at.clear();
        List<String> raw = OnTheGo.sources(v);
        Library lib = v.lib();
        for (int i = 0; i < raw.size() && !v.emptyLibrary; i++) {
            Library.Song s = lib.bySource(raw.get(i));
            if (s == null) continue;
            songs.add(s);
            at.add(i);
        }
        scroll();
    }

    void onShow() { rebuild(); }

    /** The songs, then "Clear Playlist". An empty playlist has no rows at all: the empty state shows. */
    int count() { return songs.isEmpty() ? 0 : songs.size() + 1; }

    private boolean clearRow(int i) { return i == songs.size(); }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        float right = w - Theme.PAD_R;
        if (clearRow(i)) {
            Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
            c.drawText("Clear Playlist", Theme.PAD_L, ClassicView.mid(p, y, Theme.ROW_H), p);
            return;
        }
        Library.Song s = songs.get(i);
        String title = Library.label(s.title);
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, th.fg);
        float tw = p.measureText(title);
        // right side: the hint on the selected row, else the artist when it fits next to the title
        String side = on ? "Hold to remove" : s.artist;
        p = v.type(Theme.REGULAR, Theme.T_SMALL, on ? ClassicView.mix(th.selFill(), th.selText(), 0.72f) : th.dim);
        float sw = p.measureText(side);
        if (side.length() > 0 && (on || Theme.PAD_L + tw + 16 + sw <= right)) {
            c.drawText(side, right - sw, ClassicView.mid(p, y, Theme.ROW_H), p);
            right -= sw + 12;
        }
        p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
        rowText(c, title, Theme.PAD_L, y, right - Theme.PAD_L, p, on);
    }

    Screen open() {
        if (songs.isEmpty()) return null;
        if (clearRow(sel)) {
            int n = songs.size();
            return new ConfirmScreen(v, "Clear Playlist", "Clear " + OnTheGo.NAME + "?",
                    (n == 1 ? "1 song leaves" : n + " songs leave") + " the playlist\nYour music is not touched",
                    "Clear Playlist", () -> {
                        OnTheGo.save(v, new ArrayList<String>());   // sources the library does not know go too
                        v.pop();                                    // back here: onShow() finds the list empty
                        v.toast("Playlist cleared");
                    });
        }
        v.playback().play(songs, sel);
        return new NowPlayingScreen(v);
    }

    void hold() {
        if (songs.isEmpty() || clearRow(sel)) return;
        List<String> raw = OnTheGo.sources(v);
        int k = at.get(sel);
        if (k < raw.size()) raw.remove(k);
        OnTheGo.save(v, raw);
        rebuild();
        v.toast("Removed from " + OnTheGo.NAME);
    }

    // The second line: an album held in a list goes in whole, and only Settings > Controls says so besides this.
    void empty(Canvas c) {
        MusicScreens.nothing(v, c, OnTheGo.NAME + " is empty",
                "Hold the centre button on any song to add it\nOn an album in a list, it adds the whole album");
    }

    void draw(Canvas c) {
        super.draw(c);
        if (songs.isEmpty()) return;
        scrollbar(c);
        int ms = 0;
        for (Library.Song s : songs) ms += s.lengthMs;
        footer(c, songs.size() + (songs.size() == 1 ? " song" : " songs"), ms > 0 ? length(ms / 1000) : null);
    }

    /** "m:ss", or "h:mm:ss" from one hour up. */
    private static String length(int s) {
        if (s < 3600) return Library.time(s);
        return (s / 3600) + ":" + (s % 3600 < 600 ? "0" : "") + Library.time(s % 3600);
    }
}
