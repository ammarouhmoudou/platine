package com.mediatek.FMRadio;

/**
 * The FM chip of a MediaTek player, through the library its firmware brings along (/system/lib/libfmjni.so).
 * Device only. The library looks for a class with exactly this name and hands it every method below: one that is
 * missing here keeps the whole library from loading, so the ones Platine does not call are listed too.
 * Frequencies are in MHz going in, tenths of MHz coming out of a scan. Every call can block: never on the UI thread.
 */
public final class FMRadioNative {
    static { System.loadLibrary("fmjni"); }

    private FMRadioNative() { }

    // ---- what AndroidTuner calls ----
    public static native boolean opendev();
    public static native boolean closedev();
    public static native boolean powerup(float mhz);
    public static native boolean powerdown(int type);        // 0 = the receiver
    public static native boolean tune(float mhz);
    public static native int setmute(boolean mute);
    public static native short[] autoscan();                 // the whole band; answers only when it is through
    public static native boolean stopscan();                 // from another thread: makes autoscan() come back early
    public static native int switchAntenna(int antenna);     // 0 = the headphone cable, 1 = the short one inside

    // ---- only listed for the library ----
    public static native float seek(float mhz, boolean up);
    public static native int seeknew(int a, int b, int c, int d, int e, int f);
    public static native short[] scannew(int a, int b, int c);
    public static native boolean tunenew(int a, int b, int c, int d);
    public static native int rdsset(boolean on);
    public static native short readrds();
    public static native byte[] getPS();
    public static native byte[] getLRText();
    public static native short getPI();
    public static native byte getPTY();
    public static native short[] getAFList();
    public static native short activeAF();
    public static native short activeTA();
    public static native short deactiveTA();
    public static native int isRDSsupport();
    public static native int isFMPoweredUp();
    public static native int getchipid();
    public static native int[] getHardwareVersion();
    public static native int readRssi();
    public static native short readCapArray();
    public static native short readRdsBler();
    public static native boolean stereoMono();
    public static native boolean setStereoMono(boolean mono);
    public static native boolean setFMViaBTController(boolean on);
}
