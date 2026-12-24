package app.classic;

/**
 * The look of the launcher. Noir and Blanc are one system with two polarities: the layout, the type,
 * the line weights and the selection style are shared, only the four palette colours change.
 *
 * This file is the source of truth for both looks.
 * Every size is in board pixels at the Y1's real 480x360.
 *
 * TN panel rules: flat colours only (no soft gradients, they band), no thin grey-on-grey text,
 * no blur. Everything here is a solid fill, a 1-4 px line, or type.
 */
final class Theme {

    final String name;
    /** Background, foreground (text, selection bar, marks), secondary text, hairlines. */
    final int bg, fg, dim, hair;

    private Theme(String name, int bg, int fg, int dim, int hair) {
        this.name = name; this.bg = bg; this.fg = fg; this.dim = dim; this.hair = hair;
    }

    static final Theme NOIR  = new Theme("Noir",  0xFF000000, 0xFFEDEDED, 0xFFA8A8A8, 0xFF3A3A3A);
    static final Theme BLANC = new Theme("Blanc", 0xFFF4F4F2, 0xFF0A0A0A, 0xFF5A5A5A, 0xFFC8C8C6);
    static final Theme[] ALL = { NOIR, BLANC };
    /** First launch, and the fallback for an unknown saved name. */
    static final Theme DEFAULT = BLANC;

    static Theme byName(String n) {
        for (Theme t : ALL) if (t.name.equals(n)) return t;
        return DEFAULT;
    }

    Theme next() { return this == NOIR ? BLANC : NOIR; }

    // ---- selection style: one inverted bar, the only "fill" in the interface ----
    int selFill() { return fg; }
    int selText() { return bg; }

    // ---- around a movie, the same in both looks: a white edge would outshine the picture ----
    static final int FILM_BG = 0xFF000000, FILM_FG = 0xFFFFFFFF;

    // ---- layout (shared) ----
    static final float TITLE_H = 34;       // title bar
    static final float ROW_H = 40;         // list row
    static final float PAD_L = 16, PAD_R = 14;
    static final float SPLIT_X = 240;      // list width on split menus
    static final float LETTER_BOX = 104;   // the letter shown over a list that scrolls fast: a square, centred on the rows
    static final float LETTER_EDGE = 4;    // background kept clear around it, so it never touches the selection bar

    // ---- type (shared). Weights map to what Android 4.2 ships: Roboto Light, Regular, Bold (no Medium). ----
    static final int LIGHT = 0, REGULAR = 1, STRONG = 2;
    static final float CAPS_TRACK = 1.1f;  // letter-spacing on small uppercase labels
    static final float T_CAPS = 14;        // title bar, "3 of 12", "MHz"
    static final float T_ROW = 22;         // list rows
    static final float T_SMALL = 15;       // clock, footers, hints, captions
    static final float T_META = 18;        // artist / album lines
    static final float T_TITLE = 25;       // song title on Now Playing
    static final float T_FREQ = 94;        // tuner frequency
    static final float T_LETTER = 68;      // the letter in its box
    static final float FREQ_TRACK = -4;

    // ---- line weights (shared) ----
    static final float HAIR = 1;           // dividers, pane edge, footer rule
    static final float CHEVRON = 2;
    static final float RING = 3;           // boot mark
    static final float BAR = 4;            // progress bar
    static final float KNOB = 3;           // progress knob, tuner needle
    static final float BATTERY = 1.5f;
}
