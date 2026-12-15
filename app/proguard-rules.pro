# Verificación de firmas de APK: lee los certificados por reflexión.
-keep class com.android.apksig.** { *; }
-dontwarn com.android.apksig.**

# WorkManager crea sus tareas y su base de datos por reflexión.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.room.RoomDatabase { <init>(); }
