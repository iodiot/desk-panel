package io.github.iodiot.deskpanel;

import android.os.SystemClock;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.*;
import org.json.*;

/** Collects what the panel shows: public App Store data, plus App Store Connect when a key is loaded. */
final class Store {
    private static final String[][] APPS = {
        {"6845448587", "Pista Sol"}, {"6843608283", "Mindweigh"}, {"6826722530", "Familiar"},
        {"6826629091", "Talewood"}};
    private static final String[] COUNTRIES = {"us", "es", "gb", "ua"};
    private static final String[] RATED = {"us", "es", "gb", "ua", "pt", "it", "fr", "de", "pl", "mx"};
    // The city on the panel: change these four together.
    static final String CITY = "Barcelona", ZONE = "Europe/Madrid";
    private static final double LAT = 41.39, LON = 2.17;
    private static final String WEATHER = "https://api.open-meteo.com/v1/forecast?latitude=" + LAT + "&longitude=" + LON
        + "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&hourly=temperature_2m,precipitation_probability,weather_code,wind_speed_10m"
        + "&daily=sunrise,sunset,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2&wind_speed_unit=ms&timeformat=unixtime";
    private static final String RADAR = "https://api.rainviewer.com/public/weather-maps.json";
    private static final String API = "https://api.appstoreconnect.apple.com/v1/";

    private final File dir;

    Store(File dir) { this.dir = dir; }

    /** An App Store Connect key is on the phone. */
    boolean keyed() { return new File(dir, "key.p8").exists() && new File(dir, "asc.json").exists(); }

    JSONObject collect() throws Exception {
        boolean keyed = keyed();
        String token = null, note = null;
        if (keyed) {
            try { token = token(); } catch (Exception e) { note = "App Store Connect key can't be read. Load it again."; }
        }
        JSONArray apps = new JSONArray();
        List<JSONObject> reviews = new ArrayList<>();
        int failed = 0;
        for (String[] app : APPS) {
            JSONObject row = new JSONObject().put("name", app[1]);
            try {
                JSONArray found = new JSONObject(get("https://itunes.apple.com/lookup?country=us&id=" + app[0], null)).getJSONArray("results");
                if (found.length() > 0) {
                    JSONObject r = found.getJSONObject(0);
                    row.put("live", r.optString("version")).put("released", r.optString("currentVersionReleaseDate"))
                       .put("icon", r.optString("artworkUrl100")).put("rating", r.optDouble("averageUserRating", 0))
                       .put("ratings", r.optInt("userRatingCount"));
                }
                boolean done = false;
                if (token != null) {
                    try {
                        row.put("versions", versions(app[0], token));
                        connectReviews(app, token, reviews);
                        done = true;
                    } catch (Refused e) {
                        note = "App Store Connect refused the key (" + e.code + "). Check its role.";
                    }
                }
                if (!done && found.length() > 0) publicReviews(app, reviews);
            } catch (IOException | JSONException e) {
                // Apple didn't answer for this one: what was known stays.
                failed++;
                android.util.Log.w("DeskPanel", "skipped " + app[1], e);
                row = before(app[1], row);
            }
            apps.put(row);
        }
        rate(apps);
        if (failed == APPS.length) throw new IOException("no connection");
        reviews.sort((a, b) -> b.optString("date").compareTo(a.optString("date")));
        JSONArray news = new JSONArray();
        try {
            news = News.collect(dir);
            if (news.length() == 0) news = new JSONObject(read("last.json")).getJSONArray("news");
        } catch (Exception e) { android.util.Log.w("DeskPanel", "news", e); }
        return new JSONObject().put("apps", apps).put("news", news).put("holidays", holidays())
            .put("place", new JSONObject().put("city", CITY).put("zone", ZONE).put("lat", LAT).put("lon", LON))
            .put("weather", optional(WEATHER, "weather")).put("radar", optional(RADAR, "radar"))
            .put("reviews", new JSONArray(reviews.subList(0, Math.min(4, reviews.size()))))
            .put("past", Past.today(dir)).put("watch", Watch.today(dir)).put("tube", Tube.today(dir)).put("gram", Gram.today(dir)).put("connected", keyed).put("note", note == null ? "" : note).put("updated", System.currentTimeMillis());
    }

