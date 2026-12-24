package app.classic;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Arrays;

/**
 * The only way the two header readers touch a movie file. Every place and every size they ask for comes from the file
 * itself, which may be cut short or wrong on purpose, so each request is checked here: never outside the file, never a
 * big piece, and never more than a fixed amount of reading in all. A reader that loops or is led astray ends here.
 */
final class Bytes {
    static final int MAX_BYTES = 512 << 10, MAX_READS = 4096, MAX_PIECE = 4096, MAX_MS = 3000;
    private static final int AHEAD = 512;       // read at least this much: the next small requests are then in memory

    /** The file contradicts itself, ends too early, or asks for more reading than any real header needs. */
    static final class Damaged extends IOException { }

    private final RandomAccessFile f;
    private final long length, since = System.nanoTime();
    private byte[] kept = new byte[0];          // the last piece read,
    private long keptAt;                        // and its place in the file
    private int bytes, reads;

    Bytes(RandomAccessFile f) throws IOException {
        this.f = f;
        length = f.length();
    }

    long length() { return length; }

    /** n bytes from pos. A slow storage gives a plain IOException: that says nothing against the file. */
    byte[] at(long pos, int n) throws IOException {
        if (n < 0 || n > MAX_PIECE || pos < 0 || pos > length - n || ++reads > MAX_READS) throw new Damaged();
        if (pos < keptAt || pos + n > keptAt + kept.length) {
            if (System.nanoTime() - since > MAX_MS * 1000000L) throw new IOException("too slow");
            byte[] b = new byte[(int) Math.min(Math.max(n, AHEAD), length - pos)];
            if ((bytes += b.length) > MAX_BYTES) throw new Damaged();
            f.seek(pos);
            f.readFully(b);
            kept = b;
            keptAt = pos;
        }
        int from = (int) (pos - keptAt);
        return Arrays.copyOfRange(kept, from, from + n);
    }

    // ---- what is in a piece ----

    /** A number of n bytes, biggest byte first. With n = 8 it can come out negative: the callers check. */
    static long num(byte[] b, int at, int n) {
        long v = 0;
        for (int i = 0; i < n; i++) v = v << 8 | b[at + i] & 255;
        return v;
    }

    /** A number of n bits, from the bit `at`. Bits after the end count as 0. */
    static int bits(byte[] b, int at, int n) {
        int v = 0;
        for (int i = at; i < at + n; i++) v = v << 1 | (i >> 3 < b.length ? b[i >> 3] >> (7 - (i & 7)) & 1 : 0);
        return v;
    }

    /** A box or codec name: plain letters, with "?" for anything that could not be shown. */
    static String code(byte[] b, int at, int n) {
        StringBuilder s = new StringBuilder(n);
        for (int i = at; i < at + n; i++) s.append(b[i] >= ' ' && b[i] < 127 ? (char) b[i] : '?');
        return s.toString();
    }

    /** Text written by a person: up to the first 0 byte, on one line. */
    static String text(byte[] b) throws IOException {
        int n = 0;
        while (n < b.length && b[n] != 0) n++;
        return new String(b, 0, n, "UTF-8").replaceAll("\\p{Cntrl}", " ").trim();
    }

    /** The same for the start of a long text: a last letter that was cut in two is left out. */
    static String title(byte[] b) throws IOException { return text(b).replaceAll("\uFFFD+$", "").trim(); }
}
