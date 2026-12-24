package app.classic;

import android.graphics.Bitmap;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * The music the launcher shows: albums with their songs and cover art.
 * On the Y1 it comes from Android's media index (MediaLibrary); in the PC emulator from the MP3 tags
 * (preview/.../Id3Scanner); with no music found, the demo below (Daft Punk titles, abstract shapes for covers).
 */
final class Library {

    /** Label for an empty genre / composer / artist tag in lists. */
    static final String UNKNOWN = "Unknown";

    static final class Song {
        String title, artist = "", genre = "", composer = "";   // never null; "" = no tag
        String source;               // what the audio backend opens (a file path); null = not playable (demo)
        int trackNo, lengthMs;       // 0 = unknown
        Album album;                 // null only for a loose file (an audiobook outside any album)
        private String key;          // sortKey(title), kept: sorting asks for it many times per song

        Song(String title, Album album) { this.title = title == null ? "" : title; this.album = album; }
    }

    static final class Album {
        final String title, artist, year;
        final List<Song> songs = new ArrayList<Song>();
        int trackCount;              // can be more than songs.size() in the demo
        Bitmap art;                  // decoded cover, already reduced to about 330 px; null = draw `shape`
        int shape;                   // abstract cover 1-8 (board classes c1-c8)

        Album(String title, String artist, String year) {
            this.title = title == null ? "" : title; this.artist = artist == null ? "" : artist; this.year = year == null ? "" : year;
        }

        int tracks() { return Math.max(trackCount, songs.size()); }

        /** Appends a song: the album's artist and the next track number until the caller sets its own. */
        Song add(String title) {
            Song s = new Song(title, this);
            s.artist = artist;
            s.trackNo = songs.size() + 1;
            songs.add(s);
            return s;
        }

        int lengthMs() {
            int n = 0;
            for (Song s : songs) n += s.lengthMs;
            return n;
        }
    }

    final List<Album> albums;
    final List<Song> audiobooks;
    final boolean demo;
    // Both are built on first use and then kept: the reader fills a library before it hands it over, nothing adds later.
    private List<Song> all;                  // every album song, A-Z
    private Map<String, Song> sources;       // songs and audiobooks by source, see bySource()

    Library(List<Album> albums, List<Song> audiobooks, boolean demo) {
        this.albums = albums == null ? new ArrayList<Album>() : albums;
        this.audiobooks = audiobooks == null ? new ArrayList<Song>() : audiobooks;
        this.demo = demo;
    }

    /** Real music when there is some, otherwise the demo. */
    static Library of(List<Album> found) { return of(found, null); }

    static Library of(List<Album> found, List<Song> audiobooks) {
        if (found == null || found.isEmpty()) return demo();
        return new Library(found, audiobooks, false);
    }

    // ---- views of the library (lists are A-Z, ignoring case and accents) ----

