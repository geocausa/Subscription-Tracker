package com.outflow.data

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FullBackupStoreTest {
    @Test fun restoreRoundTripRecoveryAndRollback() = runBlocking<Unit>(Dispatchers.IO) {
        // Isolate test data under the target process UID with a separate preference file and in-memory DB.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PreferenceManager(context, "full_backup_test_prefs")
        val originalSettings = prefs.getSettings()
        val db = Room.inMemoryDatabaseBuilder(context, OutflowDatabase::class.java).build()
        val recovery = File(context.cacheDir, "pre_restore_full_test.json")
        val external = File(context.cacheDir, "full-backup-test.json")
        val journal = File(context.cacheDir, "pending_full_restore_test.json")
        val store = FullBackupStore(context, db, prefs, recovery, journal)
        try {
            val first = Subscription(id = 17, name = "Original", icon = "*", colorHex = "#123456",
                price = 5.99, period = BillingPeriod.MONTHLY, renewalDate = "2027-01-10",
                reminderMinutes = 0, billingDay = 10, notes = "Line one\nLine two")
            val payment = RenewalHistory(25, 17, "2026-12-10", 5.99, "£", BillingPeriod.MONTHLY)
            val initial = FullBackup(listOf(first), listOf(payment), AppSettings(onboardingCompleted = true))
            store.restore(initial)
            assertEquals(initial, store.snapshot())

            store.write(Uri.fromFile(external), store.snapshot())
            assertEquals(initial, store.read(Uri.fromFile(external)))

            val replacement = FullBackup(listOf(first.copy(id = 83, name = "Other", notes = "€9.99")),
                listOf(payment.copy(id = 92, subscriptionId = 83)),
                initial.settings.copy(defaultCurrency = "€", language = AppLanguage.FRENCH,
                    appTheme = AppTheme.LIQUID_GLASS, backupRemindersEnabled = true))
            store.restore(replacement)
            assertEquals(replacement, store.snapshot())
            assertEquals(initial, store.readRecovery())

            store.restore(store.readRecovery())
            assertEquals(initial, store.snapshot())
            assertEquals(replacement, store.readRecovery())
            assertTrue(store.hasOlderRecovery())
            assertEquals(initial, store.readOlderRecovery())

            // Invalid content must not mutate the database, settings or existing recovery.
            try {
                store.restore(replacement.copy(history = listOf(payment.copy(subscriptionId = 999))))
                fail("Invalid backup accepted")
            } catch (_: IllegalArgumentException) {}
            assertEquals(initial, store.snapshot())
            assertEquals(replacement, store.readRecovery())

            // Simulate a genuine SQLite write failure after both tables were deleted.
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER reject_restore BEFORE INSERT ON subscriptions WHEN NEW.id = 83 BEGIN SELECT RAISE(ABORT,'test failure'); END"
            )
            var failed = false
            try { store.restore(replacement) } catch (_: Exception) { failed = true }
            assertTrue("Injected failure must roll back", failed)
            assertEquals(initial, store.snapshot())
            assertEquals(initial, store.readRecovery())

            db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_restore")
            val empty = FullBackup(emptyList(), emptyList(), AppSettings())
            store.restore(empty)
            assertEquals(empty, store.snapshot())
            assertEquals(initial, store.readRecovery())
        } finally {
            db.close()
            prefs.replaceSettings(originalSettings)
            context.deleteSharedPreferences("full_backup_test_prefs")
            recovery.delete()
            File(recovery.path + ".previous").delete()
            journal.delete()
            external.delete()
        }
    }
    @Test fun interruptedRestoreReconcilesPreferencesWithoutChangingRows() = runBlocking<Unit>(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PreferenceManager(context, "restore_journal_test_prefs")
        val db = Room.inMemoryDatabaseBuilder(context, OutflowDatabase::class.java).build()
        val recovery = File(context.cacheDir, "restore_journal_recovery.json")
        val journal = File(context.cacheDir, "restore_journal_pending.json")
        val store = FullBackupStore(context, db, prefs, recovery, journal)
        try {
            recovery.delete()
            File(recovery.path + ".previous").delete()
            journal.delete()
            val old = FullBackup(listOf(Subscription(id=1,name="Old",icon="*",colorHex="#123456",
                price=1.0,period=BillingPeriod.MONTHLY,renewalDate="2027-01-31",reminderMinutes=0)),
                emptyList(),AppSettings(defaultCurrency="£"))
            val new = old.copy(subscriptions=listOf(old.subscriptions.single().copy(name="New")),
                settings=old.settings.copy(defaultCurrency="€"))
            store.restore(old)
            store.saveRecovery(old)
            journal.writeBytes(FullBackupCodec.encode(new))
            // Preferences committed, database transaction rolled back by process termination.
            assertTrue(prefs.replaceSettings(new.settings))
            store.reconcileInterruptedRestore()
            assertEquals(old,store.snapshot())
            assertFalse(journal.exists())

            // Database committed, journal cleanup not completed.
            store.restore(new)
            store.saveRecovery(old)
            journal.writeBytes(FullBackupCodec.encode(new))
            assertTrue(prefs.replaceSettings(old.settings))
            store.reconcileInterruptedRestore()
            assertEquals(new,store.snapshot())
            assertFalse(journal.exists())
        } finally {
            db.close()
            context.deleteSharedPreferences("restore_journal_test_prefs")
            recovery.delete()
            File(recovery.path + ".previous").delete()
            journal.delete()
        }
    }

}
