package app.classic;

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

    /** Device: window brightness; emulator: dim the screen in the page. */
    void setBrightness(int percent);
    void setKeepScreenOn(boolean on);

    /** Wheel tick sound; called only when pref clicker = on. */
    void click();
}
