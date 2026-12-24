package app.classic;

import static app.classic.MovieBytes.*;
import static app.classic.MovieChecks.*;
import static app.classic.NavCrawl.*;

import android.graphics.Paint;
import android.view.View;

import java.io.File;
import java.util.Arrays;

/**
 * The crawler's checks of a movie that is open, in one look, with a FakeVideo that does what it is told. Time stands
 * still but for View.advance(). They say what the launcher does with what a player answers; what the Y1's player
 * answers, only a Y1 can say.
 */
final class FilmChecks {
    private FilmChecks() { }

    static final int LENGTH = 90 * MINUTE;
    private static final String FILM = "Film", HEAVY = "Heavy film", NEXT = "Next film";
    static FakeVideo video;
    static java.util.Map<String, String> prefs;

    /** MovieChecks.screens() has the clock in its hands already. */
    static void screens(Theme t) {
        File dir = new File(disk, "films");
        write(new File(dir, "Movies/Film.mp4"), converted(LENGTH, "eng"));
        write(new File(dir, "Movies/Heavy film.mp4"), mp4(LENGTH, h264(LENGTH, 1280, 720, avcc(100, 31, 0xA8)), aac(LENGTH, "eng")));
        write(new File(dir, "Movies/Next film.mp4"), converted(4 * MINUTE, "eng"));
        write(new File(dir, "Movies/Refused.avi"), join("RIFF", u32(1000), "AVI LIST", new byte[1000]));
        try {
            asks(t);
            pictures(t);
            neverOpens(t);
            stands(t);
            ends(t);
            dies(t);
            forgets(t);
            marked(t);
            scrubs(t);
            late(t);
            leaves(t);
            places(t);
            sounds(t);
            newLibrary(t);
            light(t);
            sleeps(t);
            shapes(t);
            samePixels(t);
        } finally { remove(dir); }
    }

    private static Recorder fresh(Theme t) {
        Recorder h = player(t, false, "films");
        video = h.video;
        prefs = h.prefs;
        return h;
    }

    /** Chooses a movie of the list on a fresh player. */
    private static Recorder choose(Theme t, String title) {
        Recorder h = fresh(t);
        again(title);
        return h;
    }

    static void again(String title) {
        open("Movies");
        select(title);
        v.select(); draw();
    }

    /** Film, open and playing with its picture. */
    private static Recorder playing(Theme t) {
        Recorder h = choose(t, FILM);
        starts();
        return h;
    }

    static void starts() {
        video.opens(LENGTH, 480, 270);
        video.shows();
        v.settleForPreview();
        draw();
    }

    static boolean gone() { return !v.film().isOpen() && video.path == null; }
    static boolean onList() { return v.top() instanceof MoviesScreen; }
    static boolean mark() { return prefs.get(MoviePlayback.TRYING) != null && prefs.get(MoviePlayback.TRYING).length() > 0; }
    static int at() { return v.film().positionMs(); }

    /** The movie is over, closed once, and the screen says why; one press goes back to the list, and nothing opens again. */
    private static void over(String headline, String hint, String what) {
        int opened = video.count("open");
        View.advance(100);
        boolean said = v.top() instanceof CannotPlayScreen && ((CannotPlayScreen) v.top()).headline.equals(headline) && ((CannotPlayScreen) v.top()).hint.equals(hint);
        check(said && gone(), what + ": " + headline + ", " + hint.replace('\n', ' ') + (said ? "" : " (got " + name(v.top())
                + (v.top() instanceof CannotPlayScreen ? ", " + ((CannotPlayScreen) v.top()).hint : "") + ")"));
        Paint p = v.type(Theme.REGULAR, Theme.T_SMALL, 0);
        for (String line : hint.split("\n")) check(p.measureText(line) <= ClassicView.REF_W - 32, "it fits on the screen: " + line);
        check(video.count("open") == video.count("close") && !mark(), "closed once, and no mark is left");
        shot(what);
        View.advance(60000);
        check(video.count("open") == opened, "nothing opens again by itself");
        v.select(); draw();
        check(onList(), "one press goes back to the list");
    }

