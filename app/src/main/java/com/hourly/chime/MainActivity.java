package com.hourly.chime;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Single-Activity UI.
 *
 * Layout structure (top to bottom):
 *   [Master ON/OFF switch + permission error text]
 *   [Section: Mode — Ding + TTS / Ding only / TTS only]
 *   [Section: Ding sound picker]
 *   [Section: Mute schedules list + Add button]
 *   [Section: Test chime button]
 *   [Section: Information + Battery setting + Open App Settings button]
 */
public class MainActivity extends Activity {

    private static final int REQ_SOUND_PICKER     = 100;
    private static final int REQ_NOTIF_PERMISSION = 101;

    // Views
    private Switch       switchMaster;
    private TextView     tvAlarmPermissionError;
    private RadioGroup   rgMode;
    private RadioButton  rbBoth, rbDing, rbTts;
    private TextView     tvSoundName;
    private LinearLayout llMuteList;

    // State
    private List<MuteSchedule> muteSchedules;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Wire up views
        switchMaster           = findViewById(R.id.switch_master);
        tvAlarmPermissionError = findViewById(R.id.tv_alarm_permission_error);
        rgMode                 = findViewById(R.id.rg_mode);
        rbBoth                 = findViewById(R.id.rb_both);
        rbDing                 = findViewById(R.id.rb_ding);
        rbTts                  = findViewById(R.id.rb_tts);
        tvSoundName            = findViewById(R.id.tv_sound_name);
        llMuteList             = findViewById(R.id.ll_mute_list);
        Button btnPickSound       = findViewById(R.id.btn_pick_sound);
        Button btnAddMute         = findViewById(R.id.btn_add_mute);
        Button btnTestChime       = findViewById(R.id.btn_test_chime);
        Button btnOpenAppSettings = findViewById(R.id.btn_open_app_settings);

