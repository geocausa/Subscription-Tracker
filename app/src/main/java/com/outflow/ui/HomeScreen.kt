package com.outflow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outflow.R
import com.outflow.data.BillingPeriod
import com.outflow.data.Subscription
import java.util.Locale

private val ErrorTint = Color(0xFF2A1020)
private val ErrorText = Color(0xFFFF6B6B)
private val SuccessTint = Color(0xFF0D2A1A)
private val SuccessText = Color(0xFF4ADE80)
private val WarnTint = Color(0xFF2A1A00)
private val WarnText = Color(0xFFFB923C)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutflowApp(viewModel: SubscriptionViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val backupBusy by viewModel.backupBusy.collectAsState()
    val hasFullRecovery by viewModel.hasFullRecovery.collectAsState()
    val hasOlderRecovery by viewModel.hasOlderRecovery.collectAsState()
    val backupFileName = stringResource(R.string.file_name_backup)

    var detailTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val detailTarget = (uiState.subscriptions + uiState.pendingRenewals).firstOrNull { it.id == detailTargetId }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showReports by rememberSaveable { mutableStateOf(false) }

    HomeScreen(
        uiState = uiState,
        onAdd = { viewModel.openEditor(null) },
        onOpenDetails = { detailTargetId = it.id },
        onRenew = viewModel::renewSubscription,
        onDelete = viewModel::deleteSubscription,
        onDismissPending = { subscription -> viewModel.dismissPending(subscription.id) },
        onClearImportMessage = viewModel::clearImportMessage,
        onSearchChange = viewModel::updateSearchQuery,
        onOpenSettings = { showSettings = true },
        onOpenReports = { showReports = true }
    )

    viewModel.editorDraft?.let { draft ->
        AddEditSheet(
            draft = draft,
            onSave = { subscription ->
                if (subscription.id == 0L) {
                    viewModel.addSubscription(subscription)
                } else {
                    viewModel.updateSubscription(subscription)
                }
                viewModel.closeEditor()
            },
            onDelete = { subscription ->
                viewModel.deleteSubscription(subscription)
                viewModel.closeEditor()
            },
            onDismiss = viewModel::closeEditor
        )
    }

    if (showSettings) {
        SettingsSheet(
            settings = uiState.settings,
            backupFileName = backupFileName,
            hasPreImportBackup = uiState.hasPreImportBackup,
            hasFullRecovery = hasFullRecovery,
            hasOlderRecovery = hasOlderRecovery,
            hasCrashLog = uiState.hasCrashLog,
            onDismiss = { showSettings = false },
            onDefaultCurrencyChange = viewModel::updateDefaultCurrency,
            onDefaultReminderChange = viewModel::updateDefaultReminder,
            onDefaultReminderTimeChange = viewModel::updateDefaultReminderTime,
            onRingtoneChange = viewModel::updateRingtone,
            onVibrationPatternChange = viewModel::updateVibrationPattern,
            onThemeChange = viewModel::updateTheme,
            onLanguageChange = viewModel::updateLanguage,
            onBackupRemindersEnabledChange = viewModel::updateBackupRemindersEnabled,
            onShareCrashLog = { viewModel.shareLastCrashLog(context) },
            onClearCrashLogs = viewModel::clearCrashLogs,
            onRestorePreImportBackup = { showSettings = false; viewModel.restoreLastPreImportBackup() },
            onResetDatabase = { showSettings = false; viewModel.resetDatabase() },
            onExport = { uri -> showSettings = false; viewModel.exportCsvToUri(uri) },
            onImport = { uri -> showSettings = false; viewModel.importCsv(context, uri) },
            onFullExport = { uri -> showSettings = false; viewModel.exportFullBackup(uri) },
            onFullImport = { uri -> showSettings = false; viewModel.importFullBackup(uri) },
            onFullRecovery = { showSettings = false; viewModel.restoreFullRecovery() },
            onRescueExport = { uri -> showSettings = false; viewModel.exportRescueArchive(uri) },
            onOlderRecovery = { showSettings = false; viewModel.restoreOlderRecovery() }
        )
    }

    if (backupBusy) {
        AlertDialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = false, dismissOnClickOutside = false
            ),
            title = { Text(stringResource(R.string.full_backup_working)) },
            text = { androidx.compose.material3.CircularProgressIndicator() },
            confirmButton = {}
        )
    }

    detailTarget?.let { subscription ->
        SubscriptionDetailSheet(
            subscription = subscription,
            history = uiState.renewalHistory.filter { it.subscriptionId == subscription.id },
            onEdit = {
                detailTargetId = null
                viewModel.openEditor(subscription)
            },
            onDismiss = { detailTargetId = null }
        )
    }

    if (showReports) {
        ReportScreen(
            report = uiState.report,
            onDismiss = { showReports = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onAdd: () -> Unit,
    onOpenDetails: (Subscription) -> Unit,
    onRenew: (Subscription) -> Unit,
    onDelete: (Subscription) -> Unit,
    onDismissPending: (Subscription) -> Unit,
    onClearImportMessage: () -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReports: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    val totalCount = uiState.subscriptions.size + uiState.pendingRenewals.size
    var deleteTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val deleteTarget = (uiState.subscriptions + uiState.pendingRenewals).firstOrNull { it.id == deleteTargetId }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val isSearching = searchExpanded || uiState.searchQuery.isNotBlank()

    uiState.importMessage?.let { message ->
        LaunchedEffect(message) {
            kotlinx.coroutines.delay(7_000)
            onClearImportMessage()
        }
    }

    deleteTarget?.let { subscription ->
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            containerColor = colorScheme.surface,
            titleContentColor = colorScheme.onSurface,
            textContentColor = colorScheme.onSurfaceVariant,
            title = {
                Text(stringResource(R.string.dialog_delete_title), fontWeight = FontWeight.SemiBold)
            },
            text = { Text(stringResource(R.string.dialog_delete_message, subscription.name)) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(subscription)
                    deleteTargetId = null
                }) {
                    Text(stringResource(R.string.action_remove), color = ErrorText)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetId = null }) {
                    Text(stringResource(R.string.action_keep), color = colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = colorScheme.onSurface,
                    actionIconContentColor = colorScheme.onSurfaceVariant
                ),
                title = {
                    if (isSearching) {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearchChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text(stringResource(R.string.field_search_placeholder)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = themeSpec.panelFill,
                                unfocusedContainerColor = themeSpec.panelFill,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedTextColor = colorScheme.onSurface,
                                unfocusedTextColor = colorScheme.onSurface,
                                cursorColor = colorScheme.primary
                            ),
                            shape = RoundedCornerShape(14.dp)
                        )
                    } else {
                        Column {
                            Text(
                                stringResource(R.string.title_outflow),
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp,
                                letterSpacing = (-0.5).sp
                            )
                            Text(
                                stringResource(R.string.label_total_count, totalCount),
                                fontSize = 13.sp,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (isSearching) {
                                searchExpanded = false
                                onSearchChange("")
                            } else {
                                searchExpanded = true
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isSearching) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = if (isSearching) {
                                stringResource(R.string.action_close_search)
                            } else {
                                stringResource(R.string.action_search)
                            }
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.action_open_settings)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(themeSpec.heroBrush)
                    .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(18.dp))
                    .clickable(onClick = onAdd),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.action_add_subscription),
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(themeSpec.canvasBrush)
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                item {
                    Spacer(Modifier.height(12.dp))
                    SpendingDashboard(
                        totals = uiState.recurringTotals,
                        subCount = uiState.subscriptionCount,
                        themeSpec = themeSpec,
                        onClick = onOpenReports
                    )
                    if (uiState.hasInvalidRecords) {
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.legacy_data_warning), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(28.dp))

                    if (uiState.pendingRenewals.isNotEmpty()) {
                        SectionHeader(stringResource(R.string.label_pending_renewals), ErrorText)
                        Spacer(Modifier.height(8.dp))
                        uiState.pendingRenewals.forEach { subscription ->
                            PendingRenewalCard(
                                sub = subscription,
                                onRenew = { onRenew(subscription) },
                                onCancel = { deleteTargetId = subscription.id },
                                onSnooze = { onDismissPending(subscription) }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.height(20.dp))
                    }

                    SectionHeader(
                        stringResource(R.string.label_active_subscriptions),
                        colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(8.dp))
                }

                if (uiState.subscriptions.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 56.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (uiState.searchQuery.isBlank()) {
                                        stringResource(R.string.empty_subscriptions_title)
                                    } else {
                                        stringResource(R.string.empty_search_results)
                                    },
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(6.dp))
                                if (uiState.searchQuery.isBlank()) {
                                    Text(
                                        stringResource(R.string.empty_subscriptions_body),
                                        fontSize = 13.sp,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(uiState.subscriptions, key = { it.id }) { subscription ->
                        SubscriptionCard(subscription, onClick = { onOpenDetails(subscription) })
                        Spacer(Modifier.height(8.dp))
                    }
                }

                item { Spacer(Modifier.height(96.dp)) }
            }

            Text(
                stringResource(R.string.signature_footer),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                letterSpacing = 0.5.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 12.dp)
            )

            uiState.importMessage?.let { message ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 100.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(themeSpec.panelFill)
                        .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(24.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(message, color = colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
fun SectionHeader(text: String, color: Color) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        letterSpacing = 0.6.sp
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PendingRenewalCard(
    sub: Subscription,
    onRenew: () -> Unit,
    onCancel: () -> Unit,
    onSnooze: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(ErrorTint.copy(alpha = 0.96f), themeSpec.cardFill)
                )
            )
            .border(1.dp, themeSpec.cardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sub.icon, fontSize = 26.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(sub.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color.White)
                    Text(
                        if (sub.isTrial && !sub.trialEndsOn.isNullOrBlank()) {
                            "${localizedCategory(sub.category)} • ${stringResource(R.string.label_trial_chip)}"
                        } else {
                            localizedCategory(sub.category)
                        },
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.pending_question, sub.renewalDate),
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
                Text(currencyAmount(sub.currency, sub.price), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ErrorText)
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.primary)
                        .clickable(onClick = onRenew)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.action_confirm_renewal),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.surfaceVariant)
                        .clickable(onClick = onSnooze)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.action_snooze), fontSize = 12.sp, color = colorScheme.onSurface)
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.surfaceVariant)
                        .clickable(onClick = onCancel)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.action_cancel_sub), fontSize = 12.sp, color = ErrorText)
                }
            }
        }
    }
}