    private static void asks(Theme t) {
        choose(t, "Refused");
        check(v.top() instanceof CannotPlayScreen && video.orders.isEmpty(), "a movie that cannot be played never reaches the player");
        again(HEAVY);
        check(v.top() instanceof ConfirmScreen && video.orders.isEmpty(), "one that may not play asks first");
        v.select(); draw();
        check(onList() && video.orders.isEmpty(), "with Cancel selected");
        v.select(); v.wheel(1); v.select(); draw();
        check(v.top() instanceof MovieScreen && video.count("open") == 1, "Play Anyway opens it");
        v.back(); draw();
        check(onList() && gone(), "and Menu goes from it to the list, not to the question");
        again(FILM);
        check(v.top() instanceof MovieScreen && video.path.endsWith("Film.mp4"), "one that is sure to play opens at once");
    }

    /** Every state of the screen, to be looked at; and what each button does. */
    private static void pictures(Theme t) {
        choose(t, FILM);
        check(!v.top().seeThrough() && v.top().titleBar(), "opening: black, with the title");
        check(video.volume == v.playback().volumePercent() / 100f, "at the volume of the music");
        shot("Film, opening");
        says("Opening\u2026", "it says so");
        v.playPause(); draw();
        check(!v.film().playing() && video.count("pause") == 1, "Pause while it opens counts");
        shot("Film, paused while it opens");
        v.playPause();
        video.opens(LENGTH, 480, 270);
        check(!v.top().seeThrough(), "open, but no picture yet: still black");
        video.shows();
        v.settleForPreview();
        check(v.hole(), "then the picture is there");
        int[] plays = transport();
        View.advance(4000); draw();
        check(!v.top().titleBar() && v.top().tickMs() == 0, "the bars go, and nothing is redrawn");
        frame(v.film().frame(), "a movie with nothing over it");
        shot("Film, playing");
        View.advance(43 * MINUTE);
        v.select(); v.select(); draw();
        check(v.top().titleBar() && v.top().tickMs() > 0, "a button brings them back");
        shot("Film, playing with the bars");
        v.dirty = false;
        View.advance(MovieScreen.SHOW_MS + 300);
        check(!v.top().titleBar() && v.dirty, "for a moment");
        v.playPause(); draw();
        int ms = at();
        View.advance(MINUTE);
        check(at() == ms && v.top().titleBar() && !v.film().playing(), "paused: it stands, with the bars");
        check(v.film().place(v.film().movie()) == ms, "and its place is saved at once");
        check(!Arrays.equals(plays, transport()), "the mark in the title bar changes, with no song loaded");
        shot("Film, paused");
        v.playPause();
        View.advance(4000);
        int before = v.playback().volumePercent();
        v.wheel(-1); draw();
        check(v.playback().volumePercent() < before && video.volume == v.playback().volumePercent() / 100f, "the wheel sets the volume");
        shot("Film, volume");
        View.advance(4000);
        v.select();
        v.wheel(1); draw();
        shot("Film, scrubbing");
        View.advance(NowPlayingScreen.SCRUB_MS + 100);
        before = v.playback().volumePercent();
        v.wheel(1);
        check(v.playback().volumePercent() > before, "left alone, the wheel is the volume again");
        v.toast("A toast"); draw();
        snap("Film, a toast with the bars up");
        ms = at();
        v.next();
        check(at() == ms + 30000, "Next: 30 s forward");
        v.previous();
        check(at() == ms + 20000, "Previous: 10 s back");
        View.advance(MoviePlayback.SETTLE_MS);
        check(video.count("seek") == 2, "both in one jump");           // and the one of the scrub
        ms = at();
        video.stands(); draw();
        check(!v.film().playing() && at() == ms && v.top().titleBar(), "headphones pulled out: it waits for Play");
        check(v.film().place(v.film().movie()) == ms, "with its place saved");
        v.playPause();
        check(v.film().playing(), "and goes on");
        v.stop();
        check(!v.film().playing(), "the Stop key pauses");
        v.stop();
        check(!v.film().playing(), "and never starts");

        again(FILM);
        shot("Film, back at its place");
        v.back(); draw();
        shot("Movies, one left halfway");
        says("|at " + MusicScreens.length(v.film().place(selected())) + "|", "its row says where it was left");
        says("|Hold: from the start|", "and the footer how to forget that");
        v.hold(); draw();
        check("Starts from the beginning".equals(v.toastForPreview()), "held on it in the list: from the start");
        snap("Movies, the place forgotten");
        check(!said().contains("Hold: from the start"), "with nothing left to forget");
        v.select();
        check(video.from == 0, "and it does");
    }

    /** The play or pause mark of the title bar, as pixels. */
    private static int[] transport() {
        draw();
        return img.getRGB(424, 10, 14, 14, null, 0, 14);
    }

