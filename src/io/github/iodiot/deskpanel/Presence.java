package io.github.iodiot.deskpanel;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import java.io.File;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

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
        if (on == null || !on.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || found(c, home[0])) here();
        limit = Long.parseLong(home[1]) * 60_000;
    }

    /**
     * A phone lying asleep may not answer to its name, only to its address, and the router changes that now and then,
     * back to an old one too. So all is asked at once: the name, the last addresses that worked, and the Mac.
     */
    private static boolean found(Context c, String name) {
        File kept = new File(c.getFilesDir(), "home-address.txt");
        List<String> known = new ArrayList<>();
        try { for (String ip : new String(Files.readAllBytes(kept.toPath())).trim().split("\\s+")) if (!ip.isEmpty()) known.add(ip); } catch (Exception ignored) { }
        ExecutorService all = Executors.newCachedThreadPool();
        try {
            CompletionService<Boolean> first = new ExecutorCompletionService<>(all);
            for (String ip : known) first.submit(() -> answers(ip));
            first.submit(() -> new Store(c.getFilesDir()).macInUse());
            // Goes on after another answer was quicker: this is how a new address is learnt.
            first.submit(() -> {
                String ip = name.endsWith(".local") ? Named.find(name, 4000) : name;
                if (ip == null || !answers(ip)) return false;
                if (known.isEmpty() || !known.get(0).equals(ip)) {
                    List<String> now = new ArrayList<>(known);
                    now.remove(ip);
                    now.add(0, ip);
                    Files.write(kept.toPath(), String.join(" ", now.subList(0, Math.min(4, now.size()))).getBytes());
                }
                return true;
            });
            for (int n = known.size() + 2; n > 0; n--) if (first.take().get()) return true;
        } catch (Exception e) { android.util.Log.w("DeskPanel", "presence " + e); }
        finally { all.shutdown(); }
        return false;
    }

    private static boolean answers(String ip) {
        try { if (new ProcessBuilder("/system/bin/ping", "-c", "2", "-W", "2", ip).start().waitFor() == 0) return true; }
        catch (Exception ignored) { }
        try (Socket s = new Socket()) { s.connect(new InetSocketAddress(ip, 62078), 3000); return true; }
        catch (ConnectException e) { return String.valueOf(e.getMessage()).contains("ECONNREFUSED"); }
        catch (Exception e) { return false; }
    }

    /** While the screen sleeps the app is frozen, so an alarm looks three times a minute. */
    static void watch(Context c) {
        PendingIntent next = PendingIntent.getBroadcast(c, 1, new Intent(c, Presence.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 20_000, next);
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
