package io.github.iodiot.deskpanel;

import android.content.*;
import android.media.session.*;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;

/** Starts and pauses Spotify, where it was left. The access to notifications, which the panel has anyway, opens its player too. */
final class Music {
    private static final String SPOTIFY = "com.spotify.music";
    private final Context c;

    Music(Context c) { this.c = c.getApplicationContext(); }

    /** For the page: what was done. */
    @JavascriptInterface public String toggle() {
        MediaController player = player();
        if (player == null) {
            // Not running: the same key as on headphones wakes it.
            for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) c.sendBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON)
                .setComponent(new ComponentName(SPOTIFY, "com.spotify.mediasession.mediasession.receiver.MediaButtonReceiver"))
                .putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY)));
            return "woken";
        }
        if (playing(player)) { player.getTransportControls().pause(); return "paused"; }
        player.getTransportControls().play();
        return "started";
    }

    @JavascriptInterface public String state() {
        MediaController p = player();
        if (p == null) return "off";
        return (playing(p) ? "playing" : "paused") + (p.getPlaybackInfo().getPlaybackType() == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE ? " elsewhere" : " here");
    }

    /** For the card: what is on and whether it sounds here. */
    @JavascriptInterface public String now() {
        MediaController p = player();
        org.json.JSONObject o = new org.json.JSONObject();
        try {
            o.put("on", p == null ? "off" : playing(p) ? "playing" : "paused");
            android.media.MediaMetadata m = p == null ? null : p.getMetadata();
            if (m != null) o.put("title", text(m, android.media.MediaMetadata.METADATA_KEY_TITLE)).put("artist", text(m, android.media.MediaMetadata.METADATA_KEY_ARTIST));
            if (m != null) o.put("art", art(m));
            if (p != null) o.put("here", p.getPlaybackInfo().getPlaybackType() != MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE);
        } catch (org.json.JSONException ignored) { }
        return o.toString();
    }

    private String artOf = "", artName = "";
    /** The cover of what is on, by the name the page asks for. */
    private String art(android.media.MediaMetadata m) {
        String of = text(m, android.media.MediaMetadata.METADATA_KEY_TITLE) + "|" + text(m, android.media.MediaMetadata.METADATA_KEY_ALBUM);
        if (of.equals(artOf) && MailListener.photos.containsKey(artName)) return artName;
        android.graphics.Bitmap b = m.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART);
        if (b == null) return "";
        java.io.ByteArrayOutputStream jpeg = new java.io.ByteArrayOutputStream();
        b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, jpeg);
        artOf = of;
        artName = "art-" + Integer.toHexString(of.hashCode());
        MailListener.photos.put(artName, jpeg.toByteArray());
        return artName;
    }

    private static String text(android.media.MediaMetadata m, String key) { String s = m.getString(key); return s == null ? "" : s; }

    private static boolean playing(MediaController p) { return p.getPlaybackState() != null && p.getPlaybackState().getState() == PlaybackState.STATE_PLAYING; }

    private MediaController player() {
        try {
            for (MediaController m : c.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(c, MailListener.class)))
                if (SPOTIFY.equals(m.getPackageName())) return m;
        } catch (SecurityException e) { android.util.Log.w("DeskPanel", "music", e); }
        return null;
    }
}
