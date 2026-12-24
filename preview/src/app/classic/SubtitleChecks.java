package app.classic;

import static app.classic.MovieBytes.*;
import static app.classic.NavCrawl.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** The crawler's checks of subtitle files, away from any screen: what is read in them, and which one a saved choice means. */
final class SubtitleChecks {
    private SubtitleChecks() { }

    /** dir = a folder that is taken away afterwards. */
    static void files(File dir) throws IOException {
        times();
        texts();
        overlaps();
        letters(dir);
        many();
        damage();
        choices();
    }

    /** Every state as "from:line|line", asked for as the screen does: at() and the next change. */
    static String show(Subtitles s) {
        StringBuilder b = new StringBuilder();
        for (int t = s.nextChangeMs(-1); t != Integer.MAX_VALUE; t = s.nextChangeMs(t)) {
            String[] l = s.at(t);
            b.append(b.length() == 0 ? "" : " ").append(t).append(':').append(l == null ? "" : String.join("|", l));
        }
        return b.toString();
    }

    private static void is(String what, String want, String got) {
        check(want.equals(got), "subtitles, " + what + (want.equals(got) ? "" : " (want " + want + ", got " + got + ")"));
    }

    private static void reads(String what, String want, String text) { is(what, want, show(Subtitles.parse(text))); }

    private static final String TWO = "1\n00:00:01,000 --> 00:00:02,500\nD\u00E9j\u00E0 vu, c\u0153ur\nligne 2\n\n2\n00:00:03,000 --> 00:00:04,000\nFin\n";
    private static final String SHOWN = "1000:D\u00E9j\u00E0 vu, c\u0153ur|ligne 2 2500: 3000:Fin 4000:";

    private static void times() {
        reads("LF", SHOWN, TWO);
        reads("CR LF", SHOWN, TWO.replace("\n", "\r\n"));
        reads("CR", SHOWN, TWO.replace("\n", "\r"));
        reads("converted once too often", SHOWN, TWO.replace("\n", "\r\r\n"));
        reads("no end of line at the end", SHOWN, TWO.trim());
        reads("dots", SHOWN, TWO.replace(",000", ".000").replace("2,500", "2.500"));
        reads("no hours", SHOWN, TWO.replace("00:00:0", "00:0"));
        reads("no numbers", SHOWN, TWO.replaceAll("(?m)^[12]\n", ""));
        reads("no empty lines", SHOWN, TWO.replace("\n\n", "\n"));
        reads("a place after the time", SHOWN, TWO.replace("2,500", "2,500  X1:40 X2:600"));
        reads("out of order", "1000:a 2000: 5000:b 6000:", "00:05 --> 00:06\nb\n\n00:01 --> 00:02\na\n");
        reads("over an hour", "3723004:a 36000000:", "01:02:03,004 --> 10:00:00,000\na");
        reads("times that cannot be read", "5000:good 6000:", "1\n00:0x:01,000 --> 00:00:02,000\nbad\n\n2\nab --> cd\nbad\n\n3\n --> \nbad\n\n4\n5 --> 6\nbad\n\n"
                + "5\n9999:00:00 --> 9999:00:01\nbad\n\n6\n00:00:05,000 --> 00:00:06,000\ngood\n\n7\n00:00:07,000 -->\nbad\n\n-00:01 --> 00:02\nbad");
        reads("an end before the start: two seconds", "5000:a 7000:", "00:05 --> 00:04\na");
        reads("numbers that are said", "1000:10|9 2000: 3000:1984 4000:", "1\n00:01 --> 00:02\n10\n9\n\n2\n00:03 --> 00:04\n1984\n\n");
        reads("an empty line inside a text", "1000:one|two 2000: 3000:next 4000:", "1\n00:01 --> 00:02\none\n\ntwo\n\n2\n00:03 --> 00:04\nnext\n");
        reads("an arrow that is said", "1000:go --> there 2000:", "1\n00:01 --> 00:02\ngo --> there\n");
        for (String s : new String[]{ "", "\n", "1", "-->", "00:01 -->", "00:01-->00:02\n<", "00:01-->00:02\n{\\", "00:01-->00:02\n&" }) {
            Subtitles p = Subtitles.parse(s);
            check(p.count() > 0 || p.at(0) == null && p.at(Integer.MAX_VALUE) == null && p.nextChangeMs(0) == Integer.MAX_VALUE, "subtitles, next to nothing");
        }
    }

    private static void line(String what, String want, String said) { reads(what, "1000:" + want + " 2000:", "1\n00:00:01,000 --> 00:00:02,000\n" + said + "\n"); }

