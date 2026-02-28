package com.hourly.chime;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * Schedules the next hourly alarm using AlarmManager.
 *
 * Strategy:
 * - Uses setExactAndAllowWhileIdle (API 23+) so it fires even in Doze mode.
 * - Falls back to setExact (API 19+) on older devices.
 * - Schedules ONE alarm at a time — on receipt, ChimeReceiver schedules the next.
 *   This is the most battery-efficient pattern.
 *
 * Drift prevention:
 * - Always anchors to the next exact wall-clock hour boundary.
 * - Never does "fire time + 1 hour" — that would compound any Doze delay.
 */
public final class AlarmScheduler {

    static final String ACTION_CHIME  = "com.hourly.chime.ACTION_CHIME";
    private static final int REQUEST_CODE = 1001;

    private AlarmScheduler() {}

    /**
     * Schedule the alarm for the top of the next hour.
     *
     * @return true if successfully scheduled, false if permission is missing.
     */
    public static boolean scheduleNext(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return false;

        // On Android 12+, check exact alarm permission before attempting to schedule.
        // If missing, return false — the caller handles UI feedback.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!am.canScheduleExactAlarms()) return false;
        }

        // Anchor to the real wall-clock time, NOT to when the alarm fired.
        // Truncate to :00:00.000 then add 1 hour → always lands on a clean hour boundary.
        Calendar next = Calendar.getInstance();
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        next.add(Calendar.HOUR_OF_DAY, 1);

        long triggerMs = next.getTimeInMillis();
        PendingIntent pi = buildPendingIntent(ctx);

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // API 23+: fires even in Doze mode.
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                // API 19-22: exact alarm without Doze awareness.
                am.setExact(AlarmManager.RTC_WAKEUP, triggerMs, pi);
            } else {
                // API < 19: legacy set.
                am.set(AlarmManager.RTC_WAKEUP, triggerMs, pi);
            }
            return true;
        } catch (SecurityException e) {
            // Permission was revoked mid-use — fail cleanly, no crash.
            return false;
        }
    }

    /** Cancel all pending chime alarms. */
    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(buildPendingIntent(ctx));
    }

    private static PendingIntent buildPendingIntent(Context ctx) {
        Intent intent = new Intent(ctx, ChimeReceiver.class);
        intent.setAction(ACTION_CHIME);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(ctx, REQUEST_CODE, intent, flags);
    }
}
