package io.github.iodiot.deskpanel;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.*;

/**
 * Views of a YouTube channel: files/youtube.txt holds its ID (UC...). The films and Shorts are counted one by one on their public
 * pages, without a key: the channel's own counter runs a day or two behind. YouTube doesn't tell strangers what came in a day,
 * so the panel remembers the counts of every hour and compares.
 */
final class Tube {
    private static final long HOUR = 3_600_000L, DAY = 24 * HOUR;
    private static final Pattern ID = Pattern.compile("\"videoId\":\"([\\w-]{11})\""), VIEWS = Pattern.compile("\"viewCount\":\"(\\d+)\""),
        OWNER = Pattern.compile("\"externalChannelId\":\"(UC[\\w-]+)\""), NAME = Pattern.compile("<meta property=\"og:title\" content=\"([^\"]*)\""), FACE = Pattern.compile("<meta property=\"og:image\" content=\"([^\"]*)\"");

    /** What the card needs, or null without a channel. Asks at most once an hour; what was known stays when YouTube doesn't answer. */
    static synchronized JSONObject today(File dir) {
        String channel;
        try { channel = text(new File(dir, "youtube.txt")).trim().split("\\s+")[0]; } catch (Exception e) { return null; }
        if (!channel.matches("UC[\\w-]{20,}")) return null;
        File kept = new File(dir, "youtube.json");
        JSONObject all;
        try { all = new JSONObject(text(kept)); } catch (Exception e) { all = new JSONObject(); }
        try {
            if (!channel.equals(all.optString("channel"))) all = new JSONObject().put("channel", channel).put("hours", new JSONArray());
            JSONArray hours = all.getJSONArray("hours");
            long now = System.currentTimeMillis(), last = hours.length() == 0 ? 0 : hours.getJSONObject(hours.length() - 1).getLong("at");
            if (now - last > HOUR - 5 * 60_000) {
                try {
                    JSONObject views = count(channel, all);
                    JSONArray later = new JSONArray();
                    for (int i = 0; i < hours.length(); i++) if (now - hours.getJSONObject(i).getLong("at") < 2 * DAY) later.put(hours.getJSONObject(i));
                    all.put("hours", hours = later.put(new JSONObject().put("at", now).put("views", views)));
                    File tmp = new File(dir, "youtube.tmp");
                    Files.write(tmp.toPath(), all.toString().getBytes(StandardCharsets.UTF_8));
                    tmp.renameTo(kept);
                } catch (Exception e) { android.util.Log.w("DeskPanel", "youtube " + e.getClass().getSimpleName()); }
            }
            return sum(all.optString("name"), all.optString("image"), hours);
        } catch (JSONException e) { return null; }
    }

    /** The newest count against the one closest to a day before it. */
    static JSONObject sum(String name, String image, JSONArray hours) throws JSONException {
        if (hours.length() == 0) return null;
        JSONObject newest = hours.getJSONObject(hours.length() - 1), before = hours.getJSONObject(0);
        long day = newest.getLong("at") - DAY;
        for (int i = 0; i < hours.length(); i++) if (Math.abs(hours.getJSONObject(i).getLong("at") - day) < Math.abs(before.getLong("at") - day)) before = hours.getJSONObject(i);
        JSONObject now = newest.getJSONObject("views"), then = before.getJSONObject("views");
        long total = 0, fresh = 0;
        for (Iterator<String> k = now.keys(); k.hasNext(); ) {
            String id = k.next();
            long n = now.getLong(id);
            total += n;
            // YouTube takes doubtful views back now and then: that is not less than none.
            fresh += Math.max(0, n - then.optLong(id));
        }
        JSONObject out = new JSONObject().put("name", name).put("image", image).put("total", total).put("films", now.length()).put("at", newest.getLong("at"));
        // Until a day of counts has gathered, the card says since when.
        return before == newest ? out : out.put("fresh", fresh).put("since", before.getLong("at"));
    }

    private static JSONObject count(String channel, JSONObject all) throws Exception {
        Set<String> ids = new LinkedHashSet<>();
        for (String tab : new String[] {"videos", "shorts"}) {
            String page = page("https://www.youtube.com/channel/" + channel + "/" + tab);
            for (Matcher m = ID.matcher(page); m.find(); ) ids.add(m.group(1));
            Matcher name = NAME.matcher(page), face = FACE.matcher(page);
            if (name.find()) all.put("name", android.text.Html.fromHtml(name.group(1), 0).toString());
            if (face.find()) all.put("image", face.group(1).replace("&amp;", "&"));
        }
        // The tabs name the thirty newest; the older ones are known from before.
        JSONArray hours = all.getJSONArray("hours");
        JSONObject known = hours.length() == 0 ? new JSONObject() : hours.getJSONObject(hours.length() - 1).getJSONObject("views");
        for (Iterator<String> k = known.keys(); k.hasNext(); ) ids.add(k.next());
        if (ids.isEmpty()) throw new IOException("no films");
        ExecutorService work = Executors.newFixedThreadPool(4);
        try {
            Map<String, Future<Long>> asked = new LinkedHashMap<>();
            for (String id : ids) asked.put(id, work.submit(() -> {
                String page = page("https://www.youtube.com/watch?v=" + id);
                Matcher owner = OWNER.matcher(page), views = VIEWS.matcher(page);
                return owner.find() && owner.group(1).equals(channel) && views.find() ? Long.parseLong(views.group(1)) : -1L;
            }));
            JSONObject out = new JSONObject();
            for (Map.Entry<String, Future<Long>> a : asked.entrySet()) {
                long n;
                // One page that didn't come must not look like lost views.
                try { n = a.getValue().get(40, TimeUnit.SECONDS); } catch (ExecutionException | TimeoutException e) { n = -1; }
                if (n < 0) n = known.optLong(a.getKey(), -1);
                if (n >= 0) out.put(a.getKey(), n);
            }
            if (out.length() == 0) throw new IOException("no views");
            return out;
        } finally { work.shutdownNow(); }
    }

    /** The full page: to a phone YouTube gives another one, without the counts. */
    private static String page(String address) throws IOException { return Store.get(address + (address.contains("?") ? "&" : "?") + "hl=en&ucbcb=1", "User-Agent", "DeskPanel/1.0"); }

    private static String text(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
}
