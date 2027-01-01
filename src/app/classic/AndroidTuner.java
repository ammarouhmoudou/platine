package app.classic;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import com.mediatek.FMRadio.FMRadioNative;

import java.io.File;
import java.io.IOException;

/**
 * The Y1's FM receiver. Device only.
 *
 * Two things have to run. The chip is driven through FMRadioNative: open, power up at a frequency, tune, mute. Its sound
 * then comes out of a MediaPlayer that is given MediaTek's own address for the receiver in place of a file, on
 * MediaTek's own audio stream. /dev/fm belongs to the group media, which ACCESS_MTK_MMHW in the manifest gives.
 *
 * The chip can take half a second, a scan many seconds, so all of it happens on a thread of its own. What is wanted is
 * kept here on the UI thread; the thread looks at it when it gets there, so of a fast turn of the wheel it only
 * tunes to where the wheel is by then. The chip is off and closed whenever the radio is not on.
 */
final class AndroidTuner implements Tuner {

    private static final String TAG = "Classic";
    private static final String DEVICE = "/dev/fm";
    private static final String SOUND = "MEDIATEK://MEDIAPLAYER_PLAYERTYPE_FM";
    private static final int CABLE = 0, SHORT = 1;       // for switchAntenna()

    private final Context ctx;
    private final AudioManager am;
    private final int stream = stream();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("radio");
    private final Handler worker;
    private final PowerManager.WakeLock lock;            // the sound stops when the CPU sleeps

    // UI thread writes, the worker reads
    private volatile boolean wanted;
    private volatile int freq;
    private volatile int asked;                          // counts play() and stop(): a failure of an older order is dropped
    private volatile boolean cable;
    private volatile int scan;                           // the number of the scan that is wanted; a cancelled one has an older one

    // UI thread
    private int scans;                                   // asked for and not answered yet, cancelled ones too
    private boolean failed, focus, resumeOnGain, released;
    private Runnable changed;

