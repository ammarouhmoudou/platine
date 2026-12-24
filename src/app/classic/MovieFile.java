package app.classic;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * What the header of a movie file says, and whether the player can be trusted with it. Android 4.2's own readers can
 * take the whole media process down on a file they do not expect, so trying and catching the error is no defence: a
 * movie is judged here first, and one that is refused never reaches the system.
 * Mp4Header and MkvHeader fill it in. Fields nothing was found for stay 0, null or empty.
 */
final class MovieFile {
    static final int NO = 0, TRY = 1, SURE = 2;

    static final int MAX_PIXELS = 1280 * 720, MAX_SIDE = 1920;              // more is refused
    static final int SURE_PIXELS = 480 * 360, SURE_LEVEL = 30, SURE_KBPS = 3000, SURE_FPS = 31;
    private static final String DAMAGED = "The file is damaged or not complete\nCopy it to the player again";
    private static final String CONVERT = "\nConvert it to MP4 (H.264) on a PC";

    String container;                // "MP4" (MOV too), "MKV" (WebM too); others only by name ("AVI"), null = unknown
    String video;                    // "H.264", "H.265", "AV1", "VP9", "VP8", "MPEG-4", or the raw code; null = none
    int width, height, profile, level;       // 0 = unknown (for AV1, VP9 and MPEG-4, 0 is also the lowest profile)
    int bits, chroma;                // bits per colour: 8, 10, 12; chroma 1 = 4:2:0, 2 = 4:2:2, 3 = 4:4:4
    float fps;                       // pictures per second, on average
    int lengthMs;
    boolean fragmented, encrypted;
    boolean damaged;                 // the file is wrong or cut short
    boolean unread;                  // the storage failed or was too slow: another try may work
    final List<Track> audio = new ArrayList<Track>();       // in file order

    // Notes of the two readers for the verdict.
    boolean odd;                     // something the player may trip over: never SURE
    String refused;                  // something it cannot take, as the first line of why()
    private boolean still;           // `video` is a cover image so far

    static final class Track {
        String lang = "";            // as in the file: "eng", "fre" or "fra", at times "en"; "" = not said
        String title = "";           // "Commentary"
        String codec = "";           // "AAC", "AC-3", ... or the raw code
        int channels;                // 6 = 5.1
        boolean plays;               // Android 4.2 has a decoder for it, in this kind of file
    }

    private MovieFile() { }

    /** Never throws, never returns null. Reads at most Bytes.MAX_BYTES, whatever the size of the file. */
    static MovieFile read(File f) {
        RandomAccessFile r = null;
        try {
            r = new RandomAccessFile(f, "r");
            return read(r);
        } catch (Exception e) {                 // not there, or not allowed
            MovieFile m = new MovieFile();
            m.unread = true;
            return m;
        } finally {
            try { if (r != null) r.close(); } catch (IOException e) { /* only read from: nothing is lost */ }
        }
    }

    static MovieFile read(RandomAccessFile r) {
        MovieFile m = new MovieFile();
        try {
            Bytes in = new Bytes(r);
            m.container = kind(in);
            if ("MP4".equals(m.container)) new Mp4Header(in, m).read();
            else if ("MKV".equals(m.container)) new MkvHeader(in, m).read();
        } catch (Bytes.Damaged e) {
            m.damaged = true;
        } catch (IOException e) {
            m.unread = true;
        } catch (RuntimeException e) {          // a field shorter than its format says
            m.damaged = true;
        }
        return m;
    }

    /** The kind of file by its first bytes: the extension is often wrong. */
    private static String kind(Bytes in) throws IOException {
        if (in.length() < 16) throw new Bytes.Damaged();
        byte[] b = in.at(0, (int) Math.min(in.length(), 512));
        long first = Bytes.num(b, 0, 4);
        String type = Bytes.code(b, 4, 4);
        if (first == 0x1A45DFA3) return "MKV";
        if ("ftyp moov mdat moof styp free skip wide pnot".contains(type)) return "MP4";
        if (first == 0x52494646 && Bytes.code(b, 8, 4).equals("AVI ")) return "AVI";
        if (first >> 8 == 0x464C56) return "FLV";
        if (first == 0x3026B275) return "WMV";
        if (first == 0x1BA || first == 0x1B3) return "MPG";
        for (int i = 0; i <= 4; i += 4)         // TS: a mark every 188 bytes, or 192 on discs
            if (b.length > 400 && b[i] == 0x47 && b[i + 188 + i] == 0x47 && b[i + 2 * (188 + i)] == 0x47) return "TS";
        if (Bytes.num(b, 0, 8) == 0 && Bytes.num(b, 8, 8) == 0) throw new Bytes.Damaged();   // room kept for a copy that never came
        return null;
    }

    // ---- filled in by the readers ----

    /**
     * A picture track. The movie is the first one that is not a cover image. True = this is the one to describe.
     * A cover that comes before the movie is noted: the player takes the first picture track without looking further.
     */
    boolean picture(String codec, long w, long h) {
        boolean cover = "MJPEG".equals(codec) || "PNG".equals(codec);
        if (video != null && (cover || !still)) return false;
        if (video != null) odd = true;
        still = cover;
        video = codec;
        width = (int) Math.min(w, Integer.MAX_VALUE);
        height = (int) Math.min(h, Integer.MAX_VALUE);
        profile = level = bits = chroma = 0;
        fps = 0;
        return true;
    }

