package app.classic;

import android.graphics.Bitmap;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PC emulator only: builds the library from a folder of MP3s, the way the Y1's media index would.
 * Reads ID3v2.3/2.4 tags (title, artist, album, year, track, genre, composer, front cover). Length comes from
 * the Xing/Info header, else the bitrate, else TLEN. Covers fall back to an image in the album folder.
 * Each song keeps its file path as Song.source. Audiobooks are the MP3s of the folder "Audiobooks" that sits
 * next to the music folder, as on the Y1's storage.
 */
final class Id3Scanner {

    static final int ART_PX = 330;                   // same as MediaLibrary.ART_PX on the device

    static final class Track {
        String title, artist, album, year, file, genre = "", composer = "";
        String albumArtist = "";                     // TPE2; "" = the tag has none
        int no, lengthMs;
        byte[] pic;                                  // only between read() and walk(): see walk()
    }

    /** The whole library: albums from the music folder, audiobooks from its neighbour. No MP3s = the demo. */
    static Library library(File music) {
        List<Library.Album> albums = scan(music);
        List<Library.Song> books = audiobooks(music);
        if (albums.isEmpty() && books.isEmpty()) return Library.demo();
        // not Library.of(): a folder holding only audiobooks is a real library too, as on the device
        return new Library(albums, books, false);
    }

    /**
     * The MP3s under <music>/../Audiobooks, sub-folders included, in file order. A book is a loose song: no album,
     * the file name as its title (what a recording off the web is called is all there is to go on), the tag's
     * artist when there is one.
     */
    static List<Library.Song> audiobooks(File music) {
        List<Library.Song> out = new ArrayList<Library.Song>();
        File parent = music.getAbsoluteFile().getParentFile();
        if (parent == null) return out;
        List<Track> tracks = new ArrayList<Track>();
        File books = new File(parent, "Audiobooks");
        if (books.equals(music.getAbsoluteFile())) return out;        // the music folder itself: already albums
        walk(books, tracks, null);                                    // a book shows no cover: its picture is not kept
        for (Track t : tracks) {
            Library.Song s = new Library.Song(new File(t.file).getName().replaceFirst("(?i)\\.mp3$", ""), null);
            s.artist = t.artist;
            s.genre = t.genre;
            s.composer = t.composer;
            s.lengthMs = t.lengthMs;
            s.source = t.file;
            out.add(s);
        }
        return out;
    }

    static List<Library.Album> scan(File root) {
        List<Track> tracks = new ArrayList<Track>();
        Map<String, BufferedImage> art = new HashMap<String, BufferedImage>();
        walk(root, tracks, art);
        Map<String, Library.Album> albums = new LinkedHashMap<String, Library.Album>();
        Map<String, List<Track>> songs = new LinkedHashMap<String, List<Track>>();
        tracks.sort((a, b) -> Library.A_Z.compare(a.album, b.album) != 0 ? Library.A_Z.compare(a.album, b.album) : Integer.compare(a.no, b.no));
        // Whose album each folder's files are. Files of one folder with one album title always stay together
        // (taggers do not write the album artist the same way on every song). Across folders the title alone is
        // not enough: two artists can each have a "Greatest Hits". "" = several artists and no album artist,
        // a compilation: those keep the title alone, so one spread over "CD 1" and "CD 2" is still one album.
        Map<String, String> owner = new HashMap<String, String>();
        Set<String> tagged = new HashSet<String>();                   // folders whose owner comes from an album artist
        for (Track t : tracks) {
            String k = artKey(t), by = owner.get(k);
            if (tagged.contains(k)) continue;
            if (!t.albumArtist.isEmpty()) { owner.put(k, t.albumArtist.toLowerCase()); tagged.add(k); }
            else if (by == null) owner.put(k, t.artist.toLowerCase());
            else if (!by.equals(t.artist.toLowerCase())) owner.put(k, "");
        }
        for (Track t : tracks) {
            String by = owner.get(artKey(t));
            String key = (by.isEmpty() ? "" : by + '\u0000') + t.album.toLowerCase();
            Library.Album a = albums.get(key);
            if (a == null) {
                a = new Library.Album(t.album, t.artist, t.year);
                a.shape = 1 + albums.size() % 8;
                albums.put(key, a);
                songs.put(key, new ArrayList<Track>());
            }
            Library.Song s = a.add(t.title);
            if (!t.artist.isEmpty()) s.artist = t.artist;
            s.genre = t.genre;
            s.composer = t.composer;
            s.lengthMs = t.lengthMs;
            s.source = t.file;
            if (t.no > 0) s.trackNo = t.no;
            songs.get(key).add(t);
        }
        for (Map.Entry<String, Library.Album> e : albums.entrySet()) {
            BufferedImage img = null;
            for (Track t : songs.get(e.getKey())) {
                img = art.get(artKey(t));
                if (img != null) break;
            }
            if (img == null) img = shrink(folderImage(new File(songs.get(e.getKey()).get(0).file).getParentFile()));
            e.getValue().art = Bitmap.wrap(img);
        }
        return new ArrayList<Library.Album>(albums.values());
    }

