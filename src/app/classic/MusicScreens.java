package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Music browsing: Artists, Albums, Songs, Genres, Composers, Audiobooks, and the lists between them and a song.
 * Centre on a song plays it inside the list it was picked from and opens Now Playing; holding the centre adds it to
 * On-The-Go. A list is built once, when its screen opens: a new library resets the screen stack, so none goes stale.
 *
 * This class holds what those screens share: the row styles, the two base lists, the On-The-Go "add".
 */
final class MusicScreens {
    private MusicScreens() { }

    static final float THUMB = 30;                          // cover thumbnail; also the track-number column
    static final float TEXT_X = Theme.PAD_L + THUMB + 10;   // where a row's text starts after either of them
    static final float GAP = 16;                            // least space between a title and the value on its right
    static final float TITLE_MAX = 320;                     // a title in the title bar must stop before the mark and the clock
    static final String NO_MUSIC = "Music you copy to the player shows here";
    static final String READING = "Reading your music…";

    /** No music to list: nothing was found, or the demo of an empty player is on. */
    static boolean noMusic(ClassicView v) { return v.emptyLibrary || v.lib().albums.isEmpty(); }

    /**
     * The empty state of a music screen: a headline and a hint, as EmptyScreen. While the music is still being read
     * for the first time (ClassicView.startReading) it says that instead: an empty list then does not mean an
     * empty player.
     */
    static void nothing(ClassicView v, Canvas c, String headline, String hint) {
        if (v.reading()) EmptyScreen.paint(v, c, READING, "");
        else EmptyScreen.paint(v, c, headline, hint);
    }

    static List<Library.Album> albums(ClassicView v) {
        return noMusic(v) ? new ArrayList<Library.Album>() : v.lib().albums;
    }

    static List<Library.Song> songs(ClassicView v) {
        return noMusic(v) ? new ArrayList<Library.Song>() : v.lib().allSongs();
    }

    /**
     * A screen title that fits the title bar. The bar draws titles in spaced capitals and does not shorten them,
     * so a long album or genre name would run under the clock.
     */
    static String barTitle(ClassicView v, String title) {
        String t = Library.label(title);
        Paint p = v.type(Theme.STRONG, Theme.T_CAPS, v.th().dim);
        if (capsWidth(t, p) <= TITLE_MAX) return t;
        int n = t.length();
        while (n > 1 && capsWidth(t.substring(0, n).trim() + "…", p) > TITLE_MAX) n--;
        return t.substring(0, n).trim() + "…";
    }

    private static float capsWidth(String t, Paint p) {
        return ClassicView.width(t.toUpperCase(Locale.US), p, Theme.CAPS_TRACK);
    }

    /** "m:ss", or "h:mm:ss" from one hour up. */
    static String length(int ms) {
        int s = ms / 1000;
        if (s < 3600) return Library.time(s);
        return (s / 3600) + ":" + (s % 3600 < 600 ? "0" : "") + Library.time(s % 3600);
    }

    static String count(int n, String one, String many) { return n + " " + (n == 1 ? one : many); }

    // ---- On-The-Go: pref "otg" holds the songs' sources, one per line ----

    static void addToOnTheGo(ClassicView v, Library.Song song) { addToOnTheGo(v, Collections.singletonList(song)); }

    /** Appends the songs that are not in the playlist yet and says what happened in a toast. */
    static void addToOnTheGo(ClassicView v, List<Library.Song> songs) {
        String saved = v.pref("otg");
        StringBuilder list = new StringBuilder(saved);
        int added = 0, playable = 0;
        for (Library.Song s : songs) {
            if (s.source == null || s.source.length() == 0) continue;      // demo songs have no file to point at
            playable++;
            if (("\n" + list + "\n").indexOf("\n" + s.source + "\n") >= 0) continue;
            if (list.length() > 0) list.append('\n');
            list.append(s.source);
            added++;
        }
        if (added > 0) v.setPref("otg", list.toString());
        if (added > 1) v.toast("Added " + added + " songs to On-The-Go");
        else if (added == 1) v.toast("Added to On-The-Go");
        else if (playable > 0) v.toast("Already in On-The-Go");
        else v.toast(v.lib().demo ? "Demo songs cannot be added" : "Nothing to add");
    }

