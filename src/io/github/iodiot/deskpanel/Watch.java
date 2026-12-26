package io.github.iodiot.deskpanel;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** What to watch: each day a series from Netflix, one from Apple TV and a film from either, all recent and well rated.
 *  Series come from TVmaze, films from Wikipedia, ratings from the table that IMDb publishes every day. No keys. */
final class Watch {
    private static final int SERIES_DAYS = 60, FILM_DAYS = 240, KEEP_SHOWN = 400;
    private static final double SERIES_FROM = 7.1, FILM_FROM = 6.6;
    private static final int VOTES = 1000;
    private static final String WIKI = "https://en.wikipedia.org/w/api.php?format=json&formatversion=2&action=query";
    private static final String[][] FILMS = {{"Netflix", "Netflix original films"}, {"Apple TV", "Apple TV (streaming service) original films"}};
    private static final Pattern GENRE = Pattern.compile("\\b(?:is|was) an? (?:upcoming )?(?:\\d{4} )?([^.]{3,60}?) film\\b");
    private static final Pattern PLOT = Pattern.compile("\\b(follows|focuses on|tells the story|in the film|centers on|centres on|revolves|the plot|the story)\\b", Pattern.CASE_INSENSITIVE);
    // Without a story: what it is based on, or who plays.
    private static final Pattern BASED = Pattern.compile("\\bbased on\\b"), CAST = Pattern.compile("\\b(stars|starring)\\b");
    private static boolean busy;
    private static long tried;

    /** The picks at hand, at once. New ones are looked for once a day in the background and show at the next update. */
    static synchronized JSONArray today(File dir) {
        JSONObject kept = read(new File(dir, "watch.json"));
        String today = day().toString();
        if (!busy && !today.equals(kept.optString("date")) && System.currentTimeMillis() - tried > 3_600_000L) {
            busy = true;
            tried = System.currentTimeMillis();
            new Thread(() -> {
                try { choose(dir); } catch (Exception e) { android.util.Log.w("DeskPanel", "watch " + e); }
                finally { synchronized (Watch.class) { busy = false; } }
            }, "watch").start();
        }
        JSONArray picks = kept.optJSONArray("picks");
        return picks == null ? new JSONArray() : picks;
    }

    private static LocalDate day() { return LocalDate.now(java.time.ZoneId.of(Store.ZONE)); }

    private static void choose(File dir) throws Exception {
        LocalDate today = day();
        List<JSONObject> films = films(today), all = new ArrayList<>(films);
        Set<String> known = new HashSet<>();
        for (JSONObject f : films) known.add(f.getString("imdb"));
        for (JSONObject s : series(dir, today)) if (known.add(s.getString("imdb"))) all.add(s);
        Map<String, double[]> rated = ratings(known);
        File file = new File(dir, "watch.json");
        JSONObject shown = read(file).optJSONObject("shown");
        if (shown == null) shown = new JSONObject();
        JSONArray picks = new JSONArray();
        for (String group : new String[] {"Netflix series", "Apple TV series", "film"}) {
            JSONObject best = null;
            String bestSeen = "";
            double top = 0;
            for (JSONObject x : all) {
                boolean film = x.getString("kind").equals("film");
                double[] r = rated.get(x.getString("imdb"));
                if (!group.equals(film ? "film" : x.getString("kind")) || r == null || r[1] < VOTES || r[0] < (film ? FILM_FROM : SERIES_FROM)) continue;
                // A few votes say less than many: they pull towards the middle.
                double score = (r[0] * r[1] + 6.8 * 3000) / (r[1] + 3000);
                String seen = shown.optString(x.getString("imdb"));
                int older = seen.compareTo(bestSeen);
                // What was never shown goes first, then what was shown longest ago.
                if (best == null || older < 0 || older == 0 && score > top) { best = x; bestSeen = seen; top = score; best.put("rating", r[0]); }
            }
            if (best == null) continue;
            android.util.Log.i("DeskPanel", "watch " + group + ": " + best.getString("title") + " out of " + all.size() + ", rated " + rated.size());
            shown.put(best.getString("imdb"), today.toString());
            picks.put(best);
        }
        for (Iterator<String> i = shown.keys(); i.hasNext(); ) if (shown.getString(i.next()).compareTo(today.minusDays(KEEP_SHOWN).toString()) < 0) i.remove();
        if (picks.length() > 0) write(file, new JSONObject().put("date", today.toString()).put("picks", picks).put("shown", shown));
    }

