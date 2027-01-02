package app.classic;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Process;
import android.provider.MediaStore;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The single Activity. It owns one full-screen View that draws the whole interface itself. Behind it, while a movie is
 * open, is the surface the movie is shown on (see AndroidVideo).
 * Nothing here is Android UI: no widgets, and the one layout only puts that surface behind the View. It routes keys,
 * keeps the settings, owns the two players, reads the battery and loads the music from the media index.
 */
public class MainActivity extends Activity implements Host {

    // The Y1's click wheel and buttons arrive as ordinary key codes.
    static final int WHEEL_LEFT = 21;    // counter-clockwise: move up / previous
    static final int WHEEL_RIGHT = 22;   // clockwise: move down / next

    private static final int RESCAN_MS = 3000;   // quiet time after the last change in the media index before reading it
    private static final int READING_MAX_MS = 120000;    // longest "Reading your music…" stays up with nothing found

    /** The Activity that is alive, for MediaButtons (keys pressed with the screen off). Main thread only. */
    static MainActivity live;

    /** On screen right now, for Unplugged. false with the screen off too. Main thread only. */
    static boolean front;

    private ClassicView view;
    private SharedPreferences prefs, queuePrefs, videoPrefs;
    private AndroidPlayer player;
    private AndroidVideo video;
    private AndroidTuner tuner;              // null = this player has no FM chip
    private AudioManager audio;
    private boolean longPressed;             // the centre press that is down has already acted as a hold
    private boolean menuHeld;                // the same for the Menu button
    private boolean playHeld;                // and for Play / pause

