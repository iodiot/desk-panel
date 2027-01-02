package io.github.iodiot.deskpanel;

import android.app.*;
import android.content.*;
import android.os.*;
import java.time.*;

/** The screen sleeps from NIGHT_FROM to NIGHT_TO; an alarm wakes it in the morning if the phone is charging. */
public final class Morning extends BroadcastReceiver {
    static final LocalTime NIGHT_FROM = LocalTime.of(22, 0), NIGHT_TO = LocalTime.of(6, 0);

    /** A touch at night lights the whole panel: for ten minutes, and from four o'clock on until the day begins. */
    private static final LocalTime EARLY_BIRD = LocalTime.of(4, 0);
    private static final long GLANCE = 10 * 60_000;
    private static volatile long litUntil;

    static void touched() {
        if (!dark()) return;
        LocalTime t = LocalTime.now(ZoneId.of(Store.ZONE));
        boolean up = !t.isBefore(EARLY_BIRD) && t.isBefore(NIGHT_TO);
        litUntil = SystemClock.elapsedRealtime() + (up ? Duration.between(t, NIGHT_TO).toMillis() + 60_000 : GLANCE);
    }

    /** Night, unless somebody has just touched the panel. */
    static boolean night() { return dark() && SystemClock.elapsedRealtime() > litUntil; }

    /** Night by the clock. */
    static boolean dark() {
        LocalTime t = LocalTime.now(ZoneId.of(Store.ZONE));
        return NIGHT_FROM.isAfter(NIGHT_TO) ? !t.isBefore(NIGHT_FROM) || t.isBefore(NIGHT_TO) : !t.isBefore(NIGHT_FROM) && t.isBefore(NIGHT_TO);
    }

    static boolean plugged(Context c) {
        Intent battery = c.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return battery != null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    static void plan(Context c) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(Store.ZONE)), at = now.with(NIGHT_TO);
        if (!at.isAfter(now)) at = now.plusDays(1).with(NIGHT_TO);
        PendingIntent wake = PendingIntent.getBroadcast(c, 0, new Intent(c, Morning.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), wake);
    }

    @Override public void onReceive(Context c, Intent i) {
        plan(c);
        // The screen may be on already, after a night at the Mac: the day starts with somebody at home all the same.
        Presence.here();
        if (plugged(c)) wake(c);
    }

    @SuppressWarnings("deprecation")
    static void wake(Context c) {
        c.getSystemService(PowerManager.class).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "deskpanel:morning").acquire(15_000);
        Boot.open(c);
    }
}
