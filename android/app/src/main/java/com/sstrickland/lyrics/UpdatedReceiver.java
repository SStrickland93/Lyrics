package com.sstrickland.lyrics;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Android tells the app when a new version of it has been installed. If that update was asked for a
 * moment ago with "Update now", open the app again so the driver isn't left on the home screen.
 * (Android may not allow this on every radio; then the app simply stays closed until it's opened.)
 */
public class UpdatedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        long asked = Updater.prefs(context).getLong("relaunchAt", 0);
        Updater.prefs(context).edit().remove("relaunchAt").apply();
        if (System.currentTimeMillis() - asked > 10L * 60 * 1000) return;   // only right after "Update now"
        try {
            context.startActivity(new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Exception ignored) { }
    }
}
