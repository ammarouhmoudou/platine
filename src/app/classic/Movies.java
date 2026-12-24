package app.classic;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The movies on the player, and the subtitle files next to them. They are found by walking the movie folders, not in
 * the system's media index: that one knows no subtitle files, and is filled by the very readers that a bad movie can
 * take down. Everything that touches the storage runs in Host.background; the fields belong to the UI thread.
 */
final class Movies {
    static final int MAX_FILES = 500, MAX_DEPTH = 4;        // a folder tree that is no movie folder must come to an end
    static final int NEW = 0, READING = 1, READY = 2, NO_STORAGE = 3;
    static final int RETRY_MS = 3000;                       // a list with no storage looks again this often
    private static final long STEP_NS = 300 * 1000000L;     // headers are read this long before the list shows them

    private final ClassicView v;
    private int state = NEW;
    private List<Movie> list = new ArrayList<Movie>();
    private List<Movie> last = list;                        // the same, but kept while the storage is away
    private boolean walking, again;                         // one walk through the folders at a time
    private int run;                                        // counts lists: headers still being read for an older one stop
    private boolean gone;

    Movies(ClassicView v) { this.v = v; }

    /** NEW: nobody looked yet. READING: the first look. A later one goes on behind the list, and changes nothing here. */
    int state() { return state; }

    /** Every movie, A-Z. Never null; a new List each time the folders were read. */
    List<Movie> all() { return list; }

    /** Reads the folders, again when they were read before. What is on the screen stays until the new list is there. */
    void refresh() {
        final Host host = v.host();
        v.removeCallbacks(retry);
        if (host == null) { state = READY; return; }        // a view on its own has no storage: no movies
        if (walking) { again = true; return; }
        walking = true;
        if (state == NEW) state = READING;
        final List<List<Movie>> found = new ArrayList<List<Movie>>();
        host.background(() -> {
            File[] folders = host.movieFolders();
            found.add(folders == null ? null : find(folders));
        }, () -> {
            walking = false;
            if (gone) return;
            show(found.get(0));
            if (again) { again = false; refresh(); }
        });
    }

    private void show(List<Movie> found) {
        run++;
        if (found == null) {
            state = NO_STORAGE;
            list = new ArrayList<Movie>();
            if (v.top() instanceof MoviesScreen) v.postDelayed(retry, RETRY_MS);
        } else {
            Map<String, Movie> had = new HashMap<String, Movie>();
            for (Movie m : last) if (m.known()) had.put(m.file.getPath(), m);
            for (Movie m : found) {
                Movie old = had.get(m.file.getPath());      // a header that was read once is not read again
                if (old != null && old.bytes == m.bytes && old.modified == m.modified) m.info = old.info;
            }
            state = READY;
            list = last = found;
            headers(run);
        }
        v.moviesChanged();
    }

    /** Reads the headers that are missing, a few at a time, so that the list fills in while this goes on. */
    private void headers(final int mine) {
        final List<Movie> todo = new ArrayList<Movie>();
        for (Movie m : list) if (m.info == null) todo.add(m);
        if (todo.isEmpty()) return;
        v.host().background(() -> {
            long since = System.nanoTime();
            for (Movie m : todo) {
                if (m.info == null) m.info = MovieFile.read(m.file);
                if (System.nanoTime() - since > STEP_NS) break;
            }
        }, () -> {
            if (gone || mine != run) return;
            v.moviesChanged();
            headers(mine);
        });
    }

    /** No storage, and somebody is looking at the list: it fills in by itself once the cable is out. */
    private final Runnable retry = new Runnable() {
        public void run() { if (!v.asleep() && v.top() instanceof MoviesScreen) refresh(); }
    };

    /** The view is let go: what is still being read ends up nowhere. */
    void release() {
        gone = true;
        v.removeCallbacks(retry);
    }

    // ---- finding them ----

