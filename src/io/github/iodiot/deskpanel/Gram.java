package io.github.iodiot.deskpanel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.*;
import org.json.*;

/**
 * Followers of an Instagram profile: files/instagram.txt holds its name. Instagram tells strangers no views, only followers; they come from
 * the profile's official embed, without an account. The panel remembers the number of every hour to say what a day brought.
 */
final class Gram {
    private static final long HOUR = 3_600_000L, DAY = 24 * HOUR;
    private static final Pattern CONTEXT = Pattern.compile("\"contextJSON\":\"((?:[^\"\\\\]|\\\\.)*+)\"");

    /** What the card needs, or null without a profile. Asks at most once an hour; what was known stays when Instagram doesn't answer. */
    static synchronized JSONObject today(File dir) {
        String name;
        try { name = text(new File(dir, "instagram.txt")).trim(); } catch (Exception e) { return null; }
        if (!name.matches("[\\w.]{1,30}")) return null;
        File kept = new File(dir, "instagram.json");
        JSONObject all;
        try { all = new JSONObject(text(kept)); } catch (Exception e) { all = new JSONObject(); }
        try {
            if (!name.equals(all.optString("name"))) all = new JSONObject().put("name", name).put("hours", new JSONArray());
            JSONArray hours = all.getJSONArray("hours");
            long now = System.currentTimeMillis(), last = hours.length() == 0 ? 0 : hours.getJSONObject(hours.length() - 1).getLong("at");
            if (now - last > HOUR - 5 * 60_000) {
                try {
                    JSONObject page = ask(name);
                    JSONArray later = new JSONArray();
                    for (int i = 0; i < hours.length(); i++) if (now - hours.getJSONObject(i).getLong("at") < 2 * DAY) later.put(hours.getJSONObject(i));
                    all.put("hours", hours = later.put(new JSONObject().put("at", now).put("n", page.getLong("followers_count"))));
                    JSONArray posts = page.optJSONArray("graphql_media");
                    JSONObject newest = posts == null || posts.length() == 0 ? null : posts.getJSONObject(0).optJSONObject("shortcode_media");
                    if (newest != null) all.put("image", newest.optString("display_url"));
                    File tmp = new File(dir, "instagram.tmp");
                    Files.write(tmp.toPath(), all.toString().getBytes(StandardCharsets.UTF_8));
                    tmp.renameTo(kept);
                } catch (Exception e) { android.util.Log.w("DeskPanel", "instagram " + e.getClass().getSimpleName()); }
            }
            return sum(name, all.optString("image"), hours);
        } catch (JSONException e) { return null; }
    }

    /** The newest number against the one closest to a day before it. People leave as well, so it may be less than none. */
    static JSONObject sum(String name, String image, JSONArray hours) throws JSONException {
        if (hours.length() == 0) return null;
        JSONObject newest = hours.getJSONObject(hours.length() - 1), before = hours.getJSONObject(0);
        long day = newest.getLong("at") - DAY;
        for (int i = 0; i < hours.length(); i++) if (Math.abs(hours.getJSONObject(i).getLong("at") - day) < Math.abs(before.getLong("at") - day)) before = hours.getJSONObject(i);
        JSONObject out = new JSONObject().put("name", name).put("image", image).put("total", newest.getLong("n")).put("at", newest.getLong("at"));
        return before == newest ? out : out.put("fresh", newest.getLong("n") - before.getLong("n")).put("since", before.getLong("at"));
    }

    private static JSONObject ask(String name) throws Exception {
        Matcher m = CONTEXT.matcher(Store.get("https://www.instagram.com/" + name + "/embed/", "User-Agent", "DeskPanel/1.0 (Android)"));
        if (!m.find()) throw new IOException("no numbers");
        // A JSON text inside a JSON text.
        return new JSONObject(new JSONArray("[\"" + m.group(1) + "\"]").getString(0)).getJSONObject("context");
    }

    private static String text(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
}
