package io.github.iodiot.deskpanel;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import android.media.*;
import android.os.*;
import android.util.*;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * Notices movement in front of the panel. A frame a second is squeezed to 32 x 24 grey cells and compared with the one before;
 * then it is gone. Nothing is stored or sent, and nobody is recognised.
 */
final class Eyes {
    static final int W = 32, H = 24;
    private static final int CELL = 9, ENOUGH = 5;
    private static final long PERIOD = 1000;

    private final Context context;
    private final Runnable onMove;
    private final Heat heat;
    private HandlerThread thread;
    private Handler handler;
    private CameraDevice camera;
    private ImageReader reader;
    private float[] before;
    private volatile long looked, opened;
    private volatile long blindUntil;

    Eyes(Context context, Heat heat, Runnable onMove) { this.context = context; this.heat = heat; this.onMove = onMove; }

    static boolean allowed(Context c) { return c.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; }

    /** Frames are really coming, not just a camera that says it is open. */
    boolean sees() { return thread != null && SystemClock.elapsedRealtime() - looked < 10_000; }

    /** Called every now and then: a camera that failed or fell silent is started again. */
    void check() { if (thread != null && SystemClock.elapsedRealtime() - Math.max(looked, opened) > 25_000) { Log.w("DeskPanel", "camera silent, again"); close(); } open(); }

    /** The panel's own light changes the room: skip a few seconds after it does. */
    void blink() { blindUntil = SystemClock.elapsedRealtime() + 5000; }

    synchronized void open() {
        if (thread != null || !allowed(context)) return;
        opened = SystemClock.elapsedRealtime();
        thread = new HandlerThread("eyes");
        thread.start();
        handler = new Handler(thread.getLooper());
        before = null;
        blink(); // the exposure settles first
        try {
            CameraManager manager = context.getSystemService(CameraManager.class);
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics about = manager.getCameraCharacteristics(id);
                Integer facing = about.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_FRONT) continue;
                Size small = null;
                for (Size x : about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.YUV_420_888))
                    if (x.getWidth() >= 320 && (small == null || x.getWidth() * x.getHeight() < small.getWidth() * small.getHeight())) small = x;
                Range<Integer> best = null;
                for (Range<Integer> x : about.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES))
                    if (best == null || x.getUpper().intValue() < best.getUpper().intValue()) best = x;
                final Range<Integer> slow = best;
                reader = ImageReader.newInstance(small.getWidth(), small.getHeight(), ImageFormat.YUV_420_888, 2);
                reader.setOnImageAvailableListener(this::look, handler);
                final HandlerThread mine = thread;
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice c) { if (thread != mine) { c.close(); return; } camera = c; start(c, slow); }
                    @Override public void onDisconnected(CameraDevice c) { Log.w("DeskPanel", "camera taken"); c.close(); if (thread == mine) close(); }
                    @Override public void onError(CameraDevice c, int error) { Log.w("DeskPanel", "camera error " + error); c.close(); if (thread == mine) close(); }
                }, handler);
                return;
            }
        } catch (Exception e) { Log.w("DeskPanel", "camera", e); close(); }
    }

    private void start(CameraDevice c, Range<Integer> slow) {
        try {
            CaptureRequest.Builder request = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(reader.getSurface());
            request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, slow);
            c.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR, List.of(new OutputConfiguration(reader.getSurface())), handler::post,
                new CameraCaptureSession.StateCallback() {
                    @Override public void onConfigured(CameraCaptureSession s) {
                        try { s.setRepeatingRequest(request.build(), null, handler); } catch (Exception e) { Log.w("DeskPanel", "camera", e); }
                    }
                    @Override public void onConfigureFailed(CameraCaptureSession s) { Log.w("DeskPanel", "camera session failed"); }
                }));
        } catch (Exception e) { Log.w("DeskPanel", "camera", e); }
    }

    private void look(ImageReader from) {
        try (Image image = from.acquireLatestImage()) {
            long now = SystemClock.elapsedRealtime();
            if (image == null || now - looked < PERIOD) return;
            looked = now;
            float[] cells = squeeze(image);
            float[] old = before;
            before = cells;
            if (now < blindUntil || old == null) return;
            float shift = 0;
            for (int i = 0; i < cells.length; i++) shift += cells[i] - old[i];
            shift /= cells.length;
            int moved = 0, burnt = 0;
            boolean[] where = new boolean[cells.length];
            for (int i = 0; i < cells.length; i++) {
                // A bright window or the sun itself says nothing about people.
                if (cells[i] > 245 || old[i] > 245) burnt++;
                else if (Math.abs(cells[i] - old[i] - shift) > CELL) { moved++; where[i] = true; }
            }
            if (Log.isLoggable("DeskEyes", Log.DEBUG)) Log.d("DeskEyes", "moved " + moved + " shift " + Math.round(shift) + " burnt " + burnt);
            // Nearly everything at once: the phone itself was picked up.
            if (moved >= ENOUGH && moved < cells.length / 2 && shift < 25 && shift > -25) heat.add(asInMirror(where), moved);
            // Many cells: a person. A jump of the whole picture: somebody switched the light on.
            // Blinded by the sun it can't tell, so the panel stays on.
            if (moved >= ENOUGH || shift > 25 || burnt > cells.length * 2 / 5) onMove.run();
        } catch (IllegalStateException ignored) { }
    }

    /** Turned upright for either way the phone lies, and mirrored: your left is on the left. */
    private boolean[] asInMirror(boolean[] cells) {
        boolean over = context.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRotation() == android.view.Surface.ROTATION_270;
        boolean[] out = new boolean[cells.length];
        for (int r = 0; r < H; r++) for (int c = 0; c < W; c++) out[over ? (H - 1 - r) * W + c : r * W + W - 1 - c] = cells[r * W + c];
        return out;
    }

    private static float[] squeeze(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer y = plane.getBuffer();
        int row = plane.getRowStride(), step = plane.getPixelStride(), cw = image.getWidth() / W, ch = image.getHeight() / H;
        float[] cells = new float[W * H];
        for (int r = 0; r < H; r++) for (int c = 0; c < W; c++) {
            int sum = 0, n = 0;
            for (int j = 0; j < ch; j += 2) for (int i = 0; i < cw; i += 2, n++) sum += y.get((r * ch + j) * row + (c * cw + i) * step) & 255;
            cells[r * W + c] = (float) sum / n;
        }
        return cells;
    }

    synchronized void close() {
        if (thread == null) return;
        HandlerThread old = thread;
        CameraDevice device = camera;
        ImageReader images = reader;
        thread = null;
        camera = null;
        reader = null;
        handler.post(() -> {
            if (device != null) device.close();
            if (images != null) images.close();
            old.quitSafely();
        });
    }
}
