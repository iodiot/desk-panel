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
 */
final class Heat {
    private static final int SLOTS = 288, PARTS = 4, CELLS = Eyes.W * Eyes.H;
    private final Stats files;
    private final Map<String, int[][]> days = new TreeMap<>();
    private boolean changed;

    Heat(File dir) {
        files = new Stats(dir, "heat", ".json");
        // Until 24 December 2026 all days were in one file.
        File old = new File(dir, "heat.json");
        if (old.exists()) try {
            JSONObject all = new JSONObject(new String(Files.readAllBytes(old.toPath()), StandardCharsets.UTF_8));
            for (Iterator<String> i = all.keys(); i.hasNext(); ) { String d = i.next(); files.write(d, all.getJSONObject(d).toString()); }
            old.delete();
        } catch (Exception e) { android.util.Log.w("DeskPanel", "old heat", e); }
        files.recent().forEach((d, text) -> {
            try { JSONObject o = new JSONObject(text); days.put(d, new int[][] {ints(o, "parts", PARTS * CELLS), ints(o, "slots", SLOTS)}); }
            catch (JSONException e) { android.util.Log.w("DeskPanel", "heat " + d, e); }
        });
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

    /** Writes today; the text of all shown days, or null when nothing changed. */
    synchronized String save() {
        if (!changed) return null;
        changed = false;
        while (days.size() > Stats.SHOWN) days.remove(Collections.min(days.keySet()));
        String today = Stats.today().toString();
        try { if (days.containsKey(today)) files.write(today, text(days.get(today)).toString()); } catch (Exception e) { android.util.Log.w("DeskPanel", "heat", e); }
        return toString();
    }

    private static JSONObject text(int[][] day) throws JSONException { return new JSONObject().put("parts", new JSONArray(day[0])).put("slots", new JSONArray(day[1])); }

    @Override public synchronized String toString() {
        try {
            JSONObject all = new JSONObject();
            for (Map.Entry<String, int[][]> d : days.entrySet()) all.put(d.getKey(), text(d.getValue()));
            return all.toString();
        } catch (JSONException e) { return "{}"; }
    }
}
