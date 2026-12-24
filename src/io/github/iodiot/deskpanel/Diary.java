package io.github.iodiot.deskpanel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.util.*;
import org.json.JSONObject;

/**
 * One letter for each minute of a day: M the Mac was in use, 1 somebody moved, 0 nobody, a dot when the panel wasn't looking.
 * Stays on the phone, for sixty days.
 */
final class Diary {
    private static final int DAYS = 60;
    private final File file;
    private JSONObject days;

    Diary(File dir) {
        file = new File(dir, "diary.json");
        try { days = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)); }
        catch (Exception e) { days = new JSONObject(); }
    }

    /** Within a minute the stronger sign wins. */
    void note(char sign) {
        try {
            ZonedDateTime now = ZonedDateTime.now(ZoneId.of(Store.ZONE));
            String day = now.toLocalDate().toString();
            char[] line = days.optString(day, "").isEmpty() ? new char[1440] : days.getString(day).toCharArray();
            if (days.optString(day, "").isEmpty()) Arrays.fill(line, '.');
            int minute = now.getHour() * 60 + now.getMinute();
            if (".01M".indexOf(sign) <= ".01M".indexOf(line[minute])) return;
            line[minute] = sign;
            days.put(day, new String(line));
            String oldest = now.toLocalDate().minusDays(DAYS).toString();
            for (String d : new ArrayList<>(keys())) if (d.compareTo(oldest) < 0) days.remove(d);
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), days.toString().getBytes(StandardCharsets.UTF_8));
            tmp.renameTo(file);
        } catch (Exception e) { android.util.Log.w("DeskPanel", "diary", e); }
    }

    /** The screen slept because nobody was at home: those minutes were empty, not unknown. */
    void nobodySince() {
        try {
            ZonedDateTime now = ZonedDateTime.now(ZoneId.of(Store.ZONE));
            String day = now.toLocalDate().toString();
            if (!days.has(day)) return;
            char[] line = days.getString(day).toCharArray();
            for (int m = now.getHour() * 60 + now.getMinute() - 1; m >= 0 && line[m] == '.'; m--) line[m] = '0';
            days.put(day, new String(line));
        } catch (Exception e) { android.util.Log.w("DeskPanel", "diary", e); }
    }

    private List<String> keys() { List<String> k = new ArrayList<>(); days.keys().forEachRemaining(k::add); return k; }

    @Override public String toString() { return days.toString(); }
}
