package app.classic;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads the header of an MP4 or MOV file into a MovieFile. The file is a tree of boxes, each with its size and a
 * four-letter name; only the few that answer a question are opened. The rest, the movie itself and the long tables
 * included, is stepped over, so a header at the end of a 2 GB file costs a few small reads.
 */
final class Mp4Header {
    /** The languages QuickTime numbered 0 to 9 before it used letters. */
    private static final String OLD_LANGS = "engfregeritadutswespadanpornor";

    private static final class Box {
        String type;
        long body, end;              // where its content starts, and where the next box does
    }

    private final Bytes in;
    private final MovieFile m;
    private byte[] inner;            // see decoder()

    Mp4Header(Bytes in, MovieFile m) { this.in = in; this.m = m; }

    void read() throws IOException {
        long size = in.length();
        boolean header = false, media = false;
        for (long pos = 0; pos + 8 <= size; ) {
            Box b = box(pos, size);
            if (b.type.equals("moof")) { m.fragmented = true; return; }     // also one that is cut; thousands may follow
            if (b.end < b.body || b.end > size) {
                if (header && media && !b.type.equals("mdat")) break;       // leftovers after a complete movie
                throw new Bytes.Damaged();                                  // a copy that was cut short ends up here
            }
            if (b.type.equals("mdat")) media |= b.end > b.body;
            else if (b.type.equals("moov") && !header) { header = true; movie(b); }
            if (m.fragmented) return;
            pos = b.end;
        }
        if (!header || !media) throw new Bytes.Damaged();
    }

    /** The box at pos. Its end is not checked yet; for a size that cannot be, it lies before the body. */
    private Box box(long pos, long limit) throws IOException {
        byte[] h = in.at(pos, 8);
        Box b = new Box();
        b.type = Bytes.code(h, 4, 4);
        b.body = pos + 8;
        long size = Bytes.num(h, 0, 4);
        if (size == 1) {                                                    // the real size follows, in 8 bytes
            size = Bytes.num(in.at(pos + 8, 8), 0, 8);
            b.body += 8;
        } else if (size == 0 && limit == in.length()) {                     // up to the end of the file,
            size = limit - pos;
            m.odd = true;                                                   // so a copy that was cut short may not show
        }
        b.end = size < 0 ? 0 : pos + size;                                  // past the largest number it turns negative
        return b;
    }

    /**
     * The boxes from pos to end. A wrong size is damage in the parts that every file writes the same way (strict).
     * Elsewhere, bytes that are no box are some programs' habit: noted, because the system's reader is less patient.
     */
    private List<Box> boxes(long pos, long end, boolean strict) throws IOException {
        List<Box> l = new ArrayList<Box>();
        while (pos + 8 <= end) {
            Box b = box(pos, end);
            if (b.end < b.body || b.end > end) {
                if (strict) throw new Bytes.Damaged();
                break;
            }
            l.add(b);
            pos = b.end;
        }
        if (pos != end) m.odd = true;
        return l;
    }

    private static Box find(List<Box> l, String type) {
        for (Box b : l) if (b.type.equals(type)) return b;
        return null;
    }

    /** The boxes inside the one of that name. A track without it is of no use to anyone. */
    private List<Box> inside(List<Box> l, String type) throws IOException {
        Box b = need(l, type);
        return boxes(b.body, b.end, true);
    }

    /** The only box of that name. With two, one would be judged here and the system might use the other. */
    private static Box need(List<Box> l, String type) throws IOException {
        Box found = null;
        for (Box b : l) {
            if (!b.type.equals(type)) continue;
            if (found != null) throw new Bytes.Damaged();
            found = b;
        }
        if (found == null) throw new Bytes.Damaged();
        return found;
    }

    /** The first bytes of a box, at most n. */
    private byte[] start(Box b, int n) throws IOException { return in.at(b.body, (int) Math.min(n, b.end - b.body)); }

    private void movie(Box moov) throws IOException {
        List<Box> l = boxes(moov.body, moov.end, true);
        if (find(l, "mvex") != null) m.fragmented = true;
        double[] time = time(need(l, "mvhd"));
        m.length(time[1] * 1000 / time[0]);
        for (Box b : l) if (b.type.equals("trak")) track(boxes(b.body, b.end, true));
    }

    /** Units per second and the length in units, from an mvhd or mdhd: both begin alike. */
    private double[] time(Box b) throws IOException {
        byte[] h = start(b, 32);
        boolean wide = version(h) == 1;
        double units = Bytes.num(h, wide ? 20 : 12, 4);
        long n = Bytes.num(h, wide ? 24 : 16, wide ? 8 : 4);
        if (units == 0 || n == (wide ? -1 : 0xFFFFFFFFL)) n = 0;            // all ones = not known
        return new double[] {Math.max(units, 1), n};
    }

