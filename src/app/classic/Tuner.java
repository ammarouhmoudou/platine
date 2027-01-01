package app.classic;

/** An FM receiver that can be heard. Every call comes from the UI thread, and none of them waits for the chip. */
interface Tuner {
    /** On, at this frequency (tenths of MHz); when it is already on, over to it. */
    void play(int tenths);
    void stop();
    /** What was asked for, as with Player: true from play() on, until stop(), a failure or another app's sound. */
    boolean playing();
    /** The last play() did not get the chip or the sound going. */
    boolean failed();
    /** Headphones are plugged in: their cable is the antenna. */
    boolean cable();
    void setVolume(float v01);
    /** Listens through the whole band, muted. When it was playing it goes on playing afterwards. */
    void scan(Found found);
    void stopScan();
    /** r is called on the UI thread when the radio stopped or started by itself, or the headphones came or went. */
    void setOnChange(Runnable r);
    void release();

    interface Found {
        /** On the UI thread. Tenths of MHz; null = the scan could not be done, or was stopped. */
        void stations(int[] tenths);
    }
}
