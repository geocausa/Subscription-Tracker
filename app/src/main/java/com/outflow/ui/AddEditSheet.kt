package com.outflow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.outflow.R
import com.outflow.data.AppSettings
import com.outflow.data.BillingPeriod
import com.outflow.data.Category
import com.outflow.data.PresetDefinition
import com.outflow.data.Subscription
import com.outflow.data.SubscriptionNormalization
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import com.outflow.data.SubscriptionValidation
import java.util.Locale

private val ReminderOptions = listOf(
    0 to R.string.reminder_none,
    1440 to R.string.reminder_one_day,
    10080 to R.string.reminder_seven_days
)

fun defaultRenewalDate(period: BillingPeriod): String = when (period) {
    BillingPeriod.MONTHLY -> LocalDate.now().plusMonths(1).toString()
    BillingPeriod.YEARLY -> LocalDate.now().plusYears(1).toString()
}

/** Activity ViewModel-owned draft: survives rotation and fold/unfold without a large saved-state Bundle. */
internal class SubscriptionDraft(val existing: Subscription?, settings: AppSettings) {
    private val initialPreset = SubscriptionNormalization.presets.firstOrNull { it.id == existing?.presetId }
    val presetId = mutableStateOf(initialPreset?.id)
    val customName = mutableStateOf(if (existing != null && initialPreset == null) existing.name else "")
    val notes = mutableStateOf(existing?.notes.orEmpty())
    val priceText = mutableStateOf(existing?.price?.toString() ?: "")
    val period = mutableStateOf(existing?.period ?: BillingPeriod.MONTHLY)
    val renewalDate = mutableStateOf(existing?.renewalDate ?: defaultRenewalDate(period.value))
    val reminderMinutes = mutableIntStateOf(existing?.reminderMinutes ?: settings.defaultReminderMinutes)
    val reminderHour = mutableIntStateOf(existing?.reminderHour ?: settings.defaultReminderHour)
    val reminderMinute = mutableIntStateOf(existing?.reminderMinute ?: settings.defaultReminderMinute)
    val useVibration = mutableStateOf(existing?.useVibration ?: true)
    val useSound = mutableStateOf(existing?.useSound ?: true)
    val currency = mutableStateOf(existing?.currency ?: settings.defaultCurrency)
    val isTrial = mutableStateOf(existing?.isTrial ?: false)
    val trialEndsOn = mutableStateOf(existing?.trialEndsOn ?: LocalDate.now().plusDays(7).toString())
    val category = mutableStateOf(existing?.category?.let(Category::fromStorage)
        ?: initialPreset?.defaultCategory ?: Category.OTHER)
    val userPickedDate = mutableStateOf(existing != null)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AddEditSheet(
    draft: SubscriptionDraft,
    onSave: (Subscription) -> Unit,
    onDelete: ((Subscription) -> Unit)?,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    val categories = categoryOptions()
    val presets = presetServices()
    val existing = draft.existing
    var selectedPresetId by draft.presetId
    val selectedPreset = presetForId(selectedPresetId, presets)
    var customName by draft.customName
    var notes by draft.notes
    var priceText by draft.priceText
    var period by draft.period
    var renewalDate by draft.renewalDate
    var reminderMinutes by draft.reminderMinutes
    var reminderHour by draft.reminderHour
    var reminderMinute by draft.reminderMinute
    var useVibration by draft.useVibration
    var useSound by draft.useSound
    var currency by draft.currency
    var isTrial by draft.isTrial
    var trialEndsOn by draft.trialEndsOn
    var category by draft.category
    var userPickedDate by draft.userPickedDate
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTrialDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }


    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = runCatching { LocalDate.parse(renewalDate) }.getOrDefault(LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let {
                        renewalDate = Instant.ofEpochMilli(it)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                            .toString()
                        userPickedDate = true
                    }
                    showDatePicker = false
                }) {
                    Text(stringResource(R.string.dialog_ok), color = colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
                }
            },
            colors = DatePickerDefaults.colors(containerColor = colorScheme.surface)
        ) {
            DatePicker(
                state = datePickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = colorScheme.surface,
                    titleContentColor = colorScheme.onSurface,
                    headlineContentColor = colorScheme.onSurface,
                    navigationContentColor = colorScheme.onSurface,
                    yearContentColor = colorScheme.onSurface,
                    currentYearContentColor = colorScheme.primary,
                    selectedYearContainerColor = colorScheme.primary,
                    selectedYearContentColor = Color.White,
                    weekdayContentColor = colorScheme.onSurfaceVariant,
                    subheadContentColor = colorScheme.onSurfaceVariant,
                    dayContentColor = colorScheme.onSurface,
                    disabledDayContentColor = colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    selectedDayContainerColor = colorScheme.primary,
                    selectedDayContentColor = Color.White,
                    todayContentColor = colorScheme.primary,
                    todayDateBorderColor = colorScheme.primary,
                    dividerColor = colorScheme.outlineVariant
                )
            )
        }
    }

    if (showTrialDatePicker) {
        val trialDatePickerState = rememberDatePickerState(
            initialSelectedDateMillis = runCatching { LocalDate.parse(trialEndsOn) }.getOrDefault(LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showTrialDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    trialDatePickerState.selectedDateMillis?.let {
                        trialEndsOn = Instant.ofEpochMilli(it)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                            .toString()
                    }
                    showTrialDatePicker = false
                }) {
                    Text(stringResource(R.string.dialog_ok), color = colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTrialDatePicker = false }) {
                    Text(stringResource(R.string.dialog_cancel), color = colorScheme.onSurfaceVariant)
                }
            },
            colors = DatePickerDefaults.colors(containerColor = colorScheme.surface)
        ) {
            DatePicker(
                state = trialDatePickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = colorScheme.surface,
                    titleContentColor = colorScheme.onSurface,
                    headlineContentColor = colorScheme.onSurface,
                    navigationContentColor = colorScheme.onSurface,
                    yearContentColor = colorScheme.onSurface,
                    currentYearContentColor = colorScheme.primary,
                    selectedYearContainerColor = colorScheme.primary,
                    selectedYearContentColor = Color.White,
                    weekdayContentColor = colorScheme.onSurfaceVariant,
                    subheadContentColor = colorScheme.onSurfaceVariant,
                    dayContentColor = colorScheme.onSurface,
                    disabledDayContentColor = colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    selectedDayContainerColor = colorScheme.primary,
                    selectedDayContentColor = Color.White,
                    todayContentColor = colorScheme.primary,
                    todayDateBorderColor = colorScheme.primary,
                    dividerColor = colorScheme.outlineVariant
                )
            )
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = reminderHour,
            initialMinute = reminderMinute
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            containerColor = colorScheme.surface,
            title = {},
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(onClick = {
                    reminderHour = timePickerState.hour
                    reminderMinute = timePickerState.minute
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
                text = if (existing == null) stringResource(R.string.sheet_add_title) else stringResource(R.string.sheet_edit_title),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )

            SheetSectionLabel(stringResource(R.string.sheet_service))
            var presetExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = selectedPreset?.displayName ?: if (customName.isEmpty()) stringResource(R.string.field_choose_or_type_custom) else customName,
                expanded = presetExpanded,
                onExpandedChange = { presetExpanded = it }
            ) {
                presets.forEach { preset ->
                    DropdownMenuItem(
                        colors = MenuDefaults.itemColors(textColor = colorScheme.onSurface),
                        text = { Text("${preset.icon}  ${preset.displayName}") },
                        onClick = {
                            selectedPresetId = preset.id
                            priceText = preset.defaultPrice.toString()
                            period = preset.defaultPeriod
                            if (existing == null && !userPickedDate) renewalDate = defaultRenewalDate(period)
                            category = preset.defaultCategory
                            presetExpanded = false
                        }
                    )
                }
                DropdownMenuItem(
                    colors = MenuDefaults.itemColors(textColor = colorScheme.onSurfaceVariant),
                    text = { Text(stringResource(R.string.field_custom_option)) },
                    onClick = {
                        selectedPresetId = null
                        customName = ""
                        presetExpanded = false
                    }
                )
            }

            if (selectedPreset == null) {
                DarkTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = stringResource(R.string.field_name)
                )
            }

            SheetSectionLabel(stringResource(R.string.sheet_category))
            var categoryExpanded by remember { mutableStateOf(false) }
            DarkDropdownField(
                value = localizedCategory(category.storageValue),
                expanded = categoryExpanded,
                onExpandedChange = { categoryExpanded = it }
            ) {
                categories.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(localizedCategory(option.storageValue)) },
                        onClick = {
                            category = option
                            categoryExpanded = false
                        }
                    )
                }
            }

            SheetSectionLabel(stringResource(R.string.sheet_price_billing))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                var currencyExpanded by remember { mutableStateOf(false) }
                var periodExpanded by remember { mutableStateOf(false) }
                val currencyField: @Composable () -> Unit = {
                    DarkDropdownField(
                        value = currency,
                        expanded = currencyExpanded,
                        onExpandedChange = { currencyExpanded = it }
                    ) {
                        currencyOptions().forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    currency = option
                                    currencyExpanded = false
                                }
                            )
                        }
                    }
                }
                val amountField: @Composable () -> Unit = {
                    DarkTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = stringResource(R.string.field_amount),
                        keyboardType = KeyboardType.Decimal
                    )
                }
                val periodField: @Composable () -> Unit = {
                    DarkDropdownField(
                        value = if (period == BillingPeriod.MONTHLY) stringResource(R.string.period_monthly) else stringResource(R.string.period_yearly),
                        expanded = periodExpanded,
                        onExpandedChange = { periodExpanded = it }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.period_monthly)) },
                            onClick = {
                                if (period != BillingPeriod.MONTHLY && existing == null && !userPickedDate) renewalDate = defaultRenewalDate(BillingPeriod.MONTHLY)
                                period = BillingPeriod.MONTHLY
                                periodExpanded = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.period_yearly)) },
                            onClick = {
                                if (period != BillingPeriod.YEARLY && existing == null && !userPickedDate) renewalDate = defaultRenewalDate(BillingPeriod.YEARLY)
                                period = BillingPeriod.YEARLY
                                periodExpanded = false
                            }
                        )
                    }
                }
                if (maxWidth < 340.dp || LocalDensity.current.fontScale >= 1.5f) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        currencyField()
                        amountField()
                        periodField()
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(84.dp)) { currencyField() }
                        Box(Modifier.weight(1f)) { amountField() }
                        Box(Modifier.weight(1f)) { periodField() }
                    }
                }
            }

            SheetSectionLabel(stringResource(R.string.sheet_renewal_date))
            DarkTappableField(
                value = renewalDate,
                trailingIcon = {
                    Icon(
                        Icons.Default.CalendarToday,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = { showDatePicker = true }
            )

            SheetSectionLabel(stringResource(R.string.sheet_reminder))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReminderOptions.forEach { (minutes, labelRes) ->
                    DarkChip(
                        label = stringResource(labelRes),
                        selected = reminderMinutes == minutes,
                        onClick = { reminderMinutes = minutes }
                    )
                }
            }

            if (reminderMinutes > 0) {
                DarkTappableField(
                    value = "%02d:%02d".format(reminderHour, reminderMinute),
                    trailingIcon = {
                        Icon(
                            Icons.Default.Schedule,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = { showTimePicker = true }
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkToggleRow(
                        label = stringResource(R.string.toggle_vibration),
                        checked = useVibration,
                        onCheckedChange = { useVibration = it }
                    )
                    DarkToggleRow(
                        label = stringResource(R.string.toggle_sound),
                        checked = useSound,
                        onCheckedChange = { useSound = it }
                    )
                }
            }

            SheetSectionLabel(stringResource(R.string.sheet_trial))
            DarkToggleRow(
                label = stringResource(R.string.sheet_trial_toggle),
                checked = isTrial,
                onCheckedChange = { isTrial = it }
            )
            if (isTrial) {
                DarkTappableField(
                    value = trialEndsOn,
                    trailingIcon = {
                        Icon(
                            Icons.Default.CalendarToday,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    onClick = { showTrialDatePicker = true }
                )
            }

            SheetSectionLabel(stringResource(R.string.field_notes_optional))
            DarkTextField(
                value = notes,
                onValueChange = { notes = it },
                label = stringResource(R.string.field_notes_hint),
                singleLine = false
            )

            val nameValid = selectedPreset != null || SubscriptionValidation.validName(customName.trim())
            val priceValid = priceText.toDoubleOrNull()?.let(SubscriptionValidation::validMoney) == true &&
                runCatching { SubscriptionValidation.date(renewalDate); if (isTrial) SubscriptionValidation.date(trialEndsOn) }.isSuccess

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (nameValid && priceValid) themeSpec.heroBrush else Brush.verticalGradient(listOf(colorScheme.surfaceVariant, colorScheme.surfaceVariant)))
                    .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(16.dp))
                    .clickable(enabled = nameValid && priceValid) {
                        val preset = selectedPreset
                        val derivedBillingDay = deriveBillingDayForSave(
                            existing = existing,
                            renewalDate = renewalDate,
                            period = period
                        )
                        onSave(
                            Subscription(
                                id = existing?.id ?: 0L,
                                name = preset?.canonicalName ?: customName.trim(),
                                icon = preset?.icon ?: existing?.takeIf { it.presetId == null }?.icon ?: "⭐",
                                colorHex = preset?.colorHex ?: existing?.takeIf { it.presetId == null }?.colorHex ?: "#4F7BE8",
                                price = priceText.toDoubleOrNull() ?: 0.0,
                                period = period,
                                renewalDate = renewalDate,
                                currency = currency,
                                reminderMinutes = reminderMinutes,
                                reminderHour = reminderHour,
                                reminderMinute = reminderMinute,
                                useVibration = useVibration,
                                useSound = useSound,
                                category = category.storageValue,
                                isTrial = isTrial,
                                trialEndsOn = if (isTrial) trialEndsOn else null,
                                isPaidByOthers = existing?.isPaidByOthers ?: false,
                                presetId = preset?.id,
                                billingDay = derivedBillingDay,
                                notes = notes.takeUnless { it.isBlank() }
                            )
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = if (nameValid && priceValid) Color.White else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (existing == null) stringResource(R.string.action_save_add) else stringResource(R.string.action_save_edit),
                        color = if (nameValid && priceValid) Color.White else colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (existing != null && onDelete != null) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.action_remove_subscription),
                        color = Color.Red,
                        modifier = Modifier
                            .clickable { onDelete(existing) }
                            .padding(vertical = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun SheetSectionLabel(text: String) {
    val colorScheme = MaterialTheme.colorScheme
    Text(
        text = text.uppercase(Locale.getDefault()),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        letterSpacing = 0.5.sp
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DarkDropdownField(
    value: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpandedChange) {
        Box(
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(themeSpec.panelFill)
                .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(value, color = colorScheme.onSurface, fontWeight = FontWeight.Medium)
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.background(colorScheme.surface),
            content = content
        )
    }
}

@Composable
fun DarkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = colorScheme.onSurfaceVariant) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        maxLines = if (singleLine) 1 else 6,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = themeSpec.panelFill,
            unfocusedContainerColor = themeSpec.panelFill,
            focusedBorderColor = colorScheme.primary,
            unfocusedBorderColor = themeSpec.panelBorder,
            focusedTextColor = colorScheme.onSurface,
            unfocusedTextColor = colorScheme.onSurface,
            cursorColor = colorScheme.primary
        )
    )
}

@Composable
fun DarkTappableField(
    value: String,
    trailingIcon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(themeSpec.panelFill)
            .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(value, color = colorScheme.onSurface, fontWeight = FontWeight.Medium)
            trailingIcon()
        }
    }
}

