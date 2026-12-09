package app.classic;

/** One audio backend. Every call comes from the UI thread. */
interface Player {
    /** Replaces what is loaded; starts at 0, playing if autoplay. */
    void load(Library.Song s, boolean autoplay);
    void play();
    void pause();
    void seekTo(int ms);
    int positionMs();
    /** 0 while unknown: Playback then falls back to the song's tagged length. */
    int durationMs();
    boolean isPlaying();
    void setVolume(float v01);
    float volume();
    /** r is called on the UI thread when a song ends by itself. */
    void setOnCompletion(Runnable r);
    void release();
}