    // ---- row styles ----

    /** A row that opens a list: the label from x, ">" when selected. */
    static void labelRow(ListScreen l, Canvas c, String label, float x, float y, float w, boolean on) {
        ClassicView v = l.v;
        Theme th = v.th();
        float right = w - Theme.PAD_R;
        if (on) {
            v.chevron(c, right - 3 - 4.5f, y + Theme.ROW_H / 2f, th.selText());
            right -= 9 + 3 + 8;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
        l.rowText(c, label, x, y, right - x, p, on);
    }

    /** A song: its title from x. The song that is loaded carries the play / pause mark on the right. */
    static void songRow(ListScreen l, Canvas c, Library.Song s, float x, float y, float w, boolean on) {
        ClassicView v = l.v;
        Theme th = v.th();
        float right = w - Theme.PAD_R;
        Playback pb = v.playback();
        if (pb.current() == s) {
            mark(v, c, right - 9, y + Theme.ROW_H / 2f - 5, on ? th.selText() : th.dim, pb.playing());
            right -= 9 + 10;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
        l.rowText(c, Library.label(s.title), x, y, right - x, p, on);
    }

    /** The title bar's mark, 9 x 10 from (x, y): a triangle when playing, two bars when paused. */
    static void mark(ClassicView v, Canvas c, float x, float y, int color, boolean playing) {
        if (!playing) {
            v.fill(c, color, x, y, x + 3, y + 10);
            v.fill(c, color, x + 6, y, x + 9, y + 10);
            return;
        }
        Path tri = v.path();
        tri.moveTo(x, y);
        tri.lineTo(x + 9, y + 5);
        tri.lineTo(x, y + 10);
        tri.close();
        v.fp.setColor(color);
        c.drawPath(tri, v.fp);
    }

    /** An album: 30 px cover, title, and a value on the right (artist, year) when both fit; else ">" when selected. */
    static void albumRow(ListScreen l, Canvas c, Library.Album a, String value, float y, float w, boolean on) {
        ClassicView v = l.v;
        Theme th = v.th();
        v.cover(c, a, Theme.PAD_L, y + (Theme.ROW_H - THUMB) / 2, THUMB);
        float right = w - Theme.PAD_R;
        String title = Library.label(a.title);
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.dim);
        float base = ClassicView.mid(p, y, Theme.ROW_H);
        float vw = value.length() == 0 ? 0 : p.measureText(value);
        if (vw > 0 && p.measureText(title) + GAP + vw <= right - TEXT_X) {
            c.drawText(value, right - vw, base, p);
            right -= vw + GAP;
        } else if (on) {
            v.chevron(c, right - 3 - 4.5f, y + Theme.ROW_H / 2f, th.selText());
            right -= 9 + 3 + 8;
        }
        p.setColor(on ? th.selText() : th.fg);
        l.rowText(c, title, TEXT_X, y, right - TEXT_X, p, on);
    }

    // ---- base lists ----

    /** A list of names (artists, genres, composers): centre opens what open(name) returns. */
    abstract static class Names extends ListScreen {
        final List<String> names;
        private final String none;                          // headline when the list is empty

        Names(ClassicView v, String title, List<String> names, String none) {
            super(v, title);
            this.names = names; this.none = none;
        }

        abstract Screen open(String name);

        int count() { return names.size(); }

        void row(Canvas c, int i, float y, float w, boolean on) { labelRow(this, c, names.get(i), Theme.PAD_L, y, w, on); }

        Screen open() { return names.isEmpty() ? null : open(names.get(sel)); }

        String sortKey(int i) { return names.get(i); }      // the library hands these lists over A-Z

        void empty(Canvas c) { nothing(v, c, none, NO_MUSIC); }

        void draw(Canvas c) {
            super.draw(c);
            scrollbar(c);
        }
    }

    /**
     * A list of songs. Centre plays the row with the whole list as the queue and opens Now Playing;
     * holding the centre adds the row to On-The-Go. Also what a genre, a composer and "All Songs" open.
     */
    static class SongList extends ListScreen {
        final List<Library.Song> songs;
        boolean byTitle;                                    // the songs are in A-Z order of their titles (see sortKey)

        SongList(ClassicView v, String title, List<Library.Song> songs) { this(v, title, songs, 0); }

        SongList(ClassicView v, String title, List<Library.Song> songs, float foot) {
            super(v, barTitle(v, title), false, foot);
            this.songs = songs;
        }

        int count() { return songs.size(); }

        void row(Canvas c, int i, float y, float w, boolean on) { songRow(this, c, songs.get(i), Theme.PAD_L, y, w, on); }

        String sortKey(int i) { return byTitle ? songs.get(i).title : null; }

        /** A list cut out of Library.allSongs(), which is A-Z by title: a genre, a composer. */
        static SongList byTitle(ClassicView v, String title, List<Library.Song> songs) {
            SongList l = new SongList(v, title, songs);
            l.byTitle = true;
            return l;
        }

        Screen open() {
            if (songs.isEmpty()) return null;
            v.playback().play(songs, sel);
            return new NowPlayingScreen(v);
        }

        void hold() { if (!songs.isEmpty()) addToOnTheGo(v, songs.get(sel)); }

        void empty(Canvas c) { nothing(v, c, "No songs", NO_MUSIC); }

        void draw(Canvas c) {
            super.draw(c);
            scrollbar(c);
        }
    }

    /** One artist: "All Songs" when there are several albums, then the albums (cover, title, year). */
    static final class ArtistAlbums extends ListScreen {
        final List<Library.Album> albums;
        private final int lead;                             // 1 when row 0 is "All Songs"

        ArtistAlbums(ClassicView v, String artist) {
            super(v, barTitle(v, artist));
            albums = noMusic(v) ? new ArrayList<Library.Album>() : v.lib().albumsBy(artist);
            lead = albums.size() > 1 ? 1 : 0;
        }

        int count() { return albums.size() + lead; }

        void row(Canvas c, int i, float y, float w, boolean on) {
            if (i < lead) labelRow(this, c, "All Songs", TEXT_X, y, w, on);
            else albumRow(this, c, albums.get(i - lead), albums.get(i - lead).year, y, w, on);
        }

        Screen open() {
            if (count() == 0) return null;
            if (sel >= lead) return new AlbumSongsScreen(v, albums.get(sel - lead));
            List<Library.Song> all = new ArrayList<Library.Song>();     // album after album, each in track order
            for (Library.Album a : albums) all.addAll(a.songs);
            return new SongList(v, "All Songs", all);
        }

        /** Holding an album adds all of it. */
        void hold() { if (sel >= lead && sel - lead < albums.size()) addToOnTheGo(v, albums.get(sel - lead).songs); }

        void empty(Canvas c) { nothing(v, c, "No albums", NO_MUSIC); }

        void draw(Canvas c) {
            super.draw(c);
            scrollbar(c);
        }
    }
}

/** Music > Artists: album artists A-Z, then that artist's albums, then the songs. */
final class ArtistsScreen extends MusicScreens.Names {
    ArtistsScreen(ClassicView v) {
        super(v, "Artists", MusicScreens.noMusic(v) ? new ArrayList<String>() : v.lib().artists(), "No artists");
    }

