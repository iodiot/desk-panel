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

    private static boolean playing(MediaController p) { return p.getPlaybackState() != null && p.getPlaybackState().getState() == PlaybackState.STATE_PLAYING; }

    private MediaController player() {
        try {
            for (MediaController m : c.getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(c, MailListener.class)))
                if (SPOTIFY.equals(m.getPackageName())) return m;
        } catch (SecurityException e) { android.util.Log.w("DeskPanel", "music", e); }
        return null;
    }
}