    /** The shop counts stars country by country: one request for each, all apps at once. */
    private static void rate(JSONArray apps) throws JSONException {
        StringBuilder ids = new StringBuilder();
        for (String[] app : APPS) ids.append(ids.length() == 0 ? "" : ",").append(app[0]);
        Map<String, double[]> sums = new HashMap<>();
        for (String country : RATED) {
            try {
                JSONArray found = new JSONObject(get("https://itunes.apple.com/lookup?country=" + country + "&id=" + ids, null)).getJSONArray("results");
                for (int i = 0; i < found.length(); i++) {
                    JSONObject r = found.getJSONObject(i);
                    double[] sum = sums.computeIfAbsent(r.optString("trackId"), k -> new double[2]);
                    int n = r.optInt("userRatingCount");
                    sum[0] += r.optDouble("averageUserRating", 0) * n;
                    sum[1] += n;
                }
            } catch (IOException | JSONException e) { android.util.Log.w("DeskPanel", "ratings " + country + " " + e); return; }
        }
        for (int i = 0; i < apps.length(); i++) {
            double[] sum = sums.get(APPS[i][0]);
            if (sum != null) apps.getJSONObject(i).put("rating", sum[1] == 0 ? 0 : sum[0] / sum[1]).put("ratings", (int) sum[1]);
        }
    }

    /** Public holidays in Catalonia, this year and next; each year is asked for once. */
    private JSONArray holidays() {
        JSONArray out = new JSONArray();
        int year = java.time.LocalDate.now(java.time.ZoneId.of(ZONE)).getYear();
        for (int y = year; y <= year + 1; y++) {
            try {
                File f = new File(dir, "holidays-" + y + ".json");
                if (!f.exists()) {
                    String json = get("https://date.nager.at/api/v3/PublicHolidays/" + y + "/ES", null);
                    new JSONArray(json);
                    Files.write(f.toPath(), json.getBytes(StandardCharsets.UTF_8));
                }
                JSONArray all = new JSONArray(read(f.getName()));
                for (int i = 0; i < all.length(); i++) {
                    JSONObject h = all.getJSONObject(i);
                    JSONArray where = h.optJSONArray("counties");
                    if (where == null || where.toString().contains("\"ES-CT\"")) out.put(new JSONObject().put("date", h.getString("date")).put("name", h.getString("name")));
                }
            } catch (Exception e) { android.util.Log.w("DeskPanel", "holidays " + y, e); }
        }
        return out;
    }

