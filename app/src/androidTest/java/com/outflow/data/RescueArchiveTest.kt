package com.outflow.data

import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class RescueArchiveTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun invalidLegacyDataIsPreservedWithoutNormalValidation() = runBlocking<Unit>(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context, OutflowDatabase::class.java).build()
        val file = File(context.cacheDir, "rescue-test.zip")
        try {
            val bad = Subscription(id=31,name="Legacy",icon="*",colorHex="#123456",price=Double.POSITIVE_INFINITY,
                period=BillingPeriod.MONTHLY,renewalDate="2027-01-31",reminderMinutes=-1)
            db.subscriptionDao().insert(bad)
            db.renewalHistoryDao().insert(RenewalHistory(71,31,"2026-12-10",3.75,"£",BillingPeriod.MONTHLY))
            RescueArchive.exportReadable(context,Uri.fromFile(file),db)
            ZipFile(file).use { zip ->
                val lines = zip.getInputStream(zip.getEntry("subscriptions.jsonl")).bufferedReader().readLines()
                val columns = JSONObject(lines[0]).getJSONArray("columns")
                val row = JSONArray(lines[1])
                val price = (0 until columns.length()).first { columns.getString(it)=="price" }
                assertEquals("Infinity",row.getJSONObject(price).getString("value"))
                assertNotNull(zip.getEntry("renewal_history.jsonl"))
                assertNotNull(zip.getEntry("preferences.json"))
            }
            assertEquals(bad,db.subscriptionDao().getById(31))
        } finally { db.close(); file.delete() }
    }

    @Test fun corruptOriginalExportedWithoutChangingIt() {
        val name = "rescue-corrupt-test.db"
        val dbFile = context.getDatabasePath(name)
        dbFile.parentFile!!.mkdirs()
        val bytes = ByteArray(4096) { 0x42 }
        dbFile.writeBytes(bytes)
        val file = File(context.cacheDir,"rescue-corrupt-test.zip")
        try {
            RescueArchive.exportUnreadable(context,Uri.fromFile(file),name)
            ZipFile(file).use { zip ->
                assertArrayEquals(bytes,zip.getInputStream(zip.getEntry("database/$name")).readBytes())
            }
            assertArrayEquals(bytes,dbFile.readBytes())
        } finally { dbFile.delete(); file.delete() }
    }
}