    /** Everything that came out lately. Days already read are kept, so after the first time only the newest are asked for. */
    private static List<JSONObject> series(File dir, LocalDate today) throws Exception {
        File file = new File(dir, "watch-series.json");
        JSONObject kept = read(file), shows = kept.optJSONObject("shows");
        LocalDate first = today.minusDays(SERIES_DAYS), from = first;
        if (shows == null) shows = new JSONObject();
        else if (!kept.optString("until").isEmpty()) { LocalDate until = LocalDate.parse(kept.getString("until")).minusDays(2); if (until.isAfter(from)) from = until; }
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            try {
                JSONArray list = new JSONArray(Store.get("https://api.tvmaze.com/schedule/web?date=" + d, null));
                for (int i = 0; i < list.length(); i++) try {
                    JSONObject e = list.getJSONObject(i), s = e.getJSONObject("_embedded").getJSONObject("show"), channel = s.optJSONObject("webChannel"), ids = s.optJSONObject("externals");
                    String where = channel == null ? "" : channel.optString("name"), type = s.optString("type"), genres = s.optString("genres");
                    boolean apple = where.startsWith("Apple TV");
                    if (!apple && !where.equals("Netflix") || !type.matches("Scripted|Animation|Documentary") || genres.contains("Children") || ids == null || ids.isNull("imdb")) continue;
                    List<String> kinds = new ArrayList<>();
                    if (type.equals("Documentary")) kinds.add("Documentary");
                    JSONArray g = s.getJSONArray("genres");
                    for (int k = 0; k < g.length() && kinds.size() < 3; k++) kinds.add(kinds.isEmpty() ? g.getString(k) : g.getString(k).toLowerCase(Locale.ROOT));
                    int season = e.optInt("season");
                    String about = String.join(", ", kinds).replaceAll("(?i)(s)cience-fiction", "$1ci-fi"), number = season > 1 && season < 100 ? "Season " + season : "New";
                    JSONObject image = s.optJSONObject("image");
                    shows.put(s.getString("id"), new JSONObject().put("kind", (apple ? "Apple TV" : "Netflix") + " series").put("title", s.getString("name"))
                        .put("about", about.isEmpty() ? number : number + " · " + about).put("plot", plain(s.isNull("summary") ? "" : s.getString("summary")))
                        .put("image", image == null ? "" : image.optString("medium")).put("imdb", ids.getString("imdb")).put("last", d.toString()));
                } catch (JSONException e) { android.util.Log.w("DeskPanel", "a series without a part " + e); }
            } catch (IOException e) {
                // No answer: go on tomorrow, or in an hour, from this day.
                android.util.Log.w("DeskPanel", "series " + d + " " + e);
                break;
            }
            write(file, new JSONObject().put("until", d.toString()).put("shows", shows));
            Thread.sleep(600);
        }
        List<JSONObject> out = new ArrayList<>();
        for (Iterator<String> i = shows.keys(); i.hasNext(); ) {
            JSONObject s = shows.getJSONObject(i.next());
            if (s.getString("last").compareTo(first.toString()) < 0) i.remove(); else out.add(s);
        }
        return out;
    }

    private static List<JSONObject> films(LocalDate today) throws Exception {
        Map<String, JSONObject> found = new LinkedHashMap<>();
        for (String[] service : FILMS) for (int year = today.minusDays(FILM_DAYS).getYear(); year <= today.getYear(); year++) {
            String more = "";
            for (int page = 0; page < 8 && more != null; page++) {
                JSONObject answer = new JSONObject(Store.get(WIKI + "&generator=search&gsrnamespace=0&gsrlimit=20&gsrsearch=" + url("incategory:\"" + service[1] + "\" incategory:\"" + year + " films\"")
                    + "&prop=pageprops|extracts|pageimages&ppprop=wikibase_item&exintro=1&explaintext=1&exlimit=20&pithumbsize=250&pilicense=any&pilimit=20" + more, null));
                JSONArray pages = answer.has("query") ? answer.getJSONObject("query").getJSONArray("pages") : new JSONArray();
                for (int i = 0; i < pages.length(); i++) {
                    JSONObject p = pages.getJSONObject(i), props = p.optJSONObject("pageprops");
                    if (props == null) continue;
                    JSONObject film = found.computeIfAbsent(props.optString("wikibase_item"), k -> new JSONObject());
                    film.put("kind", "film").put("service", service[0]).put("title", p.getString("title").replaceAll(" \\([^)]*film\\)$", ""));
                    if (p.has("extract")) describe(film, p.getString("extract"));
                    if (p.has("thumbnail")) film.put("image", p.getJSONObject("thumbnail").getString("source"));
                }
                JSONObject next = answer.optJSONObject("continue");
                if (next == null) { more = null; continue; }
                StringBuilder b = new StringBuilder();
                for (Iterator<String> k = next.keys(); k.hasNext(); ) { String name = k.next(); b.append('&').append(name).append('=').append(url(next.getString(name))); }
                more = b.toString();
            }
        }
        List<JSONObject> out = new ArrayList<>();
        List<String> ids = new ArrayList<>(found.keySet());
        for (int i = 0; i < ids.size(); i += 50) {
            JSONObject facts = new JSONObject(Store.get("https://www.wikidata.org/w/api.php?action=wbgetentities&format=json&props=claims&ids=" + url(String.join("|", ids.subList(i, Math.min(ids.size(), i + 50)))), null)).getJSONObject("entities");
            for (String id : ids.subList(i, Math.min(ids.size(), i + 50))) {
                JSONObject claims = facts.has(id) ? facts.getJSONObject(id).optJSONObject("claims") : null;
                if (claims == null) continue;
                // The last known date: festivals come before the day it can be watched at home.
                String released = "", imdb = "";
                for (Object v : values(claims, "P577")) { String t = ((JSONObject) v).getString("time").substring(1, 11); if (!t.contains("-00") && t.compareTo(released) > 0) released = t; }
                for (Object v : values(claims, "P345")) imdb = v.toString();
                if (imdb.isEmpty() || released.compareTo(today.minusDays(FILM_DAYS).toString()) < 0 || released.compareTo(today.toString()) > 0) continue;
                JSONObject film = found.get(id);
                for (String part : new String[] {"about", "plot", "image"}) if (!film.has(part)) film.put(part, "");
                out.add(film.put("imdb", imdb));
            }
        }
        return out;
    }

    private static List<Object> values(JSONObject claims, String property) {
        List<Object> out = new ArrayList<>();
        JSONArray list = claims.optJSONArray(property);
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject value = list.optJSONObject(i).optJSONObject("mainsnak").optJSONObject("datavalue");
            if (value != null) out.add(value.opt("value"));
        }
        return out;
    }

    /** The kind of film from "is a 2026 American thriller film", and the first sentence that tells the story, or the next best one. */
    static void describe(JSONObject film, String intro) throws JSONException {
        Matcher kind = GENRE.matcher(intro);
        if (kind.find()) film.put("about", kind.group(1).substring(0, 1).toUpperCase(Locale.ROOT) + kind.group(1).substring(1));
        String[] parts = intro.replace('\n', ' ').split("(?<=[.!?])\\s+(?=[A-Z])");
        for (Pattern kindOf : new Pattern[] {PLOT, BASED, CAST}) for (int i = kindOf == PLOT ? 0 : 1; i < parts.length; i++) {
            if (!kindOf.matcher(parts[i]).find()) continue;
            film.put("plot", shorten(parts[i].replaceFirst("(?i)^(in|the plot of) the film,? ", "").trim()));
            return;
        }
    }

    /** TVmaze's description without its markup: the first sentence, and the second if there is room or the first says little. */
    static String plain(String html) {
        String[] parts = html.replaceAll("<[^>]+>", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replaceAll("\\s+", " ").trim().split("(?<=[.!?])\\s+(?=[A-Z])");
        int first = parts.length > 1 && parts[0].matches("(Hailed|Based on|From the (creator|maker|producer)).*") ? 1 : 0;
        String out = parts[first];
        if (parts.length > first + 1 && (out.length() < 60 || out.length() + parts[first + 1].length() < 150)) out += " " + parts[first + 1];
        return shorten(out);
    }

    private static String shorten(String s) {
        s = s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
        if (s.length() <= 170) return s;
        return s.substring(0, s.lastIndexOf(' ', 168)).replaceAll("[,;:—-]+$", "") + "…";
    }

    /** IMDb's table has every title there is, so it is read line by line and only the wanted ones are kept. */
    private static Map<String, double[]> ratings(Set<String> wanted) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://datasets.imdbws.com/title.ratings.tsv.gz").openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        Map<String, double[]> out = new HashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new java.util.zip.GZIPInputStream(c.getInputStream(), 65536), StandardCharsets.UTF_8), 65536)) {
            for (String line; (line = in.readLine()) != null; ) {
                int tab = line.indexOf('\t');
                if (tab < 0 || !wanted.contains(line.substring(0, tab))) continue;
                String[] f = line.split("\t");
                out.put(f[0], new double[] {Double.parseDouble(f[1]), Double.parseDouble(f[2])});
            }
        } finally { c.disconnect(); }
        return out;
    }

    private static String url(String s) throws IOException { return URLEncoder.encode(s, "UTF-8"); }

    private static JSONObject read(File f) {
        try { return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)); } catch (Exception e) { return new JSONObject(); }
    }

    private static void write(File f, JSONObject o) throws IOException { Files.write(f.toPath(), o.toString().getBytes(StandardCharsets.UTF_8)); }
}
