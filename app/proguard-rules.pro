# R8 Full Mode rules for Nibanus's Study Tracker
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
