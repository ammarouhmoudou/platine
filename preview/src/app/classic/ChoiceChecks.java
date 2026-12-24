package app.classic;

import static app.classic.FilmChecks.*;
import static app.classic.MovieBytes.*;
import static app.classic.MovieChecks.*;
import static app.classic.NavCrawl.*;
import static app.classic.SubtitleChecks.stamp;

import android.graphics.Paint;
import android.view.View;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;

/** The crawler's checks of the audio tracks and the subtitles of a movie, in one look, on the player of FilmChecks. */
final class ChoiceChecks {
    private ChoiceChecks() { }

    private static final String TWO = "Two languages", NEXT = "Another one", SPANISH = "In Spanish", LONE = "One file", TEXTS = "Texts", MIXED = "Mixed sound", SILENT = "No sound";

    static void screens(Theme t) {
        File dir = new File(disk, "choices");
        write(new File(dir, "Movies/Two languages.mp4"), converted(LENGTH, "fre", "eng", "eng"));
        srt(dir, "Two languages.eng.srt", "One.", "Two.", "Three.");
        srt(dir, "Two languages.fre.forced.srt", "Un.");
        write(new File(dir, "Movies/Two languages.ger.srt"), new byte[5000]);
        write(new File(dir, "Movies/Two languages.qqq.srt"), hex("89 50 4E 47 0D 0A 1A 0A"));
        write(new File(dir, "Movies/Another one.mp4"), converted(LENGTH, "eng", "fra"));
        srt(dir, "Another one.en.srt", "Another text.");
        srt(dir, "Another one.srt", "No language.");
        write(new File(dir, "Movies/In Spanish.mp4"), converted(LENGTH, "spa"));
        write(new File(dir, "Movies/One file.mp4"), converted(LENGTH, "eng"));
        srt(dir, "One file.srt", "Alone.");
        write(new File(dir, "Movies/Mixed sound.mp4"), mp4(LENGTH, h264(LENGTH, 480, 270, AVCC), sound(LENGTH, "ac-3", "eng"), aac(LENGTH, "eng"), aac(LENGTH, "fre")));
        write(new File(dir, "Movies/No sound.mp4"), mp4(LENGTH, h264(LENGTH, 480, 270, AVCC)));
        for (String s : new String[]{ "Kill Bill", "Kill Bill 2" }) {
            write(new File(dir, "Movies/" + s + ".mp4"), converted(LENGTH, "eng"));
            srt(dir, s + ".eng.srt", s + ", in English.");
        }
        write(new File(dir, "Movies/Texts.mp4"), converted(LENGTH, "eng"));
        srt(dir, "Texts.eng.srt", SAID);
        try {
            list(t);
            tracks(t);
            stubborn(t);
            carries(t);
            fails(t);
            interrupted(t);
            changes(t);
            unreadable(t);
            own(t);
            page();
            plates(t);
        } finally {
            behind = null;
            remove(dir);
        }
    }

