package io.github.iodiot.deskpanel;

import android.media.*;
import android.os.SystemClock;
import java.io.File;
import java.util.*;

/** A random sound from files/sounds for a touch, at most once in thirty seconds and never the same one twice in a row. */
final class Sounds {
    private static final long PAUSE = 30_000;
    private final File dir;
    private final Random random = new Random();
    private long played = -PAUSE;
    private String last = "";

    Sounds(File files) { dir = new File(files, "sounds"); }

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
            player.setOnCompletionListener(MediaPlayer::release);
            player.prepare();
            player.start();
            played = now;
            last = pick.getName();
            android.util.Log.i("DeskPanel", "sound " + last);
        } catch (Exception e) { android.util.Log.w("DeskPanel", "sound", e); }
    }
}
