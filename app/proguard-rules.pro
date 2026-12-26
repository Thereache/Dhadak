# Keep line numbers for LocalErrorLogger crash reports while stripping source file paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve enum names used by DataStore, BackupManager JSON, and Room codes.
-keepclassmembers enum com.example.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}

# Room database & entities (reinforces Room's bundled consumer rules).
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class com.example.data.db.** { *; }
-keep @androidx.room.Dao interface com.example.data.db.** { *; }

# WorkManager instantiates ListenableWorker subclasses reflectively.
-keep class com.example.data.backup.ScheduledBackupWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# MapLibre native JNI bindings & callbacks.
-keep class org.maplibre.android.** { *; }
-keep class org.maplibre.geojson.** { *; }
-dontwarn org.maplibre.android.**
-dontwarn org.maplibre.geojson.**

# Moshi / OkHttp optional annotations and runtime checks.
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-keep class com.squareup.moshi.** { *; }
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
