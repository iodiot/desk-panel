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
                plan(c);
                if (!Morning.plugged(c) || MainActivity.visible) return;
                // The Wi-Fi dozes with the phone and may lose the first question or two.
                Store store = new Store(c.getFilesDir());
                long start = SystemClock.elapsedRealtime();
                int idle = store.macIdle();
                while (idle < 0 && SystemClock.elapsedRealtime() - start < 5000) { SystemClock.sleep(1000); idle = store.macIdle(); }
                if (idle >= 0 && idle < 180) Morning.wake(c);
            } finally { result.finish(); }
        }).start();
    }
}
