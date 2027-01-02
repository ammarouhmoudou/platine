package app.classic;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.util.Log;

/**
 * The cable was pulled out. Device only.
 *
 * The Y1's own app opens its menu at that moment, over whatever is on screen, and the player has no Home button to get
 * back from there. So Platine comes to the front again, a moment later: the other menu has to be up first. Only when
 * Platine is the home screen; with another one chosen, nothing happens.
 */
public final class Unplugged extends BroadcastReceiver {

    private static final int[] AFTER_MS = {800, 2500};       // the second look is for a slow start of the other menu

    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_POWER_DISCONNECTED.equals(i.getAction())) return;
        final Context app = c.getApplicationContext();
        for (int ms : AFTER_MS) {
            new Handler().postDelayed(new Runnable() { public void run() { comeBack(app); } }, ms);
        }
    }

    /** Platine on top again, when it is the home screen. Also for CableIn. */
    static void comeBack(Context app) {
        if (MainActivity.front || !isHome(app)) return;
        Log.i("Classic", "back to the front, over the Y1's own menu");
        app.startActivity(home().setClass(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static Intent home() { return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME); }

    private static boolean isHome(Context app) {
        ResolveInfo chosen = app.getPackageManager().resolveActivity(home(), PackageManager.MATCH_DEFAULT_ONLY);
        return chosen != null && chosen.activityInfo != null && app.getPackageName().equals(chosen.activityInfo.packageName);
    }
}