    /** A subtitle file with one text each ten seconds, that stays for five: the first one from 0:10 to 0:15. */
    private static void srt(File dir, String name, String... texts) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < texts.length; i++) b.append(i + 1).append('\n').append(stamp((i + 1) * 10000)).append(" --> ").append(stamp((i + 1) * 10000 + 5000)).append('\n').append(texts[i]).append("\n\n");
        write(new File(dir, "Movies/" + name), b.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static Recorder choose(Theme t, String title) {
        Recorder h = player(t, false, "choices");
        video = h.video;
        prefs = h.prefs;
        again(title);
        return h;
    }

    private static Recorder playing(Theme t, String title) {
        Recorder h = choose(t, title);
        starts();
        return h;
    }

    /** Holds the centre and chooses the row that says this. The list stays up. */
    private static void pick(String row) {
        if (!(v.top() instanceof MovieOptionsScreen)) v.hold();
        MovieOptionsScreen l = (MovieOptionsScreen) v.top();
        for (int i = 0; i < l.count(); i++) {
            if (!l.label(i).equals(row)) continue;
            while (l.sel != i) v.wheel(l.sel < i ? 1 : -1);
            View.advance(ClassicView.SLIDE_MS);          // a picture taken now shows the list at rest
            v.select(); draw();
            return;
        }
        check(false, "no row " + row);
    }

    /** The rows of the list on top: "*" = with the check mark, "-" = cannot be played. */
    private static String rows() {
        MovieOptionsScreen l = (MovieOptionsScreen) v.top();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.count(); i++) b.append(b.length() == 0 ? "" : "|").append(l.active(i) ? "*" : l.plays(i) ? "" : "-").append(l.label(i));
        return b.toString();
    }

    private static void rows(String want, String what) {
        String got = rows();
        check(got.equals(want), what + (got.equals(want) ? "" : " (want " + want + ", got " + got + ")"));
    }

    private static String since(int order) { return String.join(" ", video.orders.subList(order, video.orders.size())); }
    private static String lines() { return v.film().lines() == null ? "" : String.join("|", v.film().lines()); }

    private static void list(Theme t) {
        choose(t, TWO);
        shot("Film with a choice, opening");
        v.settleForPreview();
        int[] hint = pixels();
        choose(t, SPANISH);
        v.settleForPreview();
        int[] none = pixels();
        int W = ClassicView.REF_W;
        check(!Arrays.equals(Arrays.copyOfRange(hint, 185 * W, 210 * W), Arrays.copyOfRange(none, 185 * W, 210 * W)), "the hold is only said about a movie with a choice");
        starts();
        v.hold(); draw();
        rows("*Audio: Spanish|*Subtitles: Off", "one track and no file: the list says just that");
        check(((ListScreen) v.top()).sel == 1, "it starts where the choice is, if there were one");
        shot("Audio and Subtitles, nothing to choose");
        v.select(); v.wheel(-1); v.select();
        rows("*Audio: Spanish|*Subtitles: Off", "and choosing it changes nothing");
        v.back(); draw();
        check(v.top() instanceof MovieScreen && v.film().playing() && video.count("close") == 0, "Menu: back to the movie, which goes on");

        choose(t, TWO);
        starts();
        v.paused(); v.resumed();
        shot("Film with a choice, after the screen was off");
        says("|Hold the centre for audio and subtitles|", "also on the black screen after the power key");

        choose(t, TWO);
        starts();
        View.advance(MINUTE);
        int at = at();
        v.hold(); draw();
        check(v.top() instanceof MovieOptionsScreen && !v.film().playing() && v.film().isOpen(), "the centre held: the list, and the movie waits");
        rows("*Audio: French|Audio: English|Audio: English 2|*Subtitles: Off|Subtitles: English|Subtitles: French, forced|Subtitles: German|Subtitles: qqq", "every track and every file");
        shot("Audio and Subtitles, several choices");
        v.wheel(1); v.select(); draw();
        shot("Audio and Subtitles, the second track chosen");
        v.wheel(3); draw();
        v.next(); v.previous(); v.hold(); v.stop();
        View.advance(5 * MINUTE);
        check(v.top() instanceof MovieOptionsScreen && at() == at && !v.film().playing() && !v.playback().hasSong(), "the other buttons do nothing there, and time does not count");
        pick("Audio: French");
        int orders = video.orders.size();
        v.back(); draw();
        check(since(orders).equals("play") && at() == at, "the old track chosen again: it just goes on");
        v.playPause();
        v.hold(); v.back(); draw();
        check(!v.film().playing(), "a movie that was paused is still paused after the list");
        v.hold(); draw();
        v.playPause(); draw();
        check(v.top() instanceof MovieScreen && v.film().playing() && at() == at, "Play in the list: back to the movie, and it plays, also one that was paused");
        orders = video.orders.size();
        pick("Audio: English");
        v.playPause(); draw();
        check(v.top() instanceof MovieScreen && since(orders).equals("pause close open") && v.film().playing() && video.audio == 1, "with the track that was chosen there");
        v.paused(); v.resumed();
        v.hold(); draw();
        v.playPause(); draw();
        check(v.top() instanceof MovieScreen && v.film().state() == MoviePlayback.OPENING && v.film().playing() && video.from == at, "also after the screen was off");

        choose(t, LONE);
        starts();
        v.hold(); draw();
        rows("*Audio: English|*Subtitles: Off|Subtitles: On", "a lone file without a language is just on or off");
        shot("Audio and Subtitles, one file without a language");
        choose(t, NEXT);
        starts();
        v.hold();
        rows("*Audio: English|Audio: French|*Subtitles: Off|Subtitles: Unnamed|Subtitles: English", "among others it is unnamed");

        choose(t, MIXED);
        v.wheel(1); v.select();                          // it asks first
        check(v.top() instanceof MovieScreen && video.audio == 1, "a first track that cannot be played is not asked for");
        starts();
        v.hold(); draw();
        rows("-Audio: English|*Audio: English 2|Audio: French|*Subtitles: Off", "it is listed as such");
        View.advance(ClassicView.SLIDE_MS);
        v.wheel(-1); v.select(); draw();
        rows("-Audio: English|*Audio: English 2|Audio: French|*Subtitles: Off", "and cannot be chosen");
        check("Cannot play this audio track".equals(v.toastForPreview()), "which a toast says");
        snap("Audio and Subtitles, a track that cannot be played");

        choose(t, SILENT);
        v.wheel(1); v.select();                          // it asks first
        starts();
        v.hold(); draw();
        rows("*Subtitles: Off", "a movie without sound: only the subtitles are left");
        v.select(); v.back(); draw();
        check(v.film().playing() && video.count("open") == 1, "and the list changes nothing");
    }

    /** Another audio track: the movie is closed once and opened once, at its place. Subtitles need neither. */
    private static void tracks(Theme t) {
        playing(t, TWO);
        View.advance(20 * MINUTE);
        check(video.audio == 0, "a fresh player takes the first track");
        int orders = video.orders.size();
        pick("Audio: English");
        check(since(orders).equals("pause"), "choosing in the list does not touch the player yet");
        pick("Audio: English 2");
        pick("Audio: English");
        rows("Audio: French|*Audio: English|Audio: English 2|*Subtitles: Off|Subtitles: English|Subtitles: French, forced|Subtitles: German|Subtitles: qqq", "but moves the mark");
        v.back(); draw();
        check(since(orders).equals("pause close open") && video.audio == 1 && video.from == 20 * MINUTE, "on the way back: one close, one open, at the same place (" + since(orders) + ")");
        check(v.film().playing() && v.film().state() == MoviePlayback.OPENING && !v.top().seeThrough(), "it opens again, and will play");
        shot("Film, opening again with another track");
        check((v.film().movie().key() + " audio").equals(video.mark) && mark(), "the mark on the disk says that it is with another track");
        starts();
        check(v.film().audio() == 1 && v.toastForPreview() == null, "and there it is");
        View.advance(11000);
        check(!mark(), "proven again after 10 s");
        v.playPause();
        orders = video.orders.size();
        int at = at();
        pick("Audio: French");
        v.back(); draw();
        check(since(orders).equals("close open pause") && at() == at && !v.film().playing(), "a paused movie changes its track, too, and stays paused");
        starts();
        check(!v.film().playing() && at() == at, "also once it is open");
        v.playPause();

        orders = video.orders.size();
        pick("Subtitles: English");
        check(lines().equals(""), "subtitles are there at once");
        pick("Subtitles: Off");
        pick("Subtitles: English");
        v.back(); draw();
        check(since(orders).equals("pause play"), "and need no closing: only the pause for the list (" + since(orders) + ")");

        // the wheel had moved the knob, but not the movie yet
        v.select(); v.wheel(1);
        int to = at();
        pick("Audio: English");
        v.back();
        check(video.from == to, "a scrub that had not landed counts");
        // chosen while the movie still opens
        pick("Audio: English 2");
        v.back();
        check(video.audio == 2 && video.from == to && video.count("open") == video.count("close") + 1, "a track chosen while it opens: opened again as well");
    }

    private static void stubborn(Theme t) {
        choose(t, TWO);
        video.stubborn = true;
        starts();
        View.advance(MINUTE);
        pick("Audio: English");
        v.back();
        View.advance(ClassicView.SLIDE_MS);
        int orders = video.orders.size();
        video.opens(LENGTH, 480, 270);
        float top = v.toastTop();
        video.shows();
        check("This player cannot change the audio".equals(v.toastForPreview()), "a player that cannot change the track: a toast says so");
        check(top == 0 && v.film().pictureOn() && v.toastTop() == top, "which stays where it is when the picture comes");
        snap("Film, the audio cannot be changed");
        check(v.film().audio() == 0 && v.film().playing() && at() == MINUTE && since(orders).equals(""), "and the movie goes on with the first one");
        check("".equals(v.pref(MoviePlayback.AUDIO)), "the choice is not kept: the next movie would fail the same way");
        v.hold(); draw();
        check(rows().startsWith("*Audio: French|Audio: English|"), "the mark is back on the first track");
        shot("Audio and Subtitles, back on the first track");
        v.back();
        check(v.film().playing() && video.count("open") == 2, "and nothing is tried again by itself");
        v.home();
        prefs.put(MoviePlayback.AUDIO, "eng");           // chosen on another day, and it worked then
        again(TWO);
        starts();
        check(v.film().audio() == 0 && "eng".equals(v.pref(MoviePlayback.AUDIO)), "a choice that is older than this movie stays");

        // chosen, and the launcher restarts before any movie was heard with it
        Recorder h = playing(t, TWO);
        pick("Audio: English");
        v.holdMenu();
        v.setHost(h);
        v.back();
        check("eng".equals(v.pref(MoviePlayback.AUDIO)), "a choice outlives a restart");
        video.stubborn = true;
        again(TWO);
        starts2();
        check("This player cannot change the audio".equals(v.toastForPreview()) && "".equals(v.pref(MoviePlayback.AUDIO)), "tried for the first time after it, and refused: it goes back as well");
        v.home();
        v.settleForPreview();
        again(NEXT);
        starts2();
        check(v.toastForPreview() == null, "so the next movie does not say it again");
        for (String damaged : new String[]{ " ", "was", "eng", "\n" }) {
            prefs.put(MoviePlayback.AUDIO, "fre");
            prefs.put(MoviePlayback.UNTRIED, damaged);
            again(NEXT);
            starts2();
            check("fre".equals(v.pref(MoviePlayback.AUDIO)) && "".equals(v.pref(MoviePlayback.UNTRIED)), "a damaged note about it changes nothing");
        }
    }

    /** starts(), with the toast still up. */
    private static void starts2() {
        video.opens(LENGTH, 480, 270);
        video.shows();
    }

    /** One choice for all movies. */
    private static void carries(Theme t) {
        Recorder h = playing(t, NEXT);
        pick("Audio: French");
        pick("Subtitles: English");
        v.back();
        starts();
        v.back(); draw();
        again(TWO);
        check(video.audio == 0 && v.film().sub() == 0, "French and English subtitles, chosen once, are there in the next movie");
        starts();
        v.hold(); draw();
        rows("*Audio: French|Audio: English|Audio: English 2|Subtitles: Off|*Subtitles: English|Subtitles: French, forced|Subtitles: German|Subtitles: qqq", "and in its list");
        v.back(); v.back();
        again(SPANISH);
        check(video.audio == 0 && v.film().sub() < 0, "a movie without them has its own track and no subtitles");
        starts();
        v.back();
        again(NEXT);
        check(video.audio == 1 && v.film().sub() == 1, "and the choice is not forgotten over it");
        starts();
        pick("Audio: English");
        pick("Subtitles: Off");
        v.holdMenu(); draw();
        check(gone() && v.depth() == 1, "Menu held in the list: the main menu, and the movie is closed");
        again(TWO);
        check(video.audio == 1 && v.film().sub() < 0, "what was chosen there counts all the same");
        v.home();
        v.clearPrefs();
        check("".equals(v.pref(MoviePlayback.AUDIO)) && "off".equals(v.pref(MoviePlayback.SUBS)), "Reset Settings forgets the choices");
        again(TWO);
        check(video.audio == 0 && v.film().sub() < 0, "and a movie starts with its first track, without subtitles");
        v.home();
        h.prefs.put(MoviePlayback.AUDIO, "\u0000 .-");
        h.prefs.put(MoviePlayback.SUBS, "-.-\n");
        again(TWO);
        check(video.audio == 0 && v.film().sub() < 0, "damaged choices are none");
    }

    /** It goes wrong with another track: every way out is the usual one, and the next try is without that track. */
    private static void fails(Theme t) {
        for (int how = 0; how < 4; how++) {
            playing(t, TWO);
            View.advance(MINUTE);
            pick("Audio: English");
            v.back();
            String what = "Changing the track, " + new String[]{ "it dies", "it never opens", "it is refused", "it freezes" }[how];
            if (how == 0) video.fails(VideoPlayer.DIED);
            else if (how == 1) View.advance(MoviePlayback.OPEN_MAX_MS);
            else if (how == 2) video.fails(VideoPlayer.REFUSED);
            else { starts(); video.freezes(); View.advance(MoviePlayback.STALL_MS + 1000); }
            check(v.top() instanceof CannotPlayScreen && gone() && !mark(), what + ": closed, with the reason");
            check("".equals(v.pref(MoviePlayback.AUDIO)), "and the next try is with the first track");
            v.select(); draw();
            check(onList() && v.film().place(selected()) == MINUTE, "back on the list, the place is kept");
        }
        playing(t, TWO);
        pick("Audio: English");
        v.back();
        video.fails(VideoPlayer.BUSY);
        check("eng".equals(v.pref(MoviePlayback.AUDIO)), "another app that has the sound says nothing about the track");
        playing(t, TWO);
        pick("Audio: English");
        v.back();
        starts();
        View.advance(MINUTE);
        video.fails(VideoPlayer.DIED);
        check("eng".equals(v.pref(MoviePlayback.AUDIO)), "nor does a failure long after");

        // the whole player goes down while the track is changed
        Recorder h = playing(t, TWO);
        pick("Audio: English");
        v.back();
        java.util.Map<String, String> saved = new java.util.HashMap<String, String>(prefs);
        v.setHost(h);
        check(!mark() && "".equals(v.pref(MoviePlayback.AUDIO)), "restarted after that: the choice is gone, the movie is marked");
        prefs.clear();
        prefs.putAll(saved);
        prefs.put(MoviePlayback.TRYING, saved.get(MoviePlayback.TRYING).split(" ")[0]);
        v.setHost(h);
        check(!mark() && "eng".equals(v.pref(MoviePlayback.AUDIO)), "without another track in the mark the choice stays");
        for (String damaged : new String[]{ " ", "   ", " audio", "\n", "x  y z" }) {
            prefs.put(MoviePlayback.TRYING, damaged);
            boolean started = true;
            try { v.setHost(h); } catch (RuntimeException e) { started = false; }
            check(started, "a damaged mark does not stop the start");
        }
    }

    /** What happens to the movie while the list stands over it. */
    private static void interrupted(Theme t) {
        choose(t, TWO);
        v.hold(); draw();
        View.advance(MoviePlayback.OPEN_MAX_MS);
        check(v.top() instanceof CannotPlayScreen && gone(), "it never opens, with the list over it: the reason comes all the same");
        v.select(); draw();
        check(onList() && video.count("open") == 1, "one press goes back to the list of movies, and nothing opened again");
        playing(t, TWO);
        View.advance(MINUTE);
        v.hold(); draw();
        Movie m = v.film().movie();
        video.fails(VideoPlayer.DIED); draw();
        check(v.top() instanceof CannotPlayScreen && gone() && v.film().place(m) == MINUTE, "the same when the player dies there");
        playing(t, TWO);
        View.advance(LENGTH - 2000);
        v.hold(); draw();
        video.ends(); draw();
        check(onList() && gone() && video.count("open") == 1, "and when it says that the movie has ended");

        playing(t, TWO);
        View.advance(MINUTE);
        v.hold(); draw();
        video.stands();
        v.back(); draw();
        check(v.top() instanceof MovieScreen && !v.film().playing(), "headphones pulled out while the list is up: the movie does not go on by itself");

        playing(t, TWO);
        View.advance(MINUTE);
        pick("Audio: English");
        v.paused();
        check(v.film().state() == MoviePlayback.PARKED && video.path == null, "the screen goes off with the list up: the player is freed");
        v.hold(); v.playPause();
        v.resumed(); draw();
        check(v.top() instanceof MovieOptionsScreen, "the list is still there afterwards");
        pick("Subtitles: English");
        v.back(); draw();
        check(v.top() instanceof MovieScreen && video.count("open") == 1, "and the movie waits for Play");
        v.playPause();
        check(video.count("open") == 2 && video.audio == 1 && video.from == MINUTE && v.film().sub() == 0, "which opens it with what was chosen");
        v.paused();
        int depth = v.depth();
        v.hold();
        check(v.depth() == depth, "with the screen off the hold does nothing");
        v.resumed();

        Recorder h = playing(t, TWO);
        View.advance(MINUTE + 5000);                     // not a time at which the place is saved anyway
        v.hold(); draw();
        m = v.film().movie();
        v.release();
        check(gone() && v.film().place(m) == MINUTE + 5000 && h.video.count("close") == 1, "Restart with the list up: closed once, the place kept");
    }

    /** The lines follow the movie, and a redraw comes for each change and hardly more often. */
    private static void changes(Theme t) {
        playing(t, TWO);
        pick("Subtitles: English");
        v.back();
        v.settleForPreview();
        View.advance(9000 - at());
        check(at() == 9000 && lines().equals("") && !v.top().titleBar(), "nothing is said yet");
        check(v.top().tickMs() == 1000, "one redraw a second waits for it (" + v.top().tickMs() + ")");
        View.advance(500); draw();
        check(v.top().tickMs() == 500, "or less when the text comes sooner");
        int[] empty = pixels();
        v.dirty = false;
        View.advance(510);
        check(v.dirty && lines().equals("One.") && !Arrays.equals(empty, pixels()), "at 0:10 the first one is on the screen");
        String[] same = v.film().lines();
        View.advance(4000);
        check(v.film().lines() == same, "it stays");
        v.dirty = false;
        View.advance(1000);
        check(v.dirty && lines().equals("") && Arrays.equals(empty, pixels()), "and goes at 0:15");
        v.film().aim(15000);
        View.advance(MoviePlayback.SETTLE_MS); draw();
        check(lines().equals("Three."), "after a jump the text is the one of that place");
        v.playPause(); draw();
        check(lines().equals("Three.") && v.top().tickMs() == 0, "paused, it stands, and nothing is redrawn");
        v.toast("A toast"); draw();
        check(v.toastTop() == 0, "a toast keeps clear of it");
        v.settleForPreview();
        v.playPause();
        View.advance(MINUTE);
        check(lines().equals("") && v.film().nextLineMs() > 1000, "after the last one there is none");
        pick("Subtitles: Off");
        v.back();
        View.advance(4000);
        check(v.top().tickMs() == 0, "off: no redraw at all again");

        // the emulator's page: the first picture of it after a slide already has the hole
        for (int i = 0; i < 2; i++) {
            v.hold(); draw();
            View.advance(1000);
            v.back();
            int middle = 180 * ClassicView.REF_W + 240;
            check(alpha(middle) == 255, "the emulator: the list slides away over a solid picture");
            View.advance(4000);
            check(v.top().titleBar() != v.film().playing() && alpha(middle) == 0, "and the first one after it is see-through where the movie is");
            check(alpha(0) == 255, "and only there");
            v.playPause();                               // the second time it is paused, with the bars up
        }

        // one file is chosen, then another, and the first is read last
        Recorder h = playing(t, TWO);
        h.holding = true;
        pick("Subtitles: English");
        pick("Subtitles: French, forced");
        Runnable[] first = h.held.remove(0), second = h.held.remove(0);
        second[0].run(); second[1].run();
        first[0].run(); first[1].run();
        h.holding = false;
        v.film().aim(12000 - at());
        check(lines().equals("Un."), "a file that is read too late is dropped");
        h.holding = true;
        pick("Subtitles: English");
        v.back(); v.back(); draw();
        while (!h.held.isEmpty()) h.answer();
        check(onList() && v.film().lines() == null, "also when the movie is closed by then");
    }

    /** How solid this pixel is in the picture the emulator sends. */
    private static int alpha(int pixel) {
        return EmulatorMain.picture(v, 1).getRGB(pixel % ClassicView.REF_W, pixel / ClassicView.REF_W) >>> 24;
    }

    private static void unreadable(Theme t) {
        for (String row : new String[]{ "Subtitles: German", "Subtitles: qqq" }) {
            playing(t, TWO);
            pick(row);
            check("Cannot read these subtitles".equals(v.toastForPreview()) && v.film().sub() < 0, row + " holds none: a toast says so");
            check(rows().contains("*Subtitles: Off"), "and they are off");
            check(Arrays.equals(MoviePlayback.fit(480, 270, false), video.place), "with the picture back in the middle");
        }
        snap("Audio and Subtitles, a file that cannot be read");
        v.back(); v.back();
        new File(disk, "choices/Movies/One file.srt").delete();
        again(LONE);
        starts();
        v.hold(); draw();
        rows("*Audio: English|*Subtitles: Off", "a file that is gone is not listed");
    }

    private static void own(Theme t) {
        for (String s : new String[]{ "Kill Bill", "Kill Bill 2" }) {
            playing(t, s);
            pick("Subtitles: English");
            v.film().aim(12000 - at());
            check(lines().equals(s + ", in English."), s + " has its own subtitles");
        }
    }

    /** What the emulator's page is told and what it answers. It counts only the tracks that can be played. */
    private static void page() {
        choose(Theme.ALL[0], MIXED);
        Movie m = null;
        for (Movie x : v.movies().all()) if (x.title.equals(MIXED)) m = x;
        final int[] got = { -1 };
        for (int answer = 1; answer >= 0; answer--) {
            WebVideo w = new WebVideo();
            w.setListener(new VideoPlayer.Listener() {
                public void opened(int run, int lengthMs, int width, int height, int audio) { got[0] = audio; }
                public void picture(int run) { }
                public void changed(int run) { }
                public void ended(int run) { }
                public void failed(int run, int reason) { }
            });
            int run = w.open(m, 5000, 2);
            check(w.command().contains("&a=1&"), "the emulator's page is asked for the second track that plays (" + w.command() + ")");
            w.report(run, 1, 5000, LENGTH, 480, 270, answer, false, false, false, false);
            check(got[0] == (answer == 1 ? 2 : 1), "and its answer " + answer + " is track " + got[0] + " of the header");
            w.close();
            check(w.command().contains("&a=0&"), "with no movie it is asked for none");
        }
    }

    // ---- on the picture ----

    private static final String LONG = "This is one single line that somebody typed without ever pressing Enter, so it goes on and on, through three clauses and a half";
    private static final String[] SAID = {
            "One line.",
            "Two lines, and the second one\nis a little longer than the first.",
            "Three lines at once:\nthis happens when two people talk\nand a sign is read in between.",
            "Four lines at once.\nThey are set smaller,\nso that they cover less\nof the picture.",
            LONG,
            LONG + ". " + LONG + ". " + LONG + ". " + LONG,
            "Supercalifragilisticexpialidocious".toLowerCase() + "Supercalifragilisticexpialidocious".toLowerCase(),
            "\u0644\u0627 \u0623\u0639\u0631\u0641 \u0645\u0627\u0630\u0627 \u0623\u0642\u0648\u0644\u060C\n\u0644\u0643\u0646\u0646\u064A \u0633\u0623\u062D\u0627\u0648\u0644 \u0645\u0631\u0629 \u0623\u062E\u0631\u0649.",
            "\u6211\u4E0D\u77E5\u9053\u8BE5\u8BF4\u4EC0\u4E48\u597D\uFF0C\u4F46\u662F\u6211\u4F1A\u518D\u8BD5\u4E00\u6B21\uFF0C\u56E0\u4E3A\u8FD9\u5BF9\u6211\u6765\u8BF4\u5F88\u91CD\u8981\uFF0C\u4F60\u660E\u767D\u5417\uFF1F",
            "\u00C9l\u00E8ve, o\u00F9 \u00EAtes-vous\u00A0?\nJ'ai vu <3 \u0153ufs & \u00E7a ira\u2026"};
    private static final int[] LINES = { 1, 2, 3, 4, 3, 4, 2, 2, 2, 2 };

    /** A picture for behind the view: one colour, or squares of every grey with lines through them. */
    private static BufferedImage picture(int color, boolean busy) {
        BufferedImage p = new BufferedImage(ClassicView.REF_W, ClassicView.REF_H, BufferedImage.TYPE_INT_RGB);
        Random r = new Random(5);
        for (int y = 0; y < p.getHeight(); y += 6) for (int x = 0; x < p.getWidth(); x += 6) {
            int grey = r.nextInt(256);
            for (int i = 0; i < 36; i++) p.setRGB(x + i % 6, y + i / 6, !busy ? color : (x + y) % 90 == 0 ? 0xFFFFFF : grey * 0x10101);
        }
        return p;
    }

    private static void plates(Theme t) {
        int[][] shapes = {{ 480, 270 }, { 480, 201 }, { 480, 360 }};
        String[] names = { "16 to 9", "2.39 to 1", "4 to 3" }, films = { "white", "black", "busy" };
        BufferedImage[] behinds = { picture(0xFFFFFF, false), picture(0, false), picture(0, true) };
        for (int s = 0; s < shapes.length; s++) {
            choose(t, TEXTS);
            video.opens(LENGTH, shapes[s][0], shapes[s][1]);
            video.shows();
            pick("Subtitles: English");
            v.back();
            v.settleForPreview();
            int[] p = v.film().frame();
            check(p[1] == Math.max(0, (270 - shapes[s][1]) / 2) && p[3] - p[1] == shapes[s][1] && Arrays.equals(p, video.place), names[s] + ": with subtitles the picture moves up, to " + Arrays.toString(p));
            for (int i = 0; i < SAID.length; i++) {
                v.film().aim((i + 1) * 10000 + 1000 - at());
                v.film().land();
                View.advance(3500);                      // the bars are gone
                for (int b = 0; b < films.length; b++) {
                    behind = behinds[b];
                    String what = "Subtitles " + (i + 1) + ", " + names[s] + ", over " + films[b];
                    check(!v.top().titleBar(), "the bars are down");
                    plate(i, 354, p, b == 0, what);
                    if (b == 2 || s == 2 && i < 4) shot(what);
                }
            }
            for (int i = 0; i < 4; i++) {
                v.film().aim((i + 1) * 10000 + 1000 - at());
                v.film().land();
                if (v.film().playing()) v.playPause();
                behind = behinds[i % 2 * 2];
                plate(i, 308, p, i % 2 == 0, "Subtitles " + (i + 1) + " with the strip up");
                shot("Subtitles " + (i + 1) + ", " + names[s] + ", with the strip up");
            }
        }
        behind = null;
    }

    /** One line of text after the other on black, centred, down to `bottom`; around them the picture is untouched. */
    private static void plate(int i, int bottom, int[] frame, boolean white, String what) {
        int W = ClassicView.REF_W, h = LINES[i] <= 3 ? 28 : 23, top = bottom - LINES[i] * h;
        int[] px = pixels();
        boolean solid = true, grey = true, centred = true;
        int said = 0;
        for (int l = 0; l < LINES[i]; l++) {
            int y0 = top + l * h, left = W, right = 0;
            boolean text = false;
            // the last row of a line belongs to it alone: no letter of the shapes used here reaches down to it
            for (int x = 0; x < W; x++) if (px[(y0 + h - 1) * W + x] == Theme.FILM_BG && x >= 8 && x < W - 8) { left = Math.min(left, x); right = Math.max(right, x + 1); }
            for (int y = y0; y < y0 + h; y++) for (int x = left; x < right; x++) {
                int c = px[y * W + x];
                if ((c >> 16 & 255) != (c >> 8 & 255) || (c >> 8 & 255) != (c & 255)) grey = false;
                if (c == Theme.FILM_FG) text = true;
            }
            if (white && y0 >= frame[1] && y0 + h <= frame[3]) {
                if (left < 8 || right > W - 8 || Math.abs(left - (W - right)) > 1) centred = false;
                if (px[(y0 + 2) * W + left - 1] != Theme.FILM_FG || px[(y0 + 2) * W + right] != Theme.FILM_FG || px[(y0 + 2) * W + left] != Theme.FILM_BG) solid = false;
            }
            if (text) said++;
        }
        check(said == LINES[i] && solid && grey && centred, what + ": " + LINES[i] + " lines on plates of their own (" + said + (solid ? "" : ", an edge") + (grey ? "" : ", a colour") + (centred ? "" : ", not centred") + ")");
        if (white) {
            boolean clean = true;
            for (int y = Math.max(frame[1], v.top().titleBar() ? (int) Theme.TITLE_H : 0); y < Math.min(top, frame[3]); y++) for (int x = frame[0]; x < frame[2]; x++) if (px[y * W + x] != Theme.FILM_FG) clean = false;
            check(clean, what + ": nothing on the picture above them");
        }
        if (bottom == 354 && frame[3] <= 270 && LINES[i] <= 3) check(top >= 270, what + ": they stand below the picture");
    }
}
