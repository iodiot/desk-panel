package io.github.iodiot.deskpanel;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import org.xmlpull.v1.*;

/** Headlines, Spanish ones in English, and posts of public Telegram channels as they are. Only public headlines go to the translator, never mail or calendar. */
final class News {
    /** Name, address, how many headlines, language. */
    private static final String[][] FEEDS = {
        {"BBC World", "https://feeds.bbci.co.uk/news/world/rss.xml", "4", "en"},
        {"Kyiv Independent", "https://kyivindependent.com/news-archive/rss/", "3", "en"},
        {"La Vanguardia", "https://www.lavanguardia.com/rss/home.xml", "2", "es"},
        {"9to5Mac", "https://9to5mac.com/feed/", "2", "en"},
        {"20 Minutos · Barcelona", "https://www.20minutos.es/rss/barcelona/", "1", "es"}};
    private static final int POSTS = 3;

    static JSONArray collect(File dir) throws Exception {
        File file = new File(dir, "translations-en.json");
        JSONObject known = new JSONObject(), used = new JSONObject();
        try { known = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)); } catch (Exception ignored) { }
        List<JSONObject> out = new ArrayList<>();
        boolean translate = true;
        for (String[] feed : FEEDS) {
            List<JSONObject> items;
            try { items = parse(Store.get(feed[1], null), feed[0]); }
            catch (Exception e) { android.util.Log.w("DeskPanel", "news " + feed[0], e); continue; }
            items.sort((a, b) -> Long.compare(b.optLong("time"), a.optLong("time")));
            for (JSONObject item : items.subList(0, Math.min(Integer.parseInt(feed[2]), items.size()))) {
                if (feed[3].equals("en")) { out.add(item); continue; }
                String title = item.getString("title"), english = known.optString(title);
                if (english.isEmpty() && translate) {
                    try { english = translate(title); }
                    catch (Exception e) { translate = false; android.util.Log.w("DeskPanel", "translation stopped", e); }
                }
                if (!english.isEmpty()) { used.put(title, english); item.put("title", english); }
                out.add(item);
            }
        }
        channels(dir, out);
        if (out.size() > 0) Files.write(file.toPath(), used.toString().getBytes(StandardCharsets.UTF_8));
        out.sort((a, b) -> Long.compare(b.optLong("time"), a.optLong("time")));
        return new JSONArray(out);
    }

    /** files/channels.txt lists public channels, one name a line; their web pages need no account. */
    private static void channels(File dir, List<JSONObject> out) {
        String[] names;
        try { names = new String(Files.readAllBytes(new File(dir, "channels.txt").toPath()), StandardCharsets.UTF_8).trim().split("\\s+"); }
        catch (Exception e) { return; }
        for (String name : names) {
            if (!name.matches("\\w{4,}")) continue;
            try {
                String page = Store.get("https://t.me/s/" + name, null);
                Matcher t = Pattern.compile("property=\"og:title\" content=\"([^\"]*)\"").matcher(page);
                String source = t.find() ? plain(t.group(1)) : name;
                List<JSONObject> posts = new ArrayList<>();
                for (String block : page.split("tgme_widget_message_wrap")) {
                    Matcher text = Pattern.compile("(?s)<div class=\"tgme_widget_message_text js-message_text\"[^>]*>(.*?)</div>").matcher(block);
                    Matcher time = Pattern.compile("<time datetime=\"([^\"]+)\" class=\"time\"").matcher(block);
                    if (!text.find() || !time.find()) continue;
                    long at = java.time.OffsetDateTime.parse(time.group(1)).toInstant().toEpochMilli();
                    String body = plain(text.group(1));
                    if (body.isEmpty() || System.currentTimeMillis() - at > 36 * 3_600_000L) continue;
                    posts.add(new JSONObject().put("source", source).put("channel", true).put("title", body.length() > 220 ? body.substring(0, 220) + "…" : body).put("time", at));
                }
                out.addAll(posts.subList(Math.max(0, posts.size() - POSTS), posts.size()));
            } catch (Exception e) { android.util.Log.w("DeskPanel", "channel " + name, e); }
        }
    }

    private static String plain(String html) { return android.text.Html.fromHtml(html, 0).toString().replace('\uFFFC', ' ').replaceAll("\\s+", " ").trim(); }

    private static List<JSONObject> parse(String xml, String source) throws Exception {
        XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
        p.setInput(new StringReader(xml.trim()));
        List<JSONObject> out = new ArrayList<>();
        SimpleDateFormat format = new SimpleDateFormat("d MMM yyyy HH:mm:ss Z", Locale.US);
        String title = null, date = null;
        boolean inside = false;
        for (int e = p.next(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
            String tag = p.getName();
            if (e == XmlPullParser.START_TAG) {
                if (tag.equals("item")) { inside = true; title = date = null; }
                else if (inside && tag.equals("title") && title == null) title = p.nextText().trim();
                else if (inside && tag.equals("pubDate")) date = p.nextText().trim();
            } else if (e == XmlPullParser.END_TAG && tag.equals("item")) {
                inside = false;
                if (title == null || title.isEmpty() || date == null) continue;
                long time = format.parse(date.replaceFirst("^\\w+, *", "").replace("GMT", "+0000")).getTime();
                if (System.currentTimeMillis() - time < 36 * 3_600_000L) out.add(new JSONObject().put("source", source).put("title", title).put("time", time));
            }
        }
        return out;
    }

    private static String translate(String text) throws Exception {
        JSONObject r = new JSONObject(Store.get("https://api.mymemory.translated.net/get?langpair=es%7Cen&q=" + URLEncoder.encode(text, "UTF-8"), null));
        String out = r.getJSONObject("responseData").optString("translatedText");
        if (r.optInt("responseStatus") != 200 || r.optBoolean("quotaFinished") || out.isEmpty() || out.startsWith("MYMEMORY WARNING")) throw new IOException("translator limit");
        return out;
    }
}