    /**
     * What a name is sorted by: lower case, accents removed, so "Étoile" sits with the E's and not after Z.
     * Punctuation stays (SearchScreen.fold() is the version that drops it). "Ça ira" -> "ca ira", "Øye" -> "oye".
     */
    static String sortKey(String s) {
        if (s == null) return "";
        s = s.trim();
        boolean ascii = true;
        for (int i = 0; i < s.length() && ascii; i++) ascii = s.charAt(i) < 0x80;
        if (ascii) return s.toLowerCase(Locale.ROOT);            // most names: nothing to take off
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) {
            char ch = d.charAt(i);
            int t = Character.getType(ch);
            if (t == Character.NON_SPACING_MARK || t == Character.ENCLOSING_MARK) continue;    // the accent of a decomposed letter
            plain(Character.toLowerCase(ch), b);
        }
        return b.toString();
    }

    /** Appends a lower-case character; the letters that have no accent to take off are written as their base letters. */
    static void plain(char ch, StringBuilder b) {
        switch (ch) {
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

    /** The order of every A-Z list: by sortKey; names that differ only by an accent keep one fixed order. */
    static final Comparator<String> A_Z = new Comparator<String>() {
        public int compare(String a, String b) { return order(sortKey(a), sortKey(b), a, b); }
    };

    private static int order(String keyA, String keyB, String a, String b) {
        int c = keyA.compareTo(keyB);
        if (c == 0) c = a.compareToIgnoreCase(b);
        return c != 0 ? c : a.compareTo(b);
    }

    private static final Comparator<Song> BY_TITLE = new Comparator<Song>() {
        public int compare(Song a, Song b) {
            if (a.key == null) a.key = sortKey(a.title);
            if (b.key == null) b.key = sortKey(b.title);
            return order(a.key, b.key, a.title, b.title);
        }
    };

    /** A set that ignored case, as a list in A-Z order. */
    private static List<String> sorted(TreeSet<String> set) {
        List<String> l = new ArrayList<String>(set);
        Collections.sort(l, A_Z);
        return l;
    }

    /** "" or null reads as "Unknown". */
    static String label(String tag) { return tag == null || tag.trim().length() == 0 ? UNKNOWN : tag.trim(); }

    /** Every song that sits in an album, A-Z by title. Audiobooks are not in it. */
    List<Song> allSongs() {
        if (all == null) {
            List<Song> l = new ArrayList<Song>();
            for (Album a : albums) l.addAll(a.songs);
            Collections.sort(l, BY_TITLE);
            all = l;
        }
        return all;
    }

    /** Album artists. */
    List<String> artists() {
        TreeSet<String> set = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Album a : albums) set.add(label(a.artist));
        return sorted(set);
    }

    List<Album> albumsBy(String artist) {
        List<Album> l = new ArrayList<Album>();
        for (Album a : albums) if (label(a.artist).equalsIgnoreCase(artist)) l.add(a);
        return l;
    }

    List<String> genres() {
        TreeSet<String> set = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Song s : allSongs()) set.add(label(s.genre));
        return sorted(set);
    }

    List<Song> songsInGenre(String g) {
        List<Song> l = new ArrayList<Song>();
        for (Song s : allSongs()) if (label(s.genre).equalsIgnoreCase(g)) l.add(s);
        return l;
    }

    List<String> composers() {
        TreeSet<String> set = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Song s : allSongs()) set.add(label(s.composer));
        return sorted(set);
    }

    List<Song> songsBy(String composer) {
        List<Song> l = new ArrayList<Song>();
        for (Song s : allSongs()) if (label(s.composer).equalsIgnoreCase(composer)) l.add(s);
        return l;
    }

    /**
     * The song (or audiobook) with this source, or null. Sources are saved in prefs (On-The-Go, and the queue
     * in Session). Two songs with the same source: the first one, in the order of allSongs() and then of the audiobooks.
     */
    Song bySource(String source) {
        if (source == null) return null;
        if (sources == null) {
            Map<String, Song> m = new HashMap<String, Song>();
            for (Song s : allSongs()) keep(m, s);
            for (Song s : audiobooks) keep(m, s);
            sources = m;
        }
        return sources.get(source);
    }

    private static void keep(Map<String, Song> m, Song s) {
        if (s.source != null && !m.containsKey(s.source)) m.put(s.source, s);
    }

    /** What the albums say they hold. In the demo that is more than allSongs().size(): only one album lists its songs. */
    int songCount() {
        int n = 0;
        for (Album a : albums) n += a.tracks();
        return n;
    }

    /** Daft Punk's albums as example data: titles, years and track counts; covers are abstract shapes. Nothing is playable. */
    static Library demo() {
        String[][] d = {
                {"Homework", "1997", "16", "6"}, {"Discovery", "2001", "14", "8"}, {"Human After All", "2005", "10", "4"},
                {"Alive 2007", "2007", "12", "3"}, {"Tron: Legacy", "2010", "22", "2"}, {"Random Access Memories", "2013", "13", "1"} };
        List<Album> list = new ArrayList<Album>();
        for (String[] r : d) {
            Album a = new Album(r[0], "Daft Punk", r[1]);
            a.trackCount = Integer.parseInt(r[2]);
            a.shape = Integer.parseInt(r[3]);
            list.add(a);
        }
        Album discovery = list.get(1);
        String[] songs = {"One More Time", "Aerodynamic", "Digital Love", "Harder, Better, Faster, Stronger", "Crescendolls",
                "Nightvision", "Superheroes", "High Life", "Something About Us", "Voyager", "Veridis Quo", "Short Circuit",
                "Face to Face", "Too Long"};
        for (String s : songs) discovery.add(s);
        discovery.songs.get(2).lengthMs = 298000;               // Digital Love, 4:58
        return new Library(list, null, true);
    }

    /** "m:ss", or "h:mm:ss" from one hour up (seconds >= 0). */
    static String clock(int seconds) {
        if (seconds < 3600) return time(seconds);
        return (seconds / 3600) + ":" + (seconds % 3600 < 600 ? "0" : "") + time(seconds % 3600);
    }

    /** "m:ss" */
    static String time(int seconds) {
        int s = Math.abs(seconds);
        return (seconds < 0 ? "-" : "") + (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
