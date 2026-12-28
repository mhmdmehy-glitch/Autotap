package com.mohamed.videocheck;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Keeps the process and CPU alive while a video is being checked. */
public class WorkService extends Service {
    private PowerManager.WakeLock lock;

    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager n = getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("work", "الفحص شغال", NotificationManager.IMPORTANCE_LOW));
        n.createNotificationChannel(new NotificationChannel("done", "نتيجة الفحص", NotificationManager.IMPORTANCE_HIGH));
        Notification working = note("work", "بيفحص الفيديو…").setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, working, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(1, working);
        String end = i == null ? null : i.getStringExtra("end");
        if (end != null) {
            n.notify(2, note("done", end).setAutoCancel(true).build());
            stopSelf();
        } else if (lock == null) {
            lock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "videocheck:work");
            lock.acquire(30 * 60 * 1000L);
        }
        return START_NOT_STICKY;
    }

    private Notification.Builder note(String channel, String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, channel).setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("مراجع الفيديو").setContentText(text).setContentIntent(open);
    }

    @Override public void onDestroy() {
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
