package io.github.iodiot.deskpanel;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.CalendarContract.Instances;
import org.json.*;

/** The next week from the phone's own calendars. */
final class Agenda {
    static boolean allowed(Context c) { return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED; }

    static JSONArray read(Context c) {
        JSONArray out = new JSONArray();
        if (!allowed(c)) return out;
        long now = System.currentTimeMillis();
        android.net.Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, now);
        ContentUris.appendId(uri, now + 7 * 86_400_000L);
        String[] columns = {Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION};
        try (Cursor q = c.getContentResolver().query(uri.build(), columns, Instances.VISIBLE + "=1 AND " + Instances.SELF_ATTENDEE_STATUS + "!=2", null, Instances.BEGIN)) {
            while (q != null && q.moveToNext() && out.length() < 12)
                out.put(new JSONObject().put("title", q.isNull(0) ? "(No title)" : q.getString(0)).put("begin", q.getLong(1)).put("end", q.getLong(2))
                    .put("allDay", q.getInt(3) == 1).put("place", q.isNull(4) ? "" : q.getString(4)));
        } catch (Exception e) { android.util.Log.w("DeskPanel", "calendar", e); }
        return out;
    }
}
