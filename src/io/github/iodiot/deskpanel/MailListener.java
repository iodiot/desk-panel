package io.github.iodiot.deskpanel;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Pattern;
import org.json.*;

/** Reads new mail from the Gmail app's notifications and who wrote in Telegram, so the panel needs no passwords. Everything stays on the phone. */
public final class MailListener extends NotificationListenerService {
    private static final String GMAIL = "com.google.android.gm";
    private static final String TELEGRAM = "org.telegram.messenger";
    private static final long DAY = 86_400_000L;
    /** Codes and sign-in links must never reach the panel. */
    private static final Pattern SECRET = Pattern.compile("\\bcode\\b|c[oó]digo|\\bкод\\b|verif|one-time|\\botp\\b|password|contraseña|парол|sign-in link|magic link|log ?in (attempt|link)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NOISE = Pattern.compile("indeed|tecnoempleo|job alert|alerta de empleo|unsubscribe|darse de baja|newsletter", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    static volatile Runnable onChange;
    static volatile String unread = "[]";

    @Override public void onListenerConnected() {
        StatusBarNotification[] active = getActiveNotifications();
        if (active != null) for (StatusBarNotification n : active) if (GMAIL.equals(n.getPackageName())) onNotificationPosted(n);
        telegram();
    }

    @Override public void onNotificationRemoved(StatusBarNotification n) { if (TELEGRAM.equals(n.getPackageName())) telegram(); }

    /** Unread private chats: the name, the newest message and how many there are. Kept in memory only. Groups, channels and Telegram's own codes are left out. */
    private void telegram() {
        JSONArray out = new JSONArray();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) for (StatusBarNotification n : active) {
                String chat = n.getNotification().getShortcutId();
                if (!TELEGRAM.equals(n.getPackageName()) || chat == null || !chat.matches("ndid_\\d+") || chat.equals("ndid_777000")) continue;
                Bundle x = n.getNotification().extras;
                android.os.Parcelable[] messages = x.getParcelableArray(Notification.EXTRA_MESSAGES);
                String last = text(x, Notification.EXTRA_TEXT);
                out.put(new JSONObject().put("id", chat).put("name", text(x, Notification.EXTRA_TITLE)).put("text", last.length() > 240 ? last.substring(0, 240) : last).put("count", messages == null ? 1 : Math.max(1, messages.length)).put("time", n.getPostTime()));
            }
        } catch (Exception e) { android.util.Log.w("DeskPanel", "telegram", e); }
        unread = out.toString();
        Runnable r = onChange;
        if (r != null) r.run();
    }

    @Override public void onNotificationPosted(StatusBarNotification n) {
        if (TELEGRAM.equals(n.getPackageName())) { telegram(); return; }
        if (!GMAIL.equals(n.getPackageName()) || (n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        Bundle x = n.getNotification().extras;
        String from = text(x, Notification.EXTRA_TITLE), subject = text(x, Notification.EXTRA_TEXT), big = text(x, Notification.EXTRA_BIG_TEXT);
        if (big.startsWith(subject)) big = big.substring(subject.length()).trim();
        String all = from + "\n" + subject + "\n" + big;
        if (subject.isEmpty() || SECRET.matcher(all).find() || NOISE.matcher(all).find()) return;
        try { add(getFilesDir(), from, subject, big, n.getPostTime()); }
        catch (Exception e) { android.util.Log.w("DeskPanel", "mail", e); }
        Runnable r = onChange;
        if (r != null) r.run();
    }

    private static String text(Bundle b, String key) { CharSequence c = b.getCharSequence(key); return c == null ? "" : c.toString().trim(); }

    private static synchronized void add(File dir, String from, String subject, String body, long time) throws Exception {
        JSONArray out = new JSONArray().put(new JSONObject().put("from", from).put("subject", subject)
            .put("text", body.length() > 200 ? body.substring(0, 200) : body).put("time", time));
        JSONArray old = new JSONArray(read(dir));
        for (int i = 0; i < old.length() && out.length() < 60; i++) {
            JSONObject o = old.getJSONObject(i);
            if (o.optString("from").equals(from) && o.optString("subject").equals(subject)) continue;
            // Apple's mail is kept longer: the app statuses come from it.
            if (System.currentTimeMillis() - o.optLong("time") < (o.optString("from").contains("App Store") ? 30 : 3) * DAY) out.put(o);
        }
        File tmp = new File(dir, "mail.tmp");
        Files.write(tmp.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
        tmp.renameTo(new File(dir, "mail.json"));
    }

    static String read(File dir) {
        try { return new String(Files.readAllBytes(new File(dir, "mail.json").toPath()), StandardCharsets.UTF_8); }
        catch (Exception e) { return "[]"; }
    }
}
