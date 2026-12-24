package app.classic;

import java.io.IOException;

/**
 * Reads the header of a Matroska or WebM file into a MovieFile. The file is a tree of elements, each with a number and
 * a size of varying length. Everything of interest stands before the first cluster (the movie itself), or a table there
 * says where it is.
 */
final class MkvHeader {
    private static final int SEGMENT = 0x18538067, SEEK_HEAD = 0x114D9B74, INFO = 0x1549A966, TRACKS = 0x1654AE6B,
            CLUSTER = 0x1F43B675;

    private static final class El {
        int id;
        long body, end;              // where its content starts, and where the next element does
        boolean open;                // no size written: a recording that was not finished, or a stream
    }

    private final Bytes in;
    private final MovieFile m;
    private boolean info, tracks;                    // read
    private long infoAt = -1, tracksAt = -1;         // where the table says they are, counted from the segment

    MkvHeader(Bytes in, MovieFile m) { this.in = in; this.m = m; }

    void read() throws IOException {
        El s = el(0, in.length());
        while (s.id != SEGMENT) s = el(s.end, in.length());
        boolean cluster = false;
        for (long p = s.body; p < s.end && !cluster; ) {
            El e = el(p, s.end);
            if (e.id == CLUSTER) { cluster = true; block(e); }
            else if (e.id == SEEK_HEAD) seekHead(e);
            else part(e);
            p = e.end;
        }
        if (!cluster) throw new Bytes.Damaged();
        if (!info && infoAt >= 0) part(el(s.body + infoAt, s.end));
        if (!tracks && tracksAt >= 0) part(el(s.body + tracksAt, s.end));
        if (!tracks) throw new Bytes.Damaged();
    }

    /**
     * The system's reader loads the first cluster at once and stops dead when it cannot, so its time and one whole block
     * must be there, in this order. Later clusters are not looked at. A recording that was stopped has no size on its
     * segment and simply ends, so a cut further on cannot be told from it: it stays a movie to ask about.
     */
    private void block(El cluster) throws IOException {
        boolean time = false;
        El e;
        for (long p = cluster.body; ; p = e.end) {
            e = el(p, cluster.end);                  // damage at the latest where the cluster ends
            if (e.id == 0xE7) time = true;
            else if (e.id == 0xA3 || e.id == 0xA0) {
                if (!time || e.end - e.body < 5) throw new Bytes.Damaged();         // 4 bytes come before the picture
                return;
            }
        }
    }

    /** The element at pos. One that does not fit in what surrounds it is damage: that is how a short copy shows. */
    private El el(long pos, long limit) throws IOException {
        if (pos < 0 || pos >= limit) throw new Bytes.Damaged();
        byte[] h = in.at(pos, (int) Math.min(12, limit - pos));
        El e = new El();
        int n = width(h[0]);
        if (n > 4) throw new Bytes.Damaged();
        e.id = (int) Bytes.num(h, 0, n);
        int w = width(h[n]);
        if (w > 8) throw new Bytes.Damaged();
        long mask = (1L << 7 * w) - 1, size = Bytes.num(h, n, w) & mask;
        e.body = pos + n + w;
        e.open = size == mask;                       // all ones
        if (e.open ? e.id != SEGMENT && e.id != CLUSTER : size > limit - e.body) throw new Bytes.Damaged();
        e.end = e.open ? limit : e.body + size;
        return e;
    }

    /** The zeros before the first 1 of a number tell how many bytes it has: 1 to 8, 9 = none. */
    private static int width(byte b) { return Integer.numberOfLeadingZeros(b & 255) - 23; }

    private long num(El e) throws IOException {
        int n = (int) Math.min(e.end - e.body, 9);
        if (n > 8) throw new Bytes.Damaged();
        return Bytes.num(in.at(e.body, n), 0, n);
    }

    private double real(El e) throws IOException {
        long v = num(e);
        return e.end - e.body == 4 ? Float.intBitsToFloat((int) v) : e.end - e.body == 8 ? Double.longBitsToDouble(v) : 0;
    }

    /** The first bytes of an element, at most n. */
    private byte[] start(El e, int n) throws IOException { return in.at(e.body, (int) Math.min(n, e.end - e.body)); }

    private void seekHead(El head) throws IOException {
        El e, f;
        for (long p = head.body; p < head.end; p = e.end) {
            e = el(p, head.end);
            if (e.id != 0x4DBB) continue;
            long id = 0, at = -1;
            for (long q = e.body; q < e.end; q = f.end) {
                f = el(q, e.end);
                if (f.id == 0x53AB) id = num(f);
                else if (f.id == 0x53AC) at = num(f);
            }
            if (id == INFO) infoAt = at;
            else if (id == TRACKS) tracksAt = at;
        }
    }

    /** Info or Tracks, once each; any other part of the segment is stepped over. */
    private void part(El part) throws IOException {
        El e;
        if (part.id == INFO && !info) {
            info = true;
            double unit = 1000000, length = 0;       // nanoseconds per unit
            for (long p = part.body; p < part.end; p = e.end) {
                e = el(p, part.end);
                if (e.id == 0x2AD7B1) unit = num(e);
                else if (e.id == 0x4489) length = real(e);
            }
            m.length(length * unit / 1000000);
        } else if (part.id == TRACKS && !tracks) {
            tracks = true;
            for (long p = part.body; p < part.end; p = e.end) {
                e = el(p, part.end);
                if (e.id == 0xAE) track(e);
            }
        }
    }

