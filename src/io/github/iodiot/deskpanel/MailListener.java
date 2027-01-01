package io.github.iodiot.deskpanel;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.*;
import android.graphics.*;
import android.os.Handler;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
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
    /** Tickets and orders stay until they are used, and their letters are kept at more length: the date is in them. */
    private static final Pattern AWAITED = Pattern.compile("ticket|entrada|boarding|embarque|pedido|\\border\\b|compra|shipped|on its way|enviad|en camino|reparto|delivered|entregad", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    static volatile Runnable onChange;
    static volatile String unread = "[]";

    @Override public void onListenerConnected() {
        StatusBarNotification[] active = getActiveNotifications();
        if (active != null) for (StatusBarNotification n : active) if (GMAIL.equals(n.getPackageName())) onNotificationPosted(n);
        unopened();
        telegram();
    }

    @Override public void onNotificationRemoved(StatusBarNotification n) {
        if (TELEGRAM.equals(n.getPackageName())) telegram();
        else if (GMAIL.equals(n.getPackageName())) unopened();
    }

    /** Letters nobody has opened yet: Gmail takes its notification away once a letter is read, on any device. */
    private static volatile Set<String> waiting = Collections.emptySet();

    private void unopened() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            Set<String> now = new HashSet<>();
            if (active != null) for (StatusBarNotification n : active) if (GMAIL.equals(n.getPackageName()) && (n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0)
                now.add(text(n.getNotification().extras, Notification.EXTRA_TITLE) + "\n" + text(n.getNotification().extras, Notification.EXTRA_TEXT));
            if (now.equals(waiting)) return;
            waiting = now;
        } catch (Exception e) { android.util.Log.w("DeskPanel", "letters", e); return; }
        Runnable r = onChange;
        if (r != null) r.run();
    }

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
                // Telegram puts the same notification up again and again: the message's own time tells what is new.
                Bundle newest = null;
                if (messages != null) for (android.os.Parcelable m : messages) if (m instanceof Bundle && (newest == null || ((Bundle) m).getLong("time") >= newest.getLong("time"))) newest = (Bundle) m;
                long time = newest == null || newest.getLong("time") == 0 ? n.getPostTime() : newest.getLong("time");
                String type = newest == null ? null : newest.getString("type");
                android.net.Uri uri = type == null || !type.startsWith("image/") ? null : newest.getParcelable("uri");
                String picture = uri != null && !closed.contains(chat + "-" + time) ? photo(chat + "-" + time, uri) : uri != null ? saved(chat, time, false) : PICTURE.matcher(last).find() ? saved(chat, time, false) : FILM.matcher(last).find() ? saved(chat, time, true) : "";
                java.util.regex.Matcher link = Links.LINK.matcher(last);
                if (link.find()) {
                    // A bare address says nothing: the words around it, and what it leads to.
                    String address = link.group(), words = Links.LINK.matcher(last).replaceAll(" ").replaceAll("\\s+", " ").trim();
                    Links seen = SECRET.matcher(last).find() ? null : linked(address);
                    String title = seen == null || seen.title.isEmpty() ? "Link · " + Links.site(address) : seen.title;
                    last = words.isEmpty() ? title : words + " · " + title;
                    if (picture.isEmpty() && seen != null && seen.picture != null) picture = "link-" + Integer.toHexString(address.hashCode());
                }
                out.put(new JSONObject().put("id", chat).put("name", text(x, Notification.EXTRA_TITLE)).put("text", last.length() > 240 ? last.substring(0, 240) + "…" : last).put("count", messages == null ? 1 : Math.max(1, messages.length)).put("time", time).put("photo", picture));
            }
        } catch (Exception e) { android.util.Log.w("DeskPanel", "telegram", e); }
        unread = out.toString();
        Runnable r = onChange;
        if (r != null) r.run();
    }

    /** What the links lead to, in memory only; each is opened once. An empty place means: asked already, nothing to show. */
    private final Map<String, Optional<Links>> links = Collections.synchronizedMap(new LinkedHashMap<String, Optional<Links>>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Optional<Links>> e) { return size() > 30; }
    });

    private Links linked(String address) {
        Optional<Links> known = links.get(address);
        String name = "link-" + Integer.toHexString(address.hashCode());
        if (known != null) {
            if (known.isPresent() && known.get().picture != null) photos.putIfAbsent(name, known.get().picture);
            return known.orElse(null);
        }
        if (opening.add(name)) work.execute(() -> {
            try {
                links.put(address, Optional.ofNullable(Links.open(address)));
                new Handler(getMainLooper()).post(this::telegram);
            } finally { opening.remove(name); }
        });
        return null;
    }

    /** The newest pictures, in memory only, by the names the page asks for. */
    static final Map<String, byte[]> photos = Collections.synchronizedMap(new LinkedHashMap<String, byte[]>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 14; }
    });
    private final Set<String> closed = Collections.synchronizedSet(new HashSet<>());
    private final Set<String> opening = Collections.synchronizedSet(new HashSet<>());
    private final ExecutorService work = Executors.newCachedThreadPool();
    /** What Telegram writes instead of a picture it has not started to download. */
    private static final Pattern PICTURE = Pattern.compile("^(🖼|Photo$)");
    private static final Pattern FILM = Pattern.compile("^(📹|Video$)");
    /** How long after the message its picture or video may turn up in the gallery. */
    private static final long ARRIVES = 120_000, FILM_ARRIVES = 120_000;
    /** Telegram may also save it first and tell of the message some seconds later. */
    private static final long EARLY = 20_000;
    /** Pictures of two chats closer than this can't be told apart. */
    private static final long CLASH = 30_000;
    /** Larger videos would not fit in the page's memory. */
    private static final long FILM_MAX = 40_000_000;
    /** The newest picture message and the newest video message of each chat. */
    private final Map<String, Long> pictured = new ConcurrentHashMap<>(), filmed = new ConcurrentHashMap<>();
    /** The newest videos by the names the page asks for; the files stay in the gallery. */
    static final Map<String, android.net.Uri> films = Collections.synchronizedMap(new LinkedHashMap<String, android.net.Uri>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, android.net.Uri> e) { return size() > 6; }
    });

    /** The picture's name once it is ready; until then nothing, and the list is sent again when it is. */
    private String photo(String name, android.net.Uri uri) {
        if (photos.containsKey(name)) return name;
        if (opening.add(name)) work.execute(() -> {
            try {
                keep(name, uri);
            } catch (Exception e) {
                // The gallery may still have it.
                android.util.Log.w("DeskPanel", "photo " + e.getClass().getSimpleName());
                closed.add(name);
                new Handler(getMainLooper()).post(this::telegram);
            } finally { opening.remove(name); }
        });
        return "";
    }

    private void keep(String name, android.net.Uri uri) throws IOException {
        Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (d, info, source) -> {
            int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            if (longest > 2400) d.setTargetSampleSize((longest + 2399) / 2400);
        });
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 90, jpeg);
        photos.put(name, jpeg.toByteArray());
        new Handler(getMainLooper()).post(this::telegram);
    }

    /** Telegram often notifies a moment before it downloads the picture and never adds it. With "Save to Gallery" on for private chats, the picture turns up there. */
    private String saved(String chat, long time, boolean film) {
        String name = (film ? "video-" : "") + chat + "-" + time;
        Map<String, Long> newest = film ? filmed : pictured;
        long arrives = film ? FILM_ARRIVES : ARRIVES;
        newest.put(chat, time);
        if (film ? films.containsKey(name) : photos.containsKey(name)) return name;
        if (checkSelfPermission(film ? VIDEOS : IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED && opening.add(name)) work.execute(() -> {
            try {
                long before = -1;
                int looks = 0;
                while (true) {
                    boolean last = System.currentTimeMillis() > time + arrives;
                    android.net.Uri uri = inGallery(film, time, arrives);
                    // The gallery does not say whose picture it is: with two chats at once, better none than a wrong one.
                    if (newest.entrySet().stream().anyMatch(e -> !e.getKey().equals(chat) && Math.abs(e.getValue() - time) <= CLASH)) { android.util.Log.i("DeskPanel", "two chats at once: no picture"); return; }
                    if (uri != null && film) {
                        // Shown once the file has stopped growing.
                        long size = size(uri);
                        if (size > FILM_MAX) return;
                        if (size > 0 && size == before) { poster(name, uri); films.put(name, uri); new Handler(getMainLooper()).post(this::telegram); return; }
                        before = size;
                    } else if (uri != null) try { keep(name, uri); return; } catch (IOException e) { android.util.Log.w("DeskPanel", "saved photo " + e); }
                    if (last && (before <= 0 || looks++ > 3)) return;
                    Thread.sleep(500);
                }
            } catch (Exception e) { android.util.Log.w("DeskPanel", "saved photo " + e); }
            finally { opening.remove(name); }
        });
        return "";
    }

    static final String IMAGES = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
    static final String VIDEOS = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_VIDEO" : "android.permission.READ_EXTERNAL_STORAGE";

    private long size(android.net.Uri uri) {
        try (android.content.res.AssetFileDescriptor f = getContentResolver().openAssetFileDescriptor(uri, "r")) { return f == null ? -1 : f.getLength(); }
        catch (IOException e) { return -1; }
    }

    /** One picture of a video, for its card. */
    private void poster(String name, android.net.Uri uri) {
        try {
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            getContentResolver().loadThumbnail(uri, new android.util.Size(1000, 1000), null).compress(Bitmap.CompressFormat.JPEG, 88, jpeg);
            photos.put("poster-" + name, jpeg.toByteArray());
        } catch (IOException e) { android.util.Log.w("DeskPanel", "poster " + e); }
    }

    private android.net.Uri inGallery(boolean film, long time, long arrives) {
        android.net.Uri all = film ? android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI : android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        try (android.database.Cursor c = getContentResolver().query(all, new String[]{"_id"}, "relative_path LIKE '%Telegram%' AND date_added BETWEEN ? AND ?",
                new String[]{"" + (time - EARLY) / 1000, "" + (time + arrives) / 1000}, "ABS(date_added - " + time / 1000 + "), _id DESC")) {
            return c != null && c.moveToFirst() ? android.content.ContentUris.withAppendedId(all, c.getLong(0)) : null;
        }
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
        unopened();
        Runnable r = onChange;
        if (r != null) r.run();
    }

    private static String text(Bundle b, String key) { CharSequence c = b.getCharSequence(key); return c == null ? "" : c.toString().trim(); }

    private static synchronized void add(File dir, String from, String subject, String body, long time) throws Exception {
        int most = AWAITED.matcher(subject).find() ? 700 : 200;
        JSONArray out = new JSONArray().put(new JSONObject().put("from", from).put("subject", subject)
            .put("text", body.length() > most ? body.substring(0, most) : body).put("time", time));
        JSONArray old = new JSONArray(read(dir));
        for (int i = 0; i < old.length() && out.length() < 60; i++) {
            JSONObject o = old.getJSONObject(i);
            if (o.optString("from").equals(from) && o.optString("subject").equals(subject)) continue;
            // Apple's mail is kept longer: the app statuses come from it.
            if (System.currentTimeMillis() - o.optLong("time") < (o.optString("from").contains("App Store") ? 30 : AWAITED.matcher(o.optString("subject")).find() ? 14 : 3) * DAY) out.put(o);
        }
        File tmp = new File(dir, "mail.tmp");
        Files.write(tmp.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
        tmp.renameTo(new File(dir, "mail.json"));
    }

    /** The letters for the page; those already read are marked: orders, tickets and app statuses still come from them. */
    static String letters(File dir) {
        try {
            JSONArray all = new JSONArray(read(dir));
            Set<String> now = waiting;
            for (int i = 0; i < all.length(); i++) { JSONObject m = all.getJSONObject(i); m.put("read", !now.contains(m.optString("from") + "\n" + m.optString("subject"))); }
            return all.toString();
        } catch (Exception e) { return "[]"; }
    }

    static String read(File dir) {
        try { return new String(Files.readAllBytes(new File(dir, "mail.json").toPath()), StandardCharsets.UTF_8); }
        catch (Exception e) { return "[]"; }
    }
}