    /** Around the picture everything is black: no stripe of the test picture is left. */
    private static void frame(int[] p, String what) {
        int[] px = pixels();
        int light = 0, W = ClassicView.REF_W;
        for (int i = 0; i < px.length; i++) {
            int x = i % W, y = i / W;
            boolean in = x >= p[0] && x < p[2] && y >= p[1] && y < p[3];
            if (!in && px[i] != Theme.FILM_BG) light++;
        }
        boolean corners = px[p[1] * W + p[0]] == 0xFFFFFFFF && px[(p[3] - 1) * W + p[2] - 1] == 0xFFFFFFFF;
        check(light == 0 && corners, what + ": black around the picture, nothing on it (" + light + " pixels are not)");
    }

    private static void neverOpens(Theme t) {
        choose(t, FILM);
        View.advance(MoviePlayback.OPEN_MAX_MS - 1);
        check(v.top() instanceof MovieScreen, "a movie has 15 s to open");
        View.advance(1);
        over("Cannot play this movie", "It took too long to open\nConvert it on a PC", "It never opens");
        v.select(); draw();
        check(v.top() instanceof ConfirmScreen, "it asks the next time");
        shot("It went wrong last time");
        says("|This movie went wrong last time|", "in words that are also true for one that only took too long");

        choose(t, FILM);
        video.fails(VideoPlayer.REFUSED);
        over("Cannot play this movie", "The player refused the file\nConvert it on a PC", "The player refuses it");
        v.select();
        check(v.top() instanceof MovieScreen, "a refusal does no harm: the next time it does not ask");

        choose(t, FILM);
        video.fails(VideoPlayer.BUSY);
        over("Cannot play this movie", "Another app is using the sound\nTry again in a moment", "Another app has the sound");
        choose(t, FILM);
        video.fails(VideoPlayer.LOST);
        over("Video has stopped working", "Turn the player off and on again", "It hung too often");

        // the file is another one than the list knows, or gone
        fresh(t);
        open("Movies");
        select(FILM);
        File f = v.movies().all().get(list().sel).file;
        long was = f.lastModified();
        f.setLastModified(was + 10000);
        v.select();
        over("Cannot play this movie", "The file could not be read\nTry again in a moment", "The file changed meanwhile");
        check(video.orders.isEmpty(), "and the player never got it");
        f.setLastModified(was);
        open("Movies");
        select(FILM);
        v.select();
        check(video.count("open") == 1, "read again, it opens");
    }

    private static void stands(Theme t) {
        playing(t);
        View.advance(5000);
        video.freezes();
        View.advance(MoviePlayback.STALL_MS + 1000);
        over("The movie stopped", "At 0:05\nConvert it on a PC", "It freezes at the start");

        playing(t);
        View.advance(43 * MINUTE + 10000);
        video.freezes();
        View.advance(MoviePlayback.STALL_MS - 1000);
        check(v.top() instanceof MovieScreen, "a movie may stand still for a moment");
        View.advance(2000);
        over("The movie stopped", "At 43:10. Your place is kept", "It freezes in the middle");
        check(!(pick(FILM) instanceof ConfirmScreen) && video.from == 43 * MINUTE + 10000, "it opens at that place, without a question");

        playing(t);
        v.film().aim(LENGTH);
        View.advance(MoviePlayback.SETTLE_MS);
        check(at() == LENGTH - 1000, "scrubbed to the end: one second is left");
        video.freezes();
        View.advance(MoviePlayback.STALL_MS + 1000);
        draw();
        check(onList() && gone() && v.film().place(selected()) == 0, "standing still at the very end is the end: back to the list");

        playing(t);
        View.advance(MINUTE);
        v.playPause();
        View.advance(60 * MINUTE);
        check(v.top() instanceof MovieScreen && v.film().isOpen(), "a paused movie may stand as long as it likes");
        v.playPause();
        View.advance(60 * MINUTE);
        check(v.film().playing() && at() == 61 * MINUTE, "and plays on");
        View.advance(29 * MINUTE - 1500);                // the player is asked for its place now and then: it is a little behind
        video.ends(); draw();
        check(onList() && gone() && v.film().place(selected()) == 0, "the end of a movie: back to the list, with no place kept");
        int opened = video.count("open");
        View.advance(MINUTE);
        check(video.count("open") == opened, "and no other one starts");

        playing(t);
        View.advance(20 * MINUTE);
        video.fails(VideoPlayer.REFUSED);
        over("The movie stopped", "At 20:00. Your place is kept", "The player gives up in the middle");
    }

