package app.classic;

import static app.classic.MovieBytes.*;
import static app.classic.NavCrawl.*;

import android.graphics.Paint;
import android.view.View;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The crawler's checks of Videos. files() reads movies that MovieBytes wrote: which can be played, and that a broken
 * one always gets an answer. screens() presses through the lists, in one look. Both look at what the shared code does
 * with a file; whether a Y1 then plays it is not something a PC can say. What happens once a movie is open is in
 * FilmChecks, its audio tracks and subtitles in ChoiceChecks.
 */
final class MovieChecks {
    private MovieChecks() { }

    private static final int HOUR = 60 * MINUTE;
    static File disk;                            // a folder that stands in for storages; removed at the end
    private static final Map<String, byte[]> REASONS = new LinkedHashMap<String, byte[]>();     // file name -> a file that is refused
    private static final Map<String, String> WHY = new LinkedHashMap<String, String>();         // and what the screen must say

    private static void refused(String name, String why, byte[] file) { REASONS.put(name, file); WHY.put(name, why); }

    static {
        byte[] main = avcc(77, 31, 0xA8), plain = h264(5000, 480, 270, AVCC);
        refused("H.265 film.mkv", "Its video is H.265, 1920 x 1080", mkv(mkvPicture("V_MPEGH/ISO/HEVC", 1920, 1080), CLUSTER));
        refused("H.265 film.mp4", "Its video is H.265, 1280 x 720", mp4(5000, picture(5000, "hvc1", 1280, 720)));
        refused("AV1 film.mp4", "Its video is AV1", mp4(5000, picture(5000, "av01", 1280, 720)));
        refused("VP9 film.webm", "Its video is VP9", mkv(mkvPicture("V_VP9", 640, 360), CLUSTER));
        refused("10-bit film.mp4", "Its video is 10-bit H.264", mp4(5000, h264(5000, 1280, 720, avcc(110, 31, 0xA6))));
        refused("4-2-2 film.mp4", "Its video is 4:2:2 H.264", mp4(5000, h264(5000, 1280, 720, avcc(122, 31, 0xB8))));
        refused("Extended film.mp4", "a rare kind of H.264 (profile 88)", mp4(5000, h264(5000, 640, 360, avcc(88, 30, 0))));
        refused("1080p film.mp4", "Its picture is 1920 x 1080: too large", mp4(5000, h264(5000, 1920, 1080, main)));
        refused("Streamed film.mp4", "cut into pieces for streaming", mp4(5000, plain, box("mvex")));
        refused("Protected film.mp4", "protected against copying", mp4(5000, picture(5000, "encv", 480, 270)));
        refused("Old film.avi", "AVI files cannot be read", join("RIFF", u32(1000), "AVI LIST", new byte[1000]));
        refused("Unknown film.mpg", "Only MP4 and MKV files can be read", "This is a text, whatever its name says.".getBytes());
        refused("Half a film.mp4", "The file is damaged or not complete", Arrays.copyOf(converted(5000, "eng"), 500));
        refused("Only sound.mp4", "only sound in this file", mp4(5000, aac(5000, "eng")));
        refused("Nothing.mp4", "no movie in this file", mp4(5000));
        refused("Locked sound.mkv", "Its sound is stored in a way", mkv(join(mkvH264(480, 270), mkvSound("A_AAC")), CLUSTER));
    }

