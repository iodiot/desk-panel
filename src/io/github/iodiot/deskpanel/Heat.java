package io.github.iodiot.deskpanel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.util.*;
import org.json.*;

/**
 * Counts of movement, never pictures: how often each of the 32 x 24 cells changed in each quarter of the day (6, 10, 14, 18 to 22),
 * and how much changed in each five minutes.
 * Stays on the phone, for two weeks.
 */
final class Heat {
    private static final int DAYS = 14, SLOTS = 288, PARTS = 4, CELLS = Eyes.W * Eyes.H;
    private final File file;
    private final Map<String, int[][]> days = new TreeMap<>();
    private boolean changed;

    Heat(File dir) {
        file = new File(dir, "heat.json");
        try {
            JSONObject all = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (Iterator<String> i = all.keys(); i.hasNext(); ) { String d = i.next(); days.put(d, new int[][] {ints(all.getJSONObject(d), "parts", PARTS * CELLS), ints(all.getJSONObject(d), "slots", SLOTS)}); }
        } catch (Exception ignored) { }
    }

    private static int[] ints(JSONObject o, String key, int size) throws JSONException {
        JSONArray from = o.getJSONArray(key);
        int[] out = new int[size];
        for (int i = 0; i < Math.min(size, from.length()); i++) out[i] = from.getInt(i);
        return out;
    }

    synchronized void add(boolean[] moved, int count) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(Store.ZONE));
        int[][] day = days.computeIfAbsent(now.toLocalDate().toString(), d -> new int[][] {new int[PARTS * CELLS], new int[SLOTS]});
        int part = Math.max(0, Math.min(PARTS - 1, (now.getHour() - 6) / 4));
        for (int i = 0; i < moved.length; i++) if (moved[i]) day[0][part * CELLS + i]++;
        day[1][(now.getHour() * 60 + now.getMinute()) / 5] += count;
        changed = true;
    }

    /** Writes what is new; the text of all days, or null when nothing changed. */
    synchronized String save() {
        if (!changed) return null;
        changed = false;
        String oldest = LocalDate.now(ZoneId.of(Store.ZONE)).minusDays(DAYS).toString();
        days.keySet().removeIf(d -> d.compareTo(oldest) < 0);
        String text = toString();
        try {
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
            tmp.renameTo(file);
        } catch (Exception e) { android.util.Log.w("DeskPanel", "heat", e); }
        return text;
    }

    @Override public synchronized String toString() {
        try {
            JSONObject all = new JSONObject();
            for (Map.Entry<String, int[][]> d : days.entrySet()) all.put(d.getKey(), new JSONObject().put("parts", new JSONArray(d.getValue()[0])).put("slots", new JSONArray(d.getValue()[1])));
            return all.toString();
        } catch (JSONException e) { return "{}"; }
    }
}
