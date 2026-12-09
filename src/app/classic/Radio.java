package app.classic;

import java.util.Set;
import java.util.TreeSet;

/**
 * FM state: the station list, the tuned frequency, the stations hidden from the list.
 * Demo until the FM chip is driven: the list is example data for Paris (from memory, unverified); no sound.
 * Tuned frequency and hidden stations are saved (prefs radio.tuned, radio.hidden). Frequencies are tenths of MHz.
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
    private int tuned = 1051;

    Radio(ClassicView v) { this.v = v; }

    /** Reads the saved state. The view calls it at start and after Reset Settings. */
    void load() {
        tuned = Math.max(MIN, Math.min(MAX, v.intPref("radio.tuned", 1051)));
        hidden.clear();
        for (String f : v.pref("radio.hidden").split(",")) {
            try { hidden.add(Integer.parseInt(f.trim())); } catch (NumberFormatException ignored) { }
        }
    }

    int tuned() { return tuned; }

    void tune(int tenths) {
        int f = Math.max(MIN, Math.min(MAX, tenths));
        if (f == tuned) return;
        tuned = f;
        v.setPref("radio.tuned", String.valueOf(f));
    }

    boolean isHidden(int f) { return hidden.contains(f); }
    int hiddenCount() { return hidden.size(); }

    void hide(int f) { if (hidden.add(f)) save(); }
    void show(int f) { if (hidden.remove(f)) save(); }
    void showAll() { if (!hidden.isEmpty()) { hidden.clear(); save(); } }

    private void save() {
        StringBuilder b = new StringBuilder();
        for (int f : hidden) { if (b.length() > 0) b.append(','); b.append(f); }
        v.setPref("radio.hidden", b.toString());
    }

    /** Name of the station on that frequency, or null. */
    static String stationAt(int f) {
        for (int i = 0; i < FREQ.length; i++) if (FREQ[i] == f) return STATION[i];
        return null;
    }

    /** "105.1" */
    static String freq(int tenths) { return (tenths / 10) + "." + (tenths % 10); }
}