    static File write(File f, byte[] b) {
        try {
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), b);
        } catch (IOException e) { throw new RuntimeException(e); }
        return f;
    }

    /** Once, before the looks. The folder it makes is also what screens() lists. */
    static void files() throws IOException {
        disk = Files.createTempDirectory("platine-crawl").toFile();
        byte[] film = converted(97 * MINUTE + 5000, "eng");
        for (String name : REASONS.keySet()) write(new File(disk, "reasons/Movies/" + name), REASONS.get(name));
        for (int i = 0; i < 60; i++) write(new File(disk, "sixty/Movies/" + (char) ('A' + i * 26 / 60) + " film " + (i < 9 ? "0" : "") + (i + 1) + ".mp4"), film);
        for (int i = 0; i < 510; i++) write(new File(disk, "many/Movies/Film " + (1000 + i) + ".mp4"), film);
        Memory m = new Memory(new File(disk, "many/Movies/Film 1000.mp4"));
        try {
            verdicts(m);
            broken(m);
            cuts(m);
            changes(m);
            large(m);
        } finally { m.close(); }
        songs();
        usbScreen();
        titles();
        finding();
        SubtitleChecks.files(new File(disk, "subtitles"));
    }

    /** Takes the folder away again. */
    static void clean() { if (disk != null) remove(disk); }

    static void remove(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) remove(x);
        f.delete();
    }

    // ---- songs: which files Android's scanner is asked for (MusicFiles) ----

    private static void songs() {
        File card = new File(disk, "songs"), none = new File(disk, "no such storage"), empty = new File(disk, "empty");
        empty.mkdirs();
        String[] music = { "Music/A/1.mp3", "Music/A/2.FLAC", "Audiobooks/Book.m4b", "Loose.ogg" };
        for (String s : music) write(new File(card, s), new byte[10]);
        for (String s : new String[]{ "Music/A/cover.jpg", "Music/.hidden.mp3", "Themes/click.mp3", "Music/Quiet/.nomedia", "Music/Quiet/x.mp3" })
            write(new File(card, s), new byte[10]);
        File[] storages = { card, none, empty };
        Map<String, Long> index = new LinkedHashMap<String, Long>();
        List<String> all = MusicFiles.changed(storages, index, null);
        check(all.size() == 4, "an empty index: the four songs are asked for, not covers, hidden files or theme sounds " + all);
        for (String path : all) index.put(path.replace("Music", "music"), 10L);
        check(MusicFiles.changed(new File[]{ card }, index, null).isEmpty() || !new File(card, "music").exists(), "an index that has them all: nothing is asked, whatever the case of the names");
        index.clear();
        for (String path : all) index.put(path, 10L);
        check(MusicFiles.changed(storages, index, null).isEmpty(), "the same index twice: nothing to do");
        write(new File(card, "Music/A/1.mp3"), new byte[11]);
        String gone = new File(card, "Music/A/3.mp3").getPath();
        index.put(gone, 10L);
        index.put(new File(empty, "4.mp3").getPath(), 10L);
        index.put(new File(none, "5.mp3").getPath(), 10L);
        check(Arrays.asList(new File(card, "Music/A/1.mp3").getPath(), gone).equals(MusicFiles.changed(storages, index, null)),
                "a song with another size and one that is gone are asked for; a storage that shows nothing is left alone");

        // a name the system lists but cannot find again, next to a good one
        final File good = new File(card, "Loose.ogg"), ghost = new File(card, "ghost.mp3");
        File odd = new File(card.getPath()) {
            @Override public File[] listFiles() { return new File[]{ ghost, good }; }
        };
        List<String> lost = new ArrayList<String>();
        index.clear();
        check(MusicFiles.changed(new File[]{ odd }, index, lost).equals(Arrays.asList(good.getPath()))
                && lost.equals(Arrays.asList(ghost.getPath())), "a song that cannot be opened by its name is told apart, and not asked for " + lost);
    }

    // ---- the USB storage screen, left for the Y1's own menu (UsbScreen) ----

    private static void usbScreen() {
        String y1 = "com.innioasis.y1", at = y1 + ".activity.", usb = at + "IppUsbActivity", menu = at + "MainActivity";
        UsbScreen s = new UsbScreen();
        check(!s.left(y1, menu, false) && !s.left(y1, menu, false), "the Y1's menu, opened by hand: it stays");
        check(!s.left(y1, usb, false) && !s.left(y1, usb, false), "the USB screen stays as long as it is open");
        check(s.left(y1, menu, false), "Menu on the USB screen: Platine comes back");
        check(!s.left(y1, menu, false), "once, not again and again");
        s.left(y1, usb, false);
        check(!s.left(y1, menu, true) && s.left(y1, menu, false), "not while the computer has the storage, but as soon as it is given back");
        s.left(y1, usb, false);
        check(!s.left(y1, at + "IppSaverActivity", false) && !s.left(y1, usb, false) && s.left(y1, menu, false),
                "the Y1's screen saver over the USB screen is not the way out");
        s.left(y1, usb, false);
        check(!s.left("android", "com.android.internal.app.ResolverActivity", false) && s.left(y1, menu, false),
                "a question of the system over it changes nothing");
        s.left(y1, usb, false);
        check(!s.left("app.classic", "app.classic.MainActivity", false) && !s.left(y1, menu, false),
                "already back in Platine: the Y1's menu opened later stays");
    }

    // ---- headers ----

    private static final String[] VERDICT = {"NO", "TRY", "SURE"};

    /** One file in memory: the verdict, and a part of what is said about it ("" = anything). */
    private static MovieFile is(Memory m, String what, byte[] b, int verdict, String why) {
        MovieFile f = MovieFile.read(m.with(b, b.length));
        int got = f.verdict(b.length);
        boolean ok = got == verdict && f.why().contains(why) && m.read <= Bytes.MAX_BYTES;
        check(ok, what + ": " + VERDICT[verdict] + ", " + why + (ok ? "" : " (got " + VERDICT[got] + ", " + f.why() + ", " + m.read + " bytes read)"));
        return f;
    }

    private static void verdicts(Memory m) {
        int no = MovieFile.NO, ask = MovieFile.TRY, sure = MovieFile.SURE;
        MovieFile f = is(m, "a converted movie", converted(97 * MINUTE + 5000, "fre", "eng"), sure, "");
        check(f.lengthMs == 97 * MINUTE + 5000 && f.audio.size() == 2 && "[French, English]".equals(Movies.audio(f).toString())
                && "H.264, 480 x 270".equals(f.videoLine()), "with its length, picture and languages");
        for (String name : REASONS.keySet()) is(m, name, REASONS.get(name), no, WHY.get(name));
        for (String kind : new String[]{"FLV", "WMV", "MPG", "TS"}) {
            byte[] b = new byte[1000];
            byte[] mark = kind.equals("FLV") ? hex("464C5601") : kind.equals("WMV") ? hex("3026B275") : kind.equals("MPG") ? hex("000001BA") : hex("47");
            for (int i = 0; i < (kind.equals("TS") ? 3 : 1); i++) System.arraycopy(mark, 0, b, i * 188, mark.length);
            is(m, "a file of kind " + kind, b, no, kind + " files cannot be read");
        }
        String fine = "A converted copy is safer";
        is(m, "a 720p MP4", mp4(5000, h264(5000, 1280, 720, avcc(100, 31, 0xA8)), aac(5000, "eng")), ask, fine);
        is(m, "an MKV with H.264", mkv(mkvH264(480, 270), CLUSTER), ask, fine);
        is(m, "an MP4 with MPEG-4", mp4(5000, picture(5000, "mp4v", 480, 270, box("esds", u32(0), 3, 25, 0, 1, 0, 4, 17, 0x20, new byte[12]))), ask, fine);
        is(m, "a movie whose sound cannot be decoded", mp4(5000, h264(5000, 480, 270, AVCC), sound(5000, "ac-3", "eng")), ask, "It may have no sound");
        is(m, "a movie without sound", converted(5000), sure, "");
        is(m, "the movie data before the header", join(ftyp(), MEDIA, moov(5000, h264(5000, 480, 270, AVCC))), sure, "");
        f = is(m, "a movie with six audio tracks", converted(5000, "und", "eng", "eng", "tlh", "fra", "und"), sure, "");
        check("[Track 1, English, English 2, tlh, French, Track 6]".equals(Movies.audio(f).toString()), "audio tracks by language: two of the same are numbered, an unknown code is shown, no language is a number");
        check(MovieFile.read(new File(disk, "none.mp4")).unread && MovieFile.read(disk).unread, "a file that is not there, or a folder: not read, which is not damage");
    }

    /** Sizes that lie. Every one is damage, found at once. */
    private static void broken(Memory m) {
        byte[] video = h264(5000, 480, 270, AVCC);
        Map<String, byte[]> cases = new LinkedHashMap<String, byte[]>();
        cases.put("an empty file", new byte[0]);
        cases.put("15 bytes", new byte[15]);
        cases.put("zeros, room kept for a copy that never came", new byte[5000]);
        for (int size : new int[]{0, 1, 7}) cases.put("a box of size " + size + " in the header", mp4(5000, video, join(u32(size), "free")));
        cases.put("a box of a negative 64-bit size", mp4(5000, video, join(u32(1), "free", hex("FFFFFFFFFFFFFFF0"))));
        cases.put("a box of the largest 64-bit size", mp4(5000, video, join(u32(1), "free", hex("7FFFFFFFFFFFFFFF"))));
        cases.put("a box larger than the one it is in", mp4(5000, video, join(u32(9999), "free")));
        cases.put("two decoder headers", mp4(5000, picture(5000, "avc1", 480, 270, box("avcC", AVCC), box("avcC", AVCC))));
        cases.put("a decoder header of 6 bytes", mp4(5000, h264(5000, 480, 270, Arrays.copyOf(AVCC, 6))));
        cases.put("no movie data", join(ftyp(), moov(5000, video)));
        cases.put("empty movie data", join(ftyp(), moov(5000, video), box("mdat")));
        byte[] free = box("free"), many = new byte[200000 * free.length];
        for (int i = 0; i < many.length; i += free.length) System.arraycopy(free, 0, many, i, free.length);
        cases.put("200,000 boxes in the header", mp4(5000, video, many));
        cases.put("200,000 boxes before it", join(many, mp4(5000, video)));
        cases.put("MKV: a size of eight FF", mkv(hex("AE 01FFFFFFFFFFFFFF"), CLUSTER));
        cases.put("MKV: a size of 2^56 - 2", mkv(hex("AE 01FFFFFFFFFFFFFE"), CLUSTER));
        cases.put("MKV: a size that starts with 0", mkv(join(hex("AE 00"), new byte[20]), CLUSTER));
        cases.put("MKV: no movie data", mkv(mkvH264(480, 270), new byte[0]));
        cases.put("MKV: empty movie data", mkv(mkvH264(480, 270), el("1F43B675")));
        cases.put("MKV: H.264 without the decoder's header", mkv(mkvPicture("V_MPEG4/ISO/AVC", 480, 270), CLUSTER));
        // a table that sends the reader back to the table itself
        cases.put("MKV: a table that points at itself", join(el("1A45DFA3"), el("18538067", el("114D9B74", el("4DBB", el("53AB", hex("1654AE6B")), el("53AC", u32(0)))), CLUSTER)));
        long t = System.nanoTime();
        for (String what : cases.keySet()) is(m, what, cases.get(what), MovieFile.NO, "damaged");
        long ms = (System.nanoTime() - t) / 1000000;
        check(ms < 5000, "each found without a long search (" + ms + " ms for all)");
    }

    /** Cut at every length: a copy that was stopped is never taken for a movie. */
    private static void cuts(Memory m) {
        List<byte[]> files = new ArrayList<byte[]>(REASONS.values());
        files.add(converted(5000, "fre", "eng"));
        files.add(join(ftyp(), MEDIA, moov(5000, h264(5000, 480, 270, AVCC), aac(5000, "eng"))));
        files.add(mkv(join(mkvH264(480, 270), mkvSound("A_MPEG/L3")), CLUSTER));
        int n = 0, wrong = 0;
        for (byte[] b : files) for (int len = 0; len < b.length; len++) {
            MovieFile f = MovieFile.read(m.with(b, len));
            n++;
            if (f.verdict(len) != MovieFile.NO || f.unread || f.why().length() == 0) wrong++;
        }
        check(n > 5000 && wrong == 0, n + " files cut short: each is refused (" + wrong + " are not)");
    }

    /** One wrong byte, 20,000 times, always the same ones: always an answer, never more reading than the limit. */
    private static void changes(Memory m) {
        List<byte[]> files = new ArrayList<byte[]>(REASONS.values());
        files.add(converted(5000, "fre", "eng"));
        files.add(mkv(join(mkvH264(480, 270), mkvSound("A_MPEG/L3")), CLUSTER));
        Random dice = new Random(17);
        byte[] odd = {0, 1, 7, 8, 0x7F, (byte) 0x80, (byte) 0xFF};
        int silent = 0;
        long most = 0;
        String threw = null;
        for (int i = 0; i < 20000; i++) {
            byte[] b = files.get(i % files.size());
            int at = dice.nextInt(b.length);
            byte was = b[at];
            b[at] = dice.nextBoolean() ? odd[dice.nextInt(odd.length)] : (byte) dice.nextInt(256);
            try {
                MovieFile f = MovieFile.read(m.with(b, b.length));
                if (f.unread || f.verdict(b.length) != MovieFile.SURE && f.why().length() == 0) silent++;
                Movies.audio(f);
            } catch (RuntimeException e) { threw = "file " + i % files.size() + ", byte " + at + ": " + e; }
            most = Math.max(most, m.read);
            b[at] = was;
        }
        check(threw == null, "20,000 files with a wrong byte: none throws (" + threw + ")");
        check(silent == 0 && most <= Bytes.MAX_BYTES, "each gets an answer, from " + most + " bytes at most");
    }

    /** 6 GB with the header at the very end: places in a file do not fit in an int. */
    private static void large(Memory m) {
        long size = 6000000000L;
        byte[] start = join(ftyp(), u32(1), "mdat", u32(size + 16 >> 32), u32(size + 16)), end = moov(HOUR, h264(HOUR, 480, 270, AVCC));
        m.with(join(start, end), start.length + end.length);
        m.split = start.length;
        m.zeros = size;
        MovieFile f = MovieFile.read(m);
        check(!f.damaged && f.width == 480 && f.lengthMs == HOUR && m.read < 10000, "a file of 6 GB with its header at the end is read in " + m.read + " bytes");
        check(f.verdict(m.length()) == MovieFile.TRY, "and asks first: it is too heavy to be sure of");
        m.zeros = 0;
    }

    // ---- names ----

    private static void titles() {
        String[][] t = {
                {"2012.mkv", "2012"}, {"1917.2019.1080p.mkv", "1917 (2019)"}, {"Kill Bill 1.mp4", "Kill Bill 1"}, {"....mp4", "..."}, {"\u0645\u0631\u062D\u0628\u0627.mp4", "\u0645\u0631\u062D\u0628\u0627"},
                {"Kill.Bill.Vol.1.2003.720p.MAX.WEB-DL.AAC2.0.English.H.265-X.mkv", "Kill Bill Vol 1 (2003)"}, {"Lord.of.War.2005.720p.mkv", "Lord of War (2005)"},
                {"Wonder.Woman.1984.2020.1080p.mkv", "Wonder Woman 1984 (2020)"}, {"Blade.Runner.2049.2017.mkv", "Blade Runner 2049 (2017)"},
                {"2001.A.Space.Odyssey.1968.mkv", "2001 A Space Odyssey (1968)"}, {"Pulp Fiction (1994) English BluRay - 1080p.mkv", "Pulp Fiction (1994)"},
                {"@Someone - Pulp Fiction (1994) BluRay.mkv", "Pulp Fiction (1994)"}, {"@Someone - .mkv", "@Someone"}, {"@Home.mp4", "@Home"},
                {"Movie [2003] [1080p].mp4", "Movie (2003)"}, {"Movie - 1080p.mp4", "Movie"}, {"Movie (720p).mp4", "Movie"}, {"My_Holiday_Film.mov", "My Holiday Film"},
                {"My_Film part 2.mp4", "My_Film part 2"}, {"Movie.x264-GROUP.mkv", "Movie"}, {"Movie.BluRay-GROUP.avi", "Movie"}, {"1080p.mp4", "1080p"},
                {"2160p.1080p.mkv", "2160p"}, {"Multi.mp4", "Multi"}, {"Ocean's 11.mp4", "Ocean's 11"}, {"\u00C9toile.2017.HDTV.mp4", "\u00C9toile (2017)"},
                {"Mr. Robot.mp4", "Mr. Robot"}, {"Fahrenheit.451.1966.mkv", "Fahrenheit 451 (1966)"}, {"Movie.1080p.2003.mkv", "Movie"}, {" .mp4", " .mp4"}, {"___.mkv", "___"}, {"noextension", "noextension"} };
        for (String[] x : t) {
            String got = Movies.title(x[0]);
            check(got.equals(x[1]), "the title of " + x[0] + " is " + x[1] + (got.equals(x[1]) ? "" : " (got " + got + ")"));
        }
    }

    private static String list(List<Movie> l) {
        StringBuilder s = new StringBuilder();
        for (Movie m : l) {
            s.append(m.title).append(m.clip ? "*" : "");
            for (Movie.SubFile f : m.subs) s.append(" +").append(f.label);
            s.append('|');
        }
        return s.toString();
    }

    private static void finding() {
        File root = new File(disk, "finding");
        byte[] b = {};
        for (String s : new String[]{"Music/Song film.mp4", "Holiday.mp4", "Movies/Zorro.mp4", "Movies/.hidden.mp4", "Movies/.nomedia", "Movies/Going on.part.mp4", "Movies/read me.txt", "Movies/mp4",
                "Movies/\u00C9toile.mkv", "Movies/Zorro.eng.srt", "Movies/Kill Bill.mp4", "Movies/Kill Bill.mkv", "Movies/Kill Bill 2.mp4", "Movies/Kill Bill.fre.srt", "Movies/Kill Bill 2.en.srt", "Movies/Kill Bill 2.srt",
                "Movies/1/2/3/4/Deep.AVI", "Movies/1/2/3/4/5/Too deep.mp4", "Movies/.Trash/Gone.mp4", "Movies/Music Videos/Clip.mp4", "Movies/Folder.mp4/Inside.mp4",
                "music videos/Live/Concert.webm", "Films/Show.2019.S01E02.1080p.mkv", "Films/Show.2019.S01E01.1080p.mkv", "VIDEO/Family.3gp"})
            write(new File(root, s), b);
        File[] folders = Movies.folders(root, new File(disk, "no card"), root);
        check(folders.length == 4, "the movie folders of a storage, in any case, each once (got " + Arrays.toString(folders) + ")");
        String got = list(Movies.find(folders));
        String want = "Clip*|Concert*|Deep|\u00C9toile|Family|Inside|Kill Bill +French|Kill Bill +French|Kill Bill 2 +Subtitles +English|Show (2019) S01E01|Show (2019) S01E02|Zorro +English|";
        check(got.equals(want), "movies A-Z, with their subtitles, without what is hidden, unfinished or too deep" + (got.equals(want) ? "" : " (want " + want + ", got " + got + ")"));
        // the same names in several folders
        File series = new File(disk, "series");
        for (String s : new String[]{"Movies/Show A/Season 1/Episode 1.mp4", "Movies/Show A/Season 2/Episode 1.mp4", "Movies/Show A/Season 2/Episode 1.mkv", "Movies/Show A/Season 2/Episode 2.mp4",
                "Movies/Show B/Season 1/Episode 1.mp4", "Movies/Film.mp4", "Movies/Old/Film.mp4", "Music Videos/Film.mp4"})
            write(new File(series, s), b);
        List<Movie> l = Movies.find(Movies.folders(series));
        got = list(l);
        want = "Episode 1 (Season 2)|Episode 1 (Season 2)|Episode 1 (Show A, Season 1)|Episode 1 (Show B, Season 1)|Episode 2|Film*|Film (Movies)|Film (Old)|";
        check(got.equals(want), "the same name in several folders: the rows say which" + (got.equals(want) ? "" : " (want " + want + ", got " + got + ")"));
        check(l.get(2).key().equals(l.get(3).key()), "a movie is remembered by its name and size, in whatever folder it is");
        check(Movies.folders(new File(disk, "no card")) == null, "no storage is not the same as");
        check(Movies.folders(new File(root, "Music")).length == 0, "a storage without a movie folder");
        check(Movies.find(Movies.folders(new File(disk, "many"))).size() == Movies.MAX_FILES, "510 files: the first 500 are listed");
    }

    // ---- screens ----

    static void screens(Theme t) {
        View.manualTime(ClassicView::now, ClassicView::stepClockForPreview);
        try {
            nothing(t);
            storage(t);
            firstRead(t);
            opening(t);
            reasons(t);
            facts(t);
            lists(t);
            again(t);
            arabic(t);
            FilmChecks.screens(t);
            ChoiceChecks.screens(t);
        } finally {
            View.realTime();
            ClassicView.runClockForPreview();
            release("movies");
        }
    }

    /** A player past its boot screen with these storages: folders of `disk`; none given = the storage is not ready. */
    static Recorder player(Theme t, boolean hold, String... storages) {
        if (v != null) v.release();
        Recorder h = new Recorder();
        h.prefs.put("theme", t.name);
        h.holding = hold;
        h.movies = storages.length == 0 ? null : folders(storages);
        v = new ClassicView(null);
        v.setHost(h);
        v.setLibrary(Library.demo());
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();                                        // ends the boot screen
        return h;
    }

    static File[] folders(String... storages) {
        File[] f = new File[storages.length];
        for (int i = 0; i < f.length; i++) f[i] = new File(disk, storages[i]);
        return Movies.folders(f);
    }

    static void open(String row) { v.home(); press("Videos"); press(row); }

    static MoviesScreen list() { return (MoviesScreen) v.top(); }

    /** The main menu with its Videos row selected. */
    private static void pane(String label) {
        v.home();
        ((ListScreen) v.top()).sel = 1;
        shot(label);
    }

    /** Selects a movie of the list on top by its title. */
    static void select(String title) {
        MoviesScreen l = list();
        for (int i = 0; i < l.count(); i++) if (l.sortKey(i).equals(title)) { l.sel = i; l.scroll(); draw(); return; }
        check(false, "no movie called " + title);
    }

    private static String selected() { return list().sortKey(list().sel); }

    private static void nothing(Theme t) {
        new File(disk, "none/Movies").mkdirs();
        player(t, false, "none");
        pane("Main menu, no movies");
        open("Movies");
        check(list().count() == 0 && v.movies().state() == Movies.READY, "no movies: an empty list");
        v.select(); v.hold(); v.wheel(1); draw();
        check(v.top() instanceof MoviesScreen, "whose buttons do nothing");
        shot("Movies, none");
        int[] movies = body();
        open("Music Videos");
        shot("Music Videos, none");
        check(!Arrays.equals(movies, body()), "Music Videos has a line of its own");
    }

    private static void storage(Theme t) {
        Recorder h = player(t, false);
        pane("Main menu, the storage is not ready");
        open("Movies");
        shot("Movies, the storage is not ready");
        check(v.movies().state() == Movies.NO_STORAGE && list().count() == 0, "no storage is said as such");
        int looks = h.looks;
        View.advance(2 * Movies.RETRY_MS);
        check(h.looks == looks + 2, "it looks again every " + Movies.RETRY_MS + " ms while the list is open");
        v.paused();
        View.advance(10 * Movies.RETRY_MS);
        check(h.looks <= looks + 3, "and rests while the screen is off");
        h.movies = folders("sixty");
        v.resumed();
        check(list().count() == 60, "the storage is back: the list fills in by itself");
        h.movies = null;
        v.home();
        v.movies().refresh();
        looks = h.looks;
        View.advance(10 * Movies.RETRY_MS);
        check(v.movies().all().isEmpty() && h.looks == looks, "it goes away again: nothing is listed, and nobody looks from another screen");
        h.movies = folders("sixty");
        open("Movies");
        check(list().count() == 60 && selected().startsWith("A"), "opening the list looks again");
    }

    /** The host answers piece by piece here, as a slow storage does. */
    private static void firstRead(Theme t) {
        Recorder h = player(t, true, "sixty");
        pane("Main menu, movies being read");
        open("Movies");
        check(list().count() == 0 && v.movies().state() == Movies.READING, "the folders are being read");
        shot("Movies while they are read");
        h.answer();
        check(list().count() == 60 && v.movies().all().get(0).info == null, "the names come first");
        shot("Movies, headers not read yet");
        int[] before = body();
        for (int i = 0; i < 7; i++) v.wheel(1);
        String kept = selected();
        while (!h.held.isEmpty()) h.answer();
        check(kept.equals(selected()), "the selected movie stays selected while the headers come in");
        for (int i = 0; i < 7; i++) v.wheel(-1);
        v.settleForPreview();
        check(!Arrays.equals(before, body()) && v.movies().all().get(59).known(), "and then every length is there");
        MovieFile info = v.movies().all().get(59).info;
        open("Movies");
        while (!h.held.isEmpty()) h.answer();
        check(v.movies().all().get(59).info == info, "opening the list again reads no header twice");
        v.movies().refresh();
        v.release();
        List<Movie> last = v.movies().all();
        while (!h.held.isEmpty()) h.answer();
        check(v.movies().all() == last, "an answer after the view was let go is dropped");
    }

    /** Centre on a movie whose header is not read yet. */
    private static void opening(Theme t) {
        Recorder h = player(t, true, "sixty");
        open("Movies");
        h.answer();                                      // the names
        h.held.clear();                                  // the headers never come: only what is pressed counts here
        v.select(); draw();
        check(v.top() instanceof MoviesScreen && h.held.size() == 1, "a movie that is not read yet is read on the spot");
        shot("Movies, one being opened");
        v.select();
        check(h.held.size() == 1, "a second press does not ask twice");
        h.answer();
        check(v.top() instanceof MovieScreen, "then it opens");
        v.back();
        h.held.clear();
        v.wheel(1); v.select(); v.wheel(1);
        h.answer();
        check(v.top() instanceof MoviesScreen, "the wheel moved on meanwhile: nothing opens");
        v.select(); v.back();
        h.answer();
        check(v.top() instanceof MenuScreen, "Menu was pressed meanwhile: nothing opens either");
        press("Movies");
        while (!h.held.isEmpty()) h.answer();            // every header now
        list().sel = 40;
        v.movies().all().get(40).info = null;
        v.select();
        v.paused();
        h.answer();
        check(v.top() instanceof MoviesScreen && h.video.count("open") == 1, "the screen went off meanwhile: no movie starts behind it");
        v.resumed();

        // the storage fails while the header is read, and is well again later
        File f = write(new File(disk, "fails/Movies/Film.mp4"), converted(5000, "eng"));
        h = player(t, true, "fails");
        open("Movies");
        h.answer();
        f.delete();
        h.answer();                                      // its header
        h.held.clear();
        check(list().count() == 1 && v.movies().all().get(0).info.unread, "a file that cannot be read is still listed");
        shot("Movies, one that could not be read");
        v.select();
        h.answer();
        check(v.top() instanceof CannotPlayScreen && ((CannotPlayScreen) v.top()).hint.startsWith("The file could not be read"), "opening it says so, not that it is damaged");
        shot("Cannot play, not read");
        v.back();
        h.held.clear();
        write(f, converted(5000, "eng"));
        v.select();
        h.answer();
        check(v.top() instanceof MovieScreen, "and it is read again at the next press");
        v.back();
        remove(f.getParentFile().getParentFile());
    }

    private static void reasons(Theme t) {
        player(t, false, "reasons");
        open("Movies");
        check(list().count() == REASONS.size(), "every movie that cannot be played is listed all the same");
        shot("Movies, none of them can be played");
        for (int i = 0; i < list().count(); i++) {
            MoviesScreen l = list();
            l.sel = i; l.scroll();
            String name = v.movies().all().get(i).file.getName();
            v.select(); draw();
            if (!(v.top() instanceof CannotPlayScreen)) { check(false, name + " is refused"); v.back(); continue; }
            CannotPlayScreen s = (CannotPlayScreen) v.top();
            check("Cannot play this movie".equals(s.headline) && s.hint.contains(WHY.get(name)), name + ": " + WHY.get(name) + " (it says " + s.hint + ")");
            Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, 0);
            for (String line : s.hint.split("\n")) check(p.measureText(line) <= ClassicView.REF_W - 32, "the line fits on the screen: " + line);
            shot("Cannot play, " + name);
            if (i % 2 == 0) v.select(); else v.back();
            check(v.top() == l && l.sel == i, "centre and Menu both go back to the same row");
        }
        boolean photo = shooting;
        shooting = false;                                // these pictures were just taken
        seen = new java.util.HashSet<String>();
        visit(1, "movies");
        shooting = photo;
    }

    /** Movies of every kind that may play: which start at once, and which ask first. */
    private static void facts(Theme t) {
        File dir = new File(disk, "facts");
        String longName = "The Very Long Title of a Film That Somebody Copied with Its Whole Name and Every Word of It.mp4";
        write(new File(dir, "Movies/Converted film.mp4"), converted(112 * MINUTE + 3000, "fre", "eng"));
        write(new File(dir, "Movies/Converted film.eng.srt"), new byte[0]);
        write(new File(dir, "Movies/Converted film.fre.forced.srt"), new byte[0]);
        write(new File(dir, "Movies/" + longName), converted(9 * HOUR, "fre", "eng", "ger", "spa", "ita", "por", "dut"));
        for (String s : new String[]{"ara", "bul", "chi", "eng", "fre"}) write(new File(dir, "Movies/" + longName.replace(".mp4", "." + s + ".srt")), new byte[0]);
        write(new File(dir, "Movies/Silent film.mkv"), mkv(mkvH264(1280, 720, new byte[0]), CLUSTER));
        write(new File(dir, "Movies/Theatre film.mp4"), mp4(5000, h264(5000, 1280, 720, avcc(100, 31, 0xA8)), sound(5000, "ac-3", "eng")));
        write(new File(dir, "Music Videos/Live/One song.mp4"), converted(4 * MINUTE, "eng"));
        player(t, false, "facts");
        open("Movies");
        check(list().count() == 4, "four movies, and the music video is not among them");
        shot("Movies, some");
        select(Movies.title(longName));
        shot("Movies, a title of 90 letters");
        View.advance(4000);
        snap("Movies, the same title sliding");
        for (String s : new String[]{"Converted film", Movies.title(longName)}) {
            select(s);
            v.select(); draw();
            check(v.top() instanceof MovieScreen && v.top().title.equals(s), s + " opens at once");
            v.back();
        }
        for (String s : new String[]{"Silent film", "Theatre film"}) {
            select(s);
            v.select(); draw();
            check(v.top() instanceof ConfirmScreen && v.top().title.equals(s), s + " asks first");
            shot("May not play, " + s);
            v.back();
        }
        open("Music Videos");
        check(list().count() == 1 && selected().equals("One song"), "Music Videos lists what is under the folder of that name");
        shot("Music Videos, one");
        pane("Main menu, videos of both kinds");
        says("|videos|", "the main menu counts movies and music videos together, as videos");
        remove(dir);
    }

    private static void lists(Theme t) {
        write(new File(disk, "one/Movies/Only film.mp4"), converted(5000, "eng"));
        player(t, false, "one");
        pane("Main menu, one movie");
        open("Movies");
        shot("Movies, one");
        v.wheel(1); v.wheel(-1);
        check(list().count() == 1 && list().sel == 0, "one movie: the wheel has nowhere to go");

        player(t, false, "sixty");
        pane("Main menu, sixty movies");
        open("Movies");
        shot("Movies, sixty");
        says("|60 movies|", "the footer counts them");
        turn(+1, 20, 30);
        check(list().sel > 20 && list().letter() != null, "a fast turn speeds up, with the letter");
        snap("Movies, a fast turn");
        turn(+1, 100, 200);
        check(list().sel == 59, "down to the last one");
        shot("Movies, the end of sixty");

        player(t, false, "many");
        open("Movies");
        check(list().count() == Movies.MAX_FILES, "500 movies are listed");
        says("|The first 500 movies|", "and the footer says that there may be more");
        turn(+1, 150, 30);
        check(list().sel == 499, "and crossed in 150 fast clicks");
        shot("Movies, five hundred");
    }

    /** Files come and go while a movie is looked at. */
    private static void again(Theme t) {
        player(t, false, "sixty");
        open("Movies");
        list().sel = 30; list().scroll();
        String kept = selected();
        v.select();
        File first = write(new File(disk, "sixty/Movies/0 New film.mp4"), converted(5000, "eng"));
        v.back(); draw();
        check(list().count() == 61 && list().sel == 31 && selected().equals(kept), "a movie that arrived is there on the way back, and the same one is selected");
        list().sel = 0; list().scroll();
        v.select();
        first.delete();
        v.back(); draw();
        check(list().count() == 60 && list().sel == 0, "one that is gone leaves the list");
        Recorder h = (Recorder) v.host();
        File[] there = h.movies;
        list().sel = 30; list().scroll();
        kept = selected();
        h.movies = null;
        v.movies().refresh(); draw();
        check(list().count() == 0, "the cable is plugged in with the list open: nothing is listed");
        h.movies = there;
        View.advance(Movies.RETRY_MS); draw();
        check(list().count() == 60 && selected().equals(kept), "and pulled out: the same movie is selected (" + selected() + ")");
        write(first, new byte[3]);
        v.select(); v.back();
        list().sel = 0;
        v.select();
        check(v.top() instanceof CannotPlayScreen, "a file that is still being copied cannot be played");
        write(first, converted(5000, "eng"));
        v.back(); draw();
        v.select();
        check(v.top() instanceof MovieScreen, "and once it is whole its header is read again");
        v.back();
        byte[] other = converted(5000, "fre");
        check(other.length == first.length(), "another movie of the same size");
        write(first, other);
        first.setLastModified(first.lastModified() + 10000);
        open("Movies");
        check("[French]".equals(Movies.audio(v.movies().all().get(0).info).toString()), "a file with another date is read again, also when its size is the same");
        v.home();
        first.delete();
        v.setLibrary(Library.demo());
        check(v.movies().all().size() == 60, "new music on the player: the movies are looked at again, too");
    }

    /** The title bar spaces its letters out, which Arabic does not survive: its letters join, and run from right to left. */
    private static void arabic(Theme t) {
        File dir = new File(disk, "arabic");
        String title = "\u0645\u0631\u062D\u0628\u0627 \u0628\u0627\u0644\u0639\u0627\u0644\u0645";
        write(new File(dir, "Movies/" + title + ".mp4"), converted(5000, "ara"));
        player(t, false, "arabic");
        open("Movies");
        shot("Movies, an Arabic title");
        v.select();
        v.settleForPreview();                            // the list, which shows the title too, has gone
        shot("Film, an Arabic title");
        says("|" + title + "|", "an Arabic title is drawn as a whole in the title bar, as in the list");
        remove(dir);
    }
}
