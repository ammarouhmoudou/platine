package app.classic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The radio: which stations there are, which of them are hidden, the tuned frequency, and whether it plays.
 * The sound is the host's Tuner. Without one (the emulator, a player with no FM chip) all of this is a silent demo.
 *
 * Until the first scan the list is the one below, for Paris, written from memory. A scan puts what it heard in its place.
 * Saved in the prefs radio.tuned, radio.found and radio.hidden. Frequencies are tenths of MHz.
 */
final class Radio {
    static final int MIN = 875, MAX = 1080;
    static final int[] FREQ = {878, 890, 899, 904, 909, 917, 935, 960, 964, 974, 982, 990, 1003, 1007,
            1011, 1015, 1019, 1023, 1031, 1035, 1039, 1043, 1047, 1051, 1055, 1059, 1067, 1071};
    static final String[] STATION = {"France Inter", "RFI", "TSF Jazz", "Nostalgie", "Chante France",
            "France Musique", "France Culture", "Skyrock", "BFM Business", "Rire & Chansons", "Radio FG", "Latina",
            "NRJ", "Radio Notre Dame", "Radio Classique", "Radio Nova", "Fun Radio", "Oui FM", "RMC", "Europe 2",
            "RFM", "RTL", "Europe 1", "FIP", "franceinfo", "RTL2", "Beur FM", "ici Paris"};

    private final ClassicView v;
    private final Set<Integer> hidden = new TreeSet<Integer>();
    private int[] found = {};                    // by the last scan, low to high; empty = never scanned
    private boolean named;                       // the names below fit what the scan found
    private int tuned = 1051;
    private boolean active;                      // the last thing that was played: the transport buttons are the radio's
    private int scan;                            // counts scans: the answer to an older one, or a cancelled one, is dropped

    Radio(ClassicView v) { this.v = v; }

    /** Reads the saved state. The view calls it at start and after Reset Settings. */
    void load() {
        tuned = Math.max(MIN, Math.min(MAX, v.intPref("radio.tuned", 1051)));
        hidden.clear();
        for (int f : numbers(v.pref("radio.hidden"))) hidden.add(f);
        found(numbers(v.pref("radio.found")));
        if (on()) v.hostTuner().play(tuned);
    }

    private static int[] numbers(String list) {
        Set<Integer> all = new TreeSet<Integer>();
        for (String f : list.split(",")) {
            try {
                int n = Integer.parseInt(f.trim());
                if (n >= MIN && n <= MAX) all.add(n);
            } catch (NumberFormatException ignored) { }
        }
        int[] a = new int[all.size()];
        int i = 0;
        for (int n : all) a[i++] = n;
        return a;
    }

    /** The names are those of Paris. Where most of what is heard is on other frequencies, they would be wrong: none then. */
    private void found(int[] list) {
        found = list;
        int known = 0;
        for (int f : list) if (inParis(f) != null) known++;
        named = list.length == 0 || known * 2 >= list.length;
    }

    // ---- the stations ----

    boolean scanned() { return found.length > 0; }
    /** Every station, hidden ones too, low to high. */
    int[] stations() { return scanned() ? found : FREQ; }

    /** The stations that are not hidden. */
    List<Integer> shown() {
        List<Integer> list = new ArrayList<Integer>();
        for (int f : stations()) if (!hidden.contains(f)) list.add(f);
        return list;
    }

    /** Name of the station on that frequency, or null. */
    String stationAt(int f) { return named ? inParis(f) : null; }

    private static String inParis(int f) {
        int i = Arrays.binarySearch(FREQ, f);
        return i < 0 ? null : STATION[i];
    }

    // ---- tuning ----

    int tuned() { return tuned; }

    void tune(int tenths) {
        int f = Math.max(MIN, Math.min(MAX, tenths));
        if (f == tuned) return;
        tuned = f;
        v.setPref("radio.tuned", String.valueOf(f));
        if (on()) v.hostTuner().play(f);
    }

    /** Next and Previous: over to the next station up or down that is not hidden, round the ends. */
    void step(int d) {
        List<Integer> list = shown();
        if (list.isEmpty()) return;
        int to = d > 0 ? list.get(0) : list.get(list.size() - 1);
        if (d > 0) { for (int i = list.size() - 1; i >= 0; i--) if (list.get(i) > tuned) to = list.get(i); }
        else for (int f : list) if (f < tuned) to = f;
        tune(to);
    }

    // ---- sound ----

    /** false = a demo: there is nothing here that can receive. */
    boolean real() { return v.hostTuner() != null; }
    boolean on() { return real() && v.hostTuner().playing(); }
    boolean active() { return active; }

    /** On, at the tuned frequency. The music stops and keeps its place, as for a movie. */
    void play() {
        if (!real()) return;
        v.playback().rest();
        active = true;
        applyVolume();
        v.hostTuner().play(tuned);
    }

    void toggle() { if (on()) v.hostTuner().stop(); else play(); }

    /** Something else is played now. */
    void leave() {
        if (real()) v.hostTuner().stop();        // also when it is only silenced for a moment, or it would come back later
        active = false;
    }

    void applyVolume() { if (real()) v.hostTuner().setVolume(v.playback().volumePercent() / 100f); }

    // ---- the scan ----

    /** Listens through the band. `then` runs when it is over, with the number of stations heard; -1 = it could not be done. */
    void scan(final Then then) {
        final int mine = ++scan;
        v.playback().rest();                     // the chip and the music do not share the headphones
        v.hostTuner().scan(new Tuner.Found() {
            public void stations(int[] tenths) {
                if (mine != scan) return;
                StringBuilder b = new StringBuilder();
                if (tenths != null) for (int f : tenths) { if (b.length() > 0) b.append(','); b.append(f); }
                int[] list = numbers(b.toString());
                if (list.length > 0) {           // nothing heard: the stations of the last scan stay
                    found(list);
                    v.setPref("radio.found", text(list));
                }
                then.over(tenths == null ? -1 : list.length);
            }
        });
    }

    interface Then { void over(int stations); }

    void stopScan() {
        scan++;
        if (real()) v.hostTuner().stopScan();
    }

    // ---- hidden stations ----

    boolean isHidden(int f) { return hidden.contains(f); }
    /** How many of the stations in the list are hidden; one that was hidden before a scan may not be in it now. */
    int hiddenCount() { return stations().length - shown().size(); }

    void hide(int f) { if (hidden.add(f)) save(); }
    void show(int f) { if (hidden.remove(f)) save(); }
    void showAll() { if (!hidden.isEmpty()) { hidden.clear(); save(); } }

    private void save() {
        int[] list = new int[hidden.size()];
        int i = 0;
        for (int f : hidden) list[i++] = f;
        v.setPref("radio.hidden", text(list));
    }

    private static String text(int[] list) {
        StringBuilder b = new StringBuilder();
        for (int f : list) { if (b.length() > 0) b.append(','); b.append(f); }
        return b.toString();
    }

    /** "105.1" */
    static String freq(int tenths) { return (tenths / 10) + "." + (tenths % 10); }
}
