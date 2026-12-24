package io.github.iodiot.deskpanel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.util.*;
import org.json.JSONObject;

/** One letter for each minute of a day: M the Mac was in use, 1 somebody moved, 0 nobody, a dot when the panel wasn't looking. */
final class Diary {
    private final Stats files;
    private final Map<String, String> days;

    Diary(File dir) {
        files = new Stats(dir, "diary", ".txt");
        // Until 24 December 2026 all days were in one file.
        File old = new File(dir, "diary.json");
        if (old.exists()) try {
            JSONObject all = new JSONObject(new String(Files.readAllBytes(old.toPath()), StandardCharsets.UTF_8));
            for (Iterator<String> i = all.keys(); i.hasNext(); ) { String d = i.next(); files.write(d, all.getString(d)); }
            old.delete();
        } catch (Exception e) { android.util.Log.w("DeskPanel", "old diary", e); }
        days = files.recent();
        days.values().removeIf(line -> line.length() != 1440);
    }

    /** Within a minute the stronger sign wins. */
    void note(char sign) {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(Store.ZONE));
        char[] line = line(now);
        int minute = now.getHour() * 60 + now.getMinute();
        if (".01M".indexOf(sign) <= ".01M".indexOf(line[minute])) return;
        line[minute] = sign;
        save(now, line);
    }

    /** The screen slept because nobody was at home: those minutes were empty, not unknown. */
    void nobodySince() {
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of(Store.ZONE));
        char[] line = line(now);
        for (int m = now.getHour() * 60 + now.getMinute() - 1; m >= 0 && line[m] == '.'; m--) line[m] = '0';
        save(now, line);
    }

    private char[] line(ZonedDateTime now) {
        String known = days.get(now.toLocalDate().toString());
        if (known != null) return known.toCharArray();
        char[] fresh = new char[1440];
        Arrays.fill(fresh, '.');
        return fresh;
    }

    private void save(ZonedDateTime now, char[] line) {
        String day = now.toLocalDate().toString();
        days.put(day, new String(line));
        while (days.size() > Stats.SHOWN) days.remove(Collections.min(days.keySet()));
        try { files.write(day, days.get(day)); } catch (IOException e) { android.util.Log.w("DeskPanel", "diary", e); }
    }

    @Override public String toString() { return new JSONObject(days).toString(); }
}
