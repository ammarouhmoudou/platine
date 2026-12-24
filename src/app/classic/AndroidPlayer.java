package app.classic;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;

/**
 * Sound on the Y1: an android.media.MediaPlayer playing the song's file, a new one for each song. Device only.
 *
 * MediaPlayer is strict about what may be called when, so this class tracks where it stands (IDLE / PREPARING /
 * READY / ENDED) and only makes the calls that are legal there; anything else is remembered (play, seek) or dropped.
 * Files are opened with prepareAsync so a slow card never blocks the interface.
 *
 * isPlaying() answers what was asked for ("play" was pressed), not whether samples are flowing yet: the interface
 * shows play at once while the file is still opening.
 *
 * Everything here runs on the UI thread, callbacks included. Only API 17 calls. Not yet run on the Y1.
 */
final class AndroidPlayer implements Player {

    private static final String TAG = "Classic";

    private static final int IDLE = 0;           // nothing open (new, after an error, after release)
    private static final int PREPARING = 1;      // prepareAsync is running
    private static final int READY = 2;          // prepared: started or paused
    private static final int ENDED = 3;          // played to the end

    private static final int MAX_ERRORS = 3;     // unreadable files skipped in a row before giving up
    private static final int SEEK_TRUST_MS = 2000;
    private static final float DUCK = 0.25f;
    private static final int HANDOVER_MS = 10000;    // longest the CPU is kept awake from one song's end to the next one's start

    private final Context ctx;
    private final AudioManager am;
    private final Handler ui = new Handler(Looper.getMainLooper());
    // MediaPlayer keeps the CPU awake only while it plays, and lets go the moment a song ends. With the screen off
    // the player could fall asleep before the next file is open: this lock covers that gap, and times out by itself.
    private final PowerManager.WakeLock handover;

    private MediaPlayer mp;
    private int state = IDLE;
    private boolean released;
    private Library.Song song;
    private int load;                            // counts load() calls: a callback posted for an older song is dropped
    private boolean wantPlay;                    // the user's intent
    private int pendingSeek = -1;                // asked for while PREPARING, done when prepared
    private int seekTarget = -1;                 // a seek is in flight: report this instead of the stale position
    private long seekAt;
    private int duration, lastPos;
    private int resumeAt;                        // where to pick up when the song has to be opened again
    private int errors;

    private boolean focus;                       // we hold audio focus
    private boolean resumeOnGain;                // paused by a short focus loss while playing
    private boolean ducked;
    private float volume = -1f;                  // 0-1 as last set; -1 = never set
    private float trim = 1f;                     // fine level between two steps of the system volume