    /** The files that share one embedded picture, and one album: same folder, same album title. */
    private static String artKey(Track t) {
        return new File(t.file).getParent() + '\u0000' + t.album.toLowerCase();
    }

    /**
     * art: the first picture that decodes for each artKey, already shrunk; null = keep no pictures. The raw
     * bytes (about 200 KB a song) are let go file by file, or a big library would hold them all until the end.
     */
    private static void walk(File dir, List<Track> out, Map<String, BufferedImage> art) {
        File[] files = dir.listFiles();
        if (files == null) return;
        Arrays.sort(files);
        for (File f : files) {
            if (f.isDirectory()) walk(f, out, art);
            else if (f.getName().toLowerCase().endsWith(".mp3")) {
                try {
                    Track t = read(f);
                    if (t.pic != null && art != null && !art.containsKey(artKey(t))) {
                        BufferedImage img = shrink(read(t.pic));
                        if (img != null) art.put(artKey(t), img);
                    }
                    t.pic = null;
                    out.add(t);
                } catch (IOException | RuntimeException ex) {         // one odd file never stops the scan
                    System.err.println("skipped " + f + ": " + ex);
                }
            }
        }
    }

    // ---------------------------------------------------------------- ID3v2

    static Track read(File f) throws IOException {
        Track t = new Track();
        t.file = f.getPath();
        String name = f.getName().replaceFirst("(?i)\\.mp3$", "");
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            byte[] h = new byte[10];
            in.readFully(h);
            long audioStart = 0;
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
                int ver = h[3], flags = h[5] & 0xFF, size = synchsafe(h, 6);
                // a size the file cannot hold (cut short, or a header that lies): no tag, and no 256 MB buffer
                if (size <= f.length() - 10) {
                    byte[] tag = new byte[size];
                    in.readFully(tag);
                    if (ver == 3 && (flags & 0x80) != 0) tag = unsync(tag);
                    // a broken frame: what was read before it stays, the rest falls back to the file name
                    try { frames(tag, ver, (flags & 0x40) != 0, t); }
                    catch (RuntimeException ex) { System.err.println("bad tag in " + f + ": " + ex); }
                    audioStart = 10 + size + ((flags & 0x10) != 0 ? 10 : 0);
                }
            }
            // the audio's own frame count first: TLEN is often wrong (these files say "271" ms for a 4:31 song)
            int fromAudio = mpegLength(in, audioStart, f.length());
            if (fromAudio > 0) t.lengthMs = fromAudio;
        }
        if (t.title == null || t.title.isEmpty()) t.title = name;
        if (t.album == null || t.album.isEmpty()) t.album = f.getParentFile().getName();
        if (t.artist == null || t.artist.isEmpty()) t.artist = t.albumArtist;
        if (t.year == null) t.year = "";
        return t;
    }

    private static void frames(byte[] tag, int ver, boolean ext, Track t) {
        int p = 0;
        if (ext) {
            if (tag.length < 4) return;
            p += ver == 4 ? synchsafe(tag, 0) : 4 + int32(tag, 0);
            if (p < 0 || p > tag.length) return;                      // an extended header longer than the tag
        }
        while (p + 10 <= tag.length) {
            if (tag[p] == 0) break;                                   // padding
            String id = new String(tag, p, 4, StandardCharsets.ISO_8859_1);
            int size = ver == 4 ? synchsafe(tag, p + 4) : int32(tag, p + 4);
            int start = p + 10;
            if (size <= 0 || size > tag.length - start) break;
            byte[] body = Arrays.copyOfRange(tag, start, start + size);
            switch (id) {
                case "TIT2": t.title = text(body); break;
                case "TPE1": t.artist = text(body); break;
                case "TPE2": t.albumArtist = text(body); break;         // also the artist when TPE1 is missing: read()
                case "TALB": t.album = text(body); break;
                case "TYER": case "TDRC": { String y = text(body); if (y.length() >= 4) t.year = y.substring(0, 4); break; }
                case "TRCK": {                                       // "3" or "3/12"; a bare "/" is nothing
                    String n = text(body);
                    int sl = n.indexOf('/');
                    if (sl >= 0) n = n.substring(0, sl);
                    try { t.no = Integer.parseInt(n.trim()); } catch (NumberFormatException ignored) { }
                    break;
                }
                case "TCON": t.genre = genre(text(body)); break;
                case "TCOM": t.composer = text(body); break;
                case "TLEN": try { t.lengthMs = Integer.parseInt(text(body).trim()); } catch (NumberFormatException ignored) { } break;
                case "APIC": if (t.pic == null) t.pic = picture(body); break;
                default: break;
            }
            p = start + size;
        }
    }

    private static String text(byte[] b) {
        if (b.length < 1) return "";
        Charset cs = charset(b[0]);
        String s = new String(b, 1, b.length - 1, cs);
        int z = s.indexOf('\u0000');
        if (z >= 0) s = s.substring(0, z);
        return s.replace("﻿", "").trim();
    }

    // The numbered genres of ID3v1 (0-79). Old taggers write "(17)" or "(17)Rock" in TCON, ID3v2.4 a bare "17".
    private static final String[] GENRES = {
            "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal",
            "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial",
            "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk",
            "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
            "AlternRock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic",
            "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta",
            "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave", "Psychedelic", "Rave", "Showtunes",
            "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock" };

    /**
     * TCON as people read it: the "(17)" / "(RX)" references are taken out and the words that follow are kept.
     * When a number is all there is, it becomes its ID3v1 name; an unknown number gives "" (listed as Unknown).
     */
    private static final Pattern REF = Pattern.compile("\\((\\d{1,3}|RX|CR)\\)\\s*");

    static String genre(String tcon) {
        String s = tcon.trim();
        String first = null;                                          // the first reference, in case nothing else is left
        for (Matcher m = REF.matcher(s); m.lookingAt(); m = REF.matcher(s)) {
            if (first == null) first = m.group(1);
            s = s.substring(m.end());
        }
        if (s.startsWith("((")) s = s.substring(1);                   // "((" is how the tag writes a real "("
        if (s.matches("\\d{1,3}")) { first = s; s = ""; }
        if (!s.isEmpty() || first == null) return s;
        if (first.equals("RX")) return "Remix";
        if (first.equals("CR")) return "Cover";
        if (!first.matches("\\d{1,3}")) return "";
        int n = Integer.parseInt(first);
        return n < GENRES.length ? GENRES[n] : "";
    }

    private static Charset charset(byte enc) {
        switch (enc) {
            case 1: return StandardCharsets.UTF_16;
            case 2: return StandardCharsets.UTF_16BE;
            case 3: return StandardCharsets.UTF_8;
            default: return StandardCharsets.ISO_8859_1;
        }
    }

    /** APIC: encoding, MIME (latin-1, NUL), picture type, description (NUL in its encoding), data. */
    private static byte[] picture(byte[] b) {
        if (b.length < 4) return null;
        int enc = b[0], p = 1;
        while (p < b.length && b[p] != 0) p++;
        p += 2;                                                       // NUL + picture type
        if (enc == 1 || enc == 2) {
            while (p + 1 < b.length && !(b[p] == 0 && b[p + 1] == 0)) p += 2;
            p += 2;
        } else {
            while (p < b.length && b[p] != 0) p++;
            p += 1;
        }
        return p < b.length ? Arrays.copyOfRange(b, p, b.length) : null;
    }

    private static int synchsafe(byte[] b, int o) {
        return ((b[o] & 0x7F) << 21) | ((b[o + 1] & 0x7F) << 14) | ((b[o + 2] & 0x7F) << 7) | (b[o + 3] & 0x7F);
    }

    private static int int32(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16) | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static byte[] unsync(byte[] b) {
        byte[] out = new byte[b.length];
        int n = 0;
        for (int i = 0; i < b.length; i++) {
            out[n++] = b[i];
            if ((b[i] & 0xFF) == 0xFF && i + 1 < b.length && b[i + 1] == 0) i++;
        }
        return Arrays.copyOf(out, n);
    }

    // ---------------------------------------------------------------- MPEG audio length

    private static final int[] BR_V1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0};
    private static final int[] BR_V2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0};
    private static final int[][] SR = {{11025, 12000, 8000}, {0, 0, 0}, {22050, 24000, 16000}, {44100, 48000, 32000}};

    private static int mpegLength(RandomAccessFile in, long start, long fileLen) throws IOException {
        byte[] buf = new byte[16384];
        in.seek(start);
        int n = in.read(buf);
        for (int i = 0; i + 4 < n; i++) {
            if ((buf[i] & 0xFF) != 0xFF || (buf[i + 1] & 0xE0) != 0xE0) continue;
            int verBits = (buf[i + 1] >> 3) & 3, layer = (buf[i + 1] >> 1) & 3, brIdx = (buf[i + 2] >> 4) & 15, srIdx = (buf[i + 2] >> 2) & 3;
            if (verBits == 1 || layer != 1 || brIdx == 0 || brIdx == 15 || srIdx == 3) continue;   // Layer III only
            boolean v1 = verBits == 3;
            int sr = SR[verBits][srIdx], kbps = (v1 ? BR_V1 : BR_V2)[brIdx];
            int mono = ((buf[i + 3] >> 6) & 3) == 3 ? 1 : 0;
            int side = v1 ? (mono == 1 ? 17 : 32) : (mono == 1 ? 9 : 17);
            int x = i + 4 + side, spf = v1 ? 1152 : 576;
            if (x + 12 < n) {
                String id = new String(buf, x, 4, StandardCharsets.ISO_8859_1);
                if ((id.equals("Xing") || id.equals("Info")) && (buf[x + 7] & 1) != 0) {
                    long frames = int32(buf, x + 8) & 0xFFFFFFFFL;
                    return (int) (frames * spf * 1000L / sr);
                }
            }
            return (int) ((fileLen - start - i) * 8L / kbps);       // constant bitrate estimate (ms)
        }
        return 0;
    }

    // ---------------------------------------------------------------- images

    private static BufferedImage read(byte[] data) {
        try { return ImageIO.read(new ByteArrayInputStream(data)); } catch (IOException | RuntimeException e) { return null; }
    }

    private static BufferedImage folderImage(File dir) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null) return null;
        Arrays.sort(files);
        for (File f : files) {
            String n = f.getName().toLowerCase();
            if (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")) {
                try { BufferedImage i = ImageIO.read(f); if (i != null) return i; } catch (IOException | RuntimeException ignored) { }
            }
        }
        return null;
    }

    /** Same budget as on the Y1: about ART_PX on the short side (smooth, stepwise halving). */
    private static BufferedImage shrink(BufferedImage img) {
        if (img == null) return null;
        BufferedImage cur = img;
        while (Math.min(cur.getWidth(), cur.getHeight()) > ART_PX) {
            double k = Math.max(0.5, ART_PX / (double) Math.min(cur.getWidth(), cur.getHeight()));
            int w = Math.max(1, (int) Math.round(cur.getWidth() * k)), h = Math.max(1, (int) Math.round(cur.getHeight() * k));
            BufferedImage next = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(cur, 0, 0, w, h, null);
            g.dispose();
            cur = next;
        }
        if (cur.getType() != BufferedImage.TYPE_INT_RGB) {
            BufferedImage rgb = new BufferedImage(cur.getWidth(), cur.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.drawImage(cur, 0, 0, null);
            g.dispose();
            cur = rgb;
        }
        return cur;
    }

    /** Debug: java app.classic.Id3Scanner <folder> prints what the emulator will show. */
    public static void main(String[] args) {
        for (Library.Album a : scan(new File(args[0]))) {
            System.out.println(a.title + " | " + a.artist + " | " + a.year + " | " + a.songs.size() + " songs | art "
                    + (a.art == null ? "none" : a.art.getWidth() + "x" + a.art.getHeight())
                    + " | first: " + a.songs.get(0).title + " " + Library.time(a.songs.get(0).lengthMs / 1000)
                    + " | genre " + Library.label(a.songs.get(0).genre) + " | composer " + Library.label(a.songs.get(0).composer));
        }
        for (Library.Song s : audiobooks(new File(args[0]))) {
            System.out.println("audiobook: " + s.title + " | " + Library.label(s.artist) + " | " + Library.time(s.lengthMs / 1000));
        }
    }
}
