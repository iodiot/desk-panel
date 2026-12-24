package io.github.iodiot.deskpanel;

import android.app.*;
import android.content.*;
import android.os.SystemClock;

/** At night the screen sleeps, and once a minute this asks whether the Mac is in use: then the dim clock comes on. */
public final class NightWatch extends BroadcastReceiver {
    static void plan(Context c) {
        PendingIntent next = PendingIntent.getBroadcast(c, 2, new Intent(c, NightWatch.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 60_000, next);
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!Morning.night()) return;
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                if (Morning.plugged(c) && !MainActivity.visible && new Store(c.getFilesDir()).macInUse()) Morning.wake(c);
                plan(c);
            } finally { result.finish(); }
        }).start();
    }
}