    private Runnable done;                       // the song ended by itself
    private Runnable unplayable;                 // the song was meant to play and its file cannot be
    private Runnable changed;                    // playing / paused changed without the interface asking

    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(final int change) {
            if (Looper.myLooper() == Looper.getMainLooper()) focusChanged(change);
            else ui.post(new Runnable() { public void run() { focusChanged(change); } });
        }
    };

    /** Headphones pulled out: stop rather than carry on through the speaker. */
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (released || !(wantPlay || resumeOnGain)) return;
            pause();
            notifyChanged();
        }
    };

    AndroidPlayer(Context context) {
        ctx = context.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        ctx.registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        handover = ((PowerManager) ctx.getSystemService(Context.POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "classic-next-song");
        handover.setReferenceCounted(false);                 // one release always frees it
    }

    private void stayAwake(boolean on) {
        try {
            if (on) handover.acquire(HANDOVER_MS); else handover.release();
        } catch (RuntimeException e) {
            Log.w(TAG, "wake lock: " + e);
        }
    }

    /** r runs on the UI thread when this player paused or resumed by itself (focus, headphones, an error). */
    void setOnChange(Runnable r) { changed = r; }

    // ---- Player ----

    public void load(Library.Song s, boolean autoplay) {
        if (released) return;
        load++;
        song = s;
        wantPlay = false;
        resumeOnGain = false;
        resumeAt = 0;
        lastPos = 0;
        if (s == null || s.source == null) { close(); return; }
        if (autoplay) wantPlay = requestFocus();
        open(0);
    }

    public void play() {
        if (released || song == null || song.source == null) return;
        if (!requestFocus()) return;
        resumeOnGain = false;
        wantPlay = true;
        if (state == IDLE) { errors = 0; open(resumeAt); }      // after an error: try the file again
        else if (state != PREPARING) start();                   // PREPARING: onPrepared starts it
    }

    public void pause() {
        wantPlay = false;
        resumeOnGain = false;
        stopSound();
    }

    /** For a movie. An answer that is still on its way (the song just ended) must not start the next song under it. */
    public void rest() {
        pause();
        if (song == null || song.source == null) return;
        load++;
        resumeAt = state == ENDED ? 0 : positionMs();
        focus = false;                                       // the movie takes it: play() has to ask again
        ducked = false;
        stayAwake(false);
        drop();
    }

    public void seekTo(int ms) {
        if (released || song == null) return;
        int to = Math.max(0, duration > 0 ? Math.min(duration, ms) : ms);
        if (state == PREPARING) { pendingSeek = lastPos = to; return; }
        if (state == IDLE) { resumeAt = to; return; }
        seek(to);
    }

    public int positionMs() {
        if (state == PREPARING) return Math.max(0, pendingSeek);
        if (state == ENDED && seekTarget < 0) return duration;
        if (state == IDLE || mp == null) return resumeAt;
        if (seekTarget >= 0) {
            if (SystemClock.uptimeMillis() - seekAt < SEEK_TRUST_MS) return seekTarget;
            seekTarget = -1;                     // no "seek complete" came: believe the player again
        }
        try { lastPos = mp.getCurrentPosition(); } catch (IllegalStateException e) { /* keep the last one */ }
        return lastPos;
    }

    public int durationMs() { return duration; }

    public boolean isPlaying() { return wantPlay; }

    /**
     * The level goes to the system's music volume, which has few steps (often 15); the rest of the way down to
     * the exact level is done on the player itself, so every detent of the wheel is heard.
     */
    public void setVolume(float v01) {
        if (released) return;
        volume = Math.max(0f, Math.min(1f, v01));
        trim = stream(am, volume);
        applyTrim();
    }

    /** Sets the system's music volume for a level of 0-1, and returns what is left to do on the player. AndroidVideo's too. */
    static float stream(AudioManager am, float level) {
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int step = (int) Math.ceil(level * max - 0.001f);
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != step) am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0);
            // the system may refuse to go that high (hearing protection with headphones): then stay at full trim
            int got = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (got >= step && step > 0) return Math.max(0f, Math.min(1f, level * max / step));
        } catch (RuntimeException e) {
            Log.w(TAG, "volume: " + e);
        }
        return 1f;
    }

    public float volume() {
        if (volume >= 0f) return volume;
        try {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            return max > 0 ? am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max : 1f;
        } catch (RuntimeException e) {
            return 1f;
        }
    }

    public void setOnCompletion(Runnable r) { done = r; }
    public void setOnUnplayable(Runnable r) { unplayable = r; }

    /** The Activity is going away: after this every call is ignored. */
    public void release() {
        if (released) return;
        released = true;
        load++;
        wantPlay = false;
        resumeOnGain = false;
        ui.removeCallbacksAndMessages(null);
        try { ctx.unregisterReceiver(noisy); } catch (RuntimeException e) { /* was not registered */ }
        // also without focus: after a short loss (a call) the listener is still waiting for it to come back
        am.abandonAudioFocus(focusListener);
        focus = false;
        stayAwake(false);
        drop();
        song = null;
        done = null;
        unplayable = null;
        changed = null;
    }

    // ---- the MediaPlayer, one legal step at a time ----

    private MediaPlayer player() {
        if (mp == null) {
            mp = new MediaPlayer();
            mp.setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK);    // keeps the CPU on while playing with the screen off
            mp.setOnPreparedListener(whenPrepared);
            mp.setOnCompletionListener(whenEnded);
            mp.setOnErrorListener(whenFailed);
            mp.setOnSeekCompleteListener(whenSought);
        }
        return mp;
    }

    /** Opens the current song from startMs; it starts by itself when wantPlay is set. */
    private void open(int startMs) {
        state = IDLE;
        duration = 0;
        seekTarget = -1;
        pendingSeek = -1;
        lastPos = startMs;
        // A new MediaPlayer for each song: whatever the old one still reports (a late "prepared" after skipping
        // fast) then fails the "p != mp" test in the listeners instead of being taken for this song.
        drop();
        if (wantPlay) stayAwake(true);                               // a key pressed with the screen off: awake until it plays
        try {
            MediaPlayer p = player();
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            p.setDataSource(song.source);
            applyTrim();
            p.prepareAsync();
            state = PREPARING;
            if (startMs > 0) pendingSeek = startMs;
        } catch (IOException e) {
            failed("open " + song.source + ": " + e, true);
        } catch (RuntimeException e) {                               // illegal state, bad argument, no permission
            failed("open " + song.source + ": " + e, true);
        }
    }

    private void start() {
        try {
            player().start();                                        // READY or ENDED (ENDED starts over)
            state = READY;
        } catch (IllegalStateException e) {
            failed("start: " + e, false);
        }
    }

    /** Pauses the sound when it is running. pause() is illegal on a prepared player that never started. */
    private void stopSound() {
        if (mp == null || state != READY) return;
        try {
            if (mp.isPlaying()) mp.pause();
        } catch (IllegalStateException e) {
            failed("pause: " + e, false);
        }
    }

    private void seek(int to) {
        try {
            mp.seekTo(to);                                           // READY or ENDED
            seekTarget = to;
            seekAt = SystemClock.uptimeMillis();
            lastPos = to;
        } catch (IllegalStateException e) {
            failed("seek: " + e, false);
        }
    }

    /** Nothing loaded: silence, idle. */
    private void close() {
        state = IDLE;
        duration = 0;
        seekTarget = -1;
        pendingSeek = -1;
        if (mp != null) try { mp.reset(); } catch (RuntimeException e) { drop(); }
    }

    private void drop() {
        state = IDLE;
        if (mp == null) return;
        try { mp.release(); } catch (RuntimeException e) { /* already gone */ }
        mp = null;
    }

    /**
     * The song cannot be played. Back to idle; when it was meant to play and skipping makes sense, say so and call
     * `done` as at the end of a song: Playback moves on, or stays here when there is no other song. Not for ever through
     * a card full of unreadable files.
     * Said on screen only when the file is at fault (skip), not when the player itself broke down.
     */
    private void failed(String why, boolean skip) {
        Log.w(TAG, why);
        boolean was = wantPlay;
        wantPlay = false;
        resumeOnGain = false;
        resumeAt = lastPos;                                          // the place is kept: Play tries again from there
        close();
        errors++;
        final int mine = load;
        final boolean say = was && skip;
        final boolean move = say && errors < MAX_ERRORS;
        if (move) stayAwake(true);                                   // until the next song starts
        ui.post(new Runnable() {                                     // posted: we may be inside Playback.load()
            public void run() {
                if (mine != load || released) return;
                if (say && unplayable != null) unplayable.run();     // first: done loads the next song
                if (move && done != null) done.run(); else notifyChanged();
            }
        });
    }

    private final MediaPlayer.OnPreparedListener whenPrepared = new MediaPlayer.OnPreparedListener() {
        public void onPrepared(MediaPlayer p) {
            if (p != mp || state != PREPARING) return;
            state = READY;
            errors = 0;
            int d = 0;
            try { d = p.getDuration(); } catch (IllegalStateException e) { /* unknown */ }
            duration = Math.max(0, d);
            applyTrim();
            int to = pendingSeek;
            pendingSeek = -1;
            if (to > 0) seek(duration > 0 ? Math.min(to, duration) : to);
            if (wantPlay && state == READY) start();
            stayAwake(false);                                        // playing: MediaPlayer holds its own lock again
            notifyChanged();                                         // the length is known now
        }
    };

    private final MediaPlayer.OnCompletionListener whenEnded = new MediaPlayer.OnCompletionListener() {
        public void onCompletion(MediaPlayer p) {
            if (p != mp || state != READY) return;
            state = ENDED;
            seekTarget = -1;
            wantPlay = false;
            stayAwake(true);                                         // until the next song starts
            final int mine = load;
            ui.post(new Runnable() {
                public void run() {
                    if (mine != load || released) return;
                    if (done != null) done.run(); else notifyChanged();
                }
            });
        }
    };

    private final MediaPlayer.OnErrorListener whenFailed = new MediaPlayer.OnErrorListener() {
        public boolean onError(MediaPlayer p, int what, int extra) {
            if (p != mp) return true;
            boolean died = what == MediaPlayer.MEDIA_ERROR_SERVER_DIED;
            if (died) drop();                                        // the object is dead with its server: a new one next time
            failed("player error " + what + " / " + extra, !died);
            return true;                                             // handled: no onCompletion after this
        }
    };

    private final MediaPlayer.OnSeekCompleteListener whenSought = new MediaPlayer.OnSeekCompleteListener() {
        public void onSeekComplete(MediaPlayer p) { if (p == mp) seekTarget = -1; }
    };

    private void applyTrim() {
        if (mp == null) return;
        float g = trim * (ducked ? DUCK : 1f);
        try { mp.setVolume(g, g); } catch (IllegalStateException e) { /* applied again when the next song opens */ }
    }

    // ---- audio focus: one app plays at a time ----

    private boolean requestFocus() {
        if (focus) return true;
        int r = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        focus = r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (!focus) Log.w(TAG, "audio focus refused");
        else MediaButtons.claim(ctx, am);        // the player that had the sound also had the keys: take both back
        return focus;
    }

    private void focusChanged(int change) {
        if (released) return;
        switch (change) {
            case AudioManager.AUDIOFOCUS_GAIN:
                focus = true;
                ducked = false;
                applyTrim();
                if (resumeOnGain) { play(); notifyChanged(); }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:    // a short sound over ours: turn down, keep playing
                ducked = true;
                applyTrim();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT: {           // pause, and come back when focus returns
                boolean was = wantPlay || resumeOnGain;
                focus = false;
                pause();
                resumeOnGain = was;
                if (was) notifyChanged();
                break;
            }
            case AudioManager.AUDIOFOCUS_LOSS: {                     // another player took over for good
                boolean was = wantPlay;
                focus = false;
                ducked = false;
                am.abandonAudioFocus(focusListener);
                pause();
                applyTrim();
                if (was) notifyChanged();
                break;
            }
            default:
                break;
        }
    }

    private void notifyChanged() { if (changed != null && !released) changed.run(); }
}
