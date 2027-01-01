package io.github.iodiot.deskpanel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Pattern;
import org.json.*;

/** What happened on this day, from Wikipedia: science, films, music and books rather than wars. Asked for once a day. */
final class Past {
    private static final Pattern LIKED = Pattern.compile("discover|invent|scien|physic|chemi|astronom|mathemat|telescope|comput|software|internet|website|video game|space|spacecraft|satellite|orbit|moon|\\bmars\\b|\\bfilm|movie|cinema|premiere|opera\\b|symphony|composer|album|painting|museum|novel|published|patent|first (flight|demonstration|performance|successful)|expedition|summit|bridge|railway|metro", Pattern.CASE_INSENSITIVE);
    private static final Pattern GRIM = Pattern.compile("\\bwar\\b|battle|kill|massacre|murder|bomb|attack|troops|army|forces|crash|disaster|earthquake|died|dead|death|execut|assassin|terror|genocide|riot|shooting|hostage|coup|invad|invasion|siege|sank|sunk|explo(de|sion)|fire", Pattern.CASE_INSENSITIVE);

    static JSONObject today(File dir) {
        java.time.LocalDate day = java.time.LocalDate.now(java.time.ZoneId.of(Store.ZONE));
        File f = new File(dir, "past.json");
        try {
            JSONObject kept = new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            if (kept.getString("date").equals(day.toString())) return kept;
        } catch (Exception ignored) { }
        try {
            String where = String.format(java.util.Locale.ROOT, "/%02d/%02d", day.getMonthValue(), day.getDayOfMonth());
            JSONObject best = null;
            // The short list is chosen by people; the long one helps on a day when it has nothing but battles.
            for (String list : new String[] {"selected", "events"}) {
                JSONArray all = new JSONObject(Store.get("https://en.wikipedia.org/api/rest_v1/feed/onthisday/" + list + where, null)).getJSONArray(list);
                int top = 0;
                for (int i = 0; i < all.length(); i++) {
                    String text = all.getJSONObject(i).getString("text").replaceAll("\\s*\\([^)]*pictured[^)]*\\)", "").trim();
                    if (GRIM.matcher(text).find() || text.length() > 130) continue;
                    int score = 0;
                    for (java.util.regex.Matcher m = LIKED.matcher(text); m.find(); ) score++;
                    if (score > top) { top = score; best = new JSONObject().put("date", day.toString()).put("year", all.getJSONObject(i).getInt("year")).put("text", text).put("image", image(all.getJSONObject(i).optJSONArray("pages"))); }
                }
                if (best != null) break;
            }
            if (best != null) Files.write(f.toPath(), best.toString().getBytes(StandardCharsets.UTF_8));
            return best;
        } catch (Exception e) { android.util.Log.w("DeskPanel", "past " + e); return null; }
    }

    /** A picture of what the event is about, if its articles have one. */
    private static String image(JSONArray pages) {
        for (int i = 0; pages != null && i < pages.length(); i++) {
            JSONObject t = pages.optJSONObject(i) == null ? null : pages.optJSONObject(i).optJSONObject("thumbnail");
            // Flags, maps and emblems say little.
            if (t != null && !t.optString("source").toLowerCase().contains(".svg")) return t.optString("source");
        }
        return "";
    }
}
