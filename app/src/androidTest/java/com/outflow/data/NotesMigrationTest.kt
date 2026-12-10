package com.outflow.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotesMigrationTest {
    private inline fun <T> OutflowDatabase.use(block: (OutflowDatabase) -> T): T =
        try { block(this) } finally { close() }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @get:Rule val helper = MigrationTestHelper(instrumentation, OutflowDatabase::class.java)

    @Test fun upgradePreservesSubscriptionsAndHistoryAndNotesPersist() = runBlocking<Unit> {
        val name = "notes-migration-test.db"
        val context = instrumentation.targetContext
        context.deleteDatabase(name)
        try {
            helper.createDatabase(name, 4).apply {
                execSQL("INSERT INTO subscriptions (id,name,icon,colorHex,price,period,renewalDate,currency,reminderMinutes,reminderHour,reminderMinute,useVibration,useSound,category,isTrial,trialEndsOn,isPaidByOthers,presetId,billingDay) VALUES (42,'Existing service','*','#123456',9.99,'MONTHLY','2027-01-10','GBP',0,9,0,1,1,'OTHER',0,NULL,1,NULL,10)")
                execSQL("INSERT INTO renewal_history (id,subscriptionId,confirmedOn,amountPaid,currency,period) VALUES (8,42,'2026-12-10',9.99,'GBP','MONTHLY')")
                close()
            }
            helper.runMigrationsAndValidate(name, 5, true, OutflowDatabase.migration4To5).close()
            val note = "Promo, ends \"soon\".\n£5.99 → £9.99"
            val db = Room.databaseBuilder(context, OutflowDatabase::class.java, name)
                .addMigrations(OutflowDatabase.migration4To5).build()
            db.use {
                val existing = requireNotNull(it.subscriptionDao().getById(42))
                assertEquals("Existing service", existing.name)
                assertEquals(9.99, existing.price, 0.0)
                assertEquals(10, existing.billingDay)
                assertTrue(existing.isPaidByOthers)
                assertNull(existing.notes)
                val history = it.renewalHistoryDao().getForSubscription(42).first()
                assertEquals(1, history.size)
                assertEquals(8L, history.single().id)
                it.subscriptionDao().update(existing.copy(notes = note))
                val updated = requireNotNull(it.subscriptionDao().getById(42))
                assertEquals(existing.copy(notes = note), updated)
            }
            Room.databaseBuilder(context, OutflowDatabase::class.java, name).build().use {
                val saved = requireNotNull(it.subscriptionDao().getById(42))
                assertEquals(note, saved.notes)
                it.subscriptionDao().update(saved.copy(notes = null))
                assertNull(it.subscriptionDao().getById(42)?.notes)
                val added = saved.copy(id = 0, name = "New service", notes = note)
                val id = it.subscriptionDao().insert(added)
                assertEquals(note, it.subscriptionDao().getById(id)?.notes)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
