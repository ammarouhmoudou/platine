package app.classic;

import android.graphics.Canvas;

/**
 * One screen of the launcher. ClassicView keeps them on a stack, routes the buttons to the top one and draws it.
 * Everything is drawn in board pixels (480x360) with the view's kit: v.type, v.fill, v.text, v.cover ...
 */
abstract class Screen {
    final ClassicView v;
    final String title;

    Screen(ClassicView v, String title) { this.v = v; this.title = title; }

    /** Shorthand for v.th(): the colours of the current look. */
    final Theme th() { return v.th(); }

    /** false = full-screen (boot, lock, game): no title bar is drawn over the top 34 px. */
    boolean titleBar() { return true; }

    /** A movie shows behind this screen: the view fills nothing, and draw() leaves the picture's place empty. */
    boolean seeThrough() { return false; }

    /** The wheel turned one detent: d = -1 (counter-clockwise, up) or +1. */
    void wheel(int d) { }

    /** Centre released: return a screen to push, or null. */
    Screen open() { return null; }

    /** Centre held 1/2 s. */
    void hold() { }

    /**
     * Menu pressed: return true if the screen used it; false lets the view go back one screen.
     * Menu held asks here too: true keeps the screen on top, false lets the view go to the main menu.
     */
    boolean back() { return false; }

    /** Transport buttons: return true if the screen used the press; false lets the global transport act. */
    boolean playPause() { return false; }
    boolean next() { return false; }
    boolean previous() { return false; }

    /** The Stop and volume keys of a headset or a remote: the same answer. d = -1 or +1. */
    boolean stopKey() { return false; }
    boolean volumeKey(int d) { return false; }

    /** Became / stopped being the top screen. */
    void onShow() { }
    void onHide() { }

    /**
     * > 0: the view redraws this screen every tickMs while it is on top. 0 = static.
     * Asked again after every input and after every draw.
     */
    int tickMs() { return 0; }

    /** Where the selected row ends, in board pixels from the top; 0 = no row is selected. The toast keeps clear of it. */
    float selectedBottom() { return 0; }

    /** The body, in board pixels. The view draws the title bar over the top 34 px afterwards (when titleBar()). */
    abstract void draw(Canvas c);
}