    /** "Ended" is the end only near the end. */
    private static void ends(Theme t) {
        playing(t);
        View.advance(45 * MINUTE);
        video.ends();
        over("The movie stopped", "At 45:00. Your place is kept", "It says that it has ended, in the middle");
        check(v.film().place(selected()) == 45 * MINUTE, "and the place is still there");
        pick(FILM);
        starts();
        video.ends();
        over("The movie stopped", "At 45:00. Your place is kept", "It says so again as soon as it is open");

        // the wheel scrubs back while the last seconds play underneath
        for (boolean on : new boolean[]{ true, false }) {
            playing(t);
            View.advance(LENGTH - 2000);
            if (!on) v.playPause();
            v.select();
            for (int i = 0; i < 24; i++) { v.wheel(-1); View.advance(60); }
            int to = at();
            check(to < LENGTH - 5 * MINUTE && video.count("seek") == 0, "scrubbed back from the end, and not landed yet");
            video.ends(); draw();
            check(v.top() instanceof MovieScreen && video.count("close") == 1 && video.count("open") == 2 && video.from == to && at() == to, "it ends meanwhile: it opens again where the wheel has got to");
            check(v.film().playing() == on, "and " + (on ? "plays" : "is still paused"));
            v.wheel(-1);
            to = at();
            starts();
            View.advance(MoviePlayback.SETTLE_MS);
            v.back(); draw();
            check(to < video.from && v.film().place(selected()) >= to && v.film().place(selected()) < video.from, "the turn goes on there");
        }
        // also when it is only a few clicks, which is still in the closing titles
        playing(t);
        View.advance(LENGTH - 2000);
        v.select();
        for (int i = 0; i < 6; i++) { v.wheel(-1); View.advance(60); }
        int near = at();
        check(near > LENGTH - MINUTE && near < LENGTH - MoviePlayback.TAIL_MS, "scrubbed back a little from the end");
        video.ends(); draw();
        check(v.top() instanceof MovieScreen && video.count("open") == 2 && video.from == near, "it ends meanwhile: it opens again there too");
        playing(t);
        View.advance(LENGTH - 2000);
        v.next();
        video.ends(); draw();
        check(onList() && v.film().place(selected()) == 0, "a jump that only reaches the end does not keep it open");
    }

    static Movie selected() { return v.movies().all().get(list().sel); }

    /** Chooses a movie of the list on top. */
    private static Screen pick(String title) {
        select(title);
        v.select(); draw();
        return v.top();
    }

    private static void dies(Theme t) {
        for (boolean early : new boolean[]{ true, false }) {
            choose(t, FILM);
            if (!early) { starts(); View.advance(30 * MINUTE); }
            video.fails(VideoPlayer.DIED);
            over("The movie stopped", "The player's video system restarted\nConvert this movie on a PC", early ? "The media process dies while it opens" : "The media process dies later");
            check(video.count("open") == 1 && pick(FILM) instanceof ConfirmScreen, "it never opens a second time by itself, and asks the next time");
            check(v.film().place(v.movies().all().get(0)) == (early ? 0 : 30 * MINUTE), "its place is kept all the same");
        }
    }

    /** On 4.2 a player whose process has just died gives 0 as its place, until the news of it arrives. */
    private static void forgets(Theme t) {
        for (int reason : new int[]{ VideoPlayer.DIED, VideoPlayer.REFUSED }) {
            String what = reason == VideoPlayer.DIED ? "it dies" : "it gives up";
            playing(t);
            int place = 45 * MINUTE + MoviePlayback.KEEP_MS - 500;
            View.advance(place);
            Movie m = v.film().movie();
            video.forgets();
            check(at() > place - 1000, "a place of 0 that nobody asked for is not believed");
            View.advance(1000);                          // the place is saved every half minute: that would be now
            video.fails(reason);
            View.advance(100);
            check(gone() && v.film().place(m) > place - 1000, "nor kept when " + what + " (" + v.film().place(m) + ")");
            if (reason == VideoPlayer.REFUSED) check(((CannotPlayScreen) v.top()).hint.startsWith("At 45:29. Your place"), "and the screen says the right one");

            playing(t);
            View.advance(10 * MINUTE);
            v.playPause();
            v.film().aim(-LENGTH);
            View.advance(MoviePlayback.SETTLE_MS);
            check(at() == 0, "a jump to the start is one, also when it is paused");
            m = v.film().movie();
            video.fails(reason);
            check(v.film().place(m) == 0, "and stays one when " + what);
        }
    }

