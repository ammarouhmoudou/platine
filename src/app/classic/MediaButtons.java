package app.classic;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.view.KeyEvent;

/**
 * Play / pause, next and previous while the screen is off. Device only.
 *
 * With the screen on, the Activity gets these keys itself (onKeyDown). With the screen off Android 4.2 gives no key
 * to the application: the audio service sends the media keys to the receiver registered last, and that has to be a
 * class named in the manifest. This one passes the key to the Activity when it is alive and does nothing otherwise.
 * Not yet run on the Y1.
 */
public class MediaButtons extends BroadcastReceiver {

    /** Puts this app first in line for the media keys. Called at start and each time it takes the sound back. */
    static void claim(Context ctx, AudioManager am) {
        try {
            am.registerMediaButtonEventReceiver(new ComponentName(ctx, MediaButtons.class));
        } catch (RuntimeException e) { /* then the keys only work with the screen on */ }
    }

    static void giveUp(Context ctx, AudioManager am) {
        try {
            am.unregisterMediaButtonEventReceiver(new ComponentName(ctx, MediaButtons.class));
        } catch (RuntimeException e) { /* was not registered */ }
    }

    @Override
    public void onReceive(Context context, Intent intent) {           // on the main thread, like onKeyDown
        if (intent == null || !Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) return;
        KeyEvent e = (KeyEvent) intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (e == null || e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() != 0) return;
        MainActivity live = MainActivity.live;
        if (live == null || !live.mediaKey(e.getKeyCode())) return;
        if (isOrderedBroadcast()) abortBroadcast();                   // handled: no other player should act on it too
    }
}
