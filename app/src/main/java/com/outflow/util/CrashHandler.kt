package com.outflow.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Phase 6 — local-only crash logging.
 *
 * Everything stays on the device. No network calls, no external services.
 * On an uncaught exception, we write a timestamped text file into the app's
 * private files/crashes/ directory and then let the default handler kill the
 * process as it normally would. Settings exposes a "Share last crash log"
 * button so the user can send the file somewhere if they want to.
 */
object CrashHandler {

    private const val CRASH_DIR = "crashes"
    private const val FILENAME_PREFIX = "crash_"
    private const val FILENAME_SUFFIX = ".log"
    private val FILENAME_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    // Guard so install() is effectively a no-op after the first call. MainActivity.onCreate
    // runs on every configuration change (locale switch, theme change, etc.) and would
    // otherwise wrap the default handler repeatedly, producing nested handlers that each
    // try to write a log when the process dies. Once is enough — the default handler we
    // captured first time already chains to whatever was previously installed.
    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return

        val appContext = context.applicationContext
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { writeCrash(appContext, throwable) }
            // Hand off to the OS so the app still dies as expected.
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    /**
     * Returns the most recent crash log file, or null if none exist.
     * File name encodes the timestamp so lexicographic sort == chronological sort.
     */
    fun lastCrashLog(context: Context): File? {
        val dir = crashDir(context)
        if (!dir.exists()) return null
        return dir.listFiles()
            ?.filter { it.name.startsWith(FILENAME_PREFIX) && it.name.endsWith(FILENAME_SUFFIX) }
            ?.maxByOrNull { it.name }
    }

    /**
     * Returns a content:// Uri for the last crash log, routed through FileProvider,
     * or null if there is no crash log.
     */
    fun lastCrashLogUri(context: Context): Uri? {
        val file = lastCrashLog(context) ?: return null
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /** Opens the system share sheet for the last crash log, if any. No-op otherwise. */
    fun shareLastCrashLog(context: Context): Boolean {
        val uri = lastCrashLogUri(context) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Outflow crash log")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share crash log").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return true
    }

    /** Deletes every stored crash log. */
    fun clearCrashLogs(context: Context) {
        val dir = crashDir(context)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun writeCrash(context: Context, throwable: Throwable) {
        val dir = crashDir(context)
        if (!dir.exists()) dir.mkdirs()

        // Keep at most 10 logs so we don't leak storage over time.
        val existing = dir.listFiles()?.sortedBy { it.name } ?: emptyList()
        if (existing.size >= 10) {
            existing.take(existing.size - 9).forEach { runCatching { it.delete() } }
        }

        val timestamp = LocalDateTime.now().format(FILENAME_TIMESTAMP)
        val file = File(dir, "$FILENAME_PREFIX$timestamp$FILENAME_SUFFIX")

        file.writeText(
            buildString {
                appendLine("Outflow crash log")
                appendLine("Time: ${LocalDateTime.now()}")
                appendLine("Android: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine()
                appendLine("Stack trace:")
                append(sanitizedTrace(throwable))
            }
        )
    }

    // Exception messages may contain names, notes, document URIs or database values.
    // Retain bounded diagnostic frame/class information, never messages or suppressed text.
    internal fun sanitizedTrace(throwable: Throwable): String = buildString {
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = throwable
        repeat(8) {
            val cause = current ?: return@repeat
            if (!seen.add(cause)) { current = null; return@repeat }
            appendLine(cause.javaClass.name.take(240))
            cause.stackTrace.take(64).forEach { frame ->
                appendLine("  at " + frame.className.take(240) + "." + frame.methodName.take(160) + ":" + frame.lineNumber)
            }
            current = cause.cause
        }
    }.take(16384)

    private fun crashDir(context: Context): File = File(context.filesDir, CRASH_DIR)
}