@Composable
fun SpendingDashboard(
    totals: List<com.outflow.data.RecurringTotal>,
    subCount: Int,
    themeSpec: OutflowThemeSpec,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(themeSpec.heroBrush)
            .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(22.dp)
    ) {
        Column {
            Text(
                stringResource(R.string.dashboard_monthly_spending),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = themeSpec.heroMutedTextColor
            )
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.dashboard_tap_for_reports),
                fontSize = 11.sp,
                color = themeSpec.heroMutedTextColor
            )
            Spacer(Modifier.height(6.dp))
            totals.forEach { total ->
                Text(
                    currencyAmount(total.currency, total.monthly),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = themeSpec.heroTextColor
                )
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = themeSpec.heroDividerColor, thickness = 1.dp)
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.dashboard_yearly), fontSize = 10.sp, color = themeSpec.heroMutedTextColor)
                    totals.forEach { total ->
                        Text(currencyAmount(total.currency, total.yearly), fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold, color = themeSpec.heroTextColor)
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(36.dp)
                        .background(themeSpec.heroDividerColor)
                        .align(Alignment.CenterVertically)
                )
                Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(stringResource(R.string.dashboard_total), fontSize = 10.sp, color = themeSpec.heroMutedTextColor)
                    Text(subCount.toString(), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = themeSpec.heroTextColor)
                }
            }
        }
    }
}

