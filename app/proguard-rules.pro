# Outflow — ProGuard rules
# These rules prevent R8 from stripping code that is needed at runtime
# but not obviously referenced at compile time.

# ── Room ─────────────────────────────────────────────────────────────────────
# Room generates code via KSP. Keep all entity classes and their fields
# so the database schema is not broken by minification.
-keep class com.outflow.data.** { *; }
-keepclassmembers class * {
    @androidx.room.* <fields>;
    @androidx.room.* <methods>;
}

# ── WorkManager ───────────────────────────────────────────────────────────────
# WorkManager instantiates workers by class name via reflection.
# If the class is renamed or removed, the worker silently fails.
-keep class com.outflow.notifications.ReminderWorker { *; }
-keep class com.outflow.notifications.BackupReminderWorker { *; }
-keep class com.outflow.notifications.RescheduleRemindersWorker { *; }
-keep class androidx.work.** { *; }

# ── Kotlin coroutines ─────────────────────────────────────────────────────────
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# ── Kotlin serialisation / reflection ────────────────────────────────────────
-keepattributes *Annotation*
-keepattributes Signature
-keepattributes Exceptions

# ── Jetpack Compose ───────────────────────────────────────────────────────────
# Compose relies on runtime reflection for remember / recomposition.
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# ── General Android ───────────────────────────────────────────────────────────
# Keep the application entry point, BroadcastReceivers, and the crash handler
-keep class com.outflow.MainActivity { *; }
-keep class com.outflow.notifications.BootReceiver { *; }
-keep class com.outflow.util.CrashHandler { *; }

# Suppress warnings for libraries that reference optional classes
-dontwarn kotlin.**
-dontwarn kotlinx.**
