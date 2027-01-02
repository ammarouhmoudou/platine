package app.classic;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.util.Log;

import java.util.List;

/**
 * The cable is in: watches for the USB storage screen being left (see UsbScreen) and brings Platine back. Device only.
 *
 * Android tells nobody which screen is open, so it is asked twice a second, only while the cable is in. Turning the
 * storage on or off also starts the watch: the system may have ended Platine's process to take the card.
 */
public final class CableIn extends BroadcastReceiver {

    private static final int EVERY_MS = 500;
    private static final int OUT_AFTER = 6;                   // looks without power: it is reported a moment after the plug

    private static Handler timer;                             // null = not watching. Main thread only, like the rest
    private static int out;

    @Override
    public void onReceive(Context c, Intent i) { watch(c); }

    static void watch(Context c) {
        out = 0;
        if (timer != null) return;
        final Context app = c.getApplicationContext();
        final UsbScreen usb = new UsbScreen();
        timer = new Handler();
        timer.post(new Runnable() {
            public void run() {
                out = plugged(app) ? 0 : out + 1;
                if (out >= OUT_AFTER) { timer = null; return; }     // Unplugged takes it from here
                if (usbLeft(app, usb)) Unplugged.comeBack(app);
                timer.postDelayed(this, EVERY_MS);
            }
        });
    }

    private static boolean plugged(Context app) {
        Intent battery = app.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private static boolean usbLeft(Context app, UsbScreen usb) {
        try {
            List<ActivityManager.RunningTaskInfo> top =
                    ((ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE)).getRunningTasks(1);
            if (top == null || top.isEmpty() || top.get(0).topActivity == null) return false;
            return usb.left(top.get(0).topActivity.getPackageName(), top.get(0).topActivity.getClassName(),
                    Environment.MEDIA_SHARED.equals(Environment.getExternalStorageState()));
        } catch (RuntimeException e) {
            Log.w("Classic", "cable in: cannot see what is on screen", e);
            return false;
        }
    }
}
