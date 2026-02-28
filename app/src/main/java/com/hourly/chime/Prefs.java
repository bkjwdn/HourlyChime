package com.hourly.chime;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Central SharedPreferences helper.
 * No database, no ORM — just a tiny typed wrapper around SharedPreferences.
 */
public final class Prefs {

    private static final String FILE = "chime_prefs";

    // Keys
    private static final String KEY_ENABLED         = "enabled";
    private static final String KEY_MODE            = "mode";        // 0=ding+tts, 1=ding only, 2=tts only
    private static final String KEY_SOUND_URI       = "sound_uri";
    private static final String KEY_MUTE_COUNT      = "mute_count";
    private static final String KEY_MUTE_PREFIX     = "mute_";

    public static final int MODE_BOTH = 0;
    public static final int MODE_DING = 1;
    public static final int MODE_TTS  = 2;

    private Prefs() {}

    private static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context ctx) {
        return get(ctx).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        get(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int getMode(Context ctx) {
        return get(ctx).getInt(KEY_MODE, MODE_BOTH);
    }

    public static void setMode(Context ctx, int mode) {
        get(ctx).edit().putInt(KEY_MODE, mode).apply();
    }

    public static String getSoundUri(Context ctx) {
        return get(ctx).getString(KEY_SOUND_URI, null);
    }

    public static void setSoundUri(Context ctx, String uri) {
        get(ctx).edit().putString(KEY_SOUND_URI, uri).apply();
    }

    // ---------- Mute schedule list ----------

    public static List<MuteSchedule> getMuteSchedules(Context ctx) {
        SharedPreferences prefs = get(ctx);
        int count = prefs.getInt(KEY_MUTE_COUNT, 0);
        List<MuteSchedule> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String raw = prefs.getString(KEY_MUTE_PREFIX + i, null);
            MuteSchedule ms = MuteSchedule.deserialize(raw);
            if (ms != null) list.add(ms);
        }
        return list;
    }

    public static void saveMuteSchedules(Context ctx, List<MuteSchedule> schedules) {
        SharedPreferences.Editor editor = get(ctx).edit();
        editor.putInt(KEY_MUTE_COUNT, schedules.size());
        for (int i = 0; i < schedules.size(); i++) {
            editor.putString(KEY_MUTE_PREFIX + i, schedules.get(i).serialize());
        }
        editor.apply();
    }
}
