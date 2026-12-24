package io.github.iodiot.deskpanel;

import android.app.*;
import android.content.*;
import android.os.SystemClock;
import android.provider.Settings;

/** Opens the panel after a restart of the phone, and after a crash. Android allows it only with "Appear on top" granted. */
public final class Boot extends BroadcastReceiver {
    private static final String AGAIN = "io.github.iodiot.deskpanel.AGAIN";
    private static boolean guarded;

    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) && !AGAIN.equals(i.getAction())) return;
        Morning.plan(c);
        open(c);
    }

    static void open(Context c) {
        if (Settings.canDrawOverlays(c)) c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** A crash brings the panel back in three seconds; one that follows within a minute doesn't, so it can't go round and round. */
    static void guard(Context c) {
        if (guarded) return;
        guarded = true;
        Thread.UncaughtExceptionHandler usual = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                SharedPreferences notes = c.getSharedPreferences("guard", Context.MODE_PRIVATE);
                long now = System.currentTimeMillis();
                if (now - notes.getLong("crash", 0) > 60_000) {
                    PendingIntent again = PendingIntent.getBroadcast(c, 3, new Intent(AGAIN, null, c, Boot.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                    c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 3000, again);
                }
                notes.edit().putLong("crash", now).commit();
            } catch (Throwable ignored) { }
            usual.uncaughtException(thread, error);
        });
    }
}