@Composable
fun SubscriptionCard(sub: Subscription, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(themeSpec.cardFill)
            .border(1.dp, themeSpec.cardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(parseHexColor(sub.colorHex).copy(alpha = 0.18f))
                    .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(sub.icon, fontSize = 22.sp)
            }
            Column(Modifier.weight(1f)) {
                Text(sub.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = colorScheme.onSurface)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (sub.isTrial && !sub.trialEndsOn.isNullOrBlank()) {
                        "${localizedCategory(sub.category)} • ${stringResource(R.string.label_trial_chip)}"
                    } else {
                        localizedCategory(sub.category)
                    },
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sub.daysUntilRenewal == Long.MIN_VALUE) Text("—") else RenewalBadge(sub.daysUntilRenewal)
                    Text(sub.renewalDate, fontSize = 11.sp, color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    if (sub.isTrial && !sub.trialEndsOn.isNullOrBlank()) {
                        TrialBadge(sub.trialEndsOn)
                    }
                    if (sub.reminderMinutes > 0) {
                        ReminderBadge(sub.reminderMinutes)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(currencyAmount(sub.currency, sub.price), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = colorScheme.onSurface)
                Text(
                    if (sub.period == BillingPeriod.YEARLY) stringResource(R.string.period_year_suffix) else stringResource(R.string.period_month_suffix),
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
    }
}

@Composable
fun RenewalBadge(days: Long) {
    val (text, background, foreground) = when {
        days < 0 -> Triple(stringResource(R.string.badge_expired), ErrorTint, ErrorText)
        days == 0L -> Triple(stringResource(R.string.badge_today), WarnTint, WarnText)
        days <= 7 -> Triple(stringResource(R.string.badge_in_days, days), WarnTint, WarnText)
        else -> Triple(stringResource(R.string.badge_active), SuccessTint, SuccessText)
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = foreground)
    }
}

@Composable
fun ReminderBadge(minutes: Int) {
    val themeSpec = outflowThemeSpec()
    val labelRes = when (minutes) {
        1440 -> R.string.reminder_one_day_short
        10080 -> R.string.reminder_seven_days_short
        else -> return
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(themeSpec.chipFill)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(9.dp), tint = themeSpec.chipText)
            Text(
                stringResource(labelRes),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = themeSpec.chipText
            )
        }
    }
}

@Composable
fun TrialBadge(trialEndsOn: String?) {
    if (trialEndsOn.isNullOrBlank()) return
    val themeSpec = outflowThemeSpec()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(themeSpec.badgeFill)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = stringResource(R.string.label_trial_ends_on, trialEndsOn),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = themeSpec.badgeText
        )
    }
}

fun currencyAmount(currency: String, amount: Double, decimals: Int = 2): String =
    if (!amount.isFinite()) "$currency —" else currency + (if (decimals == 0) "%.0f" else "%.2f").format(amount)

fun parseHexColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: Exception) {
    Color(0xFF4F7BE8)
}
