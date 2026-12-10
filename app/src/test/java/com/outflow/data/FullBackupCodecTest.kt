package com.outflow.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FullBackupCodecTest {
    private val subscription = Subscription(
        id = 42, name = "Service", icon = "⭐", colorHex = "#123456",
        price = 5.99, period = BillingPeriod.MONTHLY, renewalDate = "2027-01-10",
        currency = "£", reminderMinutes = 1440, reminderHour = 8, reminderMinute = 30,
        useVibration = false, category = "software", isTrial = true, trialEndsOn = "2027-01-01",
        isPaidByOthers = true, presetId = "custom", billingDay = 10, notes = "Promo, \"soon\"\n£5.99 → £9.99"
    )
    private val backup = FullBackup(
        listOf(subscription),
        listOf(RenewalHistory(8, 42, "2026-12-10", 5.99, "£", BillingPeriod.MONTHLY)),
        AppSettings(defaultCurrency = "€", defaultReminderMinutes = 0, defaultReminderHour = 12,
            defaultReminderMinute = 15, ringtoneUri = "content://settings/system/notification_sound",
            vibrationPattern = VibrationPattern.PULSE, appTheme = AppTheme.LIQUID_GLASS,
            language = AppLanguage.ROMANIAN, onboardingCompleted = true,
            lastBackupAt = "2026-12-10T12:00:00", backupRemindersEnabled = true)
    )
    private fun encoded() = JSONObject(FullBackupCodec.encode(backup).toString(Charsets.UTF_8))
    private fun invalid(root: JSONObject) {
        assertThrows(Exception::class.java) { FullBackupCodec.decode(root.toString().toByteArray()) }
    }

    @Test fun exactRoundTrip() { assertEquals(backup, FullBackupCodec.decode(FullBackupCodec.encode(backup))) }
    @Test fun emptyBackupAllowed() {
        val empty = FullBackup(emptyList(), emptyList(), AppSettings())
        assertEquals(empty, FullBackupCodec.decode(FullBackupCodec.encode(empty)))
    }
    @Test fun versionRejected() { invalid(encoded().put("version", 2)) }
    @Test fun wrongFormatRejected() { invalid(encoded().put("format", "other")) }
    @Test fun missingSettingsRejected() { val root = encoded(); root.remove("settings"); invalid(root) }
    @Test fun duplicateIdRejected() {
        val root = encoded(); val arr = root.getJSONArray("subscriptions")
        arr.put(arr.getJSONObject(0)); invalid(root)
    }
    @Test fun orphanHistoryRejected() {
        val root = encoded(); root.getJSONArray("renewalHistory").getJSONObject(0).put("subscriptionId", 99); invalid(root)
    }
    @Test fun badDateRejected() {
        val root = encoded(); root.getJSONArray("subscriptions").getJSONObject(0).put("renewalDate", "2026-02-30"); invalid(root)
    }
    @Test fun negativeAmountRejected() {
        val root = encoded(); root.getJSONArray("renewalHistory").getJSONObject(0).put("amountPaid", -1); invalid(root)
    }
    @Test fun wrongTypeRejected() {
        val root = encoded(); root.getJSONArray("subscriptions").getJSONObject(0).put("useSound", "true"); invalid(root)
    }
    @Test fun malformedFileRejected() {
        assertThrows(Exception::class.java) { FullBackupCodec.decode("{".toByteArray()) }
        assertThrows(Exception::class.java) { FullBackupCodec.decode(FullBackupCodec.encode(backup) + "junk".toByteArray()) }
    }
    @Test fun excessiveNestingRejected() {
        assertThrows(Exception::class.java) { FullBackupCodec.decode(("[".repeat(10000) + "]".repeat(10000)).toByteArray()) }
    }
    @Test fun oversizedInputRejected() {
        assertThrows(Exception::class.java) { FullBackupCodec.read(ByteArray(FullBackupCodec.MAX_BYTES+1).inputStream()) }
    }
}
