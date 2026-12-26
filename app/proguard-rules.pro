# R8 Full Mode rules for Yet Another Study Tracker (YAST)
# Keep line numbers & source file names for clear local stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Jetpack Glance instantiates ActionCallback and GlanceAppWidgetReceiver subclasses
# reflectively via their zero-argument constructors; R8 Full Mode strips unreferenced
# <init>() members unless explicitly preserved.
-keep public class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep public class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver {
    public <init>();
}

# kotlinx.serialization (ThemeSpecV1, MOT1:, StudyTrackerExportV1, BackupManifestV1)
# Keep @Serializable companions/serializers and enum name tables under R8 Full Mode.
-keepattributes *Annotation*,InnerClasses
-keep,includedescriptorclasses class com.nibanus.studytracker.core.model.**$$serializer { *; }
-keepclassmembers class com.nibanus.studytracker.core.model.** {
    *** Companion;
}
-keepclassmembers enum com.nibanus.studytracker.core.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Room Database generated implementation instantiated reflectively by Room.databaseBuilder
-keep class com.nibanus.studytracker.core.database.StudyTrackerDatabase
-keep class com.nibanus.studytracker.core.database.StudyTrackerDatabase_Impl {
    public <init>();
}

# Hilt @EntryPoint interfaces accessed via EntryPointAccessors.fromApplication (Glance widgets, QS Tile, Workers)
-keep @dagger.hilt.EntryPoint interface * { *; }

# WorkManager instantiates ListenableWorker / CoroutineWorker subclasses reflectively
# via their (Context, WorkerParameters) constructor.
-keep public class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