@Composable
fun DarkChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) themeSpec.heroBrush else Brush.verticalGradient(listOf(themeSpec.chipFill, themeSpec.chipFill)))
            .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(20.dp))
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            leadingIcon?.invoke()
            Text(
                label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (selected) themeSpec.heroTextColor else colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun DarkToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val themeSpec = outflowThemeSpec()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.heightIn(min = 48.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (checked) themeSpec.heroBrush else Brush.verticalGradient(listOf(themeSpec.chipFill, themeSpec.chipFill)))
                .border(1.dp, themeSpec.panelBorder, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Text(label, color = colorScheme.onSurface, fontWeight = FontWeight.Medium)
    }
}

data class PresetService(
    val definition: PresetDefinition,
    val displayName: String,
){
    val id: String get() = definition.id
    val canonicalName: String get() = definition.canonicalName
    val icon: String get() = definition.icon
    val colorHex: String get() = definition.colorHex
    val defaultPrice: Double get() = definition.defaultPrice
    val defaultPeriod: BillingPeriod get() = definition.defaultPeriod
    val defaultCategory: Category get() = definition.defaultCategory
}

@Composable
private fun presetServices(): List<PresetService> =
    SubscriptionNormalization.presets.map { definition ->
        PresetService(
            definition = definition,
            displayName = stringResource(presetDisplayNameRes(definition.id))
        )
    }

