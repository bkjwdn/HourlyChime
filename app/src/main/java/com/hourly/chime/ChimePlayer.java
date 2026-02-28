package com.hourly.chime;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.IOException;
import java.util.Calendar;
import java.util.Locale;

/**
 * Stateless helper that plays the ding sound and/or speaks the time.
 *
 * Used by both:
 *   - ChimeReceiver  (scheduled hourly alarm)
 *   - MainActivity   (test button — plays immediately with current clock time)
 *
 * No new permissions, no services, no background threads beyond what MediaPlayer
 * and TTS already use internally. Fully self-contained.
 */
public final class ChimePlayer {

    private ChimePlayer() {}

    /**
     * Play according to current mode setting.
     *
     * @param ctx       application or activity context
     * @param useNow    if true, reads the current clock time for TTS (used by test button);
     *                  if false, uses the hour floor (used by scheduled alarm)
     */
    public static void play(Context ctx, boolean useNow) {
        int mode   = Prefs.getMode(ctx);
        boolean doDing = (mode == Prefs.MODE_BOTH || mode == Prefs.MODE_DING);
        boolean doTts  = (mode == Prefs.MODE_BOTH || mode == Prefs.MODE_TTS);

        // Build the TTS string from the appropriate time source.
        String ttsText = buildTtsText(useNow);

        if (doDing) {
            playDingThenTts(ctx, ttsText, doTts);
        } else if (doTts) {
            speakTime(ctx, ttsText);
        }
    }

    // ---------- Time string ----------

    private static String buildTtsText(boolean useNow) {
        Calendar cal  = Calendar.getInstance();
        int hour24    = cal.get(Calendar.HOUR_OF_DAY);
        int minute    = cal.get(Calendar.MINUTE);
        int hour12    = hour24 % 12;
        if (hour12 == 0) hour12 = 12;
        String amPm   = hour24 < 12 ? "AM" : "PM";

        if (useNow && minute != 0) {
            // Test button: announce the exact current time, e.g. "It is 3 15 PM"
            return String.format(Locale.US, "It is %d %d %s", hour12, minute, amPm);
        } else {
            // Scheduled alarm (or test at exactly :00): announce the hour only
            return String.format(Locale.US, "It is %d %s", hour12, amPm);
        }
    }

    // ---------- Ding ----------

    private static void playDingThenTts(Context ctx, String ttsText, boolean doTts) {
        String uriString = Prefs.getSoundUri(ctx);
        Uri soundUri = (uriString != null && !uriString.isEmpty())
                ? Uri.parse(uriString)
                : android.provider.Settings.System.DEFAULT_NOTIFICATION_URI;

        try {
            final MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            mp.setDataSource(ctx, soundUri);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(player -> {
                player.release();
                if (doTts) speakTime(ctx, ttsText);
            });
            mp.setOnErrorListener((player, what, extra) -> {
                player.release();
                if (doTts) speakTime(ctx, ttsText);
                return true;
            });
            mp.prepareAsync();
        } catch (IOException | IllegalArgumentException e) {
            if (doTts) speakTime(ctx, ttsText);
        }
    }

    // ---------- TTS ----------

    private static void speakTime(Context ctx, String text) {
        final TextToSpeech[] holder = new TextToSpeech[1];
        holder[0] = new TextToSpeech(ctx, status -> {
            if (status == TextToSpeech.SUCCESS) {
                holder[0].setLanguage(Locale.US);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    holder[0].speak(text, TextToSpeech.QUEUE_FLUSH, null, "chime_tts");
                } else {
                    //noinspection deprecation
                    holder[0].speak(text, TextToSpeech.QUEUE_FLUSH, null);
                }
                holder[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id)  { holder[0].shutdown(); }
                    @Override public void onError(String id) { holder[0].shutdown(); }
                });
            } else {
                holder[0].shutdown();
            }
        });
    }
}
