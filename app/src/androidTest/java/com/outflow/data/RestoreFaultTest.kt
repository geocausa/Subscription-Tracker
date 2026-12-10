package com.outflow.data

import android.database.sqlite.SQLiteFullException
import android.os.Process
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RestoreFaultTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun fixture(name: String, currency: String) = FullBackup(
        listOf(Subscription(id=1,name=name,icon="*",colorHex="#123456",price=12.0,
            period=BillingPeriod.MONTHLY,renewalDate="2027-01-31",reminderMinutes=0,
            notes="Fault test")),
        listOf(RenewalHistory(1,1,"2026-12-10",12.0,currency,BillingPeriod.MONTHLY)),
        AppSettings(defaultCurrency=currency,onboardingCompleted=true))
    private val old = fixture("Before restore","£")
    private val incoming = fixture("After restore","€")

    @Test fun recoveryWriteFailureAbortsBeforeDestructiveWrites() = runBlocking<Unit>(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context,OutflowDatabase::class.java).build()
        val prefs = PreferenceManager(context,"fault_write_prefs")
        val dir = File(context.cacheDir,"fault_blocked_parent")
        dir.deleteRecursively()
        dir.writeText("Not a directory")
        val journal = File(context.cacheDir,"fault_write_journal.json")
        try {
            db.subscriptionDao().insert(old.subscriptions.single())
            db.renewalHistoryDao().insert(old.history.single())
            assertTrue(prefs.replaceSettings(old.settings))
            val store = FullBackupStore(context,db,prefs,File(dir,"recovery.json"),journal)
            var failed = false
            try { store.restore(incoming) } catch (_: Exception) { failed = true }
            assertTrue("Recovery write must fail",failed)
            assertEquals(old,store.snapshot())
            assertFalse(journal.exists())
        } finally {
            db.close(); dir.delete(); journal.delete()
            context.deleteSharedPreferences("fault_write_prefs")
        }
    }

    @Test fun sqliteFullRollsBackAllRowsAndSettings() = runBlocking<Unit>(Dispatchers.IO) {
        val name = "fault_full_test.db"
        context.deleteDatabase(name)
        val db = Room.databaseBuilder(context,OutflowDatabase::class.java,name)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE).build()
        val prefs = PreferenceManager(context,"fault_full_prefs")
        val recovery = File(context.cacheDir,"fault_full_recovery.json")
        val journal = File(context.cacheDir,"fault_full_journal.json")
        val store = FullBackupStore(context,db,prefs,recovery,journal)
        try {
            store.restore(old)
            val sql = db.openHelper.writableDatabase
            val pages = sql.query("PRAGMA page_count").use { it.moveToFirst(); it.getLong(0) }
            sql.query("PRAGMA max_page_count=" + pages).use { it.moveToFirst(); assertEquals(pages,it.getLong(0)) }
            val oversized = incoming.copy(subscriptions=listOf(incoming.subscriptions.single().copy(notes="x".repeat(512*1024))))
            // Prove this is a real SQLite storage quota, not merely a synthetic exception.
            var quotaError: Throwable? = null
            try { sql.execSQL("UPDATE subscriptions SET notes = ? WHERE id = 1", arrayOf("x".repeat(512*1024))) }
            catch (e: Exception) { quotaError = e }
            assertTrue("Direct write must produce SQLITE_FULL: " + quotaError,
                generateSequence(quotaError){it.cause}.any { it is SQLiteFullException || it.message.orEmpty().contains("SQLITE_FULL") })
            assertEquals(old,store.snapshot())
            var error: Throwable? = null
            try { store.restore(oversized) } catch (e: Exception) { error=e }
            assertNotNull("SQLite quota must reject larger write",error)
            // SQLite can auto-rollback on FULL, so Room can surface a secondary rollback error.
            assertTrue("Expected storage/rollback error, got " + error,
                generateSequence(error){it.cause}.any { it is SQLiteFullException ||
                    it.message.orEmpty().contains("SQLITE_FULL") || it.message.orEmpty().contains("cannot rollback") })
            assertEquals(old,store.snapshot())
            assertEquals(old,store.readRecovery())
            db.close()
            val reopened = OutflowDatabase.buildDatabase(context,name)
            try { assertEquals(old,FullBackupStore(context,reopened,prefs,recovery,journal).snapshot()) }
            finally { reopened.close() }
        } finally {
            db.close(); context.deleteDatabase(name)
            context.deleteSharedPreferences("fault_full_prefs")
            listOf(recovery,File(recovery.path+".previous"),journal).forEach{it.delete()}
        }
    }

    @Test fun terminateDuringRestoreAndVerifyOnNextProcess() = runBlocking<Unit>(Dispatchers.IO) {
        val mode = InstrumentationRegistry.getArguments().getString("faultPhase")
        assumeTrue(mode != null)
        val name = "fault_process_test.db"
        val prefName = "fault_process_prefs"
        val recovery = File(context.cacheDir,"fault_process_recovery.json")
        val journal = File(context.cacheDir,"fault_process_journal.json")
        val prefs = PreferenceManager(context,prefName)
        if (mode!!.startsWith("kill-")) {
            context.deleteDatabase(name)
            listOf(recovery,File(recovery.path+".previous"),journal).forEach{it.delete()}
            context.deleteSharedPreferences(prefName)
            val db = OutflowDatabase.buildDatabase(context,name)
            val freshPrefs = PreferenceManager(context,prefName)
            val store = FullBackupStore(context,db,freshPrefs,recovery,journal)
            store.restore(old)
            val phase = if(mode=="kill-before") RestorePhase.PREFERENCES_COMMITTED else RestorePhase.DATABASE_COMMITTED
            val interrupted = FullBackupStore(context,db,freshPrefs,recovery,journal) {
                if(it==phase) {
                    android.util.Log.i("RestoreFaultTest","KILL_REACHED_" + phase.name)
                    Process.killProcess(Process.myPid())
                }
            }
            interrupted.restore(incoming)
            fail("Process must have terminated")
        } else {
            val db = OutflowDatabase.buildDatabase(context,name)
            try {
                val store = FullBackupStore(context,db,prefs,recovery,journal)
                assertTrue("Real interrupted journal must exist",journal.exists())
                store.reconcileInterruptedRestore()
                assertEquals(if(mode=="verify-before") old else incoming,store.snapshot())
                assertFalse(journal.exists())
                assertEquals(old,store.readRecovery())
                android.util.Log.i("RestoreFaultTest","RECOVERY_VERIFIED_" + mode)
            } finally {
                db.close(); context.deleteDatabase(name)
                context.deleteSharedPreferences(prefName)
                listOf(recovery,File(recovery.path+".previous"),journal).forEach{it.delete()}
            }
        }
    }
}