    // worker thread
    private boolean up;
    private int at;                                      // the frequency the chip is on
    private MediaPlayer sound;

    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(final int change) {
            ui.post(new Runnable() { public void run() { focusChanged(change); } });
        }
    };

    private final BroadcastReceiver plug = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (released) return;
            boolean in = AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction()) ? false : i.getIntExtra("state", 0) != 0;
            if (in == cable) return;
            cable = in;
            // pulled out, the radio stops as the music does; plugged in, the cable takes over from the short antenna
            if (!in) { resumeOnGain = false; stop(); }
            else if (wanted) worker.post(new Runnable() { public void run() { antenna(); } });
            notifyChanged();
        }
    };

    /** Does this player have the chip at all? */
    static boolean present() { return new File(DEVICE).exists(); }

    /** MediaTek adds a stream for the radio to Android's own; its number is not in the public API. */
    private static int stream() {
        try {
            return AudioManager.class.getDeclaredField("STREAM_FM").getInt(null);
        } catch (Exception e) {
            return AudioManager.STREAM_MUSIC;
        }
    }

    AndroidTuner(Context context) {
        ctx = context.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        lock = ((PowerManager) ctx.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "classic-radio");
        lock.setReferenceCounted(false);
        thread.start();
        worker = new Handler(thread.getLooper());
        cable = am.isWiredHeadsetOn();
        IntentFilter f = new IntentFilter(Intent.ACTION_HEADSET_PLUG);
        f.addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        ctx.registerReceiver(plug, f);
    }

    // ---- Tuner ----

    public void play(int tenths) {
        if (released) return;
        freq = tenths;
        resumeOnGain = false;
        if (!wanted) {
            asked++;
            failed = !requestFocus();
            if (failed) return;
            wanted = true;
        }
        apply();
    }

    public void stop() {
        resumeOnGain = false;
        silence();
        focus = false;
        am.abandonAudioFocus(focusListener);                 // also after a short loss, when it would still come back
    }

    private void silence() {
        if (!wanted) return;
        wanted = false;
        asked++;
        apply();
    }

    public boolean playing() { return wanted; }
    public boolean failed() { return failed; }
    public boolean cable() { return cable; }

    public void setVolume(float v01) {
        if (released) return;
        try {
            int step = (int) Math.ceil(Math.max(0f, Math.min(1f, v01)) * am.getStreamMaxVolume(stream) - 0.001f);
            if (am.getStreamVolume(stream) != step) am.setStreamVolume(stream, step, 0);
        } catch (RuntimeException e) {
            Log.w(TAG, "radio volume: " + e);
        }
    }

    public void scan(final Found found) {
        if (released) return;
        final int mine = ++scan;
        scans++;
        worker.post(new Runnable() {
            public void run() {
                final int[] list = band(mine);
                ui.post(new Runnable() {
                    public void run() {
                        scans--;
                        if (!released) found.stations(list);
                    }
                });
            }
        });
    }

    /** The worker sits inside autoscan(), so this has to come from somewhere else. */
    public void stopScan() {
        scan++;
        if (scans == 0) return;
        new Thread(new Runnable() {
            public void run() {
                try { FMRadioNative.stopscan(); } catch (LinkageError e) { /* then there is no scan either */ }
            }
        }, "radio-stop-scan").start();
    }

    public void setOnChange(Runnable r) { changed = r; }

    public void release() {
        if (released) return;
        stopScan();
        stop();
        released = true;
        changed = null;
        try { ctx.unregisterReceiver(plug); } catch (RuntimeException e) { /* was not registered */ }
        ui.removeCallbacksAndMessages(null);
        worker.post(new Runnable() { public void run() { down(); thread.quit(); } });
    }

    // ---- the worker ----

    private final Runnable apply = new Runnable() {
        public void run() {
            final int order = asked;
            int to = freq;
            if (!wanted) { down(); return; }
            boolean ok;
            try {
                ok = up || start(to);
                if (ok && at != to) { at = to; retune(); }
            } catch (LinkageError e) {                       // no such library on this firmware, or another version of it
                Log.w(TAG, "radio: " + e);
                ok = false;
            }
            if (!ok) report(order);
        }
    };

    private void apply() {
        worker.removeCallbacks(apply);
        worker.post(apply);
    }

    /** Chip, then sound; muted until both run, or the first moment is a loud hiss. */
    private boolean start(int to) {
        if (!power(to)) return false;
        try {
            sound = new MediaPlayer();
            sound.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK);
            sound.setOnErrorListener(broken);
            sound.setDataSource(SOUND);
            sound.setAudioStreamType(stream);
            sound.prepare();
            sound.start();
        } catch (IOException e) {
            Log.w(TAG, "radio sound: " + e);
            down();
            return false;
        } catch (RuntimeException e) {
            Log.w(TAG, "radio sound: " + e);
            down();
            return false;
        }
        if (!cable) antenna();
        mute(false);
        return true;
    }

    private boolean power(int to) {
        if (!FMRadioNative.opendev()) { Log.w(TAG, "radio: " + DEVICE + " does not open"); return false; }
        lock.acquire();                                      // for a scan too: asleep, the chip would stay on and never finish
        if (!FMRadioNative.powerup(to / 10f)) {
            Log.w(TAG, "radio: no power up");
            FMRadioNative.closedev();
            lock.release();
            return false;
        }
        up = true;
        at = to;
        mute(true);
        return true;
    }

    private void antenna() {
        if (!up) return;
        FMRadioNative.switchAntenna(cable ? CABLE : SHORT);  // a player without the short one says no: then it only hisses
        FMRadioNative.tune(at / 10f);
    }

    /** Over to `at`, and to be heard there: the player's own radio ends every tune this way too. */
    private void retune() {
        FMRadioNative.tune(at / 10f);
        mute(false);
    }

    /** Everything off, whatever was on. */
    private void down() {
        if (up) mute(true);
        if (sound != null) {
            quiet();
            sound.release();
            sound = null;
        }
        if (up) {
            FMRadioNative.powerdown(0);
            FMRadioNative.closedev();
            up = false;
        }
        if (lock.isHeld()) lock.release();
    }

    private int[] band(int mine) {
        if (mine != scan) return null;                       // cancelled while it waited its turn
        boolean was = up;
        try {
            if (!up) {
                if (!power(freq > 0 ? freq : Radio.MIN)) return null;
                if (!cable) antenna();
            } else {
                mute(true);
                quiet();                                     // the player's own radio scans with its sound off, not only muted
            }
            short[] s = mine != scan ? null : FMRadioNative.autoscan();
            if (!was || !wanted) {
                down();                                      // also when it was stopped meanwhile: no burst of sound
            } else if (resume()) {
                retune();
            } else {
                int order = asked;
                down();
                report(order);
            }
            if (s == null) return null;
            int[] list = new int[s.length];
            for (int i = 0; i < s.length; i++) list[i] = s[i];
            return list;
        } catch (LinkageError e) {
            Log.w(TAG, "radio scan: " + e);
            return null;
        }
    }

    private void quiet() {
        try { sound.stop(); } catch (RuntimeException e) { /* it never started, or it is broken: resume() will notice */ }
    }

    /** The sound again after a scan: a MediaPlayer that was stopped has to be prepared once more. */
    private boolean resume() {
        try {
            sound.prepare();
            sound.start();
            return true;
        } catch (IOException e) {
            Log.w(TAG, "radio sound after the scan: " + e);
        } catch (RuntimeException e) {
            Log.w(TAG, "radio sound after the scan: " + e);
        }
        return false;
    }

    private void mute(boolean on) { FMRadioNative.setmute(on); }

    private final MediaPlayer.OnErrorListener broken = new MediaPlayer.OnErrorListener() {
        public boolean onError(MediaPlayer p, int what, int extra) {     // on the worker: it was made there
            if (p != sound) return true;
            Log.w(TAG, "radio sound: error " + what + " / " + extra);
            int order = asked;
            down();
            report(order);
            return true;
        }
    };

    private void report(final int order) {
        ui.post(new Runnable() {
            public void run() {
                if (released || order != asked || !wanted) return;
                stop();
                failed = true;
                notifyChanged();
            }
        });
    }

    // ---- audio focus ----

    private boolean requestFocus() {
        if (focus) return true;
        focus = am.requestAudioFocus(focusListener, stream, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (focus) MediaButtons.claim(ctx, am);
        return focus;
    }

    private void focusChanged(int change) {
        if (released) return;
        switch (change) {
            case AudioManager.AUDIOFOCUS_GAIN:
                focus = true;
                if (resumeOnGain) { play(freq); notifyChanged(); }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT: {
                boolean was = wanted || resumeOnGain;
                focus = false;                               // Play during the other sound has to ask for it again
                silence();
                resumeOnGain = was;
                if (was) notifyChanged();
                break;
            }
            case AudioManager.AUDIOFOCUS_LOSS: {
                boolean was = wanted;
                stop();
                if (was) notifyChanged();
                break;
            }
            default:                                         // a short sound over ours: both can be heard
                break;
        }
    }

    private void notifyChanged() { if (changed != null && !released) changed.run(); }
}