    /** The mark that is on the disk while a movie is not proven yet. */
    private static void marked(Theme t) {
        Recorder h = choose(t, FILM);
        check(mark() && v.film().movie().key().equals(video.mark), "the mark is written before the player gets the movie (" + video.mark + ")");
        starts();
        View.advance(9000);
        check(mark(), "it is still there after 9 s");
        View.advance(2000);
        check(!mark() && v.film().good(v.movies().all().get(0)), "and gone after 10 s of playing: this one is good");
        again(HEAVY);
        v.wheel(1); v.select();
        starts();
        View.advance(12000);
        v.back(); draw();
        check(pick(HEAVY) instanceof MovieScreen, "a movie that has played does not ask any more");
        v.back();

        // the player goes off in the middle of opening one: nothing is saved on the way out
        again(NEXT);
        java.util.Map<String, String> saved = new java.util.HashMap<String, String>(prefs);
        v.release();
        h = new Recorder();
        h.prefs.putAll(saved);
        h.movies = folders("films");
        v = new ClassicView(null);
        v.setHost(h);
        v.setLibrary(Library.demo());
        v.onSizeChanged(ClassicView.REF_W, ClassicView.REF_H, 0, 0);
        v.back();
        video = h.video;
        prefs = h.prefs;
        check(!mark(), "restarted: the mark has become knowledge");
        open("Movies");
        check(pick(NEXT) instanceof ConfirmScreen && video.orders.isEmpty(), "that movie asks");
        v.wheel(1); v.select(); draw();
        check(v.top() instanceof MovieScreen, "and may be tried");
        video.opens(4 * MINUTE, 480, 270);
        View.advance(11000);
        v.back(); draw();
        check(pick(NEXT) instanceof MovieScreen, "once it has played, it is good again");
        v.back(); draw();
        check(pick(FILM) instanceof MovieScreen, "the others do not ask");
        v.home();
        String known = prefs.get(MoviePlayback.KNOWN);
        v.clearPrefs();
        check(known.length() > 0 && known.equals(prefs.get(MoviePlayback.KNOWN)), "Reset Settings does not forget which movies are safe");
        h.prefs.put(MoviePlayback.PLACES, "no\n\nx y z\nkey 12a\n = \nkey2 -5");
        h.prefs.put(MoviePlayback.KNOWN, "\u0000 \n");
        v.setHost(h);
        v.back();
        again(FILM);
        check(v.top() instanceof MovieScreen && video.from == 0, "damaged notes are no notes");
    }

    private static void scrubs(Theme t) {
        playing(t);
        View.advance(10 * MINUTE);
        v.select();
        int from = at();
        for (int i = 0; i < 10; i++) { View.advance(30); v.wheel(1); }
        check(video.count("seek") == 0 && at() > from + 50000, "ten fast clicks move the knob, not the movie");
        int to = at();
        View.advance(MoviePlayback.SETTLE_MS);
        check(video.count("seek") == 1 && video.orders.contains("seek " + to), "when the wheel rests the movie jumps once");
        v.wheel(-1);
        v.select();
        check(video.count("seek") == 2, "the centre lands at once");
        View.advance(5000);
        check(video.count("seek") == 2, "and not again");
        v.select();
        for (int i = 0; i < 5; i++) { View.advance(100); v.wheel(-1); }
        v.playPause();
        check(video.count("seek") == 3 && !v.film().playing(), "Pause lands first");
        v.wheel(1);
        View.advance(MoviePlayback.SETTLE_MS);
        check(video.count("seek") == 4 && !v.film().playing(), "a paused movie can be scrubbed, and stays paused");
        for (int i = 0; i < 400; i++) { View.advance(20); v.wheel(-1); }
        check(at() == 0, "not before the start");
        for (int i = 0; i < 400; i++) { View.advance(20); v.wheel(1); }
        check(at() >= LENGTH - NowPlayingScreen.SCRUB_END_MS - 1000 && at() < LENGTH, "a fast turn stops short of the end (" + at() + ")");

        choose(t, FILM);
        v.next(); v.next();
        View.advance(1000);
        check(at() == 60000 && video.count("seek") == 0, "jumps while it opens wait");
        video.opens(LENGTH, 480, 270);
        check(video.count("seek") == 1 && video.positionMs() == 60000, "and are made when it is open");
        choose(t, FILM);
        v.next();
        video.opens(LENGTH, 480, 270);
        check(video.count("seek") == 0, "but not while the button is still being pressed");
        View.advance(MoviePlayback.SETTLE_MS);
        check(video.count("seek") == 1, "only when it rests");
        v.next(); v.next();
        v.back();
        View.advance(1000);
        check(video.count("seek") == 1 && v.film().place(selected()) >= 90000, "left before the jump: no jump, but that place is kept");
    }

