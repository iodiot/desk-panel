package io.github.iodiot.deskpanel;

import android.content.*;
import android.provider.Settings;

/** Opens the panel after a restart. Android allows it only with "Appear on top" granted. */
public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        Morning.plan(c);
        open(c);
    }

    static void open(Context c) {
        if (Settings.canDrawOverlays(c)) c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
