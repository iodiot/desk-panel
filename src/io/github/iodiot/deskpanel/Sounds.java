package io.github.iodiot.deskpanel;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import java.io.File;
import java.util.*;

/** A random sound from files/sounds for a touch, at most once in thirty seconds and never the same one twice in a row. As loud as the speaker goes; the volume of everything else stays. */
final class Sounds {
    private static final long PAUSE = 30_000;
    private final File dir;
    private final Random random = new Random();
    private long played = -PAUSE;
    private String last = "";

    private final AudioManager audio;
    private int before = -1;

    Sounds(Context c) { dir = new File(c.getFilesDir(), "sounds"); audio = c.getSystemService(AudioManager.class); }

    void touch() {
        long now = SystemClock.elapsedRealtime();
        File[] all = dir.listFiles();
        if (now - played < PAUSE || all == null || all.length == 0) return;
        File pick;
        do pick = all[random.nextInt(all.length)]; while (all.length > 1 && pick.getName().equals(last));
        try {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build());
            player.setDataSource(pick.getPath());
            player.setOnCompletionListener(p -> { p.release(); quiet(); });
            player.setOnErrorListener((p, what, extra) -> { p.release(); quiet(); return true; });
            player.prepare();
            loud();
            player.start();
            played = now;
            last = pick.getName();
            android.util.Log.i("DeskPanel", "sound " + last);
        } catch (Exception e) { android.util.Log.w("DeskPanel", "sound", e); quiet(); }
    }

    /** Only for the phone's own speaker: in headphones full volume would hurt. */
    private void loud() {
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && t != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE && t != AudioDeviceInfo.TYPE_TELEPHONY && t != AudioDeviceInfo.TYPE_REMOTE_SUBMIX && t != 24) return;
        }
        before = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
    }

    /** Puts the volume back. */
    void quiet() {
        if (before < 0) return;
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0);
        before = -1;
    }
}