    private static void late(Theme t) {
        playing(t);
        int old = video.run;
        v.back(); draw();
        java.util.Map<String, String> before = new java.util.HashMap<String, String>(prefs);
        video.answersLate(old);
        draw();
        check(onList() && gone() && before.equals(prefs), "answers about a movie that is closed change nothing");
        pick(NEXT);
        before = new java.util.HashMap<String, String>(prefs);
        video.answersLate(old);
        draw();
        check(v.top() instanceof MovieScreen && v.film().state() == MoviePlayback.OPENING && before.equals(prefs), "nor while the next one opens");
        video.opens(4 * MINUTE, 480, 270);
        video.answersLate(old);
        check(v.film().state() == MoviePlayback.RUNNING && v.film().playing() && !v.film().pictureOn(), "nor while it plays");
    }

    private static void leaves(Theme t) {
        for (String how : new String[]{ "Menu", "Menu held", "home", "restart" }) {
            Recorder h = playing(t);
            View.advance(43 * MINUTE + 10000);
            Movie m = v.film().movie();
            if (how.equals("Menu")) v.back(); else if (how.equals("Menu held")) v.holdMenu(); else if (how.equals("home")) v.home(); else v.release();
            check(gone() && video.count("close") == 1 && v.film().place(m) == 43 * MINUTE + 10000 && !mark(), how + ": closed once, its place kept");
            check(h.keepOn == "always".equals(v.pref("backlight")), "the screen is what Backlight says again");
            if (how.equals("restart")) {
                ClassicView old = v;
                View.advance(MINUTE);
                check(v == old && video.count("open") == 1, "and no timer of it is left");
            }
        }
        // a player whose power is cut keeps the place of half a minute ago
        playing(t);
        View.advance(10 * MINUTE + 5000);
        String saved = prefs.get(MoviePlayback.PLACES);
        check(saved != null && Integer.parseInt(saved.split(" ")[1]) >= 10 * MINUTE + 5000 - MoviePlayback.KEEP_MS - 1000, "while it plays its place is saved every half minute");
    }

    private static void places(Theme t) {
        playing(t);
        View.advance(29000);
        v.back(); draw();
        check(v.film().place(selected()) == 0, "the first half minute is no place to keep");
        pick(FILM);
        starts();
        View.advance(MINUTE);
        v.back(); draw();
        check(v.film().place(selected()) == MINUTE, "a minute is");
        pick(FILM);
        check(video.from == MINUTE && at() == MINUTE, "it opens there");
        starts();
        v.film().aim(LENGTH);
        View.advance(MoviePlayback.SETTLE_MS);
        v.back(); draw();
        check(v.film().place(selected()) == 0, "the closing titles are not, and the old place goes");

        // more movies than are kept, one after the other
        player(t, false, "sixty");
        open("Movies");
        Recorder h = (Recorder) v.host();
        for (int i = 0; i < 60; i++) {
            list().sel = i;
            v.select();
            h.video.opens(LENGTH, 480, 270);
            View.advance(31000);
            v.back();
        }
        String[] lines = h.prefs.get(MoviePlayback.PLACES).split("\n");
        check(lines.length == 40 && lines[0].startsWith(v.movies().all().get(59).key() + " "), "the last 40 places are kept, the newest first");
        shot("Movies, many left halfway");
    }

