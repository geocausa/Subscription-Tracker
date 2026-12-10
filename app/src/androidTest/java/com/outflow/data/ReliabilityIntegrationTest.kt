package com.outflow.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import android.net.Uri
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReliabilityIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    @get:Rule val helper = MigrationTestHelper(instrumentation, OutflowDatabase::class.java)

    @Test fun corruptDatabaseIsNotDeletedOrRecreated() {
        val name = "preserve-corrupt-test.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val original = ByteArray(4096) { 0x41 }
        file.writeBytes(original)
        try {
            var failed = false
            try { OutflowDatabase.buildDatabase(context, name).close() }
            catch (_: Exception) { failed = true }
            assertTrue("A corrupt database must fail to open", failed)
            assertTrue("Original DB must still exist", file.exists())
            assertArrayEquals(original,file.readBytes())
        } finally { context.deleteDatabase(name) }
    }

    @Test fun allHistoricalSchemasMigrate() {
        for (version in 1..4) {
            val name = "audit-migration-$version.db"
            context.deleteDatabase(name)
            try {
                helper.createDatabase(name,version).close()
                helper.runMigrationsAndValidate(name,5,true,*OutflowDatabase.migrations).close()
            } finally { context.deleteDatabase(name) }
        }
    }

    @Test fun renewalAtomicAndDuplicateTapIgnored() = runBlocking<Unit>(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context,OutflowDatabase::class.java).build()
        try {
            val original = Subscription(id=42,name="Test",icon="*",colorHex="#123456",price=5.99,
                period=BillingPeriod.MONTHLY,renewalDate="2027-01-31",reminderMinutes=0,billingDay=31)
            db.subscriptionDao().insert(original)
            val today = LocalDate.of(2027,1,31)
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_update BEFORE UPDATE ON subscriptions BEGIN SELECT RAISE(ABORT,'test failure'); END")
            var failed = false
            try { db.confirmRenewal(original,today) } catch (_: Exception) { failed = true }
            assertTrue(failed)
            assertTrue(db.renewalHistoryDao().snapshot().isEmpty())
            assertEquals(original,db.subscriptionDao().getById(42))
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_update")
            val renewed = requireNotNull(db.confirmRenewal(original,today))
            assertEquals("2027-02-28",renewed.renewalDate)
            assertNull(db.confirmRenewal(original,today))
            assertEquals(1,db.renewalHistoryDao().snapshot().size)
        } finally { db.close() }
    }

    @Test fun csvWriteFailureIsNotSuccess() {
        val missing = File(context.cacheDir,"missing-parent/backup.csv")
        assertFalse(missing.parentFile!!.exists())
        assertThrows(Exception::class.java) {
            CsvManager.exportToUri(context,emptyList(),Uri.fromFile(missing))
        }
    }
}