    private static final String CLIPS = "Music Videos";
    private static final List<String> FOLDERS = Arrays.asList("movies", "movie", "videos", "video", "films", "music videos");
    /** Also kinds that cannot be read: a movie that is on the player but not in the list would look lost. */
    private static final List<String> KINDS = Arrays.asList("mp4", "m4v", "mov", "3gp", "3g2", "mkv", "webm", "avi", "divx",
            "flv", "f4v", "wmv", "asf", "ts", "mts", "m2ts", "mpg", "mpeg", "vob", "ogv", "rm", "rmvb");
    private static final String UNFINISHED = ".part.mp4";    // what the converter writes to until a movie is complete

    /** The movie folders at the top of each storage, by name, without doubles. null = none of them can be read. */
    static File[] folders(File... storages) {
        List<File> l = new ArrayList<File>();
        Set<String> seen = new HashSet<String>();
        boolean any = false;
        for (File storage : storages) {
            File[] files = sorted(storage);
            if (files == null) continue;
            any = true;
            for (File f : files) if (FOLDERS.contains(f.getName().toLowerCase(Locale.ROOT)) && f.isDirectory() && seen.add(path(f))) l.add(f);
        }
        return any ? l.toArray(new File[l.size()]) : null;
    }

    /** One storage can be reached by two paths. */
    private static String path(File f) {
        try { return f.getCanonicalPath(); } catch (IOException e) { return f.getAbsolutePath(); }
    }

    /** What is in a folder, by name; null = it cannot be read. */
    private static File[] sorted(File folder) {
        File[] files = folder.listFiles();
        if (files != null) Arrays.sort(files);
        return files;
    }

    /** The movies in these folders and up to MAX_DEPTH levels below them, A-Z. Names only: no file is opened. */
    static List<Movie> find(File[] folders) {
        List<Movie> found = new ArrayList<Movie>();
        for (File f : folders) walk(f, 0, false, found);
        Set<String> twice = new HashSet<String>();
        Map<String, String> names = new HashMap<String, String>();
        for (Movie m : found) {
            String had = names.put(m.title, base(m.file.getName()));
            if (had != null && !had.equals(base(m.file.getName()))) twice.add(m.title);
        }
        for (int i = 0; i < found.size(); i++) {            // the episodes of a series: the year alone does not tell them apart
            Movie m = found.get(i);
            if (twice.contains(m.title)) found.set(i, new Movie(m.file, title(m.file.getName(), true), m.clip, m.subs));
        }
        nameFolders(found);
        Collections.sort(found, BY_TITLE);
        return found;
    }

    /**
     * The same title in two folders, "Season 1/Episode 1.mp4" and "Season 2/Episode 1.mp4": "Episode 1 (Season 1)". Where
     * that is still the same, the folder above comes too. A movie and its converted copy side by side stay alike.
     */
    private static void nameFolders(List<Movie> found) {
        List<Movie> plain = new ArrayList<Movie>(found);
        for (int up = 1; up <= MAX_DEPTH + 1; up++) {
            Map<String, String> folders = new HashMap<String, String>();
            Set<String> twice = new HashSet<String>();
            for (Movie m : found) {
                String row = m.clip + m.title;              // music videos have a list of their own
                String had = folders.put(row, m.file.getParent());
                if (had != null && !had.equals(m.file.getParent())) twice.add(row);
            }
            if (twice.isEmpty()) return;
            for (int i = 0; i < found.size(); i++) {
                Movie m = found.get(i);
                if (!twice.contains(m.clip + m.title)) continue;
                File f = m.file.getParentFile();
                String names = f.getName();
                for (int k = 1; k < up && (f = f.getParentFile()) != null; k++) names = f.getName() + ", " + names;
                found.set(i, new Movie(m.file, plain.get(i).title + " (" + names + ")", m.clip, m.subs));
            }
        }
    }

