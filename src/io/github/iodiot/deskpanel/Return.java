package io.github.iodiot.deskpanel;

import android.app.*;
import android.content.*;
import android.os.*;

/**
 * Another app was opened over the panel and the phone fell asleep in it: the panel comes back. While the screen is on,
 * somebody is using that app, so it waits. A screen switched off with the panel in front stays off.
 */
public final class Return extends BroadcastReceiver {
    private static PendingIntent look(Context c) {
        return PendingIntent.getBroadcast(c, 4, new Intent(c, Return.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static boolean lit(Context c) { return c.getSystemService(PowerManager.class).isInteractive(); }

    /** The panel left the screen; with the screen still on, something else took its place. */
    static void covered(Context c) { if (lit(c)) plan(c); }

    static void cancel(Context c) { c.getSystemService(AlarmManager.class).cancel(look(c)); }

    private static void plan(Context c) {
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 60_000, look(c));
    }

    @Override public void onReceive(Context c, Intent i) {
        if (MainActivity.visible) return;
        if (Morning.night()) { NightWatch.plan(c); return; }
        if (lit(c) || !Morning.plugged(c)) { plan(c); return; }
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                Presence.look(c);
                if (Presence.away()) Presence.watch(c); else Morning.wake(c);
            } finally { result.finish(); }
        }).start();
    }
}
