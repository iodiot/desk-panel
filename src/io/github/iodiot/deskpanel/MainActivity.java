package io.github.iodiot.deskpanel;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.*;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final long REFRESH = 15 * 60_000, RETRY = 2 * 60_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private WebView web;
    /** On screen right now. */
    static volatile boolean visible;
    private Store store;
    private final ExecutorService macWork = Executors.newSingleThreadExecutor();
    private volatile boolean macInUse;
    private volatile String pauses;
    private long pausesAt;
    private volatile String sessions = "[]", batteries = "[]";
    private final ExecutorService lookWork = Executors.newSingleThreadExecutor();
    private volatile boolean looking;
    private boolean gone;
    private int missed;
    private Upright upright;
    private Eyes eyes;
    private Diary diary;
    private Heat heat;
    private boolean heatShown;
    private int ticks;
    private Sounds sounds;
    private volatile boolean moved;
    private volatile long seen = SystemClock.elapsedRealtime();
    private long patience = 10 * 60_000;
    private boolean empty;
    private String pausesShown;
    private boolean ready, loading, asking;
    private long nextLoad;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        upright = new Upright(this);
        Boot.guard(getApplicationContext());
        Morning.plan(this);
        getWindow().setDecorFitsSystemWindows(false);
        store = new Store(getFilesDir());
        diary = new Diary(getFilesDir());
        sounds = new Sounds(getApplicationContext());
        heat = new Heat(getFilesDir());
        eyes = new Eyes(getApplicationContext(), heat, () -> { seen = SystemClock.elapsedRealtime(); Presence.here(); moved = true; if (empty) main.post(this::light); });
        try { patience = (long) (Double.parseDouble(store.read("empty.txt").trim()) * 60_000); } catch (Exception ignored) { }
        web = new WebView(this);
        web.setBackgroundColor(0xFF000000);
        web.setVerticalScrollBarEnabled(false);
        web.getSettings().setJavaScriptEnabled(true);
        web.addJavascriptInterface(new Music(this), "music");
        web.getSettings().setDomStorageEnabled(true);
        // The alert chime plays by itself, as media: the side buttons set its volume.
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        // Map tile servers ask apps to name themselves.
        web.getSettings().setUserAgentString("DeskPanel/1.0 (Android)");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            /** Pictures and videos from messages: they have no address of their own. */
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!"photo.panel".equals(r.getUrl().getHost())) return null;
                android.net.Uri film = MailListener.films.get(r.getUrl().getLastPathSegment());
                if (film != null) try {
                    String type = getContentResolver().getType(film);
                    // The page reads it as a file, and it comes from another address than the page.
                    return new WebResourceResponse(type == null ? "video/mp4" : type, null, 200, "OK", java.util.Map.of("Access-Control-Allow-Origin", "*"), getContentResolver().openInputStream(film));
                } catch (java.io.IOException e) { android.util.Log.w("DeskPanel", "video " + e); }
                byte[] jpeg = MailListener.photos.get(r.getUrl().getLastPathSegment());
                return new WebResourceResponse("image/jpeg", null, new java.io.ByteArrayInputStream(jpeg == null ? new byte[0] : jpeg));
            }
            /** The page's own process died, for lack of memory for example: start over. */
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { android.util.Log.w("DeskPanel", "page died"); ready = false; recreate(); return true; }
            @Override public void onPageFinished(WebView v, String url) {
                ready = true;
                try { show(store.read("last.json"), false); } catch (Exception ignored) { }
                main.removeCallbacks(tick);
                tick.run();
            }
        });
        setContentView(web);
        String[] missing = java.util.stream.Stream.of(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.CAMERA, "android.permission.POST_NOTIFICATIONS", MailListener.IMAGES, MailListener.VIDEOS)
            .filter(x -> checkSelfPermission(x) != android.content.pm.PackageManager.PERMISSION_GRANTED).toArray(String[]::new);
        if (missing.length > 0) requestPermissions(missing, 1);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override protected void onStart() { super.onStart(); visible = true; Return.cancel(this); upright.start(); if (gone) diary.nobodySince(); Presence.here(); seen = SystemClock.elapsedRealtime(); if (ready) { main.removeCallbacks(tick); tick.run(); } }
    @Override protected void onResume() { super.onResume(); MailListener.onChange = () -> main.post(this::mail); }
    @Override protected void onPause() { MailListener.onChange = null; super.onPause(); }
    @Override protected void onStop() { visible = false; upright.stop(); sounds.quiet(); eyes.close(); main.removeCallbacks(tick); if (Morning.night()) NightWatch.plan(this); else { Return.covered(this); if (gone) Presence.watch(this); } super.onStop(); }
    @Override protected void onDestroy() { work.shutdownNow(); macWork.shutdownNow(); lookWork.shutdownNow(); web.destroy(); super.onDestroy(); }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (!focus) return;
        WindowInsetsController c = getWindow().getInsetsController();
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsets.Type.systemBars());
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            mail();
            mac();
            // With nobody home, and at night an hour after the Mac was used, the screen goes off by the phone's own timeout.
            // Morning, Presence and NightWatch wake it.
            look();
            boolean night = Morning.night();
            if (macInUse) someone();
            if (night || !Morning.plugged(MainActivity.this)) eyes.close(); else eyes.check();
            light();
            diary.note(macInUse ? 'M' : moved ? '1' : eyes.sees() ? '0' : '.');
            moved = false;
            web.evaluateJavascript("setDiary(" + JSONObject.quote(diary.toString()) + ")", null);
            String fresh = ticks++ % 3 == 0 ? heat.save() : null;
            if (fresh == null && !heatShown) fresh = heat.toString();
            if (fresh != null) { heatShown = true; web.evaluateJavascript("setHeat(" + JSONObject.quote(fresh) + ")", null); }
            if (Morning.plugged(MainActivity.this) && (night ? Store.macLately() : !gone)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (!loading && SystemClock.elapsedRealtime() >= nextLoad) load();
            main.postDelayed(this, 20_000);
        }
    };

    /** Somebody moved, touched the screen or the Mac: the room is not empty. */
    private void someone() { seen = SystemClock.elapsedRealtime(); if (empty) light(); }

    /** At night only the time, in the faintest light; black when the room has been empty for a while. */
    private void light() {
        boolean night = Morning.night(), nobody = !night && eyes.sees() && SystemClock.elapsedRealtime() - seen > patience;
        if (nobody != empty) { empty = nobody; eyes.blink(); web.evaluateJavascript("setEmpty(" + nobody + ")", null); }
        WindowManager.LayoutParams p = getWindow().getAttributes();
        float want = night || nobody ? 0.005f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        if (p.screenBrightness != want) { p.screenBrightness = want; getWindow().setAttributes(p); }
        web.evaluateJavascript("setNight(" + night + ")", null);
    }

    private void look() {
        boolean away = Presence.away();
        if (away && !gone) Presence.watch(this);
        gone = away;
        if (!looking) {
            looking = true;
            lookWork.execute(() -> { Presence.look(getApplicationContext()); looking = false; });
        }
    }

    private boolean waking;

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        // The touch that lights the night does nothing else, and no touch speaks aloud at night.
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            waking = Morning.night();
            Morning.touched();
            if (waking) { Presence.here(); seen = SystemClock.elapsedRealtime(); main.removeCallbacks(tick); tick.run(); light(); }
        }
        if (waking) return true;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && ready && !empty && !Morning.dark()) {
            float k = getResources().getDisplayMetrics().density;
            web.evaluateJavascript("hushed(" + e.getX() / k + "," + e.getY() / k + ")", hushed -> { if ("false".equals(hushed)) sounds.touch(); });
        }
        Presence.here();
        moved = true;
        someone();
        return super.dispatchTouchEvent(e);
    }

    private void mac() {
        if (asking) return;
        asking = true;
        macWork.execute(() -> {
            macInUse = store.macInUse();
            if (pauses == null || SystemClock.elapsedRealtime() - pausesAt > 3_600_000) { pauses = store.pauses(); store.backUp(); pausesAt = SystemClock.elapsedRealtime(); }
            String now = store.mac("/sessions"), power = now == null ? null : store.mac("/devices");
            if (power != null) batteries = power;
            if (now != null) { sessions = now; missed = 0; }
            else if (++missed >= 6) sessions = batteries = "[]";
            main.post(() -> { asking = false; if (!isDestroyed()) mail(); });
        });
    }

    /** Shown over the lock screen too, so the panel stays readable after the night. */
    private void mail() {
        if (!ready) return;
        web.evaluateJavascript("setFeed(" + JSONObject.quote(MailListener.letters(getFilesDir())) + ","
            + JSONObject.quote(Agenda.read(this).toString()) + ",false)", null);
        web.evaluateJavascript("setLive(" + JSONObject.quote(MailListener.unread) + "," + JSONObject.quote(sessions) + "," + JSONObject.quote(batteries) + ")", null);
        if (pauses != null && pauses != pausesShown) { pausesShown = pauses; web.evaluateJavascript("setPauses(" + JSONObject.quote(pauses) + ")", null); }
    }

    private void load() {
        loading = true;
        work.execute(() -> {
            String json = null;
            try {
                json = store.collect().toString();
                File tmp = new File(getFilesDir(), "last.tmp");
                Files.write(tmp.toPath(), json.getBytes(StandardCharsets.UTF_8));
                tmp.renameTo(new File(getFilesDir(), "last.json"));
            } catch (Exception e) { android.util.Log.w("DeskPanel", "refresh", e); }
            final String result = json;
            main.post(() -> {
                loading = false;
                nextLoad = SystemClock.elapsedRealtime() + (result == null ? RETRY : store.keyed() ? REFRESH / 3 : REFRESH);
                if (isDestroyed()) return;
                if (result == null) web.evaluateJavascript("setOffline()", null); else show(result, true);
            });
        });
    }

    private void show(String json, boolean fresh) { web.evaluateJavascript("render(" + JSONObject.quote(json) + "," + fresh + ")", null); }
}