    private static final Comparator<Movie> BY_TITLE = new Comparator<Movie>() {
        public int compare(Movie a, Movie b) {
            int d = Library.A_Z.compare(a.title, b.title);
            return d != 0 ? d : a.file.compareTo(b.file);   // a movie and its converted copy
        }
    };

    private static void walk(File folder, int depth, boolean clips, List<Movie> found) {
        File[] files = sorted(folder);
        if (files == null) return;
        clips |= folder.getName().equalsIgnoreCase(CLIPS);
        List<File> movies = new ArrayList<File>(), srt = new ArrayList<File>();
        List<String> bases = new ArrayList<String>();
        for (File f : files) {
            String name = f.getName(), low = name.toLowerCase(Locale.ROOT);
            if (name.startsWith(".") || low.endsWith(UNFINISHED)) continue;
            if (low.endsWith(SRT)) srt.add(f);
            else if (low.indexOf('.') > 0 && KINDS.contains(low.substring(low.lastIndexOf('.') + 1)) && f.isFile()) {
                movies.add(f);
                bases.add(base(name));
            }
        }
        File[] texts = srt.toArray(new File[srt.size()]);
        for (File f : movies) {
            if (found.size() >= MAX_FILES) return;
            found.add(new Movie(f, title(f.getName()), clips, subs(base(f.getName()), bases, texts)));
        }
        if (depth < MAX_DEPTH) for (File f : files) if (!f.getName().startsWith(".") && f.isDirectory()) walk(f, depth + 1, clips, found);
    }

    // ---- titles: "Kill.Bill.Vol.1.2003.720p.WEB-DL.H.265-X.mkv" is "Kill Bill Vol 1 (2003)" ----

    /** Words that follow the title in the name of a release. */
    private static final List<String> RELEASE = Arrays.asList("2160p", "1080p", "1080i", "720p", "576p", "480p", "x264", "x265", "h264", "h265",
            "hevc", "bluray", "blu-ray", "bdrip", "brrip", "web-dl", "webrip", "hdrip", "dvdrip", "hdtv", "remux", "multi");

    static String title(String fileName) { return title(fileName, false); }

