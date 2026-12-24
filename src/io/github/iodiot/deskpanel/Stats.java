package io.github.iodiot.deskpanel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.util.*;

/** One small file a day for each kind of statistics, kept for good. The page gets the last fifteen days. */
final class Stats {
    static final int SHOWN = 15;
    private final File dir;
    private final String prefix, suffix;

    Stats(File files, String kind, String suffix) {
        dir = folder(files);
        dir.mkdirs();
        prefix = kind + "-";
        this.suffix = suffix;
    }

    static File folder(File files) { return new File(files, "stats"); }

    static LocalDate today() { return LocalDate.now(ZoneId.of(Store.ZONE)); }

    /** The newest days, by date. */
    Map<String, String> recent() {
        Map<String, String> out = new TreeMap<>();
        for (int i = 0; i < SHOWN; i++) {
            String day = today().minusDays(i).toString();
            try { out.put(day, new String(Files.readAllBytes(file(day).toPath()), StandardCharsets.UTF_8)); } catch (IOException ignored) { }
        }
        return out;
    }

    void write(String day, String text) throws IOException {
        File tmp = new File(dir, prefix + day + ".tmp");
        Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
        if (!tmp.renameTo(file(day))) throw new IOException("can't write " + day);
    }

    private File file(String day) { return new File(dir, prefix + day + suffix); }
}
