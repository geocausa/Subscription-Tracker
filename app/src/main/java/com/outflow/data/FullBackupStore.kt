package com.outflow.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal enum class RestorePhase { PREFERENCES_COMMITTED, DATABASE_COMMITTED }

internal class FullBackupStore(
    private val context: Context,
    private val database: OutflowDatabase,
    private val preferences: PreferenceManager,
    recoveryFile: File = File(context.filesDir, "pre_restore_full.json"),
    journalFile: File = File(context.filesDir, "pending_full_restore.json"),
    private val phaseObserver: (RestorePhase) -> Unit = {}
) {
    companion object { private val restoreMutex = Mutex() }

    private val recovery = AtomicFile(recoveryFile)
    private val olderRecovery = AtomicFile(File(recoveryFile.path + ".previous"))
    private val journal = AtomicFile(journalFile)

    suspend fun snapshot(): FullBackup = database.withTransaction {
        FullBackup(database.subscriptionDao().snapshot(), database.renewalHistoryDao().snapshot(), preferences.getSettings())
    }

    fun read(uri: Uri): FullBackup = requireNotNull(context.contentResolver.openInputStream(uri)).use(FullBackupCodec::read)

    fun write(uri: Uri, backup: FullBackup) {
        val data = FullBackupCodec.encode(backup)
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
    }

    private fun AtomicFile.hasCommittedFile() = baseFile.exists() || File(baseFile.path + ".bak").exists()

    fun hasRecovery() = recovery.hasCommittedFile()
    fun readRecovery(): FullBackup = recovery.openRead().use(FullBackupCodec::read)
    fun hasOlderRecovery() = olderRecovery.hasCommittedFile()
    fun readOlderRecovery(): FullBackup = olderRecovery.openRead().use(FullBackupCodec::read)

    fun saveRecovery(backup: FullBackup) {
        // Validate the new generation before rotating anything.
        FullBackupCodec.encode(backup)
        if (hasRecovery()) {
            // A corrupt previous generation must never be silently overwritten.
            writeAtomic(olderRecovery, readRecovery())
        }
        writeAtomic(recovery, backup)
    }

    private fun writeAtomic(file: AtomicFile, backup: FullBackup) {
        val data = FullBackupCodec.encode(backup)
        val stream = file.startWrite()
        try { stream.write(data); file.finishWrite(stream) }
        catch (e: Throwable) { file.failWrite(stream); throw e }
        // AtomicFile.finishWrite may log a rename/fsync failure rather than throw.
        // Verify that the intended generation can actually be read before proceeding.
        check(file.openRead().use(FullBackupCodec::read) == backup) { "Recovery verification failed" }
    }

    /** Recover only preferences from an interrupted restore; never rewrite database rows.
     * Room guarantees that both tables are either old or new after a process death.
     * Run before the application exposes editable state. */
    suspend fun reconcileInterruptedRestore() = restoreMutex.withLock {
        if (!journal.hasCommittedFile()) return@withLock
        val incoming = journal.openRead().use(FullBackupCodec::read)
        val previous = readRecovery()
        val current = snapshot()
        fun sameRows(a: FullBackup, b: FullBackup) =
            a.subscriptions.sortedBy { it.id } == b.subscriptions.sortedBy { it.id } &&
                a.history.sortedBy { it.id } == b.history.sortedBy { it.id }
        val settings = when {
            // Identical rows make either generation safe; complete the intended settings restore.
            sameRows(current, incoming) -> incoming.settings
            sameRows(current, previous) -> previous.settings
            else -> error("Interrupted restore does not match either database generation")
        }
        check(preferences.replaceSettings(settings)) { "Interrupted restore settings reconciliation failed" }
        journal.delete()
        check(!journal.hasCommittedFile()) { "Could not clear restore journal" }
    }

    /** Both tables are replaced in one Room transaction; settings are committed synchronously.
     * A complete recovery file is written before touching either store. */
    suspend fun restore(incoming: FullBackup): FullBackup = withContext(NonCancellable) {
        restoreMutex.withLock {
            check(!journal.hasCommittedFile()) { "Previous restore must be reconciled first" }
            FullBackupCodec.encode(incoming) // validate even callers not using read()
            val previous = snapshot()
            saveRecovery(previous)
            writeAtomic(journal, incoming)
            try {
                database.withTransaction {
                    database.renewalHistoryDao().deleteAll()
                    database.subscriptionDao().deleteAll()
                    incoming.subscriptions.forEach { database.subscriptionDao().insert(it) }
                    incoming.history.forEach { database.renewalHistoryDao().insert(it) }
                    check(preferences.replaceSettings(incoming.settings)) { "Settings write failed" }
                    phaseObserver(RestorePhase.PREFERENCES_COMMITTED)
                }
            } catch (e: Throwable) {
                if (!preferences.replaceSettings(previous.settings)) {
                    e.addSuppressed(IllegalStateException("Settings rollback failed; recovery file retained"))
                } else {
                    journal.delete()
                }
                throw e
            }
            phaseObserver(RestorePhase.DATABASE_COMMITTED)
            // A crash before this point leaves enough information to reconcile on launch.
            journal.delete()
            previous
        }
    }
}
