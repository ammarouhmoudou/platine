package app.classic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The crawler's VideoPlayer: plays nothing, writes down every order, and does what the check tells it to, when it tells
 * it to. Time is the view's clock.
 */
final class FakeVideo implements VideoPlayer {
    final List<String> orders = new ArrayList<String>();     // "open", "play", "pause", "seek 5000", "close"
    String path;                                 // of the open movie, null = none
    int run, from, audio;                        // its number, where it had to start, and with which audio track
    boolean stubborn;                            // this player cannot change the audio track
    int[] place;                                 // of the picture
    float volume = -1;
    String mark;                                 // what was on the disk (MoviePlayback.TRYING) when it was given the movie

    private final Map<String, String> disk;
    private Listener listener;
    private boolean want, ready, frozen;
    private int at, first;
    private long since;

    /** disk = the settings of the host. */
    FakeVideo(Map<String, String> disk) { this.disk = disk; }

    // ---- VideoPlayer ----

    public void setListener(Listener l) { listener = l; }

    public int open(Movie m, int startMs, int audio) {
        if (this.path != null) throw new IllegalStateException("two movies at once");
        orders.add("open");
        mark = disk.get(MoviePlayback.TRYING);
        path = m.file.getPath();
        this.audio = audio;
        first = Movies.first(m.info);
        from = at = startMs;
        want = true;
        ready = frozen = false;
        return ++run;
    }

    public void play() { order("play"); stand(); want = true; }
    public void pause() { order("pause"); stand(); want = false; }
    public void seekTo(int ms) { order("seek " + ms); at = ms; since = ClassicView.now(); }
    public int positionMs() { return at + (want && ready && !frozen ? (int) (ClassicView.now() - since) : 0); }
    public boolean isPlaying() { return path != null && want; }
    public void setVolume(float v01) { volume = v01; }
    public void place(int left, int top, int right, int bottom) { place = new int[]{ left, top, right, bottom }; }

    public void close() {
        order("close");
        stand();
        path = null;
        ready = false;
    }

    private void order(String what) {
        if (path == null) throw new IllegalStateException(what + " without a movie");
        orders.add(what);
    }

    private void stand() { at = positionMs(); since = ClassicView.now(); }

    // ---- what the check lets it do ----

    /** The movie is open: its real length and picture. */
    void opens(int lengthMs, int width, int height) {
        ready = true;
        since = ClassicView.now();
        listener.opened(run, lengthMs, width, height, stubborn ? first : audio);
    }
    /** Its first picture is there. */
    void shows() { listener.picture(run); }
    /** It stands still although it should play, as a decoder that hangs does. */
    void freezes() { stand(); frozen = true; }
    /** Its process is gone, which it does not say yet: it says 0 when it is asked for the place, as Android 4.2 does. */
    void forgets() { freezes(); at = 0; }
    /** Says that the movie has ended, wherever it is. */
    void ends() { listener.ended(run); }
    void fails(int reason) { listener.failed(run, reason); }
    /** Headphones pulled out. */
    void stands() { stand(); want = false; listener.changed(run); }

    /** Every answer there is, about a movie of before. */
    void answersLate(int run) {
        listener.opened(run, 1000, 100, 100, 0);
        listener.picture(run);
        listener.changed(run);
        listener.ended(run);
        listener.failed(run, DIED);
    }

    int count(String order) {
        int n = 0;
        for (String o : orders) if (o.startsWith(order)) n++;
        return n;
    }
}
