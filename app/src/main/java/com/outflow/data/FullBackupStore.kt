package com.outflow.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

internal class FullBackupStore(
    private val context: Context,
    private val database: OutflowDatabase,
    private val preferences: PreferenceManager,
    recoveryFile: File = File(context.filesDir, "pre_restore_full.json")
) {
    private val recovery = AtomicFile(recoveryFile)

    suspend fun snapshot(): FullBackup = database.withTransaction {
        FullBackup(database.subscriptionDao().snapshot(), database.renewalHistoryDao().snapshot(), preferences.getSettings())
    }

    fun read(uri: Uri): FullBackup = requireNotNull(context.contentResolver.openInputStream(uri)).use(FullBackupCodec::read)

    fun write(uri: Uri, backup: FullBackup) {
        val data = FullBackupCodec.encode(backup)
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
    }

    fun hasRecovery() = recovery.baseFile.exists()
    fun readRecovery(): FullBackup = recovery.openRead().use(FullBackupCodec::read)

    fun saveRecovery(backup: FullBackup) {
        val data = FullBackupCodec.encode(backup)
        val stream = recovery.startWrite()
        try { stream.write(data); recovery.finishWrite(stream) }
        catch (e: Throwable) { recovery.failWrite(stream); throw e }
    }

    /** Both tables are replaced in one Room transaction; settings are committed synchronously.
     * A complete recovery file is written before touching either store. */
    suspend fun restore(incoming: FullBackup): FullBackup = withContext(NonCancellable) {
        FullBackupCodec.encode(incoming) // validate even callers not using read()
        val previous = snapshot()
        saveRecovery(previous)
        try {
            database.withTransaction {
                database.renewalHistoryDao().deleteAll()
                database.subscriptionDao().deleteAll()
                incoming.subscriptions.forEach { database.subscriptionDao().insert(it) }
                incoming.history.forEach { database.renewalHistoryDao().insert(it) }
                check(preferences.replaceSettings(incoming.settings)) { "Settings write failed" }
            }
        } catch (e: Throwable) {
            if (!preferences.replaceSettings(previous.settings)) {
                e.addSuppressed(IllegalStateException("Settings rollback failed; recovery file retained"))
            }
            throw e
        }
        previous
    }
}