    private boolean scanning, scanAgain;     // one read of the media index at a time
    private String shown = "";               // fingerprint of the index the library on screen was read from ("" = demo)
    private final Set<String> asked = new HashSet<String>();     // files the scanner was given, see askScanner()
    private volatile int artRun;             // counts libraries shown: covers still loading for an older one stop
    private volatile boolean gone;           // onDestroy has run

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { readBattery(i); }
    };

    /**
     * The storage was mounted, or the system finished indexing it (after boot, or after a copy over USB): look again.
     * It is about to go away: a movie lets go of its file, because the system kills the process that still holds one, and
     * for a movie that is the media process.
     */
    private final BroadcastReceiver scanReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_MEDIA_EJECT.equals(i.getAction())) { view.film().park(); return; }
            if (Intent.ACTION_MEDIA_MOUNTED.equals(i.getAction())) synchronized (asked) { asked.clear(); }    // files may have changed
            loadMusic();
            view.movies().refresh();                 // also when the music is the same as before
        }
    };

    // Music copied in other ways never sends that broadcast, so the index itself is watched too. It changes row by
    // row while files arrive: read it once it has been quiet for a moment.
    private final Handler ui = new Handler();
    private final Runnable rescan = new Runnable() {
        public void run() { if (!gone) loadMusic(); }
    };
    // "Reading your music…" waits for the storage, then for the system's scanner when the index is still empty.
    // Should neither ever say it is ready, the wait ends here: the demo library, and a later scan still replaces it.
    private final Runnable readingOver = new Runnable() {
        public void run() { if (!gone) view.doneReading(); }
    };
    private final ContentObserver indexWatch = new ContentObserver(ui) {
        @Override public void onChange(boolean selfChange) {
            ui.removeCallbacks(rescan);
            if (!gone) ui.postDelayed(rescan, RESCAN_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prefs = getSharedPreferences("classic", MODE_PRIVATE);
        queuePrefs = getSharedPreferences("classic-queue", MODE_PRIVATE);    // read in the background from here on
        videoPrefs = getSharedPreferences("classic-video", MODE_PRIVATE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        audio.loadSoundEffects();                           // the wheel tick; they are not loaded when touch sounds are off
        player = new AndroidPlayer(this);
        view = new ClassicView(this);
        if (AndroidTuner.present()) {
            tuner = new AndroidTuner(this);
            tuner.setOnChange(new Runnable() {              // the headphones, another app's sound, a chip that did not start
                public void run() { view.radioChanged(); }
            });
        }
        FrameLayout root = new FrameLayout(this);
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        video = new AndroidVideo(this, root);               // adds nothing to it before the first movie
        view.setHost(this);                                 // the view reads its saved settings through the host
        view.startReading();                                // nothing to list until loadMusic() has an answer
        ui.postDelayed(readingOver, READING_MAX_MS);
        player.setOnChange(new Runnable() {                 // paused by a call for focus, unplugged headphones, a bad file
            public void run() { view.playbackChanged(); }
        });
        setContentView(root);
        live = this;
        MediaButtons.claim(this, audio);                    // transport keys keep working with the screen off

        IntentFilter scanned = new IntentFilter(Intent.ACTION_MEDIA_SCANNER_FINISHED);
        scanned.addAction(Intent.ACTION_MEDIA_MOUNTED);
        scanned.addAction(Intent.ACTION_MEDIA_EJECT);
        scanned.addDataScheme("file");
        registerReceiver(scanReceiver, scanned);
        try {
            getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, indexWatch);
        } catch (RuntimeException e) { /* then only the scanner's broadcast refreshes the lists */ }
        loadMusic();
        CableIn.watch(this);                                // started with the cable already in
    }

    // ---- music: read off the UI thread. An index that cannot be read keeps what is shown; a player that never
    //      had music gets the demo; music that was there and is all gone leaves an empty library.
    //      Until the first answer the view says "Reading your music…" (startReading in onCreate), and goes on
    //      saying it while nothing is found but the system's scanner is still at work (its "finished" broadcast
    //      brings the next read), or while the index is closed because the storage is not mounted yet: a home
    //      screen starts before it is. That is asked again every RESCAN_MS, until readingOver at the latest ----

    private void loadMusic() {
        if (scanning) { scanAgain = true; return; }
        scanning = true;
        final String had = shown;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                final String now = MediaLibrary.signature(app);
                final boolean same = now == null || now.equals(had);
                final boolean emptied = !same && now.equals(MediaLibrary.NONE);
                final MediaLibrary found = same || emptied ? null : MediaLibrary.read(app);
                if (found != null) found.library.bySource("");   // sorts and indexes here: the UI thread needs it at once
                final boolean closed = now == null && storageExpected();
                final boolean scanner = MediaLibrary.scannerRunning(app);
                final boolean given = now != null && !scanner && askScanner(app);
                final boolean coming = closed || found == null && (scanner || given);
                runOnUiThread(new Runnable() {
                    public void run() {
                        scanning = false;
                        if (gone) return;
                        if (found != null) { shown = now; show(found); }
                        else if (emptied && had.length() > 0) { shown = now; showNone(); }
                        else if (!coming) view.doneReading();       // nothing on its way; does nothing once a library is shown
                        if (scanAgain) { scanAgain = false; loadMusic(); }
                        else if (closed && view.reading()) {
                            ui.removeCallbacks(rescan);
                            ui.postDelayed(rescan, RESCAN_MS);
                        }
                    }
                });
            }
        }, "music-scan").start();
    }

    /**
     * The Y1's firmware never indexes the card by itself (see MusicFiles), so the scanner is given the files the index
     * is missing. Each one it reads changes the index, which is then read again. A file is given once until the storage
     * is mounted again: one the scanner cannot read would come back for ever. true = the scanner has work now.
     */
    private boolean askScanner(Context app) {
        File[] storages = storages();
        Map<String, Long> known = storages == null ? null : MediaLibrary.known(app);
        if (known == null) return false;
        List<String> lost = new ArrayList<String>();
        List<String> ask = MusicFiles.changed(storages, known, lost);
        if (storages() == null) return false;                   // the cable went in meanwhile: what looks gone may not be
        for (String path : lost) Log.w("Classic", "music: listed, but cannot be opened by its name: " + path);
        synchronized (asked) {
            List<String> fresh = new ArrayList<String>();
            for (String path : ask) if (asked.add(path)) fresh.add(path);
            ask = fresh;
        }
        if (ask.isEmpty()) return false;
        final AtomicInteger left = new AtomicInteger(ask.size());
        MediaScannerConnection.scanFile(app, ask.toArray(new String[ask.size()]), null,
                new MediaScannerConnection.OnScanCompletedListener() {
            public void onScanCompleted(String path, Uri uri) {
                if (left.decrementAndGet() > 0) return;
                ui.removeCallbacks(rescan);                     // also when none of them could be read
                ui.postDelayed(rescan, RESCAN_MS);
            }
        });
        return true;
    }

    /** false when the storage says it will not come: no card, or one that cannot be mounted. Any other state can still change. */
    private static boolean storageExpected() {
        String state = Environment.getExternalStorageState();
        return !Environment.MEDIA_REMOVED.equals(state) && !Environment.MEDIA_BAD_REMOVAL.equals(state)
                && !Environment.MEDIA_UNMOUNTABLE.equals(state) && !Environment.MEDIA_NOFS.equals(state);
    }

    /** Every song that was on the player is gone: an empty library, not the old lists whose files no longer open. */
    private void showNone() {
        ++artRun;                                           // covers still loading belong to the old library
        view.setLibrary(new Library(new ArrayList<Library.Album>(), new ArrayList<Library.Song>(), false));
    }

    /** Puts a freshly read library on screen, keeps the song that was loaded if it is still there, then fetches the covers. */
    private void show(final MediaLibrary found) {
        view.setLibrary(found.library);                     // the view carries the queue over when its song is still there

        final int run = ++artRun;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);    // decoding must not slow the wheel
                found.loadArt(app, new MediaLibrary.ArtSink() {
                    public boolean wanted() { return run == artRun && !gone; }
                    public void art(final Library.Album album, final Bitmap cover) {
                        runOnUiThread(new Runnable() {      // the view reads album.art while drawing: set it on its thread
                            public void run() {
                                if (run != artRun || gone) return;
                                album.art = cover;
                                view.invalidate();
                            }
                        });
                    }
                });
            }
        }, "music-covers").start();
    }

    // ---- Host: settings live in SharedPreferences "classic", all as strings ----
    //      apply() writes on another thread, but always the whole file. The queue that was playing can be thousands of
    //      paths: in a file of its own, it is not written again with every volume click and every place in a song.
    //      The movies have a small one too, because their mark (MoviePlayback.TRYING) has to be on the disk before the
    //      player gets the file: that one key waits for its write, a system that goes down at once would lose it.

    private SharedPreferences file(String key) {
        return Session.QUEUE.equals(key) ? queuePrefs : key.startsWith("video.") ? videoPrefs : prefs;
    }

    @Override public String getPref(String key, String def) { return file(key).getString(key, def); }
    @Override public void putPref(String key, String value) {
        SharedPreferences.Editor e = file(key).edit().putString(key, value);
        if (MoviePlayback.TRYING.equals(key)) e.commit(); else e.apply();
    }
    @Override public void clearPrefs() {
        prefs.edit().clear().apply();
        queuePrefs.edit().clear().apply();
        videoPrefs.edit().clear().apply();
    }

    /** One player for the life of the Activity; the view pauses it, onDestroy releases it. */
    @Override public Player player() { return player; }

    /** The same for movies. */
    @Override public VideoPlayer video() { return video; }

    @Override public Tuner tuner() { return tuner; }

    @Override
    public void setBrightness(int percent) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.05f, Math.min(1f, percent / 100f));
        getWindow().setAttributes(lp);
    }

    @Override
    public void setKeepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /**
     * Wheel tick: the system's key click. The form with a volume plays even when the system's own touch sounds
     * are off (Settings > Clicker is the switch here); -1 = the system's usual level for these sounds.
     */
    @Override public void click() { audio.playSoundEffect(AudioManager.FX_KEY_CLICK, -1f); }

    /** The movie folders of the storage, and of the card when the player has one besides it. */
    @Override
    public File[] movieFolders() {
        File[] storages = storages();
        return storages == null ? null : Movies.folders(storages);
    }

    /** The storage, and the card when the player has one besides it. null = not mounted. */
    private static File[] storages() {
        String state = Environment.getExternalStorageState();
        if (!Environment.MEDIA_MOUNTED.equals(state) && !Environment.MEDIA_MOUNTED_READ_ONLY.equals(state)) return null;
        List<File> storages = new ArrayList<File>();
        storages.add(Environment.getExternalStorageDirectory());
        String more = System.getenv("SECONDARY_STORAGE");       // not on every player; several paths are split by ":"
        if (more != null) for (String path : more.split(":")) if (path.length() > 0) storages.add(new File(path));
        return storages.toArray(new File[storages.size()]);
    }

    @Override
    public void background(final Runnable work, final Runnable then) {
        new Thread(new Runnable() {
            public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);    // reading files must not slow the wheel
                work.run();
                runOnUiThread(new Runnable() {
                    public void run() { if (!gone) then.run(); }
                });
            }
        }, "background").start();
    }

    private void readBattery(Intent i) {
        if (i == null) return;
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level >= 0 && scale > 0) view.setBattery(level / (float) scale);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case WHEEL_LEFT:
            case KeyEvent.KEYCODE_DPAD_UP:
                view.wheel(-1);
                return true;
            case WHEEL_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                view.wheel(+1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                // act on release, so a long press ("hold to hide") does not also select
                if (event.getRepeatCount() == 0) { event.startTracking(); longPressed = false; }
                return true;
            case KeyEvent.KEYCODE_BACK:            // the MENU button on the ring
                // act on release, like the centre: held, it goes straight to the main menu and must not go back
                // one screen first. A held key repeats every 50 ms; only the first event starts the press.
                if (event.getRepeatCount() == 0) { event.startTracking(); menuHeld = false; }
                return true;                       // a home screen never exits on Back
            case KeyEvent.KEYCODE_VOLUME_UP:       // a headset remote: the same volume as the wheel, so the level
            case KeyEvent.KEYCODE_VOLUME_DOWN:     // shown and the one set again at the next song follow it
                view.volumeKey(keyCode == KeyEvent.KEYCODE_VOLUME_UP ? +1 : -1);
                return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            // act on release: held, it turns the screen off and the music goes on as it was
            if (event.getRepeatCount() == 0) { event.startTracking(); playHeld = false; }
            return true;
        }
        if (isMediaKey(keyCode)) {
            if (event.getRepeatCount() == 0) mediaKey(keyCode);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private static boolean isMediaKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:     // the button on a wired headset
            case KeyEvent.KEYCODE_MEDIA_STOP:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                return true;
        }
        return false;
    }

    /**
     * One press of a transport key, from onKeyDown (screen on) or from MediaButtons (screen off).
     * false = not a key handled here.
     */
    boolean mediaKey(int keyCode) {
        if (gone || view == null) return false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                view.playPause();
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                view.stop();
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                view.next();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                view.previous();
                return true;
        }
        return false;
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            longPressed = true;
            view.hold();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            menuHeld = true;
            view.holdMenu();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            playHeld = true;
            ScreenOff.now(this);
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            // Only a press whose start was seen here: the release of the press that woke the screen, or one that
            // was cancelled, must not open the highlighted row.
            if (!longPressed && event.isTracking() && !event.isCanceled()) view.select();
            longPressed = false;
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // The same rule as the centre. It also ends here: passed on, the release of a tracked Back would
            // close the Activity, and a home screen never exits.
            if (!menuHeld && event.isTracking() && !event.isCanceled()) view.back();
            menuHeld = false;
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            if (!playHeld && event.isTracking() && !event.isCanceled()) mediaKey(keyCode);
            playHeld = false;
            return true;
        }
        // Handled on the way down. Left alone, the release would go on to the audio service (media keys) or bring
        // up the system's volume panel over the interface.
        if (isMediaKey(keyCode) || keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return true;
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        front = true;
        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LOW_PROFILE);
        readBattery(registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
        MediaButtons.claim(this, audio);           // another player may have taken the keys while we were away
        // Woken by the power key, no button press reaches the view: it applies the brightness again, restarts its
        // dim timer and its redraw timer.
        view.resumed();
    }

    @Override
    protected void onPause() {
        front = false;
        view.paused();                             // no redraws for a screen that is off
        unregisterReceiver(batteryReceiver);
        super.onPause();                           // music keeps playing with the screen off: nothing is paused here
    }

    @Override
    protected void onDestroy() {
        gone = true;
        if (live == this) live = null;
        MediaButtons.giveUp(this, audio);          // only here: paused or without focus, Play must still reach us
        ui.removeCallbacks(rescan);
        ui.removeCallbacks(readingOver);
        getContentResolver().unregisterContentObserver(indexWatch);
        unregisterReceiver(scanReceiver);
        view.release();                            // stops the timers, pauses the queue and closes the movie
        player.release();                          // the host owns the players
        video.release();
        if (tuner != null) tuner.release();
        super.onDestroy();
    }
}
