package app.classic;

import android.app.Activity;
import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/**
 * Turns the screen off at once: Play / pause held down. Device only.
 *
 * The Y1 has no power key, and Android lets only its own apps, or a device administrator, put the screen out. So the
 * first time this opens the system's page that asks for it, with the one right in res/xml/screen_off.xml. While it is
 * switched on Android refuses to uninstall Platine: switch it off in the system settings, Security, first.
 */
public class ScreenOff extends DeviceAdminReceiver {

    /** true = the screen goes off; false = the system page is open instead, or this player has none. */
    static boolean now(Activity a) {
        DevicePolicyManager dpm = (DevicePolicyManager) a.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName me = new ComponentName(a, ScreenOff.class);
        try {
            if (dpm.isAdminActive(me)) { dpm.lockNow(); return true; }
            a.startActivity(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, me));
        } catch (RuntimeException e) { /* no such page on this firmware: the screen still goes off by itself */ }
        return false;
    }
}
