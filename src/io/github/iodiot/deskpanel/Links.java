package io.github.iodiot.deskpanel;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/**
 * What a link in a message leads to: the title and the picture its page offers for previews. Asked without cookies or an account.
 * Links that may do something when opened (confirm, sign in, unsubscribe) and addresses inside the home network are never opened.
 */
final class Links {
    static final Pattern LINK = Pattern.compile("(?i)\\b(?:https?://|www\\.)[^\\s<>\"]+|\\b(?:instagram\\.com|youtu\\.be|youtube\\.com|tiktok\\.com|t\\.me|maps\\.app\\.goo\\.gl)/[^\\s<>\"]+");
    private static final Pattern ACTS = Pattern.compile("(?i)token|confirm|verif|unsubscribe|reset|log-?in|sign-?in|signup|auth|invite|/join|otp|code=|key=|secret|password|accept|cancel|delete|pay(ment)?\\b|checkout");
    private static final Pattern META = Pattern.compile("(?i)<meta\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*+>"), PART = Pattern.compile("(?s)([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')"), TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");
    private static final int PAGE_MAX = 1_500_000, PICTURE_MAX = 8_000_000, HOPS = 5;

    final String title;
    final byte[] picture;
    private Links(String title, byte[] picture) { this.title = title; this.picture = picture; }

    static String site(String link) {
        try { return new URL(whole(link)).getHost().replaceFirst("^(www|m|mobile)\\.", ""); } catch (Exception e) { return "link"; }
    }

    private static String whole(String link) {
        link = link.replaceAll("[).,!?;:»”']+$", "");
        link = link.matches("(?i)https?://.*") ? link.replaceFirst("(?i)^http://", "https://") : "https://" + link;
        // What follows the question mark there only tells who shared it.
        return link.matches("(?i)https://(www\\.)?(instagram|tiktok|facebook)\\.com/.*") ? link.replaceFirst("[?#].*$", "") : link;
    }

    /** Takes seconds: not for the main thread. Null when there is nothing to show. */
    static Links open(String link) {
        try {
            String address = whole(link);
            if (ACTS.matcher(address).find()) return null;
            // These two show a consent page to strangers, but answer a question about a video.
            Matcher film = Pattern.compile("(?i)https://(?:[\\w-]+\\.)?(youtube|youtu|tiktok)\\.(?:com|be)/.+").matcher(address);
            if (film.matches()) {
                String asked = "https://www." + (film.group(1).equalsIgnoreCase("tiktok") ? "tiktok" : "youtube") + ".com/oembed?format=json&url=" + URLEncoder.encode(address, "UTF-8");
                org.json.JSONObject o = new org.json.JSONObject(new String(get(asked, PAGE_MAX).body, StandardCharsets.UTF_8));
                String cover = o.optString("thumbnail_url"), by = o.optString("author_name");
                return new Links((by.isEmpty() ? "" : by + ": ") + o.optString("title"), cover.isEmpty() ? null : small(get(cover, PICTURE_MAX).body));
            }
            Answer a = get(address, PAGE_MAX);
            if (a.type.startsWith("image/")) return new Links("", small(a.body));
            if (!a.type.contains("html")) return null;
            String page = new String(a.body, StandardCharsets.UTF_8);
            Map<String, String> said = new HashMap<>();
            for (Matcher m = META.matcher(page); m.find(); ) {
                Map<String, String> parts = new HashMap<>();
                for (Matcher p = PART.matcher(m.group()); p.find(); ) parts.put(p.group(1).toLowerCase(Locale.ROOT), p.group(2) != null ? p.group(2) : p.group(3));
                String name = parts.getOrDefault("property", parts.get("name")), value = parts.get("content");
                if (name != null && value != null && !value.trim().isEmpty()) said.putIfAbsent(name.toLowerCase(Locale.ROOT), plain(value));
            }
            Matcher t = TITLE.matcher(page);
            String title = said.getOrDefault("og:title", said.getOrDefault("twitter:title", t.find() ? plain(t.group(1)) : ""));
            // "Name on Instagram: "the words below the picture"".
            Matcher insta = Pattern.compile("(?s)^(.{1,80}?) on Instagram: [\"“](.*?)[\"”]?$").matcher(title);
            if (insta.find()) title = insta.group(1) + ": " + insta.group(2);
            String image = said.getOrDefault("og:image:secure_url", said.getOrDefault("og:image", said.get("twitter:image")));
            byte[] picture = null;
            if (image != null) try {
                Answer p = get(new URL(new URL(a.address), image).toString().replaceFirst("^http://", "https://"), PICTURE_MAX);
                if (p.type.startsWith("image/") && !p.type.contains("svg")) picture = small(p.body);
            } catch (IOException e) { android.util.Log.w("DeskPanel", "link picture " + e.getClass().getSimpleName()); }
            return title.isEmpty() && picture == null ? null : new Links(title, picture);
        } catch (Exception e) { android.util.Log.w("DeskPanel", "link " + e.getClass().getSimpleName()); return null; }
    }

    /** As large as the screen needs, no more: thirty of them stay in memory. */
    private static byte[] small(byte[] picture) throws IOException {
        android.graphics.Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(picture)), (d, info, source) -> {
            int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
            if (longest > 1400) d.setTargetSampleSize((longest + 1399) / 1400);
        });
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, jpeg);
        return jpeg.toByteArray();
    }

    private static final class Answer { String address, type; byte[] body; }

    private static Answer get(String address, int most) throws IOException {
        for (int hop = 0; hop < HOPS; hop++) {
            URL url = new URL(address);
            if (!url.getProtocol().equals("https") || ACTS.matcher(url.getHost() + url.getPath()).find()) throw new IOException("not opened");
            for (InetAddress a : InetAddress.getAllByName(url.getHost())) if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress() || a.isMulticastAddress() || a instanceof Inet6Address && (a.getAddress()[0] & 0xfe) == 0xfc) throw new IOException("inside");
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "DeskPanel/1.0 (Android)");
            c.setRequestProperty("Accept-Language", "en");
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { address = new URL(url, c.getHeaderField("Location")).toString(); continue; }
                if (code != 200) throw new IOException("HTTP " + code);
                Answer a = new Answer();
                a.address = address;
                a.type = String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                try (InputStream in = c.getInputStream()) { for (int n; out.size() < most && (n = in.read(buf)) > 0; ) out.write(buf, 0, n); }
                // Half a page still has its head; half a picture is no picture.
                if (out.size() >= most && a.type.startsWith("image/")) throw new IOException("too large");
                a.body = out.toByteArray();
                return a;
            } finally { c.disconnect(); }
        }
        throw new IOException("too many redirects");
    }

    private static String plain(String html) { return android.text.Html.fromHtml(html, 0).toString().replace('\uFFFC', ' ').replaceAll("\\s+", " ").trim(); }
}
