package app.classic;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds the songs on the storage that Android's media index does not know. The firmware of the Y1 leaves that index
 * empty: its scanner answers a request for one file, but not one for a whole card. So MainActivity walks the storage
 * with this class and asks for the files one by one; the index then has them, and MediaLibrary reads it as usual.
 */
final class MusicFiles {
    private MusicFiles() { }

    static final int MAX_DEPTH = 8, MAX_FILES = 20000;
    private static final Set<String> KINDS = new HashSet<String>(Arrays.asList(
            "mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "wav", "wma", "amr", "mid"));
    // sounds of the system and of its themes, not music
    private static final Set<String> SKIP = new HashSet<String>(Arrays.asList(
            "android", "themes", "better-y", "ringtones", "alarms", "notifications", "lost.dir"));

    /**
     * The paths to ask the scanner for: songs the index does not have, or has with another size, then the ones it still
     * lists although their file is gone (asking for those takes them out). known = the index, path -> size in bytes.
     * A storage that cannot be read, or shows nothing at all, says nothing about the songs on it: they are left alone.
     * lost, when given, receives the songs the folder lists but that are not there when asked for by that same name.
     * That is what is expected of a name with an emoji in it on this Android; not confirmed on a Y1.
     */
    static List<String> changed(File[] storages, Map<String, Long> known, List<String> lost) {
        Map<String, Long> had = new HashMap<String, Long>();
        for (Map.Entry<String, Long> e : known.entrySet()) had.put(low(e.getKey()), e.getValue());
        List<String> ask = new ArrayList<String>();
        for (File storage : storages) {
            File[] top = storage.listFiles();
            if (top == null || top.length == 0) continue;
            List<File> songs = new ArrayList<File>();
            walk(storage, 0, songs, lost);
            for (File f : songs) {
                Long size = had.get(low(f.getPath()));
                if (size == null || size.longValue() != f.length()) ask.add(f.getPath());
            }
            String under = low(storage.getPath()) + File.separator;
            for (String path : known.keySet()) if (low(path).startsWith(under) && !new File(path).exists()) ask.add(path);
        }
        return ask;
    }

    private static void walk(File folder, int depth, List<File> songs, List<String> lost) {
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File f : files) if (f.getName().equalsIgnoreCase(".nomedia")) return;      // "no music here", as for Android
        Arrays.sort(files);
        for (File f : files) {
            if (songs.size() >= MAX_FILES) return;
            String name = low(f.getName());
            if (name.startsWith(".")) continue;
            boolean song = name.indexOf('.') > 0 && KINDS.contains(name.substring(name.lastIndexOf('.') + 1));
            if (song && f.isFile()) songs.add(f);
            else if (song && !f.exists()) { if (lost != null) lost.add(f.getPath()); }
            else if (depth < MAX_DEPTH && !(depth == 0 && SKIP.contains(name)) && f.isDirectory()) walk(f, depth + 1, songs, lost);
        }
    }

    private static String low(String path) { return path.toLowerCase(Locale.ROOT); }
}
