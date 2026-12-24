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
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Movies on the Y1: an android.media.MediaPlayer, a new one for each movie, whose picture goes to a SurfaceView behind
 * the interface. Device only.
 *
 * A call into the system's media process can block, for seconds with a bad file. So each movie (a Show) belongs to a
 * thread of its own, and only that thread touches its MediaPlayer. The UI thread leaves what it wants in the Show and
 * wakes the thread up; what comes back is posted to the UI thread, and dropped there when the movie is another one by
 * then. A thread that does not come back is left behind with its surface, and the next movie gets new ones.
 *
 * Fields are of the UI thread unless they say otherwise. Only API 17 calls. Not yet run on the Y1.
 */
final class AndroidVideo implements VideoPlayer, SurfaceHolder.Callback {

    private static final String TAG = "Classic";
    private static final int STUCK_MS = 3000;            // a player that has not let go after this long hangs
    private static final int MAX_STUCK = 3;              // that many of them, and no more movie is opened
    private static final int SURFACE_WAIT_MS = 500;      // longest the UI waits for the player to leave the surface
    private static final int POLL_MS = 500;              // the place is asked for this often
    private static final int FIRST_POLL_MS = 250;        // and this often until there is a picture
    private static final int GUESS_MS = 1000;            // between two answers the clock goes on by itself, this far at most
    private static final int SEEK_TRUST_MS = 5000;       // no "seek complete" after this long: believe the player again

    private final Context ctx;
    private final FrameLayout root;
    private final AudioManager am;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private Listener listener;
    private int runs;                                    // counts movies
    private Show show;                                   // the one that is open, or null
    private Show last;                                   // the last one that was given the surface, until it has let go of it
    private Handler worker;                              // the thread for movies; null = the next one starts it
    private int stuck;                                   // threads that were left behind and have not come back
    private SurfaceView window;
    private boolean surface;                             // it exists: only then a player may have it
    private int left, top, right = ClassicView.REF_W, bottom = ClassicView.REF_H;
    private boolean focus, listening;
    private volatile float trim = 1f;                    // fine level between two steps of the system volume; both threads

    /** At the root of the window, below the interface. Nothing is added before the first movie. */
    AndroidVideo(Context context, FrameLayout root) {
        ctx = context;
        this.root = root;
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
    }

    // ---- VideoPlayer ----

    public void setListener(Listener l) { listener = l; }

    public int open(Movie m, int startMs, int audio) {
        close();
        final int run = ++runs;
        if (stuck >= MAX_STUCK) { fail(run, LOST); return run; }
        if (!requestFocus()) { fail(run, BUSY); return run; }
        if (!listening) {
            ctx.registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            listening = true;
        }
        show = new Show(run, m, startMs, audio, thread());
        showWindow();
        return run;
    }

    public void play() {
        if (show == null || show.want || !requestFocus()) return;
        show.want = true;
        show.wake();
    }

    public void pause() {
        if (show == null || !show.want) return;
        show.spot = new Spot(positionMs(), false);       // stand here until the player says where it stopped
        show.want = false;
        show.wake();
    }

    public void seekTo(int ms) {
        if (show == null) return;
        show.seek.set(Math.max(0, ms));
        show.wake();
    }

    public int positionMs() {
        if (show == null) return 0;
        int to = show.seek.get();
        if (to >= 0) return to;
        Spot s = show.spot;
        return s.moving && show.want ? s.ms + (int) Math.min(GUESS_MS, SystemClock.uptimeMillis() - s.at) : s.ms;
    }

    public boolean isPlaying() { return show != null && show.want; }

    public void setVolume(float v01) {
        trim = AndroidPlayer.stream(am, Math.max(0f, Math.min(1f, v01)));
        if (show != null) show.wake();
    }

