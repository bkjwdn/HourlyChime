package com.hourly.chime;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Foreground Service that keeps the app process alive.
 *
 * This prevents the OS and aggressive manufacturers from killing the app
 * when the user swipes it from the recent apps list.
 *
 * The service itself does NO work — it simply exists to hold a foreground
 * notification. All scheduling is still done by AlarmManager which is
 * far more battery efficient than any polling or background thread.
 *
 * Battery impact: negligible — the service is idle 100% of the time.
 * RAM impact: keeps the app process in memory (~10-15MB on a modern phone).
 */
public class ChimeService extends Service {

    private static final String CHANNEL_ID       = "chime_service";
    private static final int    NOTIF_ID         = 1;
    private static final String ACTION_START = "com.hourly.chime.SERVICE_START";
    private static final String ACTION_STOP  = "com.hourly.chime.SERVICE_STOP";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        startForeground(NOTIF_ID, buildNotification(this));

        // START_STICKY: if the OS kills the service under extreme memory pressure,
        // restart it automatically with a null intent.
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null; // Not a bound service.
    }

    // ---------- Notification ----------

    static Notification buildNotification(Context ctx) {
        createChannelIfNeeded(ctx);

        // Tapping the notification card opens MainActivity.
        Intent openApp = new Intent(ctx, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT |
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent tapIntent = PendingIntent.getActivity(ctx, 0, openApp, piFlags);

        Notification.Builder builder = new Notification.Builder(ctx)
                .setSmallIcon(R.drawable.ic_chime)
                .setContentTitle(ctx.getString(R.string.app_name))
                .setContentText(ctx.getString(R.string.service_notification_text))
                .setContentIntent(tapIntent)
                .setOngoing(true)        // Cannot be swiped away by the user.
                .setShowWhen(false);     // No timestamp — it is a status indicator, not an event.

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setChannelId(CHANNEL_ID);
        }

        return builder.build();
    }

    private static void createChannelIfNeeded(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;

        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                ctx.getString(R.string.service_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
        );
        ch.setDescription(ctx.getString(R.string.service_channel_desc));
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    // ---------- Static helpers called from MainActivity ----------

    /** Start the foreground service. Call when master toggle is turned ON. */
    static void start(Context ctx) {
        Intent intent = new Intent(ctx, ChimeService.class);
        intent.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(intent);
        } else {
            ctx.startService(intent);
        }
    }

    /** Stop the foreground service. Call when master toggle is turned OFF. */
    static void stop(Context ctx) {
        Intent intent = new Intent(ctx, ChimeService.class);
        intent.setAction(ACTION_STOP);
        ctx.startService(intent);
    }
}