    /** The system's reader gives up, or stops dead, on a version it does not know. */
    private static int version(byte[] h) throws IOException {
        if (h[0] != 0 && h[0] != 1) throw new Bytes.Damaged();
        return h[0];
    }

    private void track(List<Box> trak) throws IOException {
        version(start(need(trak, "tkhd"), 1));
        List<Box> media = inside(trak, "mdia");
        String kind = Bytes.code(start(need(media, "hdlr"), 12), 8, 4);
        if (!kind.equals("vide") && !kind.equals("soun")) return;           // subtitles, chapters, time codes
        List<Box> table = inside(inside(media, "minf"), "stbl");
        Box stsd = need(table, "stsd"), mdhd = need(media, "mdhd");
        if (Bytes.num(start(stsd, 8), 4, 4) != 1) m.odd = true;             // its form changes on the way: the system skips it
        Box entry = box(stsd.body + 8, stsd.end);
        if (entry.end < entry.body || entry.end > stsd.end) throw new Bytes.Damaged();
        lastPiece(table);
        if (kind.equals("soun")) {
            sound(entry, language(mdhd), title(find(trak, "udta")));
            return;
        }
        if (!picture(entry)) return;
        double[] time = time(mdhd);
        Box sizes = find(table, "stsz");
        if (sizes == null) sizes = find(table, "stz2");                     // the short form, with the count in the same place
        if (sizes != null && time[1] > 0) m.fps = (float) (Bytes.num(start(sizes, 12), 8, 4) * time[0] / time[1]);
    }

    /** The last piece of a track must start inside the file: a cut shows here even when the media has no size written. */
    private void lastPiece(List<Box> table) throws IOException {
        for (Box b : table) {
            int w = b.type.equals("stco") ? 4 : b.type.equals("co64") ? 8 : 0;
            if (w == 0) continue;
            long n = Bytes.num(start(b, 8), 4, 4), last = b.body + 8 + (n - 1) * w;
            if (n == 0) continue;
            if (last + w > b.end) throw new Bytes.Damaged();
            long at = Bytes.num(in.at(last, w), 0, w);
            if (at < 0 || at >= in.length()) throw new Bytes.Damaged();
        }
    }

    /** False = not the picture that will be shown. */
    private boolean picture(Box e) throws IOException {
        byte[] h = in.at(e.body, 78);
        List<Box> l = boxes(e.body + 78, e.end, false);
        String codec = e.type;
        byte[] c = null;
        if (codec.equals("encv") || codec.equals("drmi")) m.encrypted = true;
        else if (codec.equals("avc1")) {
            codec = "H.264";
            Box b = need(l, "avcC");
            c = start(b, 128);
            MovieFile.checkAvc(c, b.end - b.body);
            if (b.end - b.body > 256) m.refused = "Its H.264 header is too long for this player";
        } else if (codec.equals("hvc1") || codec.equals("hev1") || codec.equals("dvh1") || codec.equals("dvhe")) {
            codec = "H.265";
            c = config(l, "hvcC");
        } else if (codec.equals("av01")) {
            codec = "AV1";
            c = config(l, "av1C");
        } else if (codec.equals("vp09")) {
            codec = "VP9";
            c = config(l, "vpcC");
        } else if (codec.equals("vp08")) codec = "VP8";
        else if (codec.equals("jpeg") || codec.equals("mjpa")) codec = "MJPEG";
        else if (codec.equals("png ")) codec = "PNG";
        else if (codec.equals("mp4v")) {
            int type = decoder(find(l, "esds"));
            c = inner;
            codec = type == 0x20 ? "MPEG-4" : type == 0x6C ? "MJPEG" : type == 0x6D ? "PNG"
                    : type >= 0x60 && type <= 0x65 ? "MPEG-2" : type == 0x6A ? "MPEG-1" : codec;
        }
        if (!m.picture(codec, Bytes.num(h, 24, 2), Bytes.num(h, 26, 2))) return false;
        if (c != null) m.config(c);
        return true;
    }

    private byte[] config(List<Box> l, String type) throws IOException {
        Box b = find(l, type);
        return b == null ? null : start(b, 128);
    }