    /** "/sessions" (Claude Code) or "/devices" (batteries) from the Mac, or null when it can't be reached. The .local name comes and goes, so its last address is kept. */
    String mac(String path) {
        try {
            JSONObject conf = new JSONObject(read("mac.json"));
            URL url = new URL(conf.getString("url"));
            String ip = conf.optString("ip");
            try {
                String found = InetAddress.getByName(url.getHost()).getHostAddress();
                if (!found.equals(ip) && !found.contains(":")) {
                    ip = found;
                    Files.write(new File(dir, "mac.json").toPath(), conf.put("ip", ip).toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (UnknownHostException ignored) { }
            if (ip.isEmpty()) return null;
            return new JSONArray(get(new URL("http", ip, url.getPort(), path).toString(), "X-Token", conf.getString("token"), 4000)).toString();
        } catch (Exception e) { return null; }
    }

    /** The Mac was touched in the last three minutes. Asleep or away counts as no. */
    boolean macInUse() { int idle = macIdle(); return idle >= 0 && idle < 180; }

    /** Seconds since the Mac was touched, or -1 when it doesn't answer. */
    int macIdle() {
        try {
            int idle = new JSONArray(mac("/active")).getInt(0);
            if (idle < 180) macUsed = SystemClock.elapsedRealtime() - idle * 1000L;
            return idle;
        } catch (Exception e) { return -1; }
    }

    /** The night clock stays on this long after the Mac was last touched: a shower or a tea is not yet sleep. */
    private static final long LINGER = 60 * 60_000L;
    private static volatile long macUsed = -LINGER;

    static boolean macLately() { return SystemClock.elapsedRealtime() - macUsed < LINGER; }

    /** Copies days that changed since the last time to the Mac. Whatever fails is sent again an hour later. */
    void backUp() {
        File[] all = Stats.folder(dir).listFiles((d, n) -> !n.endsWith(".tmp"));
        File mark = new File(dir, "backup.txt");
        long since = 0, start = System.currentTimeMillis();
        try { since = Long.parseLong(read("backup.txt").trim()); } catch (Exception ignored) { }
        if (all == null) return;
        try {
            JSONObject conf = new JSONObject(read("mac.json"));
            int port = new URL(conf.getString("url")).getPort();
            for (File f : all) {
                if (f.lastModified() < since) continue;
                HttpURLConnection c = (HttpURLConnection) new URL("http", conf.getString("ip"), port, "/stats/" + f.getName()).openConnection();
                c.setConnectTimeout(4000);
                c.setReadTimeout(9000);
                c.setRequestMethod("PUT");
                c.setDoOutput(true);
                c.setRequestProperty("X-Token", conf.getString("token"));
                byte[] body = Files.readAllBytes(f.toPath());
                c.setFixedLengthStreamingMode(body.length);
                try {
                    try (OutputStream out = c.getOutputStream()) { out.write(body); }
                    int code = c.getResponseCode();
                    // 409: the Mac has more of that day than this phone does.
                    if (code != 200 && code != 409) throw new IOException("HTTP " + code);
                } finally { c.disconnect(); }
            }
            Files.write(mark.toPath(), String.valueOf(start).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { android.util.Log.w("DeskPanel", "backup " + e); }
    }

    /** New items for the hourly minute; the last ones stay when the Mac is away. */
    String pauses() {
        String fresh = mac("/pauses");
        try {
            if (fresh != null && fresh.length() > 2) Files.write(new File(dir, "pauses.json").toPath(), fresh.getBytes(StandardCharsets.UTF_8));
            return read("pauses.json");
        } catch (Exception e) { return "[]"; }
    }

    /** Weather is an extra: when a request fails, the last answer stays and the rest of the panel still updates. */
    private JSONObject optional(String url, String name) {
        try { return new JSONObject(get(url, null)); }
        catch (Exception e) { android.util.Log.w("DeskPanel", "skipped " + url, e); }
        try { return new JSONObject(read("last.json")).optJSONObject(name); } catch (Exception e) { return null; }
    }

    private JSONObject before(String name, JSONObject none) {
        try {
            JSONArray old = new JSONObject(read("last.json")).getJSONArray("apps");
            for (int i = 0; i < old.length(); i++) if (name.equals(old.getJSONObject(i).getString("name"))) return old.getJSONObject(i);
        } catch (Exception ignored) { }
        return none;
    }

    /** The newest version of each platform. */
    private static JSONArray versions(String id, String token) throws Exception {
        JSONArray data = new JSONObject(get(API + "apps/" + id + "/appStoreVersions?limit=50", token)).getJSONArray("data");
        Map<String, JSONObject> newest = new TreeMap<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject a = data.getJSONObject(i).getJSONObject("attributes");
            String platform = a.optString("platform");
            JSONObject old = newest.get(platform);
            if (old == null || a.optString("createdDate").compareTo(old.optString("createdDate")) > 0) newest.put(platform, a);
        }
        JSONArray out = new JSONArray();
        for (Map.Entry<String, JSONObject> e : newest.entrySet()) {
            JSONObject a = e.getValue();
            out.put(new JSONObject().put("platform", e.getKey()).put("version", a.optString("versionString"))
                .put("state", a.optString("appVersionState", a.optString("appStoreState"))));
        }
        return out;
    }

    private static void connectReviews(String[] app, String token, List<JSONObject> out) throws Exception {
        JSONArray data = new JSONObject(get(API + "apps/" + app[0] + "/customerReviews?sort=-createdDate&limit=4", token)).getJSONArray("data");
        for (int i = 0; i < data.length(); i++) {
            JSONObject a = data.getJSONObject(i).getJSONObject("attributes");
            out.add(review(app[1], a.optInt("rating"), a.optString("title"), a.optString("body"),
                a.optString("territory"), java.time.OffsetDateTime.parse(a.getString("createdDate")).toInstant().toString()));
        }
    }

    private static void publicReviews(String[] app, List<JSONObject> out) {
        for (String country : COUNTRIES) {
            try {
                Object entry = new JSONObject(get("https://itunes.apple.com/" + country + "/rss/customerreviews/id=" + app[0]
                    + "/sortBy=mostRecent/json", null)).getJSONObject("feed").opt("entry");
                JSONArray list = entry instanceof JSONArray ? (JSONArray) entry : new JSONArray();
                if (entry instanceof JSONObject) list.put(entry);
                for (int i = 0; i < Math.min(4, list.length()); i++) {
                    JSONObject r = list.getJSONObject(i);
                    if (!r.has("im:rating")) continue;
                    out.add(review(app[1], Integer.parseInt(label(r, "im:rating")), label(r, "title"), label(r, "content"),
                        country.toUpperCase(Locale.ROOT), java.time.OffsetDateTime.parse(label(r, "updated")).toInstant().toString()));
                }
            } catch (Exception e) {
                android.util.Log.w("DeskPanel", "reviews " + app[1] + " " + country, e);
            }
        }
    }

    private static String label(JSONObject o, String key) throws JSONException { return o.getJSONObject(key).getString("label"); }

    private static JSONObject review(String app, int stars, String title, String text, String country, String date) throws JSONException {
        return new JSONObject().put("app", app).put("stars", stars).put("title", title).put("text", text).put("country", country).put("date", date);
    }

    static final class Refused extends IOException {
        final int code;
        Refused(int code) { super("HTTP " + code); this.code = code; }
    }

    static String get(String url, String token) throws IOException { return get(url, "Authorization", token == null ? null : "Bearer " + token); }

    static String get(String url, String header, String value) throws IOException { return get(url, header, value, 15000); }

    static String get(String url, String header, String value, int patience) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(patience);
        c.setReadTimeout(patience + 5000);
        c.setUseCaches(false);
        if (value != null) c.setRequestProperty(header, value);
        try {
            int code = c.getResponseCode();
            if (code == 401 || code == 403) throw new Refused(code);
            if (code != 200) throw new IOException("HTTP " + code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            try (InputStream in = c.getInputStream()) { for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n); }
            return out.toString("UTF-8");
        } finally { c.disconnect(); }
    }

    private String token() throws Exception {
        JSONObject conf = new JSONObject(read("asc.json"));
        String pem = read("key.p8").replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(pem, Base64.DEFAULT)));
        long now = System.currentTimeMillis() / 1000;
        String head = b64(new JSONObject().put("alg", "ES256").put("kid", conf.getString("keyId")).put("typ", "JWT").toString().getBytes(StandardCharsets.UTF_8));
        String body = b64(new JSONObject().put("iss", conf.getString("issuerId")).put("iat", now - 30).put("exp", now + 900)
            .put("aud", "appstoreconnect-v1").toString().getBytes(StandardCharsets.UTF_8));
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(key);
        s.update((head + "." + body).getBytes(StandardCharsets.UTF_8));
        return head + "." + body + "." + b64(raw(s.sign()));
    }

    /** JWT wants r and s as 32 bytes each, Java gives DER. */
    static byte[] raw(byte[] der) {
        byte[] out = new byte[64];
        int at = 2;
        for (int part = 0; part < 2; part++) {
            int len = der[at + 1], from = at + 2;
            int skip = Math.max(0, len - 32), size = len - skip;
            System.arraycopy(der, from + skip, out, part * 32 + 32 - size, size);
            at = from + len;
        }
        return out;
    }

    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP); }

    String read(String name) throws IOException { return new String(Files.readAllBytes(new File(dir, name).toPath()), StandardCharsets.UTF_8); }
}
