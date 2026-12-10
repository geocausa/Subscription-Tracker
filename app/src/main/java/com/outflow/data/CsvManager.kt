package com.outflow.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import androidx.core.content.FileProvider
import com.outflow.R
import java.io.File
import java.time.LocalDate

data class CsvImportResult(
    val subscriptions: List<Subscription>,
    val skippedRows: Int,
    val preImportBackup: Uri? = null
)

object CsvManager {
    private const val Header = "name,icon,colorHex,price,period,renewalDate,currency,reminderMinutes,reminderHour,reminderMinute,useVibration,useSound,category,isTrial,trialEndsOn,isPaidByOthers,presetId,billingDay,notes"
    private const val PreImportBackupFileName = "pre_import_backup.csv"

    fun export(context: Context, subscriptions: List<Subscription>): Uri {
        val directory = File(context.cacheDir, "exports")
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create export directory" }
        val file = File(directory, context.getString(R.string.file_name_backup))
        writeCsvFile(file, subscriptions)

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun shareExport(context: Context, uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.csv_subject))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.csv_share_chooser))
        )
    }

    fun exportToUri(context: Context, subscriptions: List<Subscription>, uri: Uri) {
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "Cannot open backup output" }.use { stream ->
            stream.bufferedWriter().use { writer ->
                writeCsv(writer, subscriptions)
            }
        }
    }

    fun import(context: Context, uri: Uri): CsvImportResult {
        val result = mutableListOf<Subscription>()
        var skippedRows = 0
        requireNotNull(context.contentResolver.openInputStream(uri)) { "Cannot open CSV input" }.use { stream ->
            stream.bufferedReader().use { reader ->
                val records = CsvRecords.read(reader).iterator()
                require(records.hasNext()) { "Missing CSV header" }
                val expectedColumns = validateHeader(records.next())
                while (records.hasNext()) {
                    val row = records.next()
                    if (row.isBlank()) continue
                    require(result.size + skippedRows < 100_000) { "Too many CSV records" }
                    try { result.add(parseCsvRow(row, expectedColumns)) }
                    catch (_: Exception) { skippedRows++ }
                }
            }
        }
        return CsvImportResult(
            subscriptions = result,
            skippedRows = skippedRows
        )
    }

    internal fun validateHeader(header: String): Int {
        val actual = header.removePrefix("\uFEFF").split(',')
        val expected = Header.split(',')
        require(actual.size in 12..expected.size && actual == expected.take(actual.size)) {
            "Unrecognised CSV header"
        }
        return actual.size
    }

    fun writePreImportBackup(context: Context, subscriptions: List<Subscription>): Uri {
        val file = preImportBackupFile(context)
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            val writer = stream.bufferedWriter()
            writeCsv(writer, subscriptions)
            writer.flush()
            atomic.finishWrite(stream)
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
        return Uri.fromFile(file)
    }

    fun hasPreImportBackup(context: Context): Boolean = preImportBackupFile(context).exists()

    fun preImportBackupUri(context: Context): Uri? =
        preImportBackupFile(context).takeIf(File::exists)?.let(Uri::fromFile)

    private fun preImportBackupFile(context: Context): File =
        File(context.filesDir, PreImportBackupFileName)

    private fun writeCsvFile(file: File, subscriptions: List<Subscription>) {
        file.bufferedWriter().use { writer ->
            writeCsv(writer, subscriptions)
        }
    }

    private fun writeCsv(writer: java.io.BufferedWriter, subscriptions: List<Subscription>) {
        writer.write(Header)
        writer.newLine()
        subscriptions.forEach { subscription ->
            writer.write(toCsvRow(subscription))
            writer.newLine()
        }
    }

    internal fun toCsvRow(subscription: Subscription): String {
        val safeTrialEndsOn = subscription.trialEndsOn.orEmpty()
        return listOf(
            quoted(subscription.name),
            quoted(subscription.icon),
            quoted(subscription.colorHex),
            subscription.price.toString(),
            subscription.period.name,
            subscription.renewalDate,
            quoted(subscription.currency),
            subscription.reminderMinutes.toString(),
            subscription.reminderHour.toString(),
            subscription.reminderMinute.toString(),
            subscription.useVibration.toString(),
            subscription.useSound.toString(),
            quoted(subscription.category),
            subscription.isTrial.toString(),
            safeTrialEndsOn,
            subscription.isPaidByOthers.toString(),
            quoted(subscription.presetId.orEmpty()),
            (subscription.billingDay ?: Subscription.billingDayFromDate(subscription.renewalDate)).toString(),
            quoted(subscription.notes.orEmpty())
        ).joinToString(",")
    }

    private fun quoted(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    internal fun parseCsvRow(row: String, expectedColumns: Int? = null): Subscription {
        require(row.isNotBlank()) { "row is blank" }
        val fields = splitCsvRow(row)
        require(fields.size in 12..19 && (expectedColumns == null || fields.size == expectedColumns)) { "invalid number of columns" }

        val price = fields[3].toDoubleOrNull()
            ?: error("price '${fields[3]}' is not a number")
        val period = runCatching { BillingPeriod.valueOf(fields[4]) }
            .getOrElse { error("period '${fields[4]}' is invalid") }
        val renewalDate = parseOptionalDate(fields[5], "renewalDate")
        val reminderMinutes = fields[7].toIntOrNull()
            ?: error("reminderMinutes '${fields[7]}' is not an integer")
        val trialEndsOn = fields.getOrNull(14).orEmpty().ifBlank { null }?.let {
            parseOptionalDate(it, "trialEndsOn")
        }
        val billingDay = parseOptionalBillingDay(fields.getOrNull(17), renewalDate)

        return SubscriptionNormalization.normalizeImportedSubscription(
            Subscription(
                id = 0L,
                name = fields[0].also { require(it.isNotBlank()) { "name is blank" } },
                icon = fields[1],
                colorHex = fields[2],
                price = price,
                period = period,
                renewalDate = renewalDate,
                currency = fields[6],
                reminderMinutes = reminderMinutes,
                reminderHour = parseOptionalInt(fields, 8, 9, "reminderHour"),
                reminderMinute = parseOptionalInt(fields, 9, 0, "reminderMinute"),
                useVibration = parseOptionalBoolean(fields, 10, true, "useVibration"),
                useSound = parseOptionalBoolean(fields, 11, true, "useSound"),
                category = fields.getOrNull(12).orEmpty().ifBlank { Category.OTHER.storageValue },
                isTrial = parseOptionalBoolean(fields, 13, false, "isTrial"),
                trialEndsOn = trialEndsOn,
                isPaidByOthers = parseOptionalBoolean(fields, 15, false, "isPaidByOthers"),
                presetId = fields.getOrNull(16).orEmpty().ifBlank { null },
                billingDay = billingDay,
                notes = fields.getOrNull(18)?.takeUnless { it.isBlank() }
            )
        ).also(SubscriptionValidation::requireValid)
    }

    private fun parseOptionalInt(
        fields: List<String>,
        index: Int,
        defaultValue: Int,
        fieldName: String
    ): Int {
        val rawValue = fields.getOrNull(index)?.trim().orEmpty()
        if (rawValue.isBlank()) return defaultValue
        return rawValue.toIntOrNull() ?: error("$fieldName '$rawValue' is not an integer")
    }

    private fun parseOptionalBoolean(
        fields: List<String>,
        index: Int,
        defaultValue: Boolean,
        fieldName: String
    ): Boolean {
        val rawValue = fields.getOrNull(index)?.trim().orEmpty()
        if (rawValue.isBlank()) return defaultValue
        return rawValue.toBooleanStrictOrNull() ?: error("$fieldName '$rawValue' is not true/false")
    }

    private fun parseOptionalDate(rawValue: String, fieldName: String): String {
        return runCatching { LocalDate.parse(rawValue).toString() }
            .getOrElse { error("$fieldName '$rawValue' is not a valid ISO date") }
    }

    private fun parseOptionalBillingDay(rawValue: String?, renewalDate: String): Int {
        val normalizedValue = rawValue?.trim().orEmpty()
        if (normalizedValue.isBlank()) {
            return Subscription.billingDayFromDate(renewalDate)
        }

        val billingDay = normalizedValue.toIntOrNull()
            ?: error("billingDay '$normalizedValue' is not an integer")
        require(billingDay in 1..31) { "billingDay '$normalizedValue' must be between 1 and 31" }
        return billingDay
    }

    private fun splitCsvRow(row: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var closedQuote = false
        var atStart = true
        var index = 0
        fun endField() {
            fields.add(current.toString())
            current.clear()
            closedQuote = false
            atStart = true
        }
        while (index < row.length) {
            val char = row[index++]
            if (inQuotes) {
                if (char == '"') {
                    if (index < row.length && row[index] == '"') {
                        current.append('"')
                        index++
                    } else {
                        inQuotes = false
                        closedQuote = true
                    }
                } else current.append(char)
            } else if (char == ',') {
                endField()
            } else {
                require(!closedQuote) { "Unexpected character after closing quote" }
                if (char == '"') {
                    require(atStart) { "Quote in unquoted field" }
                    inQuotes = true
                } else {
                    require(char != '\n' && char != '\r') { "Unexpected line break" }
                    current.append(char)
                }
                atStart = false
            }
        }
        require(!inQuotes) { "unterminated quoted field" }
        endField()
        return fields
    }
}