    /** Every H.264 track goes through this, also one that is not shown: the system's reader stops dead on a bad one. */
    static void checkAvc(byte[] c, long size) throws IOException {
        if (c == null || size < 7 || c[0] != 1) throw new Bytes.Damaged();
    }

    /** The decoder's header, whose form is the same in both containers. c = its first bytes. */
    void config(byte[] c) {
        if ("H.264".equals(video)) {
            profile = c[1] & 255;
            level = c[3] & 255;
            int settings = c[5] & 31;
            if (settings == 0) return;          // no picture settings inside: the depth stays unknown
            if ((c[8] & 31) != 7) { damaged = true; return; }
            // The decoder goes by the settings, not by the bytes around them; only the first ones are read here.
            if (settings > 1 || c[9] != c[1]) odd = true;
            profile = c[9] & 255;
            level = c[11] & 255;
            bits = 8;
            chroma = 1;
            if (profile >= 100 || profile == 44) {
                int[] p = {12 * 8};
                golomb(c, p);
                chroma = golomb(c, p);
                if (chroma == 3) p[0]++;
                bits = 8 + golomb(c, p);
            }
        } else if ("H.265".equals(video)) {
            profile = c[1] & 31;
            level = c[12] & 255;
            chroma = c[16] & 3;
            bits = 8 + (c[17] & 7);
        } else if ("AV1".equals(video)) {
            profile = c[1] >> 5 & 7;
            level = c[1] & 31;
            bits = (c[2] & 0x40) == 0 ? 8 : (c[2] & 0x20) == 0 ? 10 : 12;
        } else if ("VP9".equals(video)) {
            profile = c[4];
            level = c[5];
            bits = c[6] >> 4 & 15;
        } else if ("MPEG-4".equals(video) && c.length > 4 && Bytes.num(c, 0, 4) == 0x1B0) {
            profile = c[4] >> 4 & 15;
            level = c[4] & 15;
        }
    }

    /** A number of H.264's variable length: as many bits after the first 1 as there were zeros before it. */
    private static int golomb(byte[] b, int[] at) {
        int zeros = 0;
        while (zeros < 16 && Bytes.bits(b, at[0], 1) == 0) { zeros++; at[0]++; }
        int v = Bytes.bits(b, at[0], zeros + 1) - 1;
        at[0] += zeros + 1;
        return v;
    }

    void length(double ms) { lengthMs = ms > 0 ? (int) Math.min(ms, Integer.MAX_VALUE) : 0; }

    // ---- the verdict ----

    /** NO: never opened. TRY: may not play, so the person is asked first. SURE: what the converter makes. */
    int verdict(long fileBytes) {
        if (refusal() != null) return NO;
        boolean sound = audio.isEmpty() || audio.get(0).plays && audio.get(0).channels <= 2
                && ("AAC".equals(audio.get(0).codec) || "MP3".equals(audio.get(0).codec));
        return !odd && sound && "MP4".equals(container) && "H.264".equals(video) && profile == 66 && bits == 8
                && level > 0 && level <= SURE_LEVEL && (long) width * height <= SURE_PIXELS
                && fps > 0 && fps <= SURE_FPS && lengthMs > 0 && fileBytes * 8 / lengthMs <= SURE_KBPS ? SURE : TRY;
    }

    /** In plain words: why the movie is refused, or else what to know before trying it. Of no use for a SURE one. */
    String why() {
        String no = refusal();
        if (no != null) return no;
        return videoLine() + (audio.isEmpty() || audio.get(0).plays ? "" : "\nIt may have no sound") + "\nA converted copy is safer";
    }

    /** "H.264, 1280 x 720" */
    String videoLine() {
        return video == null ? "" : width > 0 && height > 0 ? video + ", " + width + " x " + height : video;
    }

    /** The first reason that settles it; null = not refused. */
    private String refusal() {
        if (unread) return "The file could not be read\nTry again in a moment";
        if (damaged) return DAMAGED;
        if (container == null) return "Only MP4 and MKV files can be read\nConvert it on a PC";
        if (!"MP4".equals(container) && !"MKV".equals(container))
            return container + " files cannot be read, only MP4 and MKV\nConvert it on a PC";
        if (encrypted) return "It is protected against copying\nOnly the app it came from can play it";
        if (fragmented) return "It is cut into pieces for streaming" + CONVERT;
        if (video == null) return audio.isEmpty() ? "There is no movie in this file" : "There is only sound in this file, no picture";
        boolean avc = "H.264".equals(video);
        if (!avc && !"MPEG-4".equals(video) && !"VP8".equals(video)) return "Its video is " + videoLine() + CONVERT;
        if (width == 0 || height == 0) return DAMAGED;
        if (avc && (bits > 8 || chroma > 1 || profile != 66 && profile != 77 && profile != 100))
            return "Its video is " + (bits > 8 ? bits + "-bit H.264" : chroma == 2 ? "4:2:2 H.264" : chroma == 3 ? "4:4:4 H.264"
                    : "a rare kind of H.264 (profile " + profile + ")") + CONVERT;
        if ((long) width * height > MAX_PIXELS || Math.max(width, height) > MAX_SIDE)
            return "Its picture is " + width + " x " + height + ": too large for this player\nConvert it on a PC";
        return refused == null ? null : refused + CONVERT;
    }
}
