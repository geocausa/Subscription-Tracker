package com.outflow.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.LocalDate
import java.time.LocalDateTime

internal data class FullBackup(
    val subscriptions: List<Subscription>,
    val history: List<RenewalHistory>,
    val settings: AppSettings
)

/** Versioned, explicit wire format. No reflective serialization of database classes. */
internal object FullBackupCodec {
    const val MAX_BYTES = 16 * 1024 * 1024
    private const val FORMAT = "outflow-backup"
    private const val VERSION = 1

    fun encode(backup: FullBackup): ByteArray {
        validate(backup)
        return JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("createdAt", LocalDateTime.now().toString())
            put("subscriptions", JSONArray().apply { backup.subscriptions.forEach { put(encodeSubscription(it)) } })
            put("renewalHistory", JSONArray().apply { backup.history.forEach { put(encodeHistory(it)) } })
            put("settings", encodeSettings(backup.settings))
        }.toString().toByteArray(Charsets.UTF_8).also { require(it.size <= MAX_BYTES) }
    }

    fun read(input: InputStream): FullBackup {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= MAX_BYTES) { "Backup exceeds size limit" }
            out.write(buffer, 0, n)
        }
        val bytes = out.toByteArray()
        require(bytes.size <= MAX_BYTES) { "Backup exceeds size limit" }
        return decode(bytes)
    }

    fun decode(bytes: ByteArray): FullBackup {
        require(bytes.size <= MAX_BYTES)
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        checkDepth(text)
        val tokener = JSONTokener(text)
        val root = tokener.nextValue() as? JSONObject ?: error("Expected backup object")
        require(tokener.nextClean() == '\u0000') { "Trailing content" }
        require(root.str("format") == FORMAT && root.int("version") == VERSION) { "Unsupported backup format or version" }
        LocalDateTime.parse(root.str("createdAt"))
        val subs = root.getJSONArray("subscriptions")
        val history = root.getJSONArray("renewalHistory")
        require(subs.length() <= 100_000 && history.length() <= 100_000)
        return FullBackup(
            List(subs.length()) { decodeSubscription(subs.getJSONObject(it)) },
            List(history.length()) { decodeHistory(history.getJSONObject(it)) },
            decodeSettings(root.getJSONObject("settings"))
        ).also(::validate)
    }

    private fun checkDepth(text: String) {
        var depth = 0
        var quoted = false
        var escaped = false
        text.forEach { c ->
            if (quoted) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') quoted = false
            } else when (c) {
                '"' -> quoted = true
                '\'' -> error("Single-quoted JSON is not supported")
                '{', '[' -> { depth++; require(depth <= 16) { "Backup nesting too deep" } }
                '}', ']' -> { depth--; require(depth >= 0) }
            }
        }
        require(depth == 0 && !quoted && !escaped)
    }

    private fun encodeSubscription(s: Subscription) = JSONObject().apply {
        put("id", s.id); put("name", s.name); put("icon", s.icon); put("colorHex", s.colorHex)
        put("price", s.price); put("period", s.period.name); put("renewalDate", s.renewalDate)
        put("currency", s.currency); put("reminderMinutes", s.reminderMinutes)
        put("reminderHour", s.reminderHour); put("reminderMinute", s.reminderMinute)
        put("useVibration", s.useVibration); put("useSound", s.useSound); put("category", s.category)
        put("isTrial", s.isTrial); put("trialEndsOn", s.trialEndsOn ?: JSONObject.NULL)
        put("isPaidByOthers", s.isPaidByOthers); put("presetId", s.presetId ?: JSONObject.NULL)
        put("billingDay", s.billingDay ?: JSONObject.NULL); put("notes", s.notes ?: JSONObject.NULL)
    }

    private fun decodeSubscription(o: JSONObject) = Subscription(
        id = o.long("id"), name = o.str("name"), icon = o.str("icon"), colorHex = o.str("colorHex"),
        price = o.number("price"), period = BillingPeriod.valueOf(o.str("period")),
        renewalDate = o.str("renewalDate"), currency = o.str("currency"),
        reminderMinutes = o.int("reminderMinutes"), reminderHour = o.int("reminderHour"),
        reminderMinute = o.int("reminderMinute"), useVibration = o.bool("useVibration"),
        useSound = o.bool("useSound"), category = o.str("category"), isTrial = o.bool("isTrial"),
        trialEndsOn = o.nullableString("trialEndsOn"), isPaidByOthers = o.bool("isPaidByOthers"),
        presetId = o.nullableString("presetId"), billingDay = if (o.get("billingDay") == JSONObject.NULL) null else o.int("billingDay"),
        notes = o.nullableString("notes")
    )

    private fun encodeHistory(h: RenewalHistory) = JSONObject().apply {
        put("id", h.id); put("subscriptionId", h.subscriptionId); put("confirmedOn", h.confirmedOn)
        put("amountPaid", h.amountPaid); put("currency", h.currency); put("period", h.period.name)
    }

    private fun decodeHistory(o: JSONObject) = RenewalHistory(
        id = o.long("id"), subscriptionId = o.long("subscriptionId"), confirmedOn = o.str("confirmedOn"),
        amountPaid = o.number("amountPaid"), currency = o.str("currency"),
        period = BillingPeriod.valueOf(o.str("period"))
    )

    private fun encodeSettings(s: AppSettings) = JSONObject().apply {
        put("defaultCurrency", s.defaultCurrency); put("defaultReminderMinutes", s.defaultReminderMinutes)
        put("defaultReminderHour", s.defaultReminderHour); put("defaultReminderMinute", s.defaultReminderMinute)
        put("ringtoneUri", s.ringtoneUri ?: JSONObject.NULL); put("vibrationPattern", s.vibrationPattern.storageValue)
        put("appTheme", s.appTheme.storageValue); put("language", s.language.storageValue)
        put("onboardingCompleted", s.onboardingCompleted); put("lastBackupAt", s.lastBackupAt ?: JSONObject.NULL)
        put("backupRemindersEnabled", s.backupRemindersEnabled)
    }

    private fun decodeSettings(o: JSONObject) = AppSettings(
        defaultCurrency = o.str("defaultCurrency"), defaultReminderMinutes = o.int("defaultReminderMinutes"),
        defaultReminderHour = o.int("defaultReminderHour"), defaultReminderMinute = o.int("defaultReminderMinute"),
        ringtoneUri = o.nullableString("ringtoneUri"),
        vibrationPattern = VibrationPattern.entries.first { it.storageValue == o.str("vibrationPattern") },
        appTheme = AppTheme.entries.first { it.storageValue == o.str("appTheme") },
        language = AppLanguage.entries.first { it.storageValue == o.str("language") },
        onboardingCompleted = o.bool("onboardingCompleted"), lastBackupAt = o.nullableString("lastBackupAt"),
        backupRemindersEnabled = o.bool("backupRemindersEnabled")
    )

    private fun validate(b: FullBackup) {
        require(b.subscriptions.size <= 100_000 && b.history.size <= 100_000)
        val ids = HashSet<Long>()
        b.subscriptions.forEach { s ->
            require(s.id in 1 until Long.MAX_VALUE && ids.add(s.id)) { "Invalid or duplicate subscription ID" }
            require(s.name.isNotBlank() && s.name.length <= 2000 && s.currency.isNotBlank() && s.currency.length <= 64)
            require(s.price.isFinite() && s.price >= 0)
            require(s.reminderMinutes >= 0 && s.reminderHour in 0..23 && s.reminderMinute in 0..59)
            require(s.billingDay == null || s.billingDay in 1..31)
            require(s.colorHex.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")))
            validDate(s.renewalDate)
            s.trialEndsOn?.let(::validDate)
        }
        val historyIds = HashSet<Long>()
        b.history.forEach { h ->
            require(h.id in 1 until Long.MAX_VALUE && historyIds.add(h.id))
            require(h.subscriptionId in ids) { "History references missing subscription" }
            require(h.amountPaid.isFinite() && h.amountPaid >= 0 && h.currency.isNotBlank() && h.currency.length <= 64)
            validDate(h.confirmedOn)
        }
        val s = b.settings
        require(s.defaultCurrency.isNotBlank() && s.defaultCurrency.length <= 64)
        require(s.defaultReminderMinutes >= 0 && s.defaultReminderHour in 0..23 && s.defaultReminderMinute in 0..59)
        s.lastBackupAt?.let { LocalDateTime.parse(it) }
        s.ringtoneUri?.let { require(it.length <= 4096 && (it.startsWith("content://") || it.startsWith("android.resource://"))) }
    }

    private fun validDate(value: String) { require(LocalDate.parse(value).year in 1..9999) }
    private fun JSONObject.str(k: String) = get(k) as? String ?: error("Expected string: $k")
    private fun JSONObject.nullableString(k: String) = if (get(k) == JSONObject.NULL) null else str(k)
    private fun JSONObject.bool(k: String) = get(k) as? Boolean ?: error("Expected boolean: $k")
    private fun JSONObject.long(k: String): Long = (get(k) as? Number)?.toString()?.toLongOrNull() ?: error("Expected integer: $k")
    private fun JSONObject.int(k: String): Int = long(k).also { require(it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) }.toInt()
    private fun JSONObject.number(k: String) = (get(k) as? Number)?.toDouble() ?: error("Expected number: $k")
}