        // Request POST_NOTIFICATIONS permission on Android 13+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission();
        }

        // Request exact alarm permission on Android 12+ if not already granted.
        requestExactAlarmPermissionIfNeeded();

        // Load saved settings into UI.
        loadPrefsIntoUi();

        // Show permission error banner if exact alarm permission is missing.
        checkAndShowAlarmPermissionError();

        // Tapping the error banner takes the user directly to the permission settings.
        tvAlarmPermissionError.setOnClickListener(v -> openExactAlarmSettings());

        // Master toggle — starts/stops the alarm chain and foreground service.
        switchMaster.setOnCheckedChangeListener((btn, checked) -> {
            Prefs.setEnabled(this, checked);
            if (checked) {
                boolean scheduled = AlarmScheduler.scheduleNext(this);
                if (!scheduled) {
                    // Permission missing — revert toggle and show error banner.
                    switchMaster.setChecked(false);
                    Prefs.setEnabled(this, false);
                    tvAlarmPermissionError.setVisibility(View.VISIBLE);
                    requestExactAlarmPermissionIfNeeded();
                    return;
                }
                tvAlarmPermissionError.setVisibility(View.GONE);
                ChimeService.start(this);
            } else {
                AlarmScheduler.cancel(this);
                ChimeService.stop(this);
                tvAlarmPermissionError.setVisibility(View.GONE);
            }
        });

        // Mode radio group.
        rgMode.setOnCheckedChangeListener((group, checkedId) -> {
            if      (checkedId == R.id.rb_both) Prefs.setMode(this, Prefs.MODE_BOTH);
            else if (checkedId == R.id.rb_ding) Prefs.setMode(this, Prefs.MODE_DING);
            else if (checkedId == R.id.rb_tts)  Prefs.setMode(this, Prefs.MODE_TTS);
        });

        // Sound picker.
        btnPickSound.setOnClickListener(v -> openSoundPicker());

        // Add mute schedule.
        btnAddMute.setOnClickListener(v -> showAddMuteDialog());

        // Test button — plays immediately using current settings and real clock time.
        btnTestChime.setOnClickListener(v -> ChimePlayer.play(this, true));

        // Open App Settings — takes user to this app's system settings page.
        btnOpenAppSettings.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.fromParts("package", getPackageName(), null));
                startActivity(intent);
            } catch (Exception ignored) {}
        });
    }

    // ---------- Lifecycle ----------

    @Override
    protected void onResume() {
        super.onResume();
        // Check if the alarm is actually scheduled every time the app comes to foreground.
        // Handles cases where the OS cancelled the alarm (reboot, memory pressure, etc.)
        // or the user dismissed the notification on Samsung devices.
        if (Prefs.isEnabled(this)) {
            boolean actuallyRunning = isChimeActuallyScheduled();
            if (!actuallyRunning) {
                // Alarm was cancelled — reflect reality honestly in the UI.
                switchMaster.setChecked(false);
                Prefs.setEnabled(this, false);
                AlarmScheduler.cancel(this);
                ChimeService.stop(this);
                tvAlarmPermissionError.setVisibility(View.GONE);
            } else {
                // Alarm is running — make sure service is alive too.
                ChimeService.start(this);
            }
        }
    }

    /**
     * Checks whether the hourly chime alarm is actually scheduled in AlarmManager.
     * Uses FLAG_NO_CREATE — returns non-null only if the PendingIntent already exists.
     * More reliable than checking SharedPreferences alone.
     */
    private boolean isChimeActuallyScheduled() {
        Intent intent = new Intent(this, ChimeReceiver.class);
        intent.setAction(AlarmScheduler.ACTION_CHIME);
        int flags = PendingIntent.FLAG_NO_CREATE |
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                        ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(this, 1001, intent, flags);
        return pi != null;
    }

    // ---------- Permission helpers ----------

    private void requestNotificationPermission() {
        NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && !nm.areNotificationsEnabled()) {
            requestPermissions(
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIF_PERMISSION
            );
        }
    }

    private void requestExactAlarmPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                new AlertDialog.Builder(this)
                        .setTitle(getString(R.string.perm_alarm_title))
                        .setMessage(getString(R.string.perm_alarm_message))
                        .setPositiveButton(getString(R.string.btn_ok),
                                (dlg, which) -> openExactAlarmSettings())
                        .setNegativeButton(getString(R.string.btn_cancel), null)
                        .show();
            }
        }
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                Intent intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                // Fallback for manufacturers that don't support the specific intent.
                try {
                    Intent fallback = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    fallback.setData(Uri.fromParts("package", getPackageName(), null));
                    startActivity(fallback);
                } catch (Exception ignored) {}
            }
        }
    }

    private void checkAndShowAlarmPermissionError() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                tvAlarmPermissionError.setVisibility(View.VISIBLE);
            }
        }
    }

    // ---------- Load prefs ----------

    private void loadPrefsIntoUi() {
        switchMaster.setChecked(Prefs.isEnabled(this));

        switch (Prefs.getMode(this)) {
            case Prefs.MODE_DING: rbDing.setChecked(true); break;
            case Prefs.MODE_TTS:  rbTts.setChecked(true);  break;
            default:              rbBoth.setChecked(true); break;
        }

        String uriStr = Prefs.getSoundUri(this);
        tvSoundName.setText(uriStr != null
                ? soundDisplayName(Uri.parse(uriStr))
                : getString(R.string.default_sound));

        muteSchedules = Prefs.getMuteSchedules(this);
        rebuildMuteList();
    }

    // ---------- Sound picker ----------

    private void openSoundPicker() {
        Intent intent = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
        intent.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        String current = Prefs.getSoundUri(this);
        if (current != null) {
            intent.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(current));
        }
        startActivityForResult(intent, REQ_SOUND_PICKER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SOUND_PICKER && resultCode == RESULT_OK && data != null) {
            Uri picked;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                picked = data.getParcelableExtra(
                        RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri.class);
            } else {
                //noinspection deprecation
                picked = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            }
            if (picked != null) {
                Prefs.setSoundUri(this, picked.toString());
                tvSoundName.setText(soundDisplayName(picked));
            }
        }
    }

    private String soundDisplayName(Uri uri) {
        try {
            Ringtone r = RingtoneManager.getRingtone(this, uri);
            if (r != null) return r.getTitle(this);
        } catch (Exception ignored) {}
        return uri.getLastPathSegment();
    }

    // ---------- Mute schedules ----------

    private void rebuildMuteList() {
        llMuteList.removeAllViews();
        // Iterate over a copy to avoid index issues during delete operations.
        for (int i = 0; i < muteSchedules.size(); i++) {
            addMuteRow(muteSchedules.get(i), i);
        }
    }

    private void addMuteRow(MuteSchedule ms, int index) {
        View row = LayoutInflater.from(this)
                .inflate(R.layout.item_mute_schedule, llMuteList, false);
        TextView    tvLabel = row.findViewById(R.id.tv_mute_label);
        ImageButton btnDel  = row.findViewById(R.id.btn_delete_mute);

        tvLabel.setText(formatMuteLabel(ms));

        // Capture index as final for use in lambda.
        // rebuildMuteList() is always called after deletion so indices stay consistent.
        final int capturedIndex = index;
        btnDel.setOnClickListener(v -> {
            // Build a fresh list without the deleted item to avoid index shifting bugs.
            List<MuteSchedule> updated = new ArrayList<>(muteSchedules);
            updated.remove(capturedIndex);
            muteSchedules = updated;
            Prefs.saveMuteSchedules(this, muteSchedules);
            rebuildMuteList();
        });

        llMuteList.addView(row);
    }

    private String formatMuteLabel(MuteSchedule ms) {
        return String.format(Locale.US, "%s  %02d:00 - %02d:00",
                ms.getDayLabel(), ms.fromHour, ms.toHour);
    }

    private void showAddMuteDialog() {
        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_add_mute, null);
        TextView tvFrom  = dialogView.findViewById(R.id.tv_from_time);
        TextView tvTo    = dialogView.findViewById(R.id.tv_to_time);
        Spinner  spDay   = dialogView.findViewById(R.id.spinner_day);
        Button   btnFrom = dialogView.findViewById(R.id.btn_pick_from);
        Button   btnTo   = dialogView.findViewById(R.id.btn_pick_to);

        final int[] fromHour = {22};
        final int[] toHour   = {6};
        tvFrom.setText(formatHour(22));
        tvTo.setText(formatHour(6));

        btnFrom.setOnClickListener(v ->
                new TimePickerDialog(this, (view, h, m) -> {
                    fromHour[0] = h;
                    tvFrom.setText(formatHour(h));
                }, fromHour[0], 0, false).show());

        btnTo.setOnClickListener(v ->
                new TimePickerDialog(this, (view, h, m) -> {
                    toHour[0] = h;
                    tvTo.setText(formatHour(h));
                }, toHour[0], 0, false).show());

        String[] dayOptions = {
                "Everyday", "Weekdays", "Weekends",
                "Monday", "Tuesday", "Wednesday",
                "Thursday", "Friday", "Saturday", "Sunday"
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, dayOptions);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spDay.setAdapter(adapter);

        new AlertDialog.Builder(this)
                .setTitle(R.string.add_mute)
                .setView(dialogView)
                .setPositiveButton(android.R.string.ok, (dlg, which) -> {
                    int dayRule = spDay.getSelectedItemPosition();
                    MuteSchedule ms = new MuteSchedule(
                            fromHour[0], 0, toHour[0], 0, dayRule);
                    muteSchedules.add(ms);
                    Prefs.saveMuteSchedules(this, muteSchedules);
                    rebuildMuteList();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private String formatHour(int hour) {
        int h12 = hour % 12;
        if (h12 == 0) h12 = 12;
        return String.format(Locale.US, "%d:00 %s", h12, hour < 12 ? "AM" : "PM");
    }
}
