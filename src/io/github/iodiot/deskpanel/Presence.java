package io.github.iodiot.deskpanel;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import java.io.File;
import java.net.*;
import java.nio.file.Files;

/**
 * Is the owner at home? Looks for their phone on the Wi-Fi. files/home.txt holds its name and after how many
 * minutes of silence the screen may sleep, for example "iPhone.local 5"; without the file this is off.
 * A phone may keep silent for hours while it lies unused, so work at the Mac counts as well.
 */
public final class Presence extends BroadcastReceiver {
    private static volatile long seen = SystemClock.elapsedRealtime();
    private static volatile long limit = Long.MAX_VALUE;

    /** A touch, or the screen being switched on, counts as someone at home. */
    static void here() { seen = SystemClock.elapsedRealtime(); }

    static boolean away() { return SystemClock.elapsedRealtime() - seen > limit; }

    /** Blocks for a few seconds: not for the main thread. */
    static void look(Context c) {
        String[] home;
        try { home = new String(Files.readAllBytes(new File(c.getFilesDir(), "home.txt").toPath())).trim().split("\\s+"); }
        catch (Exception e) { limit = Long.MAX_VALUE; return; }
        ConnectivityManager net = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities on = net.getNetworkCapabilities(net.getActiveNetwork());
        // Without Wi-Fi of its own the panel can't tell, so it doesn't count the silence.
        if (on == null || !on.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || answers(home[0]) || new Store(c.getFilesDir()).macInUse()) here();
        limit = Long.parseLong(home[1]) * 60_000;
    }

    private static boolean answers(String ip) {
        try { if (new ProcessBuilder("/system/bin/ping", "-c", "2", "-W", "2", ip).start().waitFor() == 0) return true; }
        catch (Exception ignored) { }
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress(ip, 62078), 3000); return true; }
        catch (ConnectException e) { return String.valueOf(e.getMessage()).contains("ECONNREFUSED"); }
        catch (Exception e) { return false; }
    }

    /** While the screen sleeps the app is frozen, so an alarm looks once a minute. */
    static void watch(Context c) {
        PendingIntent next = PendingIntent.getBroadcast(c, 1, new Intent(c, Presence.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 60_000, next);
    }

    @Override public void onReceive(Context c, Intent i) {
        // At night the clock may still be wanted, and in the morning the panel wakes anyway.
        if (Morning.night()) { NightWatch.plan(c); return; }
        if (!away()) return;
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                look(c);
                if (away()) watch(c); else if (Morning.plugged(c)) Morning.wake(c);
            } finally { result.finish(); }
        }).start();
    }
}
