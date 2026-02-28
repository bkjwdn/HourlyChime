package com.hourly.chime;

/**
 * Represents a single mute window.
 * Stored as a pipe-delimited string in SharedPreferences — no SQLite, no Room.
 *
 * Format: "fromHour|fromMin|toHour|toMin|dayRule"
 * dayRule: 0=Everyday, 1=Weekdays, 2=Weekends, 3=Mon … 9=Sun (Calendar.DAY_OF_WEEK values offset by -2)
 */
public class MuteSchedule {

    public static final int DAY_EVERYDAY = 0;
    public static final int DAY_WEEKDAYS = 1;
    public static final int DAY_WEEKENDS = 2;
    // 3 = Monday, 4 = Tuesday, 5 = Wednesday, 6 = Thursday, 7 = Friday, 8 = Saturday, 9 = Sunday

    public int fromHour;   // 0-23
    public int fromMin;    // always 0 for this app (whole hours only)
    public int toHour;     // 0-23
    public int toMin;      // always 0
    public int dayRule;

    public MuteSchedule(int fromHour, int fromMin, int toHour, int toMin, int dayRule) {
        this.fromHour = fromHour;
        this.fromMin  = fromMin;
        this.toHour   = toHour;
        this.toMin    = toMin;
        this.dayRule  = dayRule;
    }

    /** Serialize to a compact pipe-delimited string for SharedPreferences storage. */
    public String serialize() {
        return fromHour + "|" + fromMin + "|" + toHour + "|" + toMin + "|" + dayRule;
    }

    /** Deserialize from pipe-delimited string. Returns null on parse failure. */
    public static MuteSchedule deserialize(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] parts = s.split("\\|");
        if (parts.length != 5) return null;
        try {
            return new MuteSchedule(
                    Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]),
                    Integer.parseInt(parts[3]),
                    Integer.parseInt(parts[4])
            );
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Returns true if the given Calendar time falls within this mute window.
     * Handles cross-midnight ranges (e.g. 22:00 → 04:00).
     *
     * @param cal   Calendar instance set to the time to check
     */
    public boolean isMuted(java.util.Calendar cal) {
        if (!dayMatches(cal)) return false;

        int nowMinutes  = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE);
        int fromMinutes = fromHour * 60 + fromMin;
        int toMinutes   = toHour   * 60 + toMin;

        if (fromMinutes <= toMinutes) {
            // Same-day range e.g. 08:00 → 12:00
            return nowMinutes >= fromMinutes && nowMinutes < toMinutes;
        } else {
            // Cross-midnight range e.g. 22:00 → 04:00
            // Muted if: after start OR before end
            return nowMinutes >= fromMinutes || nowMinutes < toMinutes;
        }
    }

    /**
     * Returns true if today's day-of-week matches this schedule's dayRule.
     * java.util.Calendar: Sunday=1, Monday=2 … Saturday=7
     */
    private boolean dayMatches(java.util.Calendar cal) {
        int dow = cal.get(java.util.Calendar.DAY_OF_WEEK); // 1=Sun … 7=Sat
        switch (dayRule) {
            case DAY_EVERYDAY:
                return true;
            case DAY_WEEKDAYS:
                return dow >= java.util.Calendar.MONDAY && dow <= java.util.Calendar.FRIDAY;
            case DAY_WEEKENDS:
                return dow == java.util.Calendar.SATURDAY || dow == java.util.Calendar.SUNDAY;
            default:
                // Specific day: dayRule 3=Mon … 9=Sun
                // Map: 3→2(Mon), 4→3(Tue), 5→4(Wed), 6→5(Thu), 7→6(Fri), 8→7(Sat), 9→1(Sun)
                int mapped;
                if (dayRule == 9) {
                    mapped = java.util.Calendar.SUNDAY; // 1
                } else {
                    mapped = dayRule - 1; // 3→2, 4→3, … 8→7
                }
                return dow == mapped;
        }
    }

    /** Human-readable label for UI display. */
    public String getDayLabel() {
        switch (dayRule) {
            case DAY_EVERYDAY: return "Everyday";
            case DAY_WEEKDAYS: return "Weekdays";
            case DAY_WEEKENDS: return "Weekends";
            case 3: return "Monday";
            case 4: return "Tuesday";
            case 5: return "Wednesday";
            case 6: return "Thursday";
            case 7: return "Friday";
            case 8: return "Saturday";
            case 9: return "Sunday";
            default: return "Unknown";
        }
    }
}
