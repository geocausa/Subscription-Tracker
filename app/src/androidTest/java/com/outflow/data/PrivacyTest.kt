package com.outflow.data

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.outflow.notifications.NotificationHelper
import com.outflow.notifications.ReminderPlan
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class PrivacyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun onlyExportsAndCrashDirectoryCanBeShared() {
        val authority = context.packageName + ".fileprovider"
        val files = listOf(
            File(context.filesDir, "privacy-test-recovery.json"),
            File(context.cacheDir, "privacy-test-cache.txt"),
            File(context.cacheDir, "exports/privacy-test.csv"),
            File(context.filesDir, "crashes/privacy-test.log")
        )
        try {
            files.forEach { it.parentFile!!.mkdirs(); it.writeText("synthetic") }
            for (file in files.take(2)) {
                assertThrows(IllegalArgumentException::class.java) {
                    FileProvider.getUriForFile(context, authority, file)
                }
            }
            for (file in files.drop(2)) {
                val uri = FileProvider.getUriForFile(context, authority, file)
                assertEquals("content", uri.scheme)
                assertEquals("synthetic", context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            }
        } finally { files.forEach { it.delete() } }
    }

    @Test fun reminderTapNeedsPrivateTokenAndCurrentDelivery() {
        val subscription = Subscription(id=827341L,name="Synthetic",icon="*",colorHex="#123456",price=1.0,
            period=BillingPeriod.MONTHLY,renewalDate=LocalDate.now().toString(),reminderMinutes=1440)
        val plan = ReminderPlan.forSubscription(subscription,false,ZoneId.systemDefault(),Instant.now())!!
        val ledger = context.getSharedPreferences("outflow_reminder_delivery", android.content.Context.MODE_PRIVATE)
        try {
            ledger.edit().remove(plan.name).commit()
            val token = NotificationHelper.reminderTapToken(context)
            assertFalse(NotificationHelper.acceptsReminderTap(context,null,subscription))
            assertFalse(NotificationHelper.acceptsReminderTap(context,token,subscription))
            assertTrue(NotificationHelper.recordDelivery(context,plan))
            assertFalse(NotificationHelper.acceptsReminderTap(context,"spoofed",subscription))
            assertTrue(NotificationHelper.acceptsReminderTap(context,token,subscription))
            assertFalse(NotificationHelper.acceptsReminderTap(context,token,subscription.copy(reminderMinutes=2880)))
        } finally { ledger.edit().remove(plan.name).commit() }
    }
}
