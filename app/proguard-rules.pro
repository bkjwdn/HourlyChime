# Keep BroadcastReceiver subclasses — AlarmManager fires them by class name
-keep public class * extends android.content.BroadcastReceiver

# Keep Service subclasses
-keep public class * extends android.app.Service

# Keep all enum values — serialized by name in some Android internals
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep MuteSchedule fields — accessed by name in serialization
-keepclassmembers class com.hourly.chime.MuteSchedule {
    public int fromHour;
    public int fromMin;
    public int toHour;
    public int toMin;
    public int dayRule;
}
