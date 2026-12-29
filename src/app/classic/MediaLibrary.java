package app.classic;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the music on the Y1 from Android's media index (filled by the system's media scanner). Device only:
 * the PC emulator uses Id3Scanner instead. Not yet run on the Y1.
 *
 * Two steps, so the lists are there within the boot mark and the covers follow:
 *   read()     the tags: albums A-Z, songs in track order, each with its file path (what the player opens),
 *              track number, composer and genre. Files under an "Audiobooks" folder become audiobooks and stay
 *              out of the albums.
 *   loadArt()  the covers, one by one: the index's album-art cache or, failing that, the picture embedded in the
 *              album's first file, reduced to ART_PX on its short side (330 px, RGB_565: about 218 KB each).
 * signature() is a cheap fingerprint of the index, to tell whether a new scan changed anything.
 *
 * Every cover stays in memory for as long as its library is shown, and on this Android the pixels count against
 * the app's heap. loadArt() therefore stops at a third of the heap limit (about 70 covers with a 48 MB limit, 150
 * with 96 MB); the albums after that keep their abstract shape. A library that outgrows this needs covers decoded
 * on demand with a small cache instead.
 */
final class MediaLibrary {

    private static final String TAG = "Classic";
    static final int ART_PX = 330;
    static final String BOOKS = "/audiobooks/";              // compared in lower case
    static final String NONE = "0";                          // signature() of an index that holds no music
    private static final int ART_HEAP_SHARE = 3;             // covers may fill one third of the heap limit

    private static final Uri SONGS = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
    // the scanner marks nearly every audio file as music, but an audiobook must not depend on that
    private static final String WHERE = MediaStore.Audio.Media.IS_MUSIC + " != 0 OR "
            + MediaStore.Audio.Media.DATA + " LIKE '%/Audiobooks/%'";

    /** Where loadArt() hands over each cover. Both methods are called on the loading thread. */
    interface ArtSink {
        boolean wanted();                                    // false = stop, the library was replaced
        void art(Library.Album album, Bitmap cover);
    }

    final Library library;
    private final List<Library.Album> covers;                // albums, then books: the order covers are decoded in
    private final Map<Library.Album, Long> ids;              // the index's album id, key of its album-art cache

    private MediaLibrary(Library library, List<Library.Album> covers, Map<Library.Album, Long> ids) {
        this.library = library;
        this.covers = covers;
        this.ids = ids;
    }