    private void sound(Box e, String lang, String title) throws IOException {
        byte[] h = in.at(e.body, 28);
        int form = (int) Bytes.num(h, 8, 2);                // QuickTime's own longer forms: 1 and 2
        if (form != 0) m.odd = true;
        List<Box> l = boxes(e.body + (form == 1 ? 44 : form == 2 ? 64 : 28), e.end, false);
        Box wave = find(l, "wave");                         // and there the decoder's header is one box deeper
        if (wave != null) l.addAll(boxes(wave.body, wave.end, false));

        MovieFile.Track t = new MovieFile.Track();
        t.lang = lang;
        t.title = title;
        t.codec = e.type.trim();
        t.channels = (int) (form == 2 ? Math.min(Bytes.num(in.at(e.body + 40, 4), 0, 4), 255) : Bytes.num(h, 16, 2));
        if (e.type.equals("mp4a")) {
            int type = decoder(find(l, "esds"));
            if (type == 0x40 || type >= 0x66 && type <= 0x68) {
                t.codec = "AAC";
                t.plays = inner != null;
                if (inner != null) t.channels = aacChannels(inner, t.channels);
            } else if (type == 0x69 || type == 0x6B) { t.codec = "MP3"; t.plays = true; }
            else if (type == 0xA5) t.codec = "AC-3";
            else if (type == 0xA6) t.codec = "E-AC-3";
            else if (type == 0xA9) t.codec = "DTS";
            else if (type == 0xDD) t.codec = "Vorbis";
        } else if (e.type.equals("samr") || e.type.equals("sawb")) { t.codec = "AMR"; t.plays = true; }
        else if (e.type.equals("ac-3") || e.type.equals("ec-3")) {
            boolean plus = e.type.equals("ec-3");
            t.codec = plus ? "E-AC-3" : "AC-3";
            byte[] c = config(l, plus ? "dec3" : "dac3");
            // the box always says 2; the layout is in the codec's own header, with the bass channel apart
            if (c != null) t.channels = "21233445".charAt(Bytes.bits(c, plus ? 28 : 10, 3)) - '0' + Bytes.bits(c, plus ? 31 : 13, 1);
        } else if (e.type.startsWith("dts")) t.codec = "DTS";
        else if (e.type.equals(".mp3")) t.codec = "MP3";
        else if (e.type.equals("fLaC")) t.codec = "FLAC";
        else if (e.type.equals("alac")) t.codec = "ALAC";
        else if ("sowt twos lpcm ipcm fpcm in24 in32 fl32 fl64 raw ".contains(e.type)) t.codec = "PCM";
        m.audio.add(t);
    }

    /** AAC in an MP4 mostly claims 2 channels outside, whatever its own header says. */
    private static int aacChannels(byte[] c, int outside) {
        int kind = Bytes.bits(c, 0, 5), at = kind == 31 ? 11 : 5;
        at += Bytes.bits(c, at, 4) == 15 ? 28 : 4;          // the sample rate, by number or written out
        int n = Bytes.bits(c, at, 4);
        if (n == 0 || n > 7) return outside;
        return n == 7 ? 8 : n == 1 && kind == 29 ? 2 : n;   // 29: stereo folded into one channel
    }

    /** From an esds box: the number of the codec, 0 = not found. The decoder's own header goes to `inner`. */
    private int decoder(Box esds) throws IOException {
        inner = null;
        if (esds == null) return 0;
        byte[] b = start(esds, 256);
        int[] p = {4};
        if (descriptor(b, p) != 3) return 0;
        int flags = b[p[0] + 2];
        p[0] += 3;
        if ((flags & 0x80) != 0) p[0] += 2;
        if ((flags & 0x40) != 0) p[0] += 1 + (b[p[0]] & 255);
        if ((flags & 0x20) != 0) p[0] += 2;
        if (descriptor(b, p) != 4) return 0;
        int type = b[p[0]] & 255;
        p[0] += 13;
        if (p[0] < b.length && descriptor(b, p) == 5 && p[0] < b.length) inner = Arrays.copyOfRange(b, p[0], b.length);
        return type;
    }

    /** The number of the descriptor at p[0]; p[0] moves to its content, past a length of one to four bytes. */
    private static int descriptor(byte[] b, int[] p) {
        int tag = b[p[0]++];
        for (int i = 0; i < 4 && b[p[0]++] < 0; i++) { }
        return tag;
    }

    private String language(Box mdhd) throws IOException {
        byte[] h = start(mdhd, 36);
        int v = (int) Bytes.num(h, version(h) == 1 ? 32 : 20, 2);
        if (v < 10) return OLD_LANGS.substring(v * 3, v * 3 + 3);
        String s = "";
        for (int i = 10; i >= 0; i -= 5) {                  // three letters of 5 bits
            int c = v >> i & 31;
            if (c < 1 || c > 26) return "";
            s += (char) ('a' - 1 + c);
        }
        return s.equals("und") ? "" : s;
    }

    private String title(Box udta) throws IOException {
        if (udta == null) return "";
        Box name = find(boxes(udta.body, udta.end, false), "name");
        return name == null ? "" : Bytes.title(start(name, 128));
    }
}