    private void track(El entry) throws IOException {
        int type = 0;
        long w = 0, h = 0, channels = 1, frame = 0, size = 0;
        String codec = "", lang = null, tag = null, title = "";
        byte[] c = null;                             // the decoder's own header
        boolean packed = false;
        El e, f;
        for (long p = entry.body; p < entry.end; p = e.end) {
            e = el(p, entry.end);
            switch (e.id) {
                case 0x83:
                    type = (int) num(e);
                    if (type != 1 && type != 2) return;                     // subtitles; the type stands near the front
                    break;
                case 0x86: codec = Bytes.text(start(e, 40)); break;
                case 0x63A2: c = start(e, 128); size = e.end - e.body; break;
                case 0x22B59C: lang = Bytes.text(start(e, 16)); break;
                case 0x22B59D: tag = Bytes.text(start(e, 16)).split("-", 2)[0]; break;  // "en-US"
                case 0x536E: title = Bytes.title(start(e, 128)); break;
                case 0x23E383: frame = num(e); break;                       // nanoseconds per picture
                case 0x6D80: packed = true; encoding(e); break;
                case 0xE0: case 0xE1:
                    for (long q = e.body; q < e.end; q = f.end) {
                        f = el(q, e.end);
                        if (f.id == 0xB0) w = num(f);
                        else if (f.id == 0xBA) h = num(f);
                        else if (f.id == 0x9F) channels = num(f);
                    }
                    break;
                default: break;
            }
        }
        if (type == 1) picture(codec, w, h, frame, c, size, packed);
        else if (type == 2) {
            MovieFile.Track t = new MovieFile.Track();
            t.lang = lang != null ? lang : tag != null ? tag : "eng";       // the format's own default
            if (t.lang.equals("und")) t.lang = "";
            t.title = title;
            t.channels = (int) Math.max(0, Math.min(channels, 255));
            sound(t, codec, c, size);
            if (packed) t.plays = false;
            m.audio.add(t);
        }
    }

    /** The data of a track may be locked, or squeezed a little by the program that wrote the file. */
    private void encoding(El all) throws IOException {
        El e, f;
        for (long p = all.body; p < all.end; p = e.end) {
            e = el(p, all.end);
            if (e.id != 0x6240) continue;
            for (long q = e.body; q < e.end; q = f.end) {
                f = el(q, e.end);
                if (f.id == 0x5035) m.encrypted = true;
            }
        }
    }

    private void picture(String id, long w, long h, long frame, byte[] c, long size, boolean packed) throws IOException {
        String codec = id.startsWith("V_") ? id.substring(2) : id;
        if (id.equals("V_MPEG4/ISO/AVC")) {
            codec = "H.264";
            MovieFile.checkAvc(c, size);
        } else if (id.equals("V_MPEGH/ISO/HEVC")) codec = "H.265";
        else if (id.equals("V_MPEG4/ISO/SP") || id.equals("V_MPEG4/ISO/ASP") || id.equals("V_MPEG4/ISO/AP")) codec = "MPEG-4";
        else if (codec.equals("H.264") || codec.equals("MPEG-4")) codec = id;       // no such names: not to be mixed up
        else if (id.equals("V_MPEG2")) codec = "MPEG-2";
        else if (id.equals("V_MPEG1")) codec = "MPEG-1";
        else if (id.equals("V_MS/VFW/FOURCC") && size >= 20) codec = Bytes.code(c, 16, 4);     // as an AVI file names it
        if (!m.picture(codec, w, h)) return;
        if (c != null && !codec.equals("VP9")) m.config(c);                  // VP9 has another, optional header here
        if (frame > 0) m.fps = 1e9f / frame;
        if (packed) m.refused = "Its picture is stored in a way the player cannot read";
    }

    private void sound(MovieFile.Track t, String id, byte[] c, long size) {
        t.codec = id.startsWith("A_") ? id.substring(2) : id;
        if (id.startsWith("A_AAC")) {
            t.codec = "AAC";
            t.plays = id.equals("A_AAC");            // the longer names are an old form the system does not know
        } else if (id.equals("A_VORBIS")) { t.codec = "Vorbis"; t.plays = true; }
        else if (id.equals("A_MPEG/L3")) { t.codec = "MP3"; t.plays = true; }
        else if (id.equals("A_MPEG/L2")) t.codec = "MP2";
        else if (id.startsWith("A_AC3")) t.codec = "AC-3";
        else if (id.startsWith("A_EAC3")) t.codec = "E-AC-3";
        else if (id.startsWith("A_DTS")) t.codec = "DTS";
        else if (id.startsWith("A_PCM")) t.codec = "PCM";
        else if (id.equals("A_OPUS")) t.codec = "Opus";
        else if (id.equals("A_TRUEHD")) t.codec = "TrueHD";
        // Without this header the system's reader takes the whole media process down.
        boolean bare = id.equals("A_AAC") ? size < 2 : id.equals("A_VORBIS") && (size < 3 || c[0] != 2);
        if (bare) m.refused = "Its sound is stored in a way the player cannot read";
    }
}
