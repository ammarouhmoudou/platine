package app.classic;

/**
 * What plays a movie, the counterpart of Player. One movie at a time. Every call comes from the UI thread and returns at
 * once; every answer arrives on that thread too, and always later: never from inside a call.
 */
interface VideoPlayer {
    int REFUSED = 1;                     // the file, or the player gave up on it
    int DIED = 2;                        // the system's media process went down with it
    int LOST = 3;                        // it hung too often: only a restart helps
    int BUSY = 4;                        // another app holds the sound

    /** run = the movie the answer is about, as open() named it: one that is late can be told from the current one. */
    interface Listener {
        /**
         * Ready, and playing unless it was paused meanwhile. 0 = not known. audio = the track that is heard: the one that
         * was asked for, or Movies.first() when the player could not change to it.
         */
        void opened(int run, int lengthMs, int width, int height, int audio);
        /** The first picture is on the screen. */
        void picture(int run);
        /** Headphones pulled out, or another app took the sound: it is paused, and stays so until play(). */
        void changed(int run);
        void ended(int run);
        /** It is over, for one of the reasons above. close() still has to be called. */
        void failed(int run, int reason);
    }

    void setListener(Listener l);
    /** Opens a movie at a place in it, and plays. audio = number among the tracks of its header. Never returns 0. */
    int open(Movie m, int startMs, int audio);
    void play();
    void pause();
    void seekTo(int ms);
    /** As last heard: never a call into the system. */
    int positionMs();
    /** What was asked for, as in Player. */
    boolean isPlaying();
    void setVolume(float v01);
    /** Where the picture goes, in board pixels. */
    void place(int left, int top, int right, int bottom);
    /** Stops and frees everything, without waiting for it. */
    void close();
}