private fun presetDisplayNameRes(id: String): Int = when (id) {
    "netflix" -> R.string.preset_netflix
    "spotify" -> R.string.preset_spotify
    "amazon_prime" -> R.string.preset_amazon_prime
    "disney_plus" -> R.string.preset_disney_plus
    "youtube_premium" -> R.string.preset_youtube_premium
    "apple_tv" -> R.string.preset_apple_tv
    "icloud" -> R.string.preset_icloud
    "gym" -> R.string.preset_gym
    "microsoft_365" -> R.string.preset_microsoft_365
    "playstation_plus" -> R.string.preset_playstation_plus
    "xbox_game_pass" -> R.string.preset_xbox_game_pass
    "chatgpt_plus" -> R.string.preset_chatgpt_plus
    else -> error("Unknown preset id '$id'")
}

@Composable
fun categoryOptions(): List<Category> = Category.entries.toList()

fun currencyOptions(): List<String> = listOf("£", "$", "€", "RON", "₹", "₨", "¥", "元", "₩", "د.إ", "C$")

private fun presetForId(id: String?, presets: List<PresetService>): PresetService? =
    presets.firstOrNull { it.id == id }

private fun deriveBillingDayForSave(
    existing: Subscription?,
    renewalDate: String,
    period: BillingPeriod
): Int {
    if (
        existing?.billingDay != null &&
        existing.renewalDate == renewalDate &&
        existing.period == period
    ) {
        return existing.billingDay
    }

    return Subscription.billingDayFromDate(renewalDate)
}