    /** The music around a movie. The emulator's player stands in for the Y1's. */
    private static void sounds(Theme t) {
        Library l = music(5);
        PlayerHost h = new PlayerHost(l);
        h.movies = folders("films");
        restart(t, h, l);
        video = h.video;
        prefs = h.prefs;
        Playback pb = v.playback();
        pb.play(l.albums.get(0).songs, 1);
        h.at(60000);
        String song = loaded(h);
        v.settleForPreview();
        int[] plays = transport();
        again(FILM);
        String rested = song.replace("playing", "paused");
        loaded(h, rested, "a movie opens: the song waits at its place");
        check(String.join(" ", video.orders).equals("rest open"), "its player lets go of the file before the movie gets one (" + video.orders + ")");
        check(prefs.get(Session.AT).contains("60000"), "which is saved");
        check(Arrays.equals(plays, transport()), "the mark in the title bar is the movie's: it plays");
        starts();
        v.playPause();
        check(!Arrays.equals(plays, transport()), "and is paused");
        v.playPause();
        v.next(); v.previous(); v.playPause(); v.playPause(); v.next();
        loaded(h, rested, "Next, Previous and Play during a movie do not touch the queue");
        h.end();
        loaded(h, rested, "nor does a song that says it has ended");
        v.stop();
        loaded(h, rested, "nor the Stop key");
        v.hold(); v.next();
        loaded(h, rested, "nor Next in the list of tracks and subtitles");
        v.previous();
        loaded(h, rested, "nor Previous");
        v.back();
        View.advance(MINUTE);
        v.back(); draw();
        loaded(h, rested, "after the movie nothing starts by itself");
        v.playPause();
        loaded(h, song, "Play goes on where the song was");
        again(NEXT);
        video.opens(4 * MINUTE, 480, 270);
        View.advance(4 * MINUTE - 1000);
        video.ends();
        check(onList(), "the next movie ends");
        loaded(h, rested, "a movie that ends starts no music either");
        again(NEXT);
        video.fails(VideoPlayer.DIED);
        v.playPause();
        loaded(h, song, "nor one that fails, and Play is the music's again");
        h.player.stop();
    }

    private static void newLibrary(Theme t) {
        Recorder h = playing(t);
        View.advance(MINUTE);
        Library fresh = music(7), newer = music(9);
        v.setLibrary(fresh);
        v.doneReading();
        check(v.top() instanceof MovieScreen && v.film().playing() && video.count("close") == 0, "new music arrives: the movie goes on");
        check(v.lib() != fresh, "with the lists as they were");
        v.back(); draw();
        check(onList() && v.lib() != fresh, "also on the way back");
        v.setLibrary(newer);
        check(onList() && v.lib() != newer, "newer music waits as well");
        v.back(); v.back(); draw();
        check(v.depth() == 1 && v.lib() == newer && ((ListScreen) v.top()).sel == 1, "on the main menu the last of them is there, with the same row selected");
        press("Music"); press("Songs"); draw();
        check(((ListScreen) v.top()).count() == 9, "and can be opened");
        again(FILM);
        v.setLibrary(fresh);
        v.holdMenu(); draw();
        check(v.depth() == 1 && v.lib() == fresh && gone(), "Menu held: the same at once");
        v.setLibrary(newer);
        check(v.lib() == newer, "with no movie open, new music is taken over at once");
    }

    private static void light(Theme t) {
        Recorder h = fresh(t);
        v.setPref("backlight", "10");
        again(FILM);
        check(h.keepOn && h.brightness == 100, "Backlight 10 Seconds: a movie keeps the screen on");
        starts();
        View.advance(5 * MINUTE);
        check(h.keepOn && h.brightness == 100, "and bright while it plays");
        v.playPause();
        check(!h.keepOn, "paused, it does not");
        View.advance(11000);
        check(h.brightness < 100, "and the screen dims");
        v.playPause();
        check(h.keepOn && h.brightness == 100, "Play: bright again");
        View.advance(MINUTE);
        check(h.brightness == 100, "and it stays so");
        View.advance(LENGTH - 1000 - at());
        video.ends();
        check(gone() && !h.keepOn, "after the end Backlight counts again");
        View.advance(11000);
        check(h.brightness < 100, "with its dimming");
    }

    private static void sleeps(Theme t) {
        playing(t);
        int place = 10 * MINUTE + 5000;                  // not a time at which it is saved anyway
        View.advance(place);
        v.paused();
        check(video.path == null && v.film().state() == MoviePlayback.PARKED && v.film().place(v.film().movie()) == place && !mark(), "the screen goes off: the player is freed, the place kept");
        v.playPause(); v.next(); v.previous();
        View.advance(MINUTE);
        check(video.count("open") == 1 && at() == place, "the buttons do nothing then");
        v.resumed(); draw();
        check(v.top() instanceof MovieScreen && !v.top().seeThrough(), "the screen is back: the movie waits, on black");
        shot("Film, after the screen was off");
        v.next();
        View.advance(1000);
        check(at() == place + 30000 && video.count("open") == 1, "it can be moved there");
        v.playPause(); draw();
        check(video.count("open") == 2 && video.from == place + 30000 && v.film().playing(), "Play opens it again at that place");
        starts();
        check(v.hole(), "and it plays");
        v.paused();
        v.release();
        check(gone(), "off for good: nothing is left open");

        choose(t, FILM);
        v.paused();
        View.advance(MINUTE);
        check(v.film().state() == MoviePlayback.PARKED && video.path == null, "the screen goes off while one opens: no failure comes of it");
        v.resumed();
        v.back();
        check(onList(), "and Menu leaves it");
    }

