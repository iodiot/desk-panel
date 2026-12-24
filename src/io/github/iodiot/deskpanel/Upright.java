package io.github.iodiot.deskpanel;

import android.app.Activity;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.hardware.*;

/**
 * Keeps the panel the right way up. After a sleep the system doesn't know yet how the phone lies and shows it the usual way,
 * upside down for a phone that stands on its other side; so the side is remembered, and the sensor is asked directly.
 */
final class Upright implements SensorEventListener {
    private final Activity activity;
    private final SensorManager sensors;
    private final SharedPreferences notes;
    private int asked, times;

    Upright(Activity activity) {
        this.activity = activity;
        sensors = activity.getSystemService(SensorManager.class);
        notes = activity.getSharedPreferences("side", Context.MODE_PRIVATE);
        int known = notes.getInt("side", 0);
        if (known != 0) activity.setRequestedOrientation(known > 0 ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE);
    }

    void start() { times = 0; sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_NORMAL); }

    void stop() { sensors.unregisterListener(this); }

    @Override public void onSensorChanged(SensorEvent e) {
        // Which long edge is down; lying flat or standing upright says nothing.
        int side = e.values[0] > 4 ? 1 : e.values[0] < -4 ? -1 : 0;
        if (side == 0 || side != asked) { asked = side; times = 0; return; }
        if (++times != 3 || side == notes.getInt("side", 0)) return;
        notes.edit().putInt("side", side).apply();
        activity.setRequestedOrientation(side > 0 ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