    /** Changes when a file is added, removed or rewritten. NONE = no music; null = the index cannot be read right now. */
    static String signature(Context ctx) {
        try {
            Cursor c = ctx.getContentResolver().query(SONGS, new String[]{ MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.SIZE }, WHERE, null, MediaStore.Audio.Media._ID);
            if (c == null) return null;
            try {
                long h = 17;
                int n = 0;
                while (c.moveToNext()) {
                    h = h * 31 + c.getLong(0);
                    h = h * 31 + c.getLong(1);
                    h = h * 31 + c.getLong(2);
                    n++;
                }
                return n == 0 ? NONE : n + ":" + Long.toHexString(h);
            } finally {
                c.close();
            }
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Is the system's media scanner going over the storage right now (after boot, after music was copied)?
     * An index that is empty or closed then only means "not yet". false when that cannot be asked.
     */
    static boolean scannerRunning(Context ctx) {
        try {
            Cursor c = ctx.getContentResolver().query(MediaStore.getMediaScannerUri(),
                    new String[]{ MediaStore.MEDIA_SCANNER_VOLUME }, null, null, null);
            if (c == null) return false;                     // the answer of a scanner at rest
            try {
                return c.getCount() > 0;
            } finally {
                c.close();
            }
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Every audio file the index has, path -> size in bytes, for MusicFiles. null = the index cannot be read right now. */
    static Map<String, Long> known(Context ctx) {
        try {
            Cursor c = ctx.getContentResolver().query(SONGS, new String[]{ MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.SIZE }, null, null, null);
            if (c == null) return null;
            try {
                Map<String, Long> files = new HashMap<String, Long>();
                while (c.moveToNext()) if (c.getString(0) != null) files.put(c.getString(0), c.getLong(1));
                return files;
            } finally {
                c.close();
            }
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The tags of everything on the player, without covers. null = nothing found, or the index cannot be read. */
    static MediaLibrary read(Context ctx) {
        try {
            return scan(ctx.getContentResolver());
        } catch (RuntimeException e) {                       // storage not mounted yet, index being rebuilt
            Log.w(TAG, "music index: " + e);
            return null;
        }
    }

    private static MediaLibrary scan(ContentResolver cr) {
        String[] cols = { MediaStore.Audio.Media._ID, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.YEAR, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TRACK,
                MediaStore.Audio.Media.COMPOSER };
        String order = MediaStore.Audio.Media.ALBUM + " COLLATE NOCASE, " + MediaStore.Audio.Media.TRACK + ", "
                + MediaStore.Audio.Media.DATA;

        // The index keeps the album artist in a column this Android version has no constant for.
        // Ask for it; if the index says no, read without it and use the first song's artist.
        String[] wide = new String[cols.length + 1];
        System.arraycopy(cols, 0, wide, 0, cols.length);
        wide[cols.length] = "album_artist";
        boolean albumArtist = true;
        Cursor m = null;
        try {
            m = cr.query(SONGS, wide, WHERE, null, order);
        } catch (RuntimeException e) {
            m = null;
        }
        if (m == null) {
            albumArtist = false;
            m = cr.query(SONGS, cols, WHERE, null, order);
        }
        if (m == null) return null;

        Map<Long, String> genre = genres(cr);
        Map<Long, Library.Album> albums = new LinkedHashMap<Long, Library.Album>();
        Map<Long, Library.Album> books = new LinkedHashMap<Long, Library.Album>();
        final Map<Library.Album, Long> ids = new HashMap<Library.Album, Long>();
        try {
            while (m.moveToNext()) {
                String path = m.getString(7);
                if (path == null || path.length() == 0) continue;
                long albumId = m.getLong(1);
                Map<Long, Library.Album> into = path.toLowerCase(Locale.US).contains(BOOKS) ? books : albums;
                String artist = tag(m.getString(3));
                Library.Album a = into.get(albumId);
                if (a == null) {
                    String by = albumArtist ? tag(m.getString(cols.length)) : "";
                    String name = tag(m.getString(2));
                    int year = m.getInt(6);
                    a = new Library.Album(name.length() > 0 ? name : Library.UNKNOWN, by.length() > 0 ? by : artist,
                            year > 0 ? String.valueOf(year) : "");
                    a.shape = 1 + into.size() % 8;
                    into.put(albumId, a);
                    ids.put(a, albumId);
                }
                String title = tag(m.getString(4));
                Library.Song s = a.add(title.length() > 0 ? title : fileName(path));
                if (artist.length() > 0) s.artist = artist;
                s.source = path;
                s.lengthMs = (int) Math.max(0L, Math.min((long) Integer.MAX_VALUE, m.getLong(5)));
                int no = m.getInt(8) % 1000;                 // the index stores disc * 1000 + track
                if (no > 0) s.trackNo = no;
                s.composer = tag(m.getString(9));
                String g = genre.get(m.getLong(0));
                if (g != null) s.genre = g;
            }
        } finally {
            m.close();
        }
        if (albums.isEmpty() && books.isEmpty()) return null;

        Comparator<Library.Album> byTitle = new Comparator<Library.Album>() {
            public int compare(Library.Album a, Library.Album b) { return Library.A_Z.compare(a.title, b.title); }
        };
        List<Library.Album> albumList = new ArrayList<Library.Album>(albums.values());
        Collections.sort(albumList, byTitle);                // stable: songs stay in track order inside each album
        List<Library.Album> bookList = new ArrayList<Library.Album>(books.values());
        Collections.sort(bookList, byTitle);
        List<Library.Song> audiobooks = new ArrayList<Library.Song>();
        for (Library.Album b : bookList) audiobooks.addAll(b.songs);

        List<Library.Album> covers = new ArrayList<Library.Album>(albumList);
        covers.addAll(bookList);
        // not Library.of(): a player holding only audiobooks is a real library too, not the demo
        return new MediaLibrary(new Library(albumList, audiobooks, false), covers, ids);
    }

    /**
     * Song id -> genre name, read in one pass: the list of genres, then the whole song-genre table in a single
     * query. Any failure leaves the genres it could not read empty (the lists then say "Unknown").
     */
    private static Map<Long, String> genres(ContentResolver cr) {
        Map<Long, String> byAudio = new HashMap<Long, String>();
        try {
            Map<Long, String> names = new HashMap<Long, String>();
            Cursor g = cr.query(MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                    new String[]{ MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME }, null, null, null);
            if (g == null) return byAudio;
            try {
                while (g.moveToNext()) {
                    String name = tag(g.getString(1));
                    if (name.length() > 0) names.put(g.getLong(0), name);
                }
            } finally {
                g.close();
            }
            if (names.isEmpty()) return byAudio;

            Cursor all = null;
            try {
                all = cr.query(Uri.withAppendedPath(MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI, "all/members"),
                        new String[]{ MediaStore.Audio.Genres.Members.AUDIO_ID, MediaStore.Audio.Genres.Members.GENRE_ID },
                        null, null, null);
            } catch (RuntimeException e) {
                all = null;                                  // this index has no such table: genre by genre below
            }
            if (all != null) {
                try {
                    while (all.moveToNext()) {
                        String name = names.get(all.getLong(1));
                        Long audio = all.getLong(0);
                        if (name != null && !byAudio.containsKey(audio)) byAudio.put(audio, name);
                    }
                } finally {
                    all.close();
                }
            }
            if (!byAudio.isEmpty()) return byAudio;

            for (Map.Entry<Long, String> e : names.entrySet()) {
                Cursor c = cr.query(MediaStore.Audio.Genres.Members.getContentUri("external", e.getKey()),
                        new String[]{ MediaStore.Audio.Genres.Members.AUDIO_ID }, null, null, null);
                if (c == null) continue;
                try {
                    while (c.moveToNext()) {
                        Long audio = c.getLong(0);
                        if (!byAudio.containsKey(audio)) byAudio.put(audio, e.getValue());
                    }
                } finally {
                    c.close();
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "genres: " + e);
        }
        return byAudio;
    }

    /** A tag as the model wants it: never null, trimmed, and "" where the index wrote its "<unknown>" marker. */
    private static String tag(String s) {
        if (s == null) return "";
        s = s.trim();
        return MediaStore.UNKNOWN_STRING.equals(s) ? "" : s;
    }

    /** "/sdcard/Music/01 Intro.mp3" -> "01 Intro" */
    private static String fileName(String path) {
        String n = path.substring(path.lastIndexOf('/') + 1);
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    // ---- covers ----

    /** Decodes the covers in list order and hands each to the sink. Slow (it opens files): call off the UI thread. */
    void loadArt(Context ctx, ArtSink sink) {
        Map<Long, String> cache = new HashMap<Long, String>();
        try {
            Cursor al = ctx.getContentResolver().query(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                    new String[]{ MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM_ART }, null, null, null);
            if (al != null) {
                try {
                    while (al.moveToNext()) cache.put(al.getLong(0), al.getString(1));
                } finally {
                    al.close();
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "album art cache: " + e);
        }
        final long budget = Runtime.getRuntime().maxMemory() / ART_HEAP_SHARE;
        long used = 0;
        for (Library.Album a : covers) {
            if (!sink.wanted()) return;
            Bitmap art = null;
            try {
                String cached = cache.get(ids.get(a));
                if (cached != null) art = decode(null, cached);
                if (art == null && !a.songs.isEmpty()) art = embedded(a.songs.get(0).source);
            } catch (OutOfMemoryError e) {                   // the last net: the budget below should stop it first
                Log.w(TAG, "no memory for more covers");
                return;                                      // the albums left keep their abstract shape
            }
            if (art == null) continue;
            used += art.getByteCount();
            if (used > budget) {
                Log.w(TAG, "covers stop at " + budget / 1024 + " KB, a third of the heap");
                art.recycle();
                return;                                      // the albums left keep their abstract shape
            }
            sink.art(a, art);
        }
    }

    private static Bitmap embedded(String file) {
        if (file == null) return null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(file);
            byte[] pic = r.getEmbeddedPicture();
            return pic == null ? null : decode(pic, null);
        } catch (RuntimeException ex) {
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }    // declared IOException in newer SDKs
        }
    }

    /**
     * Decode a picture (bytes or file) with ART_PX on its short side: first the largest power-of-two reduction that
     * keeps it at least that big (cheap, done while decoding), then an exact scale. Never enlarged.
     */
    private static Bitmap decode(byte[] data, String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        if (data != null) BitmapFactory.decodeByteArray(data, 0, data.length, o); else BitmapFactory.decodeFile(path, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= ART_PX) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        Bitmap b = data != null ? BitmapFactory.decodeByteArray(data, 0, data.length, o) : BitmapFactory.decodeFile(path, o);
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight(), m = Math.min(w, h);
        if (m > ART_PX) {                                    // the sampled size is anywhere up to twice ART_PX: 4x the memory
            // long: a very wide strip times 330 must not overflow
            Bitmap small = Bitmap.createScaledBitmap(b, (int) Math.max(1L, (long) w * ART_PX / m),
                    (int) Math.max(1L, (long) h * ART_PX / m), true);
            if (small != b) b.recycle();
            b = small;
        }
        b.setHasMipMap(true);                                // drawn as small as 30 px in the lists: no shimmer when reduced
        return b;
    }
}
