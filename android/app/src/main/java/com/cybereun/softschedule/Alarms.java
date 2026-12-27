package com.cybereun.softschedule;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 일정 알림. 화면이 보내 준 1년 치 목록을 저장해 두고 가장 가까운 하나만 예약한다.
 * 울리면 다음 것을 예약하고, 휴대폰을 다시 켜거나 시계·시간대가 바뀌거나 앱이 업데이트되면 다시 맞춘다.
 */
public final class Alarms extends BroadcastReceiver {
    private static final String CHANNEL = "schedule", LIST = "list", LAST = "last";

    @Override public void onReceive(Context c, Intent i) {
        ring(c);
        schedule(c);
    }

    /** 목록을 바꾼다. 이미 때가 된 예전 알림은 먼저 울려, 바꾸는 사이에 빠지지 않게 한다. */
    static synchronized void set(Context c, String list) {
        ring(c);
        store(c).edit().putString(LIST, list).commit();
        schedule(c);
    }

    private static SharedPreferences store(Context c) { return c.getSharedPreferences("alarms", Context.MODE_PRIVATE); }

    private static JSONArray list(Context c) {
        try { return new JSONArray(store(c).getString(LIST, "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    private static long millis(JSONObject a, String key) {
        return LocalDateTime.parse(a.optString(key)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** 마지막으로 확인한 뒤에 때가 됐고 일정이 아직 끝나지 않은 알림을 띄운다. */
    private static synchronized void ring(Context c) {
        long now = System.currentTimeMillis(), last = Math.min(store(c).getLong(LAST, now), now);
        JSONArray all = list(c);
        for (int i = 0; i < all.length(); i++) {
            JSONObject a = all.optJSONObject(i);
            long at = millis(a, "at");
            if (at > now) break; // 시각 순서로 들어 있다
            if (at > last && now < millis(a, "until")) show(c, a);
        }
        store(c).edit().putLong(LAST, now).commit();
    }

    private static synchronized void schedule(Context c) {
        AlarmManager m = c.getSystemService(AlarmManager.class);
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, Alarms.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        m.cancel(p);
        long last = store(c).getLong(LAST, 0);
        JSONArray all = list(c);
        for (int i = 0; i < all.length(); i++) {
            long at = millis(all.optJSONObject(i), "at");
            if (at <= last) continue;
            if (Build.VERSION.SDK_INT < 31 || m.canScheduleExactAlarms()) m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            return;
        }
    }

    private static void show(Context c, JSONObject a) {
        NotificationManager m = channel(c);
        String date = a.optString("date"), title = a.optString("title");
        int id = (a.optString("at") + title).hashCode();
        Intent open = new Intent(c, MainActivity.class).putExtra("date", date).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        m.notify(id, new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify).setColor(Color.rgb(232, 103, 58))
                .setContentTitle(title).setContentText(a.optString("body"))
                .setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .build());
    }

    static NotificationManager channel(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, "일정 알림", NotificationManager.IMPORTANCE_HIGH));
        return m;
    }

    /** 앱 전체 알림과 "일정 알림" 항목이 모두 켜져 있어야 울린다. */
    static boolean allowed(Context c) {
        NotificationManager m = channel(c);
        return m.areNotificationsEnabled() && m.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
}