    private static void texts() {
        line("tags", "Hello there you", "<i>Hello</i> <B>there</B> <font color=\"#ffff00\" face='x'>you</font>");
        line("a place on the screen", "Hello", "{\\an8}<i>Hello</i>{\\pos(10,20)}");
        line("signs that are no tags", "a < b <3 <br> {laughs} >", "a < b <3 <br> {laughs} >");
        line("signs written out", "Q&A <i>  & &x;", "Q&amp;A &lt;i&gt;&nbsp; &amp; &x;");
        line("nothing to see", "a", "\u200b\n\u200e\u200f\n&nbsp;\na");
        line("eight lines at most", "a|a|a|a|a|a|a|a", "a\na\na\na\na\na\na\na\na\na");
    }

    private static void overlaps() {
        reads("two at once", "1000:a 2000:a|b 3000:b 4000:", "00:01 --> 00:03\na\n\n00:02 --> 00:04\nb\n");
        reads("three at once", "1000:a 2000:a|b 3000:a|b|c 4000:a|b 5000:a 6000:", "00:03 --> 00:04\nc\n\n00:01 --> 00:06\na\n\n00:02 --> 00:05\nb\n");
        reads("one after the other", "1000:a 2000:b 3000:", "00:01 --> 00:02\na\n\n00:02 --> 00:03\nb\n");
        Subtitles s = Subtitles.parse(TWO);
        check(s.at(1000) == s.at(2499) && s.at(1000) != null && s.at(999) == null, "subtitles: the same array until the text changes");
    }

    private static void letters(File dir) throws IOException {
        Object[][] files = {{"UTF-8", "", "UTF-8"}, {"UTF-8 with its mark", "EF BB BF", "UTF-8"}, {"UTF-16, low byte first", "FF FE", "UTF-16LE"},
                {"UTF-16, high byte first", "FE FF", "UTF-16BE"}, {"Windows-1252", "", "windows-1252"}};
        for (Object[] f : files) is((String) f[0], SHOWN, show(Subtitles.read(MovieChecks.write(new File(dir, "a.srt"), join(hex((String) f[1]), TWO.getBytes(Charset.forName((String) f[2])))))));
        byte[] arabic = "00:01 --> 00:02\n\u0645\u0631\u062D\u0628\u0627\n\n00:03 --> 00:04\nab\n".getBytes(Charset.forName("UTF-8"));
        arabic[arabic.length - 2] = (byte) 0xE9;
        is("one wrong byte costs one letter", "1000:\u0645\u0631\u062D\u0628\u0627 2000: 3000:a\uFFFD 4000:", show(Subtitles.read(MovieChecks.write(new File(dir, "a.srt"), arabic))));
        byte[] noise = new byte[3 << 20];
        new Random(1).nextBytes(noise);
        noise[0] = (byte) 0x89;
        check(Subtitles.read(MovieChecks.write(new File(dir, "a.srt"), noise)).count() == 0, "subtitles: a picture of 3 MB under that name holds none");
        check(Subtitles.read(MovieChecks.write(new File(dir, "a.srt"), new byte[0])).count() == 0, "subtitles: an empty file holds none");
        try {
            Subtitles.read(new File(dir, "none.srt"));
            check(false, "subtitles: a file that is not there is an error");
        } catch (IOException e) { checked++; }
    }

