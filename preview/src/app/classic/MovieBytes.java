package app.classic;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Small MP4 and MKV files written byte by byte, for the crawler: a header like a real movie's, and next to nothing
 * after it. So the checks need no real movie and no converter, and each file is wrong in one chosen way only.
 */
final class MovieBytes {
    private MovieBytes() { }

    static final int MINUTE = 60000;
    /** The decoder's header of H.264: Baseline, level 3.0, as the converter makes it. */
    static final byte[] AVCC = hex("01 42 C0 1E FF E1 00 05 67 42 C0 1E DA 01 00 02 68 CE");
    static final byte[] MEDIA = box("mdat", new byte[64]);
    static final byte[] CLUSTER = el("1F43B675", el("E7", 0), el("A3", hex("81 00 00 80 00 00")));

    // ---- pieces ----

    /** Bytes, texts and single bytes (as Integer), one after the other. */
    static byte[] join(Object... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (Object p : parts) {
            if (p instanceof Integer) { o.write((Integer) p); continue; }
            byte[] b = p instanceof String ? ((String) p).getBytes(java.nio.charset.StandardCharsets.UTF_8) : (byte[]) p;
            o.write(b, 0, b.length);
        }
        return o.toByteArray();
    }

    static byte[] hex(String s) {
        s = s.replace(" ", "");
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    static byte[] u16(int v) { return new byte[]{ (byte) (v >> 8), (byte) v }; }
    static byte[] u32(long v) { return new byte[]{ (byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v }; }

    /** MP4: size, four letters, content. */
    static byte[] box(String type, Object... parts) {
        byte[] b = join(parts);
        return join(u32(b.length + 8), type, b);
    }

    /** MKV: number, size in four bytes, content. */
    static byte[] el(String id, Object... parts) {
        byte[] b = join(parts);
        return join(hex(id), 0x10 | b.length >> 24, b.length >> 16, b.length >> 8, b.length, b);
    }

    // ---- MP4 ----

    static byte[] ftyp() { return box("ftyp", "isom", u32(0)); }

    static byte[] mp4(int ms, byte[]... inside) { return join(ftyp(), moov(ms, inside), MEDIA); }

    static byte[] moov(int ms, byte[]... inside) {
        return box("moov", box("mvhd", u32(0), u32(0), u32(0), u32(1000), u32(ms), new byte[80]), join((Object[]) inside));
    }

    /** A picture track of 25 a second. inside = what stands in its codec's own box, the decoder's header for one. */
    static byte[] picture(int ms, String codec, int w, int h, byte[]... inside) {
        return track(ms, "vide", "und", box("stbl",
                box("stsd", u32(0), u32(1), box(codec, new byte[24], u16(w), u16(h), new byte[50], join((Object[]) inside))),
                box("stsz", u32(0), u32(16), u32(ms / 40))));
    }

    static byte[] h264(int ms, int w, int h, byte[] avcc) { return picture(ms, "avc1", w, h, box("avcC", avcc)); }

    /** An AAC track in stereo. */
    static byte[] aac(int ms, String lang) {
        return sound(ms, "mp4a", lang, box("esds", u32(0), 3, 25, 0, 1, 0, 4, 17, 0x40, new byte[12], 5, 2, 0x12, 0x10));
    }

    static byte[] sound(int ms, String codec, String lang, byte[]... inside) {
        return track(ms, "soun", lang, box("stbl",
                box("stsd", u32(0), u32(1), box(codec, new byte[16], u16(2), new byte[10], join((Object[]) inside)))));
    }

    private static byte[] track(int ms, String kind, String lang, byte[] stbl) {
        int l = 0;
        for (int i = 0; i < 3; i++) l = l << 5 | lang.charAt(i) - 'a' + 1;
        return box("trak", box("tkhd", new byte[84]), box("mdia",
                box("mdhd", u32(0), u32(0), u32(0), u32(1000), u32(ms), u16(l), u16(0)),
                box("hdlr", u32(0), u32(0), kind, new byte[13]), box("minf", stbl)));
    }

    /** What the converter makes: H.264 Baseline that fits the screen, and its sound. */
    static byte[] converted(int ms, String... langs) {
        byte[][] all = new byte[langs.length + 1][];
        all[0] = h264(ms, 480, 270, AVCC);
        for (int i = 0; i < langs.length; i++) all[i + 1] = aac(ms, langs[i]);
        return mp4(ms, all);
    }

    /** The decoder's header for another profile and level; settings = its first byte after them: size of the colours, bits. */
    static byte[] avcc(int profile, int level, int settings) {
        byte[] c = AVCC.clone();
        c[1] = c[9] = (byte) profile;
        c[3] = c[11] = (byte) level;
        c[12] = (byte) settings;
        return c;
    }

    // ---- MKV ----

    /** The length stands in it as 5,000 units of 1 ms: 5 s. */
    static byte[] mkv(byte[] tracks, byte[] after) {
        return join(el("1A45DFA3", el("4282", "matroska")), el("18538067", el("1549A966", el("4489", hex("459C4000"))), el("1654AE6B", tracks), after));
    }

    static byte[] mkvPicture(String codec, int w, int h, byte[]... more) {
        return el("AE", el("83", 1), el("86", codec), el("E0", el("B0", u16(w)), el("BA", u16(h))), join((Object[]) more));
    }

    static byte[] mkvH264(int w, int h, byte[]... more) {
        return mkvPicture("V_MPEG4/ISO/AVC", w, h, el("63A2", AVCC), join((Object[]) more));
    }

    static byte[] mkvSound(String codec, byte[]... more) { return el("AE", el("83", 2), el("86", codec), join((Object[]) more)); }

    // ---- a file in memory ----

    /**
     * A file that is not on the disk: reading 20,000 of them would take the virus scanner minutes. It counts what is
     * read, and can hold a stretch of zeros of any length, which is how a file of 6 GB takes no room.
     */
    static final class Memory extends RandomAccessFile {
        byte[] b;
        int size;                        // the file ends here: less than b.length = it was cut
        int split;                       // the zeros stand before this byte
        long zeros, read;
        private long at;

        /** any: a file that exists. It is opened, because the class it stands in for must open one, and never read. */
        Memory(File any) throws IOException { super(any, "r"); }

        Memory with(byte[] bytes, int size) {
            b = bytes;
            this.size = size;
            zeros = read = 0;
            return this;
        }

        @Override public long length() { return size + zeros; }
        @Override public void seek(long pos) { at = pos; }
        @Override public int read(byte[] to, int off, int n) {
            int got = 0;
            for (; got < n && at < length(); got++, at++) {
                long p = zeros == 0 || at < split ? at : at < split + zeros ? -1 : at - zeros;
                to[off + got] = p < 0 ? 0 : b[(int) p];
            }
            read += got;
            return got == 0 && n > 0 ? -1 : got;
        }
    }
}
