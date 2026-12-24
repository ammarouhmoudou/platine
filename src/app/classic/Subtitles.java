package app.classic;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The subtitles of one .srt file, ready to be asked "what is on screen now?".
 *
 * The cues of the file may overlap and come in any order. They are turned once into states that do neither: one state
 * for each moment the screen changes, holding the lines to show from then on. A lookup is a binary search that allocates
 * nothing, and the start of the next state says how long a screen can leave the picture alone.
 */
final class Subtitles {
    static final int MAX_BYTES = 2 << 20, MAX_CUES = 10000;    // what comes after them is dropped
    // No real subtitle comes near these. They keep a broken file from filling the memory of the player.
    private static final int MAX_LINES = 8, MAX_CHARS = 1000;  // of one cue, and of one line; also of one tag
    private static final int MAX_AT_ONCE = 4;                  // cues on screen together; the oldest makes room
    private static final int NO_LENGTH_MS = 2000;              // shown for this long when a cue ends before it starts
    private static final String[] TAGS = {"i", "b", "u", "s", "font"};

    private final int cues;
    private int states;
    private final int[] from;            // when each state starts, ascending
    private final String[][] lines;      // what it shows, top line first; null = nothing

    /** Reads a file. Slow: not for the UI thread. */
    static Subtitles read(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[(int) Math.min(f.length(), MAX_BYTES)];
            int n = 0;
            for (int got; n < b.length && (got = in.read(b, n, b.length - n)) > 0; ) n += got;
            // Cut in the middle of a letter, a UTF-8 file would no longer pass for one: end it after a plain character.
            if (f.length() > MAX_BYTES) while (n > 0 && b[n - 1] < 0) n--;
            return parse(decode(b, n));
        } finally {
            in.close();
        }
    }

    /**
     * The first n bytes as text. Without a mark at its start, a file is UTF-8 or Windows-1252. A few bad bytes do not make
     * it Windows-1252: that would spoil every accent of a damaged UTF-8 file, and all of its text in Arabic or Greek.
     */
    static String decode(byte[] b, int n) {
        int b0 = n > 1 ? b[0] & 0xFF : 0, b1 = n > 1 ? b[1] & 0xFF : 0;
        if (b0 == 0xFF && b1 == 0xFE) return new String(b, 2, n - 2 & ~1, Charset.forName("UTF-16LE"));
        if (b0 == 0xFE && b1 == 0xFF) return new String(b, 2, n - 2 & ~1, Charset.forName("UTF-16BE"));
        Charset utf8 = Charset.forName("UTF-8");
        if (n > 2 && b0 == 0xEF && b1 == 0xBB && (b[2] & 0xFF) == 0xBF) return new String(b, 3, n - 3, utf8);
        try {
            return utf8.newDecoder().decode(ByteBuffer.wrap(b, 0, n)).toString();      // a new decoder reports bad bytes
        } catch (CharacterCodingException e) {
            String s = new String(b, 0, n, utf8);          // the same with a U+FFFD for each bad byte
            int good = 0, bad = 0;
            for (int i = 0; i < s.length(); i++) if (s.charAt(i) == 0xFFFD) bad++; else if (s.charAt(i) > 0x7F) good++;
            return good > bad ? s : new String(b, 0, n, Charset.forName("windows-1252"));     // its accents are nearly all bad UTF-8
        }
    }

    /**
     * A cue starts at a time line, whatever stands above it. Its text runs to the next time line or to the number above
     * that one. An empty line ends nothing: ffmpeg writes some inside the text of a cue when it converts other formats.
     * Cues whose times cannot be read are left out. Never throws.
     */
    static Subtitles parse(String text) {
        long[] order = new long[MAX_CUES];                 // start << 32 | index: sorted, cues of one start keep their order
        int[] end = new int[MAX_CUES];
        List<String[]> cue = new ArrayList<String[]>();
        List<String> said = new ArrayList<String>();
        StringBuilder b = new StringBuilder();
        Lines in = new Lines(text);
        boolean more = in.next();
        while (more && cue.size() < MAX_CUES) {
            int arrow = in.arrow();
            if (arrow < 0) { more = in.next(); continue; }
            int start = time(text, in.from, arrow), stop = time(text, arrow + 3, in.to);
            said.clear();
            boolean gap = false;                           // an empty line after some text
            while ((more = in.next()) && in.arrow() < 0 && !in.numbersNext(gap)) {
                gap = in.empty() && !said.isEmpty();
                if (said.size() == MAX_LINES) continue;
                String s = clean(text, in.from, in.to, b);
                if (s.length() > 0) said.add(s);
            }
            if (start < 0 || stop < 0 || said.isEmpty()) continue;
            int i = cue.size();
            order[i] = (long) start << 32 | i;
            end[i] = stop > start ? stop : start + NO_LENGTH_MS;
            cue.add(said.toArray(new String[said.size()]));
        }
        Arrays.sort(order, 0, cue.size());
        return new Subtitles(order, end, cue);
    }

    private Subtitles(long[] order, int[] end, List<String[]> cue) {
        cues = cue.size();
        from = new int[2 * cues];                          // the screen changes at most twice per cue
        lines = new String[2 * cues][];
        int[] on = new int[MAX_AT_ONCE];                   // the cues on screen, by start
        int n = 0, next = 0;
        while (n > 0 || next < cues) {
            int t = next < cues ? (int) (order[next] >> 32) : Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) t = Math.min(t, end[on[i]]);
            int kept = 0;
            for (int i = 0; i < n; i++) if (end[on[i]] > t) on[kept++] = on[i];
            n = kept;
            for (; next < cues && (int) (order[next] >> 32) == t; next++) {
                if (n == MAX_AT_ONCE) System.arraycopy(on, 1, on, 0, --n);
                on[n++] = (int) order[next];
            }
            from[states] = t;
            lines[states++] = n == 0 ? null : n == 1 ? cue.get(on[0]) : join(cue, on, n);
        }
    }

    private static String[] join(List<String[]> cue, int[] on, int n) {
        List<String> all = new ArrayList<String>();
        for (int i = 0; i < n; i++) all.addAll(Arrays.asList(cue.get(on[i])));
        return all.toArray(new String[all.size()]);
    }

    /** Cues understood. 0 = not a subtitle file. */
    int count() { return cues; }

    /** The lines to show at this place, or null. The same array until the next change, and not to be written to. */
    String[] at(int ms) {
        int i = state(ms);
        return i < 0 ? null : lines[i];
    }

    /** When at() changes next, always later than ms. Integer.MAX_VALUE = never. */
    int nextChangeMs(int ms) {
        int i = state(ms) + 1;
        return i < states ? from[i] : Integer.MAX_VALUE;
    }

    /** The state at this place; -1 = before the first one. */
    private int state(int ms) {
        int i = Arrays.binarySearch(from, 0, states, ms);
        return i < 0 ? -i - 2 : i;
    }

    // ---- reading ----

    /** The lines of a text, one at a time and without copying them: the current one is from..to. */
    private static final class Lines {
        final String t;
        int from, to;
        private int pos;                 // where the next line starts

        Lines(String t) { this.t = t; }

        /** Lines end with LF, CR or CR LF, and with CR CR LF in files that were converted once too often. */
        boolean next() {
            int len = t.length();
            if (pos >= len) return false;
            from = to = pos;
            while (to < len && t.charAt(to) != '\n' && t.charAt(to) != '\r') to++;
            pos = to + (t.startsWith("\r\r\n", to) ? 3 : t.startsWith("\r\n", to) ? 2 : 1);
            return true;
        }

        boolean empty() {
            for (int i = from; i < to; i++) if (t.charAt(i) > ' ') return false;
            return true;
        }

        /** Where "-->" stands in a time line, or -1. A time starts with a digit, or a minus; "go --> there" is said by someone. */
        int arrow() {
            int i = from;
            while (i < to && t.charAt(i) <= ' ') i++;
            if (i + 1 < to && t.charAt(i) == '-') i++;
            if (i == to || t.charAt(i) < '0' || t.charAt(i) > '9') return -1;
            for (; i + 3 <= to; i++) if (t.startsWith("-->", i)) return i;
            return -1;
        }

        /**
         * Whether the line is the number of the cue below it: there is no empty line above it in some files. After a gap,
         * the time line can be further down (files with an empty line after every line), have a damaged arrow ("00:01:02,000 ->")
         * or be missing (files cut short).
         */
        boolean numbersNext(boolean gap) {
            boolean digits = false;
            for (int i = from; i < to; i++) {
                char c = t.charAt(i);
                if (c >= '0' && c <= '9') digits = true;
                else if (c > ' ') return false;
            }
            if (!digits) return false;
            int f = from, e = to, p = pos;
            boolean more = next();
            while (gap && more && empty()) more = next();
            boolean yes = more ? arrow() >= 0 || gap && from + 2 < to && t.charAt(from + 2) == ':' : gap;
            from = f; to = e; pos = p;
            return yes;
        }
    }

    /** "h:mm:ss,mmm" in milliseconds: the hours and the decimals can be missing, a dot is as good as a comma. -1 = unreadable. */
    private static int time(String t, int i, int to) {
        while (i < to && t.charAt(i) <= ' ') i++;
        long s = 0;
        int colons = 0;
        for (; ; i++) {
            int n = 0, digits = 0;
            for (; i < to && t.charAt(i) >= '0' && t.charAt(i) <= '9'; i++, digits++) n = n * 10 + t.charAt(i) - '0';
            if (digits == 0 || digits > 3) return -1;
            s = s * 60 + n;
            if (i == to || t.charAt(i) != ':') break;
            if (++colons > 2) return -1;
        }
        if (colons == 0 || s >= 360000) return -1;         // 100 hours: no movie, and no overflow further on
        int ms = 0;
        if (i < to && t.charAt(i) > ' ') {
            if (t.charAt(i) != ',' && t.charAt(i) != '.') return -1;
            i++;
            for (int unit = 100; unit > 0 && i < to && t.charAt(i) >= '0' && t.charAt(i) <= '9'; i++, unit /= 10) ms += unit * (t.charAt(i) - '0');
        }
        return (int) s * 1000 + ms;
    }

    /** One line without its tags, placement codes like "{\an8}" and spaces around it. "" when nothing in it can be seen. */
    private static String clean(String t, int i, int to, StringBuilder b) {
        b.setLength(0);
        boolean seen = false;
        while (i < to && b.length() < MAX_CHARS) {
            char c = t.charAt(i);
            int end = c == '<' && isTag(t, i, to) ? find(t, '>', i, to) : c == '{' && t.startsWith("\\", i + 1) ? find(t, '}', i, to) : -1;
            if (end >= 0) { i = end + 1; continue; }
            if (c == '&') {
                if (t.startsWith("&amp;", i)) i += 4;
                else if (t.startsWith("&lt;", i)) { c = '<'; i += 3; }
                else if (t.startsWith("&gt;", i)) { c = '>'; i += 3; }
                else if (t.startsWith("&nbsp;", i)) { c = ' '; i += 5; }
            } else if (c == '\\' && t.startsWith("h", i + 1)) { c = ' '; i++; }          // the hard space of .ass files, which ffmpeg leaves in
            if (c < ' ' || c == 0xA0) c = ' ';
            if (!invisible(c)) seen = true;
            b.append(c);
            i++;
        }
        if (!seen) return "";
        if (Character.isHighSurrogate(b.charAt(b.length() - 1))) b.setLength(b.length() - 1);      // the limit fell inside an emoji
        return b.toString().trim();
    }

    /** Spaces and direction marks. They stay in a line, where Arabic needs the marks, but do not make one. */
    private static boolean invisible(char c) {
        return c == ' ' || c >= 0x2000 && c <= 0x200F || c >= 0x2028 && c <= 0x202F || c == 0x3000 || c == 0xFEFF;
    }

    /** Whether the '<' at i opens or closes one of TAGS. Any other one is part of what is said. */
    private static boolean isTag(String t, int i, int to) {
        i += t.startsWith("/", i + 1) ? 2 : 1;
        for (String tag : TAGS) {
            int e = i + tag.length();
            if (e < to && t.regionMatches(true, i, tag, 0, tag.length()) && (t.charAt(e) == '>' || t.charAt(e) <= ' ')) return true;
        }
        return false;
    }

    /** Not further than MAX_CHARS: a long line of tags that never close would be read to its end for each of them. */
    private static int find(String t, char c, int i, int to) {
        to = Math.min(to, i + MAX_CHARS);
        while (i < to && t.charAt(i) != c) i++;
        return i < to ? i : -1;
    }
}