    static String stamp(int ms) { return String.format("%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000); }

    /** 2,000 cues, asked at 10,000 places and compared with a plain search through all of them. */
    private static void many() {
        Random r = new Random(7);
        int[] start = new int[2000], end = new int[2000];
        int t = 0;
        for (int i = 0; i < 2000; i++) {
            start[i] = t += r.nextInt(4000);
            end[i] = t + 1 + r.nextInt(3000);
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 2000; i++) {
            if (i < 1996) end[i] = Math.max(start[i] + 1, Math.min(end[i], start[i + 4]));       // no more than four at once are shown
            b.append(i + 1).append('\n').append(stamp(start[i])).append(" --> ").append(stamp(end[i])).append("\nc").append(i).append("\n\n");
        }
        Subtitles s = Subtitles.parse(b.toString());
        int wrong = 0, back = 0;
        for (int k = 0; k < 10000; k++) {
            int ms = r.nextInt(t + 5000), next = Integer.MAX_VALUE;
            List<String> on = new ArrayList<String>();
            for (int i = 0; i < 2000; i++) {
                if (start[i] <= ms && ms < end[i]) on.add("c" + i);
                if (start[i] > ms) next = Math.min(next, start[i]);
                if (end[i] > ms) next = Math.min(next, end[i]);
            }
            String[] got = s.at(ms);
            if (!on.equals(got == null ? new ArrayList<String>() : Arrays.asList(got))) wrong++;
            if (s.nextChangeMs(ms) != next || next <= ms) back++;
        }
        check(s.count() == 2000 && wrong == 0 && back == 0, "subtitles: 2,000 cues, " + wrong + " of 10,000 places wrong, " + back + " next changes wrong");
    }

    /** A good file with wrong letters in it: always an answer, and time only goes forward. */
    private static void damage() {
        Random r = new Random(3);
        int stuck = 0;
        for (int k = 0; k < 20000; k++) {
            char[] c = (TWO + TWO).toCharArray();
            for (int i = r.nextInt(12); i >= 0; i--) c[r.nextInt(c.length)] = "\r\n0:,.-> <i{\\}&9".charAt(r.nextInt(16));
            Subtitles s = Subtitles.parse(new String(c));
            int at = -1;
            for (int n = 0; at != Integer.MAX_VALUE; n++) {
                int next = s.nextChangeMs(at);
                if (next <= at || n > 2 * s.count()) { stuck++; break; }
                at = next;
            }
        }
        check(stuck == 0, "subtitles: 20,000 damaged files, " + stuck + " of them go round in circles");
    }

    // ---- which track, which file ----

    /** A movie whose audio tracks have these languages; "-" before one = it cannot be played, "" = none is named. */
    private static MovieFile sound(String... langs) {
        MovieFile f = MovieFile.read(new File("no such file"));
        for (String s : langs) {
            MovieFile.Track t = new MovieFile.Track();
            t.plays = !s.startsWith("-");
            t.lang = t.plays ? s : s.substring(1);
            f.audio.add(t);
        }
        return f;
    }

    private static void track(String want, int track, String... langs) {
        int got = Movies.track(sound(langs), want);
        check(got == track, "audio \"" + want + "\" in " + Arrays.toString(langs) + " is track " + track + (got == track ? "" : " (got " + got + ")"));
    }

    private static void sub(String want, int file, String... names) {
        List<Movie.SubFile> l = new ArrayList<Movie.SubFile>();
        for (String n : names) l.add(Movies.sub(new File("M" + n + ".srt"), "M"));
        int got = Movies.subtitles(l, want);
        check(got == file, "subtitles \"" + want + "\" in " + Arrays.toString(names) + " is file " + file + (got == file ? "" : " (got " + got + ")"));
    }

    private static void listed(int at, MovieFile f, int track, String... langs) {
        int got = Movies.listed(f, track, Arrays.asList(langs));
        check(got == at, "track " + track + " of " + Movies.tags(f) + " is number " + at + " of the player's " + Arrays.toString(langs) + (got == at ? "" : " (got " + got + ")"));
    }

    private static void choices() {
        is("the tags of audio tracks", "[fre, eng, eng-2, eng-3, und-5, qqq, fre-2]", Movies.tags(sound("fra", "eng", "en", "ENG", "", "qqq", "fr")).toString());
        is("and their names", "[French, English, English 2, English 3, Track 5, qqq, French 2]", Movies.audio(sound("fra", "eng", "en", "ENG", "", "qqq", "fr")).toString());
        track("", 0, "fre", "eng");
        track("eng", 1, "fre", "eng");
        track("eng", 1, "fra", "en");
        track("fre", 1, "eng", "fra", "fre");
        track("eng-2", 2, "eng", "fre", "eng");
        track("eng-2", 1, "fre", "eng");
        track("spa", 0, "fre", "eng");
        track("und-2", 1, "", "");
        track("und-2", 0, "eng", "fre");
        track("eng", 1, "-eng", "eng");
        track("eng", 1, "-eng", "fre");
        track("", 1, "-eng", "fre");
        track("", 0, "-eng");
        track("eng", 0);
        track("qqq", 1, "eng", "qqq");
        sub("off", -1, ".eng", "");
        sub("off", -1, ".off");
        sub("", -1, ".eng");
        sub("eng", 1, "", ".en");
        sub("fre", 0, ".fra");
        sub("eng", 1, ".eng.forced", ".eng.sdh");
        sub("eng", 0, ".eng.forced");
        sub("eng.forced", -1, ".eng");
        sub("eng.forced", 1, ".eng", ".eng.forced-2");
        sub("eng-2", 0, ".eng");
        sub("eng.sdh", 0, ".eng");
        sub("und", 0, "", ".eng");
        sub("und", -1, ".eng");
        sub("pt-br", 0, ".por");
        sub("spa", -1, "", ".eng");
        listed(1, sound("fre", "eng"), 1, "fre", "eng");
        listed(1, sound("fre", "eng"), 1, "und", "und");
        listed(0, sound("-fre", "eng"), 1, "eng");
        listed(2, sound("fre", "eng", "eng"), 2, "eng", "fra", "en", "spa");
        listed(-1, sound("fre", "eng", "eng"), 2, "eng");
        listed(-1, sound("fre", "eng"), 1);
        listed(-1, sound("fre", "eng"), 1, (String) null);
        listed(-1, sound("fre", ""), 1, "");
        listed(-1, sound("fre", "-eng"), 1, "fre", "eng");
    }
}