    Screen open(String name) { return new MusicScreens.ArtistAlbums(v, name); }
}

/** Music > Albums: cover thumbnail, title, artist. Centre opens the album; holding it adds the whole album to On-The-Go. */
final class AlbumsScreen extends ListScreen {
    private final List<Library.Album> albums;
    private boolean byTitle = true;                         // A-Z by title (Library.A_Z): so the readers hand them over, the demo does not

    AlbumsScreen(ClassicView v) {
        super(v, "Albums");
        albums = MusicScreens.albums(v);
        for (int i = 1; i < albums.size() && byTitle; i++) {
            byTitle = Library.A_Z.compare(albums.get(i - 1).title, albums.get(i).title) <= 0;
        }
    }

    String sortKey(int i) { return byTitle ? albums.get(i).title : null; }

    int count() { return albums.size(); }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Library.Album a = albums.get(i);
        MusicScreens.albumRow(this, c, a, a.artist, y, w, on);
    }

    Screen open() { return albums.isEmpty() ? null : new AlbumSongsScreen(v, albums.get(sel)); }

    void hold() { if (!albums.isEmpty()) MusicScreens.addToOnTheGo(v, albums.get(sel).songs); }

    void empty(Canvas c) { MusicScreens.nothing(v, c, "No albums", MusicScreens.NO_MUSIC); }