    public void place(int left, int top, int right, int bottom) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        if (window != null) window.setLayoutParams(where());
    }

    public void close() {
        am.abandonAudioFocus(focusListener);             // also without focus: after a loss the listener is still kept
        focus = false;
        if (show == null) return;
        final Show s = show;
        show = null;
        s.end();
        ui.postDelayed(new Runnable() {
            public void run() { if (s.gone.getCount() > 0) leaveBehind(s); }
        }, STUCK_MS);
    }

    /** The Activity is going away. */
    void release() {
        close();
        listener = null;
        if (listening) try { ctx.unregisterReceiver(noisy); } catch (RuntimeException e) { /* was not registered */ }
        listening = false;
        if (worker != null) worker.post(quit);           // after the movie has let go
        worker = null;
    }

    /** Never from inside a call: the caller does not know the number of this movie yet. */
    private void fail(final int run, final int reason) {
        ui.post(new Runnable() {
            public void run() { if (listener != null && run == runs) listener.failed(run, reason); }
        });
    }

    // ---- the thread ----

    private Handler thread() {
        if (worker == null) {
            HandlerThread t = new HandlerThread("movie");
            t.start();
            worker = new Handler(t.getLooper());
        }
        return worker;
    }

    /** Runs on a movie thread, after all it still had to do. */
    private static final Runnable quit = new Runnable() {
        public void run() { Looper.myLooper().quit(); }
    };

    /**
     * The player of a closed movie hangs. Its thread cannot be stopped, and its surface is still taken: both stay with it.
     * Should it come back one day, it cleans up and ends by itself.
     */
    private void leaveBehind(Show s) {
        if (s.on != worker) return;                      // that was done for another movie on the same thread
        Log.w(TAG, "movie: the player does not let go");
        stuck++;
        s.left = true;
        worker.post(quit);
        worker = null;
        last = null;
        surface = false;
        window.getHolder().removeCallback(this);
        root.removeView(window);
        window = null;
        if (show == null) return;
        // a movie that was opened meanwhile waits behind the one that hangs: it starts over on a new thread
        Show late = show;
        late.closed = true;
        if (stuck >= MAX_STUCK) { fail(late.run, LOST); return; }
        show = new Show(late.run, late.movie, late.from, late.audio, thread());
        show.want = late.want;
        showWindow();
    }

    // ---- the surface ----

    /** Every answer below can come from inside setVisibility(): `show` is set before. */
    private void showWindow() {
        if (window == null) {
            window = new SurfaceView(ctx);
            window.getHolder().addCallback(this);
            root.addView(window, 0, where());            // first = behind the interface
        }
        window.setVisibility(View.VISIBLE);
        begin();                                         // the surface can still be there from the movie before
    }

    private void begin() {
        if (!surface || show == null || show.begun) return;
        show.begun = true;
        last = show;
        show.begin(window.getHolder());
    }

    /** The place of the picture, from board pixels to the ones of this screen (on the Y1 they are the same). */
    private FrameLayout.LayoutParams where() {
        float s = Math.min(root.getWidth() / (float) ClassicView.REF_W, root.getHeight() / (float) ClassicView.REF_H);
        if (s <= 0) s = 1;                               // not laid out yet
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Math.round((right - left) * s), Math.round((bottom - top) * s),
                Gravity.TOP | Gravity.LEFT);
        p.leftMargin = Math.round(left * s);
        p.topMargin = Math.round(top * s);
        return p;
    }

    public void surfaceCreated(SurfaceHolder h) { surface = true; begin(); }

    public void surfaceChanged(SurfaceHolder h, int format, int width, int height) { }

    /** Nothing may use the surface once this returns. A player that is still on it gets a moment to leave, not more. */
    public void surfaceDestroyed(SurfaceHolder h) {
        surface = false;
        if (last == null) return;
        if (last == show) fail(show.run, REFUSED);       // the window went away under an open movie: nobody closed it first
        last.end();
        try {
            if (!last.gone.await(SURFACE_WAIT_MS, TimeUnit.MILLISECONDS)) Log.w(TAG, "movie: the surface goes first");
        } catch (InterruptedException e) { /* then it goes without waiting */ }
        last = null;
    }

    /** A movie has let go of its player: with no other one open the surface can go, too. */
    private void released(Show s) {
        if (s.left) stuck--;                             // it was only slow
        if (last == s) last = null;
        if (show == null && last == null && window != null) window.setVisibility(View.GONE);
    }

    // ---- one movie ----

    /** Where the movie was, and when. */
    private static final class Spot {
        final int ms;
        final boolean moving;
        final long at = SystemClock.uptimeMillis();
        Spot(int ms, boolean moving) { this.ms = ms; this.moving = moving; }
    }

    /** From open() to the moment its player is released. */
    private final class Show implements MediaPlayer.OnPreparedListener, MediaPlayer.OnInfoListener,
            MediaPlayer.OnSeekCompleteListener, MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {
        final int run, from, audio;
        final Movie movie;
        final Handler on;                                // its thread
        final CountDownLatch gone = new CountDownLatch(1);       // open until the player is released
        boolean begun;                                   // the thread was told to start (UI thread)
        boolean left;                                    // the thread was left behind (UI thread)

        // written by the UI thread, read by the other one
        volatile boolean want = true, closed;
        final AtomicInteger seek = new AtomicInteger(-1);        // -1 = no jump is asked for
        // the other way round, except for pause()
        volatile Spot spot;

        // only on the movie's thread
        private MediaPlayer mp;
        private boolean ready, started, over, shows;
        private boolean seeking;
        private long soughtAt;
        private int read = -1;                           // the last place the player gave, -1 = none to compare with

        Show(int run, Movie movie, int from, int audio, Handler on) {
            this.run = run; this.movie = movie; this.from = from; this.audio = audio; this.on = on;
            spot = new Spot(from, false);
        }

        // ---- called on the UI thread ----

        void begin(final SurfaceHolder holder) {
            on.post(new Runnable() {
                public void run() { prepare(holder); }
            });
        }

        /** What is wanted has changed. */
        void wake() {
            on.removeCallbacks(obey);
            on.post(obey);
        }

        void end() {
            if (closed) return;
            closed = true;
            on.post(letGo);
        }

        // ---- everything below runs on the movie's thread ----

        private void prepare(SurfaceHolder holder) {
            if (closed) return;
            try {
                mp = new MediaPlayer();                  // made here, so its answers come to this thread
                mp.setOnPreparedListener(this);
                mp.setOnInfoListener(this);
                mp.setOnSeekCompleteListener(this);
                mp.setOnCompletionListener(this);
                mp.setOnErrorListener(this);
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
                mp.setDataSource(movie.file.getPath());
                mp.setDisplay(holder);
                mp.prepareAsync();
            } catch (IOException e) {
                broke(REFUSED, "open: " + e);
            } catch (RuntimeException e) {               // illegal state, bad argument, no player to be had
                broke(REFUSED, "open: " + e);
            }
        }

        private final Runnable obey = new Runnable() {
            public void run() { obey(); }
        };

        private final Runnable poll = new Runnable() {
            public void run() {
                if (!usable() || !started) return;
                try {
                    look();
                } catch (RuntimeException e) {
                    broke(REFUSED, "position: " + e);
                    return;
                }
                on.postDelayed(this, shows ? POLL_MS : FIRST_POLL_MS);
            }
        };

        private final Runnable letGo = new Runnable() {
            public void run() {
                free();
                gone.countDown();
                ui.post(new Runnable() {
                    public void run() { released(Show.this); }
                });
            }
        };

        private boolean usable() { return ready && !over && !closed; }

        /** Brings the player to what is wanted now, whatever happened in between: volume, then the jump, then play or pause. */
        private void obey() {
            if (!usable()) return;                       // still opening: onPrepared comes here
            try {
                mp.setVolume(trim, trim);
                int to = seek.get();
                if (to >= 0) {
                    seeking = true;
                    soughtAt = SystemClock.uptimeMillis();
                    read = -1;
                    spot = new Spot(to, false);          // before the order is taken: the UI reads one or the other
                    seek.compareAndSet(to, -1);          // a newer one stays, and has its own wake()
                    mp.seekTo(to);
                }
                boolean play = want;
                if (play == started) return;
                if (play) mp.start(); else mp.pause();
                started = play;
                read = -1;
                on.removeCallbacks(poll);
                if (play) on.post(poll); else look();
            } catch (RuntimeException e) {
                broke(REFUSED, "order: " + e);
            }
        }

        private void look() {
            if (seeking && SystemClock.uptimeMillis() - soughtAt < SEEK_TRUST_MS) return;
            seeking = false;
            int ms = mp.getCurrentPosition();
            if (ms <= 0 && spot.ms > 0) return;          // 4.2 says 0 when the media process is gone; a real jump has set the spot
            boolean moving = started && read >= 0 && ms > read;      // one that stands still must not seem to move
            spot = new Spot(ms, moving);
            read = ms;
            if (moving) picture();                       // in case the player never says that there is one
        }

        private void picture() {
            if (shows) return;
            shows = true;
            tell(new Runnable() {
                public void run() { listener.picture(run); }
            });
        }

        /** The movie is over for this player, which is freed at once: after the media process died it is of no use. */
        private void broke(final int reason, String why) {
            if (over) return;
            Log.w(TAG, "movie: " + why);
            over = true;
            free();
            tell(new Runnable() {
                public void run() { listener.failed(run, reason); }
            });
        }

        private void free() {
            on.removeCallbacks(poll);
            ready = false;
            MediaPlayer p = mp;
            mp = null;
            if (p != null) try { p.release(); } catch (RuntimeException e) { /* already gone */ }
        }

        private void tell(final Runnable answer) {
            ui.post(new Runnable() {
                public void run() { if (show == Show.this && listener != null) answer.run(); }
            });
        }

        public void onPrepared(MediaPlayer p) {
            if (p != mp || ready || closed) return;
            final int length, w, h;
            try {
                length = Math.max(0, p.getDuration());
                w = p.getVideoWidth();
                h = p.getVideoHeight();
            } catch (RuntimeException e) {
                broke(REFUSED, "prepared: " + e);
                return;
            }
            // Now or not at all: before the first jump, during which 4.2 refuses it, and before it plays.
            int first = Movies.first(movie.info);
            final int heard = audio != first && choose(p) ? audio : first;
            ready = true;
            if (from > 0) seek.compareAndSet(-1, length > 0 ? Math.min(from, length) : from);
            tell(new Runnable() {
                public void run() { listener.opened(run, length, w, h, heard); }
            });
            obey();
        }

        /** Changes to the audio track that was asked for. false = it goes on with the first one. */
        private boolean choose(MediaPlayer p) {
            try {
                MediaPlayer.TrackInfo[] all = p.getTrackInfo();
                List<Integer> tracks = new ArrayList<Integer>();
                List<String> langs = new ArrayList<String>();
                for (int i = 0; i < all.length; i++) {
                    if (all[i].getTrackType() != MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) continue;
                    tracks.add(i);
                    langs.add(all[i].getLanguage());
                }
                int n = Movies.listed(movie.info, audio, langs);
                if (n >= 0) p.selectTrack(tracks.get(n));
                else Log.w(TAG, "movie: no audio track " + audio + " among " + langs);
                return n >= 0;
            } catch (RuntimeException e) {               // what a refusal is, here
                Log.w(TAG, "movie: audio track: " + e);
                return false;
            }
        }

        public boolean onInfo(MediaPlayer p, int what, int extra) {
            if (p != mp) return true;
            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) picture();
            else Log.i(TAG, "movie: info " + what + " / " + extra);
            return true;
        }

        public void onSeekComplete(MediaPlayer p) { if (p == mp) seeking = false; }

        public void onCompletion(MediaPlayer p) {
            if (p != mp || over) return;
            over = true;                                 // no more orders: play would start it again from its beginning
            tell(new Runnable() {
                public void run() { listener.ended(run); }
            });
        }

        /** Always true: false would call onCompletion, and an error would look like the end of the movie. */
        public boolean onError(MediaPlayer p, int what, int extra) {
            if (p == mp) broke(what == MediaPlayer.MEDIA_ERROR_SERVER_DIED ? DIED : REFUSED, "player error " + what + " / " + extra);
            return true;
        }
    }

    // ---- the sound: one app plays at a time ----

    private boolean requestFocus() {
        if (focus) return true;
        focus = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (focus) MediaButtons.claim(ctx, am); else Log.w(TAG, "movie: audio focus refused");
        return focus;
    }

    /** Another app takes the sound, for good or for a moment: the movie waits for Play. A short sound over it does not count. */
    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(int change) {     // on the main thread, like every callback of this listener
            if (change != AudioManager.AUDIOFOCUS_LOSS && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) return;
            focus = false;
            stand();
        }
    };

    /** Headphones pulled out: stop rather than carry on through the speaker. */
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { stand(); }
    };

    /** Also said about a movie that is paused: it may be about to go on by itself, when the list over it closes. */
    private void stand() {
        if (show == null) return;
        pause();
        if (listener != null) listener.changed(show.run);
    }
}
