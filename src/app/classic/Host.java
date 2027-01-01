package app.classic;

import java.io.File;

/**
 * What the view needs from the machine it runs on: the Activity on the Y1, EmulatorMain on the PC.
 * ClassicView also works with no host (PNG preview): prefs then live in memory and nothing else happens.
 */
interface Host {
    String getPref(String key, String def);
    void putPref(String key, String value);
    void clearPrefs();

    /** The audio backend, or null to use SilentPlayer. The host owns it: the view pauses it, never releases it. */
    Player player();

    /** What plays movies, or null when nothing here can. The host owns it, as it does the Player. */
    VideoPlayer video();

    /** The FM receiver, or null when there is none here: the Radio screens are then a demo. The host owns it too. */
    Tuner tuner();

    /** Device: window brightness; emulator: dim the screen in the page. */
    void setBrightness(int percent);
    void setKeepScreenOn(boolean on);

    /** Wheel tick sound; called only when pref clicker = on. */
    void click();

    /**
     * The folders that hold movies (none = no such folder); null = the storage is not ready.
     * This reads the storage, so it is only called inside background().
     */
    File[] movieFolders();

    /** Runs work away from the UI thread, then `then` on it, unless the interface is gone by then. */
    void background(Runnable work, Runnable then);
}
