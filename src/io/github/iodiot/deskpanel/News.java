package io.github.iodiot.deskpanel;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** The newest posts of public Telegram channels: files/channels.txt lists them, one name a line, with ":4" after it for four posts instead of two. Their web pages need no account. */
final class News {
    private static final int POSTS = 2;
    /** Giveaways and paid posts. */
    private static final Pattern AD = Pattern.compile("розіграш|розыгрыш|#реклама|#ad\\b|на правах реклам|промокод|генеральн\\w+ партн", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Air raid notes: useful in an app with a siren, stale here. A longer story that mentions one stays. */
    private static final Pattern RAID = Pattern.compile("тривог|тревог|відбій|отбой|гучно|громко|вибух|взрыв|радар загроз|в укриття|в укрытие|шахед|балістик|баллистик|\\bкаб", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** What a channel sends by itself every day: power cut schedules, exchange rates, daily counts, greetings. */
    // On Android \w takes in Cyrillic by itself; the flag for it doesn't exist there.
    private static final Pattern ROUTINE = Pattern.compile("(граф[іи]к\\w*|черг\\w*|очеред\\w*)[^.!?]{0,40}(в[іи]дключен|отключен|знеструмлен|обесточ)|(в[іи]дключен|отключен)\\w*[^.!?]{0,40}(граф[іи]к|за чергами|по очередям)|курс\\w* (валют|долар|доллар|євро|евро)|(загальн|орієнтовн|общие|ориентировочн)\\w* (бойов|боев)?\\w* ?(втрат|потер)|(хвилин|минут)\\w* (мовчання|молчания)|^\\W*(доброго ранку|добрий ранок|доброе утро|на добраніч|спокойной ночи|прогноз погод)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Three spans of hours in one post make a timetable, whatever its words are. */
    private static final Pattern TIMETABLE = Pattern.compile("(?s)(\\d{1,2}:\\d\\d\\s*[–—-]\\s*\\d{1,2}:\\d\\d.*?){3}");
    private static final int SHORT = 45, NOTE = 160;

    static boolean skip(String body) {
        int letters = body.replaceAll("https?://\\S+", "").replaceAll("[^\\p{L}\\p{N} ]", "").trim().length();
        return letters < SHORT || AD.matcher(body).find() || ROUTINE.matcher(body).find() || TIMETABLE.matcher(body).find() || letters < NOTE && RAID.matcher(body).find();
    }

    static JSONArray collect(File dir) {
        List<JSONObject> out = new ArrayList<>();
        String[] names;
        try { names = new String(Files.readAllBytes(new File(dir, "channels.txt").toPath()), StandardCharsets.UTF_8).trim().split("\\s+"); }
        catch (Exception e) { return new JSONArray(); }
        for (String line : names) {
            String name = line.replaceAll(":\\d+$", "");
            int most = name.equals(line) ? POSTS : Math.min(10, Integer.parseInt(line.substring(name.length() + 1)));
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
                    Matcher shown = Pattern.compile("tgme_widget_message_(?:photo_wrap|video_thumb)[^>]*background-image:url\\('(https://[^']+)'").matcher(block);
                    String image = shown.find() ? shown.group(1) : "";
                    String body = plain(text.group(1));
                    // Many channels sign each post: "Name | Send news | Subscribe".
                    int sign = body.lastIndexOf(source + " |");
                    if (sign >= 0) body = body.substring(0, sign).trim();
                    // A link can't be opened from here.
                    body = body.replaceAll("(👉\\s*)?https?://\\S+", "").trim();
                    if (skip(body)) continue;
                    if (body.isEmpty() || System.currentTimeMillis() - at > 36 * 3_600_000L) continue;
                    posts.add(new JSONObject().put("source", source).put("channel", true).put("title", body.length() > 220 ? body.substring(0, 220) + "…" : body).put("time", at).put("image", image));
                }
                out.addAll(posts.subList(Math.max(0, posts.size() - most), posts.size()));
            } catch (Exception e) { android.util.Log.w("DeskPanel", "channel " + name, e); }
        }
        out.sort((x, y) -> Long.compare(y.optLong("time"), x.optLong("time")));
        return new JSONArray(out);
    }

    private static String plain(String html) { return android.text.Html.fromHtml(html, 0).toString().replace('\uFFFC', ' ').replaceAll("\\s+", " ").trim(); }
}