    void draw(Canvas c) {
        super.draw(c);
        scrollbar(c);
    }
}

/** Music > Songs: every song A-Z. */
final class SongsScreen extends MusicScreens.SongList {
    SongsScreen(ClassicView v) {
        super(v, "Songs", MusicScreens.songs(v));
        byTitle = true;
    }
}

/** Music > Genres, then the songs of one. Songs without the tag sit under "Unknown". */
final class GenresScreen extends MusicScreens.Names {
    GenresScreen(ClassicView v) {
        super(v, "Genres", MusicScreens.noMusic(v) ? new ArrayList<String>() : v.lib().genres(), "No genres");
    }

    Screen open(String name) { return MusicScreens.SongList.byTitle(v, name, v.lib().songsInGenre(name)); }
}

/** Music > Composers, then the songs of one. Songs without the tag sit under "Unknown". */
final class ComposersScreen extends MusicScreens.Names {
    ComposersScreen(ClassicView v) {
        super(v, "Composers", MusicScreens.noMusic(v) ? new ArrayList<String>() : v.lib().composers(), "No composers");
    }

    Screen open(String name) { return MusicScreens.SongList.byTitle(v, name, v.lib().songsBy(name)); }
}

/** Music > Audiobooks. Centre plays one book on its own: the next button must not jump into another book. */
final class AudiobooksScreen extends MusicScreens.SongList {
    AudiobooksScreen(ClassicView v) {
        super(v, "Audiobooks", v.emptyLibrary ? new ArrayList<Library.Song>() : v.lib().audiobooks);
    }

    Screen open() {
        if (songs.isEmpty()) return null;
        v.playback().play(Collections.singletonList(songs.get(sel)), 0);
        return new NowPlayingScreen(v);
    }

    void empty(Canvas c) { MusicScreens.nothing(v, c, "Reading with your ears?", "No audiobooks yet\nPut MP3s in the Audiobooks folder"); }
}

/**
 * One album's songs (title = the album's title). Album Flow opens it too.
 * Rows: track number in a 30 px column, title. Footer: "artist · year", and the total time.
 */
final class AlbumSongsScreen extends MusicScreens.SongList {
    final Library.Album album;
    private final String by, total;                         // the footer, worked out once

    AlbumSongsScreen(ClassicView v, Library.Album album) {
        super(v, album.title, album.songs, FOOT);
        this.album = album;
        // a total is only true when every song has a length; otherwise say how many songs the album holds
        boolean timed = !album.songs.isEmpty();
        for (Library.Song s : album.songs) if (s.lengthMs <= 0) timed = false;
        total = timed ? MusicScreens.length(album.lengthMs()) : MusicScreens.count(album.tracks(), "song", "songs");
        String artist = Library.label(album.artist);
        Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, th().dim);
        float room = ClassicView.REF_W - 2 * 14 - p.measureText(total) - MusicScreens.GAP;
        by = ClassicView.ellipsize(album.year.length() == 0 ? artist : artist + " · " + album.year, p, room);
    }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        Library.Song s = songs.get(i);
        if (s.trackNo > 0) {
            String n = String.valueOf(s.trackNo);
            Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? ClassicView.mix(th.selFill(), th.selText(), 0.72f) : th.dim);
            if (p.measureText(n) > MusicScreens.THUMB) p.setTextSize(Theme.T_SMALL);    // three digits and more
            c.drawText(n, Theme.PAD_L + MusicScreens.THUMB - p.measureText(n), ClassicView.mid(p, y, Theme.ROW_H), p);
        }
        MusicScreens.songRow(this, c, s, MusicScreens.TEXT_X, y, w, on);
    }

    void empty(Canvas c) {
        if (v.lib().demo) EmptyScreen.paint(v, c, "No songs listed", "Demo album: it has no track list");
        else EmptyScreen.paint(v, c, "No songs", "This album is empty");
    }

    void draw(Canvas c) {
        super.draw(c);
        footer(c, by, total);
    }
}
