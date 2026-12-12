# Keep Room database, entities, and DAOs
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <methods>;
}
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Keep WorkManager CoroutineWorker constructors for reflection instantiation
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Keep Jetpack Glance ActionCallback implementations
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