    /** whole = also what stands between the year and the first release word, "S01E02" for one. */
    private static String title(String fileName, boolean whole) {
        String raw = base(fileName).replaceFirst("^@\\S+ +- +(?=\\S)", "");      // "@uploader - Movie"
        String[] words = (raw.indexOf(' ') < 0 ? raw.replace('.', ' ').replace('_', ' ') : raw).trim().split(" +");
        int end = words.length, year = 0;
        for (int i = 1; i < end; i++) if (release(bare(words[i]))) end = i;        // the first word is the title, whatever it is
        for (int i = 1; i < end; i++) if (isYear(bare(words[i]))) year = i;        // the last one: "Wonder Woman 1984 2020"
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < (year > 0 && !whole ? year + 1 : end); i++)
            s.append(i > 0 ? " " : "").append(i == year && i > 0 ? "(" + bare(words[i]) + ")" : words[i]);
        String t = s.toString().replaceAll("[\\s\\-\u2013(\\[{,]+$", "");             // "Movie - 1080p", "Movie (1080p"
        return t.length() > 0 ? t : raw.trim().length() > 0 ? raw : fileName;
    }

    /** A word without the brackets around it. */
    private static String bare(String word) { return word.replaceAll("^[(\\[{]+|[)\\]},]+$", ""); }

    private static boolean isYear(String s) { return s.matches("19[2-9][0-9]|20[0-3][0-9]"); }

    private static boolean release(String s) {
        s = s.toLowerCase(Locale.ROOT);
        for (String r : RELEASE) if (s.equals(r) || s.startsWith(r + "-")) return true;       // "x264-GROUP"
        return false;
    }

    // ---- languages ----

    /**
     * The audio tracks as a person tells them apart: "French", "English", "English 2". A language that is not in the
     * table shows as its code, and a track that names none as its number: "Track 2".
     */
    static List<String> audio(MovieFile f) {
        List<String> l = new ArrayList<String>();
        for (int i = 0; i < f.audio.size(); i++) {
            String code = f.audio.get(i).lang, name = "Track " + (i + 1);
            if (code.length() > 0) {
                String[] known = language(code);
                String plain = known == null ? code : known[0];
                name = plain;
                for (int n = 2; l.contains(name); n++) name = plain + " " + n;
            }
            l.add(name);
        }
        return l;
    }

    // ---- the saved choice: a tag such as "fre", "eng-2" or "eng.forced", to be found again in another movie ----

    /** What the audio tracks are saved as. The form is that of the subtitle files: "eng-2" is the second English one. */
    static List<String> tags(MovieFile f) {
        List<String> l = new ArrayList<String>();
        for (int i = 0; i < f.audio.size(); i++) {
            String code = f.audio.get(i).lang, tag;
            if (code.length() > 0) {
                String[] known = language(code);
                String plain = known == null ? code.toLowerCase(Locale.ROOT) : known[1];
                tag = plain;
                for (int n = 2; l.contains(tag); n++) tag = plain + "-" + n;
            } else {
                tag = i == 0 ? NO_LANGUAGE : NO_LANGUAGE + "-" + (i + 1);
            }
            l.add(tag);
        }
        return l;
    }

    /** The audio track the player starts with by itself: the first one it can play. */
    static int first(MovieFile f) {
        for (int i = 0; i < f.audio.size(); i++) if (f.audio.get(i).plays) return i;
        return 0;
    }

    /** The audio track for a saved choice: that very one, else the first in the same language, else first(). */
    static int track(MovieFile f, String want) {
        List<String> tags = tags(f);
        int i = tags.indexOf(want);
        if (i >= 0 && f.audio.get(i).plays) return i;
        for (i = 0; i < tags.size(); i++) if (f.audio.get(i).plays && sameLanguage(tags.get(i), want)) return i;
        return first(f);
    }

    /**
     * The subtitle file for a saved choice: that very one, else the first in the same language; -1 = none. A "forced" file
     * only holds what is said in another language. It is the last resort for somebody who reads everything, and somebody
     * who chose one does not get everything instead.
     */
    static int subtitles(List<Movie.SubFile> subs, String want) {
        if (want.equals(MoviePlayback.OFF)) return -1;
        for (int i = 0; i < subs.size(); i++) if (subs.get(i).tag.equals(want)) return i;
        int i = alike(subs, want, forced(want));
        return i >= 0 || forced(want) ? i : alike(subs, want, true);
    }

    private static int alike(List<Movie.SubFile> subs, String want, boolean forced) {
        for (int i = 0; i < subs.size(); i++) if (forced(subs.get(i).tag) == forced && sameLanguage(subs.get(i).tag, want)) return i;
        return -1;
    }

    private static boolean forced(String tag) { return tag.contains(".forced"); }

    /** By the table: "en" is "eng", and "pt-br" is Portuguese. A code that is not in it is only like itself. */
    private static boolean sameLanguage(String a, String b) {
        String x = code(a), y = code(b);
        String[] l = language(x);
        return l != null ? l == language(y) : x.equalsIgnoreCase(y) && x.matches("[A-Za-z]{2,3}") && !x.equalsIgnoreCase(NO_LANGUAGE);
    }

    /** What a tag starts with, up to the first dot or dash. */
    private static String code(String tag) {
        int end = 0;
        while (end < tag.length() && tag.charAt(end) != '.' && tag.charAt(end) != '-') end++;
        return tag.substring(0, end);
    }

    /**
     * Where the system's player has audio track i of the header; langs = the languages of the audio tracks it lists. It
     * can leave some out. As many as can be played: they are the same ones, in the same order. Else a track is known by
     * its language: the second English one here is the second English one there. -1 = not there.
     */
    static int listed(MovieFile f, int i, List<String> langs) {
        int plays = 0, at = -1, before = 0;              // before = tracks in the same language that come before it
        for (int k = 0; k < f.audio.size(); k++) {
            if (!f.audio.get(k).plays) continue;
            if (k == i) at = plays;
            if (k < i && sameLanguage(f.audio.get(k).lang, f.audio.get(i).lang)) before++;
            plays++;
        }
        if (at < 0 || plays == langs.size()) return at;
        for (int k = 0; k < langs.size(); k++) if (langs.get(k) != null && sameLanguage(langs.get(k), f.audio.get(i).lang) && before-- == 0) return k;
        return -1;
    }

    // ---- subtitle files: "<movie>.srt" or "<movie>.<language>.srt", with ".forced" or ".sdh" and "-2" after the language ----

    private static final String SRT = ".srt";
    private static final String NO_LANGUAGE = "und";           // the code files use for "undetermined"
    static final String PLAIN = "Subtitles";                   // the label of a file that names no language

    /** A language, then its codes: first the one tags are written with, then the others found in file names. */
    private static final String[][] LANGUAGES = {
            {"Arabic", "ara", "ar"}, {"Bulgarian", "bul", "bg"}, {"Catalan", "cat", "ca"}, {"Chinese", "chi", "zho", "zh"},
            {"Croatian", "hrv", "hr"}, {"Czech", "cze", "ces", "cs"}, {"Danish", "dan", "da"}, {"Dutch", "dut", "nld", "nl"},
            {"English", "eng", "en"}, {"Estonian", "est", "et"}, {"Finnish", "fin", "fi"}, {"French", "fre", "fra", "fr"},
            {"German", "ger", "deu", "de"}, {"Greek", "gre", "ell", "el"}, {"Hebrew", "heb", "he"}, {"Hindi", "hin", "hi"},
            {"Hungarian", "hun", "hu"}, {"Indonesian", "ind", "id"}, {"Italian", "ita", "it"}, {"Japanese", "jpn", "ja"},
            {"Korean", "kor", "ko"}, {"Latvian", "lav", "lv"}, {"Lithuanian", "lit", "lt"}, {"Malay", "may", "msa", "ms"},
            {"Norwegian", "nor", "no", "nob", "nb"}, {"Persian", "per", "fas", "fa"}, {"Polish", "pol", "pl"},
            {"Portuguese", "por", "pt"}, {"Romanian", "rum", "ron", "ro"}, {"Russian", "rus", "ru"}, {"Serbian", "srp", "sr"},
            {"Slovak", "slo", "slk", "sk"}, {"Slovenian", "slv", "sl"}, {"Spanish", "spa", "es"}, {"Swedish", "swe", "sv"},
            {"Thai", "tha", "th"}, {"Turkish", "tur", "tr"}, {"Ukrainian", "ukr", "uk"}, {"Vietnamese", "vie", "vi"}};

    /** The row of LANGUAGES for a code or an English name, in any case; null = not in it. */
    private static String[] language(String s) {
        for (String[] l : LANGUAGES) for (String name : l) if (name.equalsIgnoreCase(s)) return l;
        return null;
    }

    /** A file name without its extension: what the names of its subtitle files start with. */
    static String base(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    /**
     * The subtitle files of one movie, out of everything in its folder: the one without a language first, the others A-Z.
     * bases = base() of every movie in that folder. A file that fits two of them ("Movie" and "Movie.2") belongs to the
     * longer name.
     */
    static List<Movie.SubFile> subs(String movieBase, Collection<String> bases, File[] folder) {
        List<File> files = new ArrayList<File>();
        for (File f : folder) if (rest(f, movieBase) != null && !longer(f, movieBase, bases) && f.isFile()) files.add(f);
        Collections.sort(files);                                   // a folder lists its files in any order; the numbers must not move
        List<Movie.SubFile> list = new ArrayList<Movie.SubFile>();
        // "Movie.en.srt" next to "Movie.eng.srt": both are English. The files named exactly like their tag take it first, so
        // that a saved choice still opens the same file when another one is added.
        for (int pass = 0; pass < 2; pass++) for (File f : files) {
            Movie.SubFile s = sub(f, movieBase);
            if (rest(f, movieBase).equalsIgnoreCase("." + s.tag) != (pass == 0)) continue;
            for (int extra = 1; has(list, s.tag); extra++) s = sub(f, movieBase, extra);
            list.add(s);
        }
        Collections.sort(list, BY_LABEL);
        return list;
    }

    private static final Comparator<Movie.SubFile> BY_LABEL = new Comparator<Movie.SubFile>() {
        public int compare(Movie.SubFile a, Movie.SubFile b) {
            boolean plain = a.label.startsWith(PLAIN);
            return plain != b.label.startsWith(PLAIN) ? (plain ? -1 : 1) : a.label.compareToIgnoreCase(b.label);
        }
    };

    private static boolean longer(File srt, String movieBase, Collection<String> bases) {
        for (String b : bases) if (b.length() > movieBase.length() && rest(srt, b) != null) return true;
        return false;
    }

    private static boolean has(List<Movie.SubFile> list, String tag) {
        for (Movie.SubFile s : list) if (s.tag.equals(tag)) return true;
        return false;
    }

    /** What stands between the movie's name and ".srt": "" or ".eng"; null = not a subtitle file with that name. */
    private static String rest(File srt, String movieBase) {
        String name = srt.getName();
        int from = movieBase.length(), to = name.length() - SRT.length();
        if (to < from || !name.regionMatches(true, 0, movieBase, 0, from) || !name.regionMatches(true, to, SRT, 0, SRT.length())) return null;
        return to == from || name.charAt(from) == '.' ? name.substring(from, to) : null;       // "Movie 2.srt" is not for "Movie"
    }

    /** What a subtitle file is, by its name; null = it belongs to another movie. */
    static Movie.SubFile sub(File srt, String movieBase) { return sub(srt, movieBase, 0); }

    /** extra: added to the number, for a file that would have the tag of another one. */
    private static Movie.SubFile sub(File srt, String movieBase, int extra) {
        String rest = rest(srt, movieBase);
        if (rest == null) return null;
        String s = rest.length() == 0 ? "" : rest.substring(1);
        int n = 1, dash = s.lastIndexOf('-');
        if (dash >= 0 && s.substring(dash + 1).matches("[1-9][0-9]?")) {
            n = Integer.parseInt(s.substring(dash + 1));
            s = s.substring(0, dash);
        }
        n += extra;
        String[] lang = null;
        boolean known = true, forced = false, sdh = false;
        for (String part : s.split("\\.")) {
            String p = part.trim().toLowerCase(Locale.ROOT);
            if (p.equals("forced")) forced = true;
            else if (p.equals("sdh") || p.equals("cc") || p.equals("hi") && lang != null) sdh = true;       // alone, "hi" is Hindi
            else if (lang == null && language(p) != null) lang = language(p);
            else if (p.length() > 0 && !p.equals(NO_LANGUAGE)) known = false;
        }
        String number = n > 1 ? " " + n : "", tag, label;
        if (known) {
            String kind = (sdh ? ", SDH" : "") + (forced ? ", forced" : "");
            tag = (lang == null ? NO_LANGUAGE : lang[1]) + (sdh ? ".sdh" : "") + (forced ? ".forced" : "");
            label = (lang == null ? PLAIN : lang[0]) + kind + number;
        } else {                                                   // not a name we know: shown as it is written
            tag = s.toLowerCase(Locale.ROOT);
            label = s + number;
        }
        return new Movie.SubFile(srt, n > 1 ? tag + "-" + n : tag, label);
    }
}
