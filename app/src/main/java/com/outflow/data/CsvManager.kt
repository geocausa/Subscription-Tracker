package com.outflow.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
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
    private const val TAG = "CsvManager"
    private const val Header = "name,icon,colorHex,price,period,renewalDate,currency,reminderMinutes,reminderHour,reminderMinute,useVibration,useSound,category,isTrial,trialEndsOn,isPaidByOthers,presetId,billingDay,notes"
    private const val PreImportBackupFileName = "pre_import_backup.csv"

    fun export(context: Context, subscriptions: List<Subscription>): Uri {
        val file = File(context.cacheDir, context.getString(R.string.file_name_backup))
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
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.bufferedWriter().use { writer ->
                writeCsv(writer, subscriptions)
            }
        }
    }

    fun import(context: Context, uri: Uri): CsvImportResult {
        val result = mutableListOf<Subscription>()
        var skippedRows = 0
        context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader().use { reader ->
                CsvRecords.read(reader).drop(1).forEachIndexed { index, line ->
                    val rowNumber = index + 2
                    runCatching { parseCsvRow(line) }
                        .onSuccess(result::add)
                        .onFailure { error ->
                            skippedRows++
                            val reason = error.message ?: error::class.java.simpleName
                            Log.w(TAG, "skipped row $rowNumber: $reason")
                        }
                }
            }
        }
        return CsvImportResult(
            subscriptions = result,
            skippedRows = skippedRows
        )
    }

    fun writePreImportBackup(context: Context, subscriptions: List<Subscription>): Uri {
        val file = preImportBackupFile(context)
        writeCsvFile(file, subscriptions)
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
            subscription.colorHex,
            subscription.price.toString(),
            subscription.period.name,
            subscription.renewalDate,
            subscription.currency,
            subscription.reminderMinutes.toString(),
            subscription.reminderHour.toString(),
            subscription.reminderMinute.toString(),
            subscription.useVibration.toString(),
            subscription.useSound.toString(),
            subscription.category,
            subscription.isTrial.toString(),
            safeTrialEndsOn,
            subscription.isPaidByOthers.toString(),
            subscription.presetId.orEmpty(),
            (subscription.billingDay ?: Subscription.billingDayFromDate(subscription.renewalDate)).toString(),
            quoted(subscription.notes.orEmpty())
        ).joinToString(",")
    }

    private fun quoted(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    internal fun parseCsvRow(row: String): Subscription {
        require(row.isNotBlank()) { "row is blank" }
        val fields = splitCsvRow(row)
        require(fields.size >= 12) { "expected at least 12 columns, found ${fields.size}" }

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
        )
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
        var index = 0

        while (index < row.length) {
            val char = row[index]
            when {
                char == '"' && inQuotes && index + 1 < row.length && row[index + 1] == '"' -> {
                    current.append('"')
                    index++
                }
                char == '"' -> inQuotes = !inQuotes
                char == ',' && !inQuotes -> {
                    fields.add(current.toString())
                    current.clear()
                }
                else -> current.append(char)
            }
            index++
        }

        require(!inQuotes) { "unterminated quoted field" }
        fields.add(current.toString())
        return fields
    }
}