    /** Pictures of any shape: inside the screen, centred, nothing white beside them. */
    private static void shapes(Theme t) {
        int[][] sizes = {{480, 270}, {480, 200}, {480, 360}, {720, 576}, {270, 480}, {1280, 536}, {2000, 2}, {2, 2000}, {481, 271}, {0, 0}};
        for (int[] s : sizes) {
            int[] p = MoviePlayback.fit(s[0], s[1], false);
            boolean in = p[0] >= 0 && p[1] >= 0 && p[2] <= ClassicView.REF_W && p[3] <= ClassicView.REF_H && p[2] > p[0] && p[3] > p[1];
            boolean mid = Math.abs(p[0] - (ClassicView.REF_W - p[2])) <= 1 && Math.abs(p[1] - (ClassicView.REF_H - p[3])) <= 1;
            check(in && mid && (p[2] - p[0] == ClassicView.REF_W || p[3] - p[1] == ClassicView.REF_H), "a picture of " + s[0] + " x " + s[1] + " goes to " + Arrays.toString(p));
            choose(t, FILM);
            video.opens(LENGTH, s[0], s[1]);
            video.shows();
            v.settleForPreview();
            View.advance(4000);
            int[] at = s[0] == 0 ? MoviePlayback.fit(480, 270, false) : p;       // no size told: the header's stays
            check(Arrays.equals(at, video.place), "the player is told so");
            frame(at, "with " + s[0] + " x " + s[1]);
            v.select(); draw();
            if (s[0] == 270 || s[1] == 360 || s[1] == 536) shot("Film, a picture of " + s[0] + " x " + s[1]);
        }
        // while a screen slides there is no hole: the picture cannot slide along
        choose(t, FILM);
        video.opens(LENGTH, 480, 270);
        video.shows();
        check(v.film().pictureOn() && !v.hole(), "a picture that comes while the screen slides in waits for it");
        View.advance(1000); draw();
        check(v.hole(), "and shows when it is there");
        playing(t);
        v.back();
        check(!v.hole(), "sliding away: the whole view is drawn");
        int[] px = pixels();
        check(px[180 * ClassicView.REF_W + ClassicView.REF_W - 1] == Theme.FILM_BG, "with black where the movie was");
    }

    /** The strip is Now Playing's bottom row, and no screen but the movie's lets anything behind it show. */
    private static void samePixels(Theme t) {
        Library l = music(3);
        PlayerHost h = new PlayerHost(l);
        h.movies = folders("films");
        restart(t, h, l);
        video = h.video;
        Playback pb = v.playback();
        pb.play(l.albums.get(0).songs, 0);
        h.at(50000);
        v.playPause();
        v.push(new NowPlayingScreen(v));
        v.settleForPreview();
        int[] song = strip(332), songVolume;
        v.wheel(-1);
        songVolume = strip(332);
        again(NEXT);
        video.opens(200000, 480, 270);
        video.shows();
        v.settleForPreview();
        v.film().aim(50000);
        View.advance(MoviePlayback.SETTLE_MS);
        v.playPause();
        check(at() == 50000 && Arrays.equals(song, strip(336)), "the strip over a movie is the row of Now Playing");
        v.wheel(-1); v.wheel(1);
        check(Arrays.equals(songVolume, strip(336)), "and so is its volume");
        v.home();
        for (String id : new String[]{ "main", "boot", "album-flow", "now-playing", "radio-tuner", "stations", "settings" }) {
            v.showForPreview(id);
            java.awt.Graphics2D g = img.createGraphics();
            g.setColor(java.awt.Color.RED); g.fillRect(0, 0, img.getWidth(), img.getHeight());
            int[] a = pixels();
            g.setColor(java.awt.Color.GREEN); g.fillRect(0, 0, img.getWidth(), img.getHeight());
            check(Arrays.equals(a, pixels()), id + " covers the whole view without a background");
            g.dispose();
        }
        h.player.stop();
    }

    /** The 32 rows of pixels around cy. */
    private static int[] strip(int cy) {
        draw();
        return img.getRGB(0, cy - 16, ClassicView.REF_W, 32, null, 0, ClassicView.REF_W);
    }
}
