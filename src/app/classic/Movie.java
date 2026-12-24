package app.classic;

import java.io.File;
import java.util.List;

/** A movie on the player: what its folder says about it, and what its header says once that has been read. */
final class Movie {
    final File file;
    final String title;                  // Movies.title(file name), with the folder where two are the same
    final long bytes, modified;          // with the path: is it still the same file?
    final boolean clip;                  // under a folder called "Music Videos"
    final List<SubFile> subs;
    volatile MovieFile info;             // null until the header has been read, which happens away from the UI thread

    Movie(File file, String title, boolean clip, List<SubFile> subs) {
        this.file = file; this.title = title; this.clip = clip; this.subs = subs;
        bytes = file.length();
        modified = file.lastModified();
    }

    private String key;

    /** The name a movie is remembered by: its file name and its size, so that it may be moved to another folder. */
    String key() {
        if (key == null) key = Integer.toHexString(file.getName().hashCode()) + "." + Long.toHexString(bytes);
        return key;
    }

    /** This is still the file whose header was read. It asks the storage: only for the one that is about to be opened. */
    boolean unchanged() { return file.length() == bytes && file.lastModified() == modified; }

    /** The header answers for this file. false = not read yet, or the storage failed: then it is worth another try. */
    boolean known() { return info != null && !info.unread; }

    /** A subtitle file next to the movie. */
    static final class SubFile {
        final File file;
        final String tag;                // what a choice is saved as: language, kind, number: "eng", "eng.forced", "eng-2"
        final String label;              // what the list says: "English", "English, forced", "English 2"

        SubFile(File file, String tag, String label) { this.file = file; this.tag = tag; this.label = label; }
    }
}
