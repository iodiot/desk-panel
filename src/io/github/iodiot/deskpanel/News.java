package io.github.iodiot.deskpanel;

import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;
import org.xmlpull.v1.*;

/** Spanish headlines in English. Only public headlines go to the translator, never mail or calendar. */
final class News {
    private static final String[][] FEEDS = {
        {"La Vanguardia", "https://www.lavanguardia.com/rss/home.xml", "5"},
        {"20 Minutos · Barcelona", "https://www.20minutos.es/rss/barcelona/", "4"},
        {"El País · Catalunya", "https://feeds.elpais.com/mrss-s/list/ep/site/elpais.com/section/espana/subsection/catalunya", "3"}};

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
                String title = item.getString("title"), english = known.optString(title);
                if (english.isEmpty() && translate) {
                    try { english = translate(title); }
                    catch (Exception e) { translate = false; android.util.Log.w("DeskPanel", "translation stopped", e); }
                }
                if (!english.isEmpty()) { used.put(title, english); item.put("title", english); }
                out.add(item);
            }
        }
        if (out.size() > 0) Files.write(file.toPath(), used.toString().getBytes(StandardCharsets.UTF_8));
        out.sort((a, b) -> Long.compare(b.optLong("time"), a.optLong("time")));
        return new JSONArray(out);
    }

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
