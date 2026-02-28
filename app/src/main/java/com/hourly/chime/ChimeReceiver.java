package com.hourly.chime;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Fires at every scheduled hour.
 *
 * Flow:
 * 1. Reschedule the NEXT alarm immediately (keeps the chain alive).
 * 2. Respect device silent / vibrate mode.
 * 3. Late-fire guard — skip if alarm fired more than 10 min past the hour.
 * 4. Check mute windows — skip if currently muted.
 * 5. Show auto-dismissing notification.
 * 6. Delegate audio playback to ChimePlayer.
 */
public class ChimeReceiver extends BroadcastReceiver {

    private static final String CHANNEL_ID       = "hourly_chime";
    private static final int    NOTIF_ID         = 42;
    private static final long   NOTIF_DISMISS_MS = 15_000L; // 15 seconds

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!AlarmScheduler.ACTION_CHIME.equals(intent.getAction())) return;

        // 1. Reschedule immediately so the chain never breaks.
        //    If permission was revoked, disable cleanly — no crash, no silent failure.
        if (Prefs.isEnabled(context)) {
            boolean scheduled = AlarmScheduler.scheduleNext(context);
            if (!scheduled) {
                Prefs.setEnabled(context, false);
                ChimeService.stop(context);
                return;
            }
        } else {
            return;
        }

        // 2. Respect device silent / vibrate mode.
        AudioManager audio =
                (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio != null) {
            int mode = audio.getRingerMode();
            if (mode == AudioManager.RINGER_MODE_SILENT ||
                mode == AudioManager.RINGER_MODE_VIBRATE) {
                return;
            }
        }

        // 3. Late-fire guard: skip if Doze delayed us more than 10 minutes past :00.
        Calendar now = Calendar.getInstance();
        if (now.get(Calendar.MINUTE) > 10) return;

        // 4. Check mute windows.
        List<MuteSchedule> schedules = Prefs.getMuteSchedules(context);
        for (MuteSchedule ms : schedules) {
            if (ms.isMuted(now)) return;
        }

        // 5. Build time label from the intended hour floor (not raw firing time).
        int hour   = now.get(Calendar.HOUR_OF_DAY);
        int hour12 = hour % 12;
        if (hour12 == 0) hour12 = 12;
        String timeLabel = String.format(Locale.US, "%d:00 %s",
                hour12, hour < 12 ? "AM" : "PM");

        showNotification(context, timeLabel);

        // 6. Play ding and/or TTS.
        //    useNow=false — announces the intended hour floor, not the actual firing time.
        ChimePlayer.play(context, false);
    }

    // ---------- Notification ----------

    private static void showNotification(Context ctx, String timeLabel) {
        createChannelIfNeeded(ctx);

        NotificationManager nm =
                (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Notification.Builder builder = new Notification.Builder(ctx)
                .setSmallIcon(R.drawable.ic_chime)
                .setContentTitle(ctx.getString(R.string.app_name))
                .setContentText(timeLabel)
                .setAutoCancel(true);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setChannelId(CHANNEL_ID)
                   .setTimeoutAfter(NOTIF_DISMISS_MS);
        }

        nm.notify(NOTIF_ID, builder.build());

        // Belt-and-suspenders cancel for devices that ignore setTimeoutAfter (API < 26).
        // Use application context reference via nm (system service) — no Activity leak risk.
        final NotificationManager nmRef = nm;
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(() -> nmRef.cancel(NOTIF_ID), NOTIF_DISMISS_MS);
    }

    private static void createChannelIfNeeded(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm =
                (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;

        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                ctx.getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_LOW  // No system sound — we play our own.
        );
        ch.setDescription(ctx.getString(R.string.channel_desc));
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }
}
