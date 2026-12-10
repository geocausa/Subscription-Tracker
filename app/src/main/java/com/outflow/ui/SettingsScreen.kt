package com.outflow.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import com.outflow.notifications.NotificationHelper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outflow.R
import com.outflow.data.AppLanguage
import com.outflow.data.AppSettings
import com.outflow.data.AppTheme
import com.outflow.data.VibrationPattern

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    backupFileName: String,
    hasPreImportBackup: Boolean,
    hasFullRecovery: Boolean,
    hasOlderRecovery: Boolean,
    hasCrashLog: Boolean,
    onDismiss: () -> Unit,
    onDefaultCurrencyChange: (String) -> Unit,
    onDefaultReminderChange: (Int) -> Unit,
    onDefaultReminderTimeChange: (Int, Int) -> Unit,
    onRingtoneChange: (String?) -> Unit,
    onVibrationPatternChange: (VibrationPattern) -> Unit,
    onThemeChange: (AppTheme) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onBackupRemindersEnabledChange: (Boolean) -> Unit,
    onShareCrashLog: () -> Unit,
    onClearCrashLogs: () -> Unit,
    onRestorePreImportBackup: () -> Unit,
    onResetDatabase: () -> Unit,
    onExport: (Uri) -> Unit,
    onImport: (Uri) -> Unit,
    onFullExport: (Uri) -> Unit,
    onFullImport: (Uri) -> Unit,
    onFullRecovery: () -> Unit,
    onRescueExport: (Uri) -> Unit,
    onOlderRecovery: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showResetWarning by rememberSaveable { mutableStateOf(false) }
    var showResetConfirm by rememberSaveable { mutableStateOf(false) }
    var resetConfirmationText by rememberSaveable { mutableStateOf("") }
    var pendingRestoreUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingRestoreKind by rememberSaveable { mutableStateOf(0) }
    val ringtonePickerTitle = stringResource(R.string.settings_pick_ringtone)
    val context = LocalContext.current
    var notificationsAllowed by remember { mutableStateOf(NotificationHelper.notificationsAllowed(context)) }
    val notificationSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        notificationsAllowed = NotificationHelper.notificationsAllowed(context)
        NotificationHelper.requestReconciliation(context)
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val pickedUri = extractPickedRingtone(result.data)
            onRingtoneChange(pickedUri?.toString())
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) { pendingRestoreUri = uri; pendingRestoreKind = 2 } }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let(onExport) }

    val fullImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) { pendingRestoreUri = uri; pendingRestoreKind = 1 } }
    val fullExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(onFullExport) }

    val rescueLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let(onRescueExport) }

    if (pendingRestoreKind != 0) {
        AlertDialog(
            onDismissRequest = { pendingRestoreKind = 0; pendingRestoreUri = null },
            title = { Text(stringResource(R.string.full_backup_confirm_title)) },
            text = { Text(stringResource(
                if (pendingRestoreKind == 2 || pendingRestoreKind == 4)
                    R.string.csv_restore_warning else R.string.full_backup_confirm_body
            )) },
            confirmButton = {
                TextButton(onClick = {
                    val kind = pendingRestoreKind
                    val uri = pendingRestoreUri
                    pendingRestoreKind = 0
                    pendingRestoreUri = null
                    when (kind) {
                        1 -> uri?.let(onFullImport)
                        2 -> uri?.let(onImport)
                        3 -> onFullRecovery()
                        4 -> onRestorePreImportBackup()
                        5 -> onOlderRecovery()
                    }
                }) { Text(stringResource(R.string.dialog_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreKind = 0; pendingRestoreUri = null }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        )
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = settings.defaultReminderHour,
            initialMinute = settings.defaultReminderMinute
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            containerColor = colorScheme.surface,
            title = {},
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(onClick = {
                    onDefaultReminderTimeChange(timePickerState.hour, timePickerState.minute)
                    showTimePicker = false
                }) {
                    Text(stringResource(R.string.dialog_ok), color = colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showResetWarning) {
        AlertDialog(
            onDismissRequest = { showResetWarning = false },
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.settings_reset_database_title),
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_reset_database_message),
                    color = colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetWarning = false
                    showResetConfirm = true
                }) {
                    Text(
                        text = stringResource(R.string.dialog_continue),
                        color = colorScheme.primary
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetWarning = false }) {
                    Text(
                        text = stringResource(R.string.dialog_cancel),
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = {
                showResetConfirm = false
                resetConfirmationText = ""
            },
            containerColor = colorScheme.surface,
            title = {
                Text(
                    text = stringResource(R.string.settings_reset_database_title),
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_reset_database_type_prompt),
                        color = colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = resetConfirmationText,
                        onValueChange = { resetConfirmationText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colorScheme.surface,
                            unfocusedContainerColor = colorScheme.surface,
                            focusedBorderColor = colorScheme.primary,
                            unfocusedBorderColor = colorScheme.outline,
                            focusedTextColor = colorScheme.onSurface,
                            unfocusedTextColor = colorScheme.onSurface,
                            cursorColor = colorScheme.primary
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = resetConfirmationText == "RESET",
                    onClick = {
                        onResetDatabase()
                        showResetConfirm = false
                        resetConfirmationText = ""
                    }
                ) {
                    Text(
                        text = stringResource(R.string.settings_reset_database),
                        color = if (resetConfirmationText == "RESET") {
                            colorScheme.error
                        } else {
                            colorScheme.onSurfaceVariant
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    resetConfirmationText = ""
                }) {
                    Text(
                        text = stringResource(R.string.dialog_cancel),
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = themeSpec.panelFill
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 40.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

            SheetSectionLabel(stringResource(R.string.settings_defaults))
            Text(
                text = stringResource(R.string.settings_default_hint),
                color = colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )

            var currencyExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = settings.defaultCurrency,
                expanded = currencyExpanded,
                onExpandedChange = { currencyExpanded = it }
            ) {
                currencyOptions().forEach { option ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onDefaultCurrencyChange(option)
                            currencyExpanded = false
                        }
                    )
                }
            }

            var reminderExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = reminderLabel(settings.defaultReminderMinutes),
                expanded = reminderExpanded,
                onExpandedChange = { reminderExpanded = it }
            ) {
                listOf(
                    0 to stringResource(R.string.reminder_none),
                    1440 to stringResource(R.string.reminder_one_day),
                    10080 to stringResource(R.string.reminder_seven_days)
                ).forEach { (minutes, label) ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            onDefaultReminderChange(minutes)
                            reminderExpanded = false
                        }
                    )
                }
            }

            if (settings.defaultReminderMinutes > 0) {
                DarkTappableField(
                    value = String.format("%02d:%02d", settings.defaultReminderHour, settings.defaultReminderMinute),
                    trailingIcon = {
                        androidx.compose.material3.Icon(
                            Icons.Default.Schedule,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { showTimePicker = true }
                )
            }

            SheetSectionLabel(stringResource(R.string.settings_notifications))
            if (!notificationsAllowed) {
                Text(stringResource(R.string.notifications_blocked), color = colorScheme.error, fontSize = 13.sp)
            }
            DarkTappableField(
                value = stringResource(R.string.notification_system_settings),
                trailingIcon = {},
                onClick = {
                    notificationSettingsLauncher.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            )
            DarkTappableField(
                value = if (settings.ringtoneUri == null) {
                    stringResource(R.string.settings_ringtone_default)
                } else {
                    stringResource(R.string.settings_ringtone_custom)
                },
                trailingIcon = {
                    androidx.compose.material3.Icon(
                        Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant
                    )
                },
                onClick = {
                    ringtoneLauncher.launch(
                        Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, ringtonePickerTitle)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(
                                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                settings.ringtoneUri?.let(Uri::parse)
                                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                            )
                        }
                    )
                }
            )

            var vibrationExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = vibrationLabel(settings.vibrationPattern),
                expanded = vibrationExpanded,
                onExpandedChange = { vibrationExpanded = it }
            ) {
                VibrationPattern.entries.forEach { pattern ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(vibrationLabel(pattern)) },
                        onClick = {
                            onVibrationPatternChange(pattern)
                            vibrationExpanded = false
                        }
                    )
                }
            }

            SheetSectionLabel(stringResource(R.string.settings_data))
            Text(
                text = stringResource(
                    R.string.settings_last_backup,
                    settings.lastBackupAt?.let(::formatBackupTimestamp)
                        ?: stringResource(R.string.settings_last_backup_never)
                ),
                color = colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            Text(
                text = stringResource(R.string.full_backup_hint),
                color = colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
            DarkTappableField(
                value = stringResource(R.string.full_backup_export),
                trailingIcon = {},
                onClick = { fullExportLauncher.launch("outflow-full-backup.json") }
            )
            DarkTappableField(
                value = stringResource(R.string.full_backup_import),
                trailingIcon = {},
                onClick = { fullImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
            )
            if (hasFullRecovery) {
                DarkTappableField(
                    value = stringResource(R.string.full_backup_recovery),
                    trailingIcon = {},
                    onClick = { pendingRestoreKind = 3 }
                )
            }
            if (hasOlderRecovery) {
                DarkTappableField(
                    value = stringResource(R.string.older_recovery),
                    trailingIcon = {},
                    onClick = { pendingRestoreKind = 5 }
                )
            }
            DarkTappableField(
                value = stringResource(R.string.csv_backup_export),
                trailingIcon = {},
                onClick = { exportLauncher.launch(backupFileName) }
            )
            DarkTappableField(
                value = stringResource(R.string.csv_backup_import),
                trailingIcon = {},
                onClick = { importLauncher.launch(arrayOf("text/csv", "text/plain", "*/*")) }
            )
            if (hasPreImportBackup) {
                DarkTappableField(
                    value = stringResource(R.string.settings_restore_pre_import_backup),
                    trailingIcon = {},
                    onClick = { pendingRestoreKind = 4 }
                )
            }
            Text(stringResource(R.string.rescue_hint), color = colorScheme.onSurfaceVariant, fontSize = 12.sp)
            DarkTappableField(
                value = stringResource(R.string.rescue_export),
                trailingIcon = {},
                onClick = { rescueLauncher.launch("outflow-rescue.zip") }
            )
            // Phase 6 — user-controlled weekly backup reminder, default off.
            DarkToggleRow(
                label = stringResource(R.string.settings_backup_reminders),
                checked = settings.backupRemindersEnabled,
                onCheckedChange = onBackupRemindersEnabledChange
            )
            Text(
                text = stringResource(R.string.settings_backup_reminders_hint),
                color = colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )

            SheetSectionLabel(stringResource(R.string.settings_diagnostics))
            if (hasCrashLog) {
                Text(
                    text = stringResource(R.string.settings_crash_log_present),
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTappableField(
                        value = stringResource(R.string.settings_share_crash_log),
                        trailingIcon = {},
                        onClick = onShareCrashLog
                    )
                }
                DarkTappableField(
                    value = stringResource(R.string.settings_clear_crash_logs),
                    trailingIcon = {},
                    onClick = onClearCrashLogs
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(themeSpec.panelFill, RoundedCornerShape(12.dp))
                    .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .clickable { showResetWarning = true }
            ) {
                Text(
                    text = stringResource(R.string.settings_reset_database),
                    color = colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }

            SheetSectionLabel(stringResource(R.string.settings_theme))
            var themeExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = themeLabel(settings.appTheme),
                expanded = themeExpanded,
                onExpandedChange = { themeExpanded = it }
            ) {
                AppTheme.entries.forEach { theme ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(themeLabel(theme)) },
                        onClick = {
                            onThemeChange(theme)
                            themeExpanded = false
                        }
                    )
                }
            }

            SheetSectionLabel(stringResource(R.string.settings_language))
            var languageExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = languageLabel(settings.language),
                expanded = languageExpanded,
                onExpandedChange = { languageExpanded = it }
            ) {
                AppLanguage.entries.forEach { language ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(languageLabel(language)) },
                        onClick = {
                            onLanguageChange(language)
                            languageExpanded = false
                        }
                    )
                }
            }

            SheetSectionLabel(stringResource(R.string.settings_about))
            Text(
                text = stringResource(R.string.settings_about_body),
                color = colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Text(
                text = stringResource(R.string.settings_about_credit),
                color = colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun vibrationLabel(pattern: VibrationPattern): String = when (pattern) {
    VibrationPattern.OFF -> stringResource(R.string.vibration_off)
    VibrationPattern.SHORT -> stringResource(R.string.vibration_short)
    VibrationPattern.LONG -> stringResource(R.string.vibration_long)
    VibrationPattern.PULSE -> stringResource(R.string.vibration_pulse)
    VibrationPattern.DOUBLE_PULSE -> stringResource(R.string.vibration_double_pulse)
}

@Composable
private fun reminderLabel(minutes: Int): String = when (minutes) {
    0 -> stringResource(R.string.reminder_none)
    1440 -> stringResource(R.string.reminder_one_day)
    10080 -> stringResource(R.string.reminder_seven_days)
    else -> stringResource(R.string.reminder_one_day)
}

private fun extractPickedRingtone(intent: Intent?): Uri? {
    if (intent == null) return null
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
    }
}

@Composable
private fun themeLabel(theme: AppTheme): String = when (theme) {
    AppTheme.MIDNIGHT_BLUE -> stringResource(R.string.theme_midnight_blue)
    AppTheme.CLASSIC_MINIMALIST -> stringResource(R.string.theme_classic_minimalist)
    AppTheme.LIQUID_GLASS -> stringResource(R.string.theme_liquid_glass)
}

@Composable
private fun languageLabel(language: AppLanguage): String = when (language) {
    AppLanguage.ENGLISH -> stringResource(R.string.language_english)
    AppLanguage.SPANISH -> stringResource(R.string.language_spanish)
    AppLanguage.FRENCH -> stringResource(R.string.language_french)
    AppLanguage.GERMAN -> stringResource(R.string.language_german)
    AppLanguage.ITALIAN -> stringResource(R.string.language_italian)
    AppLanguage.ROMANIAN -> stringResource(R.string.language_romanian)
}

private fun formatBackupTimestamp(value: String): String = runCatching {
    java.time.LocalDateTime.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm"))
}.getOrDefault(value)
