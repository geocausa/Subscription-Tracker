package com.outflow.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.outflow.R
import com.outflow.data.AppLanguage
import com.outflow.data.AppSettings
import com.outflow.data.AppTheme
import com.outflow.data.Category
import com.outflow.data.CsvManager
import com.outflow.data.FullBackup
import com.outflow.data.FullBackupStore
import com.outflow.data.OutflowDatabase
import com.outflow.data.PreferenceManager
import com.outflow.data.RenewalHistory
import com.outflow.data.Subscription
import com.outflow.data.SubscriptionRepository
import com.outflow.data.VibrationPattern
import com.outflow.notifications.NotificationHelper
import com.outflow.util.CrashHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

data class ReportMonth(
    val label: String,
    val amount: Double
)

data class CategorySpend(
    val category: String,
    val monthlyTotal: Double
)

data class SubscriptionLifetimeSpend(
    val subscriptionId: Long,
    val name: String,
    val icon: String,
    val currency: String,
    val totalPaid: Double
)

data class ReportUiState(
    val currentMonthLabel: String = "",
    val currentMonthTotal: Double = 0.0,
    val lastMonthLabel: String = "",
    val lastMonthTotal: Double = 0.0,
    val monthlyTrend: List<ReportMonth> = emptyList(),
    val categoryBreakdown: List<CategorySpend> = emptyList(),
    val lifetimeSpend: List<SubscriptionLifetimeSpend> = emptyList(),
    // Dominant currency across all subscriptions — report screen uses this instead of hardcoded £
    val dominantCurrency: String = "£"
)

data class HomeUiState(
    val subscriptions: List<Subscription> = emptyList(),
    val monthlyTotal: Double = 0.0,
    val yearlyTotal: Double = 0.0,
    val pendingRenewals: List<Subscription> = emptyList(),
    val importMessage: String? = null,
    val searchQuery: String = "",
    val settings: AppSettings = AppSettings(),
    val renewalHistory: List<RenewalHistory> = emptyList(),
    val report: ReportUiState = ReportUiState(),
    val hasPreImportBackup: Boolean = false,
    // True when a crash log from a previous session exists on disk
    val hasCrashLog: Boolean = false
)

private data class VisibleInputs(
    val subscriptions: List<Subscription>,
    val dismissedIds: Set<Long>,
    val notifiedIds: Set<Long>,
    val importMessage: String?,
    val searchQuery: String
)

class SubscriptionViewModel(app: Application) : AndroidViewModel(app) {
    private val database: OutflowDatabase by lazy { OutflowDatabase.getInstance(app) }
    private val repository: SubscriptionRepository by lazy {
        SubscriptionRepository(
            database.subscriptionDao(),
            database.renewalHistoryDao()
        )
    }
    private val preferences = PreferenceManager(app)
    private val fullBackupStore by lazy { FullBackupStore(app, database, preferences) }
    private val mutationLock = Mutex()
    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy
    private val _hasFullRecovery = MutableStateFlow(java.io.File(app.filesDir, "pre_restore_full.json").exists())
    val hasFullRecovery: StateFlow<Boolean> = _hasFullRecovery


    private val dismissedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val notifiedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val importMessage = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val settings = MutableStateFlow(preferences.getSettings())
    private val historySnapshot = MutableStateFlow<List<RenewalHistory>>(emptyList())
    private val crashLogPresent = MutableStateFlow(CrashHandler.lastCrashLog(app) != null)

    // Precomputed (language -> storageKey -> localized label) lookup, built once at
    // construction. 6 languages × 9 categories = 54 strings, negligible memory.
    //
    // Previously this was a lazily-populated HashMap inside the combine() block,
    // which (a) relied on combine being single-threaded (not strictly guaranteed)
    // and (b) rebuilt a localized Configuration on every cache miss. Precomputing
    // once removes both concerns and makes the flow pipeline read-only against this
    // data, which means zero concurrency risk regardless of dispatcher behaviour.
    private val categoryLabelsByLanguage: Map<AppLanguage, Map<String, String>> =
        buildCategoryLabelsByLanguage(app)

    private val visibleInputs = combine(
        repository.allSubscriptions,
        dismissedIds,
        notifiedIds,
        importMessage,
        searchQuery
    ) { subscriptions, dismissed, notified, message, query ->
        VisibleInputs(
            subscriptions = subscriptions,
            dismissedIds = dismissed,
            notifiedIds = notified,
            importMessage = message,
            searchQuery = query
        )
    }

    // Snapshot of renewal history flows combined with the manual override snapshot.
    // If a write-triggered refresh happened, we prefer that snapshot; otherwise we use the DB flow.
    private val effectiveHistoryState = combine(
        repository.allRenewalHistory,
        historySnapshot
    ) { dbHistory, manualHistory ->
        if (manualHistory.isNotEmpty()) manualHistory else dbHistory
    }

    val uiState: StateFlow<HomeUiState> = combine(
        visibleInputs,
        settings,
        effectiveHistoryState,
        crashLogPresent
    ) { inputs, appSettings, effectiveHistory, hasCrash ->
        val today = LocalDate.now()
        val categoryLabels = categoryLabelsByLanguage[appSettings.language] ?: emptyMap()
        val pending = inputs.subscriptions.filter { subscription ->
            if (subscription.id in inputs.dismissedIds) return@filter false
            val renewal = LocalDate.parse(subscription.renewalDate)
            ChronoUnit.DAYS.between(today, renewal) <= 0 || subscription.id in inputs.notifiedIds
        }
        val activeSubscriptions = inputs.subscriptions.filterNot { it in pending }
        val visiblePending = pending
            .filter { it.matchesSearch(inputs.searchQuery, categoryLabels) }
            .sortedBy { it.renewalDate }
        val visibleActive = activeSubscriptions
            .filter { it.matchesSearch(inputs.searchQuery, categoryLabels) }
            .sortedBy { it.renewalDate }
        val visibleAll = visibleActive + visiblePending
        val dominantVisibleCurrency = dominantCurrency(
            subscriptions = visibleAll,
            fallbackCurrency = appSettings.defaultCurrency
        )
        val visibleTotals = visibleAll.filter { it.currency == dominantVisibleCurrency }

        HomeUiState(
            subscriptions = visibleActive,
            monthlyTotal = visibleTotals.sumOf { it.monthlyPrice },
            yearlyTotal = visibleTotals.sumOf { it.yearlyPrice },
            pendingRenewals = visiblePending,
            importMessage = inputs.importMessage,
            searchQuery = inputs.searchQuery,
            settings = appSettings,
            renewalHistory = effectiveHistory,
            report = buildReport(inputs.subscriptions, effectiveHistory, appSettings.defaultCurrency),
            hasPreImportBackup = CsvManager.hasPreImportBackup(app),
            hasCrashLog = hasCrash
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun markNotified(subscriptionId: Long) {
        notifiedIds.value = notifiedIds.value + subscriptionId
    }

    fun dismissPending(subscriptionId: Long) {
        dismissedIds.value = dismissedIds.value + subscriptionId
        notifiedIds.value = notifiedIds.value - subscriptionId
    }

    fun renewSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            repository.addRenewalHistory(
                RenewalHistory(
                    subscriptionId = subscription.id,
                    confirmedOn = LocalDate.now().toString(),
                    amountPaid = subscription.price,
                    currency = subscription.currency,
                    period = subscription.period
                )
            )
            historySnapshot.value = repository.allRenewalHistory.first()
            val updated = subscription.copy(
                renewalDate = subscription.nextRenewalAfter(subscription.renewalDate),
                isTrial = false,
                trialEndsOn = null
            )
            repository.update(updated)
            notifiedIds.value = notifiedIds.value - updated.id
            NotificationHelper.cancelReminder(getApplication(), updated.id)
            NotificationHelper.cancelTrialReminder(getApplication(), updated.id)
            NotificationHelper.scheduleReminder(getApplication(), updated)
        }
    }

    fun addSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            val id = repository.insert(subscription)
            NotificationHelper.scheduleReminder(getApplication(), subscription.copy(id = id))
        }
    }

    fun updateSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            repository.update(subscription)
            NotificationHelper.cancelReminder(getApplication(), subscription.id)
            NotificationHelper.cancelTrialReminder(getApplication(), subscription.id)
            NotificationHelper.scheduleReminder(getApplication(), subscription)
        }
    }

    fun deleteSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            notifiedIds.value = notifiedIds.value - subscription.id
            repository.deleteRenewalHistoryForSubscription(subscription.id)
            historySnapshot.value = repository.allRenewalHistory.first()
            repository.delete(subscription)
            NotificationHelper.cancelReminder(getApplication(), subscription.id)
            NotificationHelper.cancelTrialReminder(getApplication(), subscription.id)
        }
    }

    fun exportCsvToUri(context: Context, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        mutationLock.withLock {
            val subscriptions = repository.allSubscriptions.first()
            CsvManager.exportToUri(context, subscriptions, uri)
            val backupAt = LocalDateTime.now().toString()
            preferences.setLastBackupAt(backupAt)
            withContext(Dispatchers.Main) {
                settings.value = settings.value.copy(lastBackupAt = backupAt)
            }
        }
    }

    fun importCsv(context: Context, uri: Uri) = launchBackupOperation {
        importCsvInternal(context.applicationContext, uri)
    }

    fun restoreLastPreImportBackup() = launchBackupOperation { context ->
        CsvManager.preImportBackupUri(context)?.let { uri -> importCsvInternal(context, uri) }
    }

    fun exportFullBackup(uri: Uri) = launchBackupOperation { context ->
        val timestamp = LocalDateTime.now().toString()
        val snapshot = fullBackupStore.snapshot()
        fullBackupStore.write(uri, snapshot.copy(settings = snapshot.settings.copy(lastBackupAt = timestamp)))
        preferences.setLastBackupAt(timestamp)
        settings.value = preferences.getSettings()
        publishImportMessage(context.getString(R.string.full_backup_saved))
    }

    fun importFullBackup(uri: Uri) = launchBackupOperation { context ->
        restoreFull(context, fullBackupStore.read(uri))
    }

    fun restoreFullRecovery() = launchBackupOperation { context ->
        restoreFull(context, fullBackupStore.readRecovery())
    }

    private fun launchBackupOperation(block: suspend (Context) -> Unit) {
        if (_backupBusy.value) return
        _backupBusy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            try {
                mutationLock.withLock { block(context) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Full backup operation failed", error)
                publishImportMessage(context.getString(R.string.full_backup_failed))
            } finally {
                _hasFullRecovery.value = fullBackupStore.hasRecovery()
                _backupBusy.value = false
            }
        }
    }

    private suspend fun restoreFull(context: Context, backup: FullBackup) {
        val previous = fullBackupStore.restore(backup)
        _hasFullRecovery.value = true
        historySnapshot.value = emptyList()
        dismissedIds.value = emptySet()
        notifiedIds.value = emptySet()
        settings.value = preferences.getSettings()
        // Database/settings are already committed. Notification errors must not be reported
        // as a failed data restore or obscure that the restore succeeded.
        var remindersOk = true
        fun reconcile(action: () -> Unit) {
            try { action() } catch (error: Exception) {
                remindersOk = false
                Log.w(TAG, "Reminder reconciliation after restore failed", error)
            }
        }
        previous.subscriptions.forEach {
            reconcile { NotificationHelper.cancelReminder(context, it.id) }
            reconcile { NotificationHelper.cancelTrialReminder(context, it.id) }
        }
        reconcile { NotificationHelper.createChannel(context) }
        reconcile { NotificationHelper.applyBackupReminderPreference(context) }
        backup.subscriptions.forEach { reconcile { NotificationHelper.scheduleReminder(context, it) } }
        publishImportMessage(context.getString(
            if (remindersOk) R.string.full_backup_restored else R.string.full_backup_restored_reminder_warning,
            backup.subscriptions.size, backup.history.size
        ))
    }

    fun clearImportMessage() {
        importMessage.value = null
    }

    fun updateSearchQuery(value: String) {
        searchQuery.value = value
    }

    fun updateDefaultCurrency(value: String) {
        preferences.setDefaultCurrency(value)
        settings.value = settings.value.copy(defaultCurrency = value)
    }

    fun updateDefaultReminder(value: Int) {
        preferences.setDefaultReminder(value)
        settings.value = settings.value.copy(defaultReminderMinutes = value)
    }

    fun updateDefaultReminderTime(hour: Int, minute: Int) {
        preferences.setDefaultReminderTime(hour, minute)
        settings.value = settings.value.copy(
            defaultReminderHour = hour,
            defaultReminderMinute = minute
        )
    }

    fun updateRingtone(uri: String?) {
        preferences.setRingtoneUri(uri)
        settings.value = settings.value.copy(ringtoneUri = uri)
        NotificationHelper.createChannel(getApplication())
    }

    fun updateVibrationPattern(pattern: VibrationPattern) {
        preferences.setVibrationPattern(pattern)
        settings.value = settings.value.copy(vibrationPattern = pattern)
        NotificationHelper.createChannel(getApplication())
    }

    fun updateTheme(theme: AppTheme) {
        preferences.setTheme(theme)
        settings.value = settings.value.copy(appTheme = theme)
    }

    fun updateLanguage(language: AppLanguage) {
        preferences.setLanguage(language)
        settings.value = settings.value.copy(language = language)
    }

    fun completeOnboarding() {
        preferences.setOnboardingCompleted(true)
        settings.value = settings.value.copy(onboardingCompleted = true)
    }

    /**
     * Phase 6 — user toggle for weekly backup reminders.
     * Off by default; persists across launches; schedules / cancels the periodic work immediately.
     */
    fun updateBackupRemindersEnabled(enabled: Boolean) {
        preferences.setBackupRemindersEnabled(enabled)
        settings.value = settings.value.copy(backupRemindersEnabled = enabled)
        if (enabled) {
            NotificationHelper.scheduleBackupReminder(getApplication())
        } else {
            NotificationHelper.cancelBackupReminder(getApplication())
        }
    }

    /** Shares the most recent crash log via the system share sheet. No-op if none exists. */
    fun shareLastCrashLog(context: Context) {
        CrashHandler.shareLastCrashLog(context)
    }

    /** Deletes all stored crash logs and refreshes the UI flag. */
    fun clearCrashLogs() {
        CrashHandler.clearCrashLogs(getApplication())
        crashLogPresent.value = false
    }

    fun resetDatabase() = viewModelScope.launch(Dispatchers.IO) {
        mutationLock.withLock {
            val context = getApplication<Application>()
            repository.allSubscriptions.first().forEach { subscription ->
                NotificationHelper.cancelReminder(context, subscription.id)
                NotificationHelper.cancelTrialReminder(context, subscription.id)
            }
            database.withTransaction {
                repository.deleteAllRenewalHistory()
                repository.deleteAllSubscriptions()
            }
            CrashHandler.clearCrashLogs(context)
            historySnapshot.value = emptyList()
            dismissedIds.value = emptySet()
            notifiedIds.value = emptySet()
            importMessage.value = null
            crashLogPresent.value = false
        }
    }

    private suspend fun importCsvInternal(context: Context, uri: Uri) {
        val parsed = CsvManager.import(context, uri)
        if (parsed.subscriptions.isEmpty()) {
            publishImportMessage(context.getString(R.string.import_empty))
            return
        }

        val existingSubscriptions = repository.allSubscriptions.first()
        val importResult = try {
            fullBackupStore.saveRecovery(fullBackupStore.snapshot())
            _hasFullRecovery.value = true
            parsed.copy(
                preImportBackup = CsvManager.writePreImportBackup(context, existingSubscriptions)
            )
        } catch (error: Exception) {
            Log.e(TAG, "Failed to write pre-import backup; import aborted", error)
            publishImportMessage(context.getString(R.string.import_failed))
            return
        }

        val insertedSubscriptions = try {
            database.withTransaction {
                repository.deleteAllRenewalHistory()
                repository.deleteAllSubscriptions()
                importResult.subscriptions.map { subscription ->
                    subscription.copy(id = repository.insert(subscription))
                }
            }
        } catch (error: Exception) {
            Log.e(TAG, "CSV import failed; transaction rolled back and backup was preserved", error)
            publishImportMessage(context.getString(R.string.import_failed))
            return
        }

        existingSubscriptions.forEach { subscription ->
            NotificationHelper.cancelReminder(context, subscription.id)
            NotificationHelper.cancelTrialReminder(context, subscription.id)
        }

        historySnapshot.value = emptyList()
        dismissedIds.value = emptySet()
        notifiedIds.value = emptySet()
        insertedSubscriptions.forEach { subscription ->
            NotificationHelper.scheduleReminder(context, subscription)
        }

        val message = if (importResult.skippedRows > 0) {
            context.getString(
                R.string.import_success_with_skips,
                insertedSubscriptions.size,
                importResult.skippedRows
            )
        } else {
            context.getString(R.string.import_success, insertedSubscriptions.size)
        }
        publishImportMessage(message)
    }

    private suspend fun publishImportMessage(message: String) {
        withContext(Dispatchers.Main) {
            importMessage.value = message
        }
    }

    private fun Subscription.matchesSearch(
        query: String,
        categoryLabels: Map<String, String>
    ): Boolean {
        if (query.isBlank()) return true
        val normalizedQuery = query.trim().lowercase()
        val localizedCategory = categoryLabels[category].orEmpty()
        return name.lowercase().contains(normalizedQuery) ||
            localizedCategory.lowercase().contains(normalizedQuery)
    }

    private fun buildReport(
        subscriptions: List<Subscription>,
        renewalHistory: List<RenewalHistory>,
        fallbackCurrency: String
    ): ReportUiState {
        val monthFormatter = DateTimeFormatter.ofPattern("MMM")
        val currentMonth = YearMonth.now()
        val lastMonth = currentMonth.minusMonths(1)
        val dominantCurrency = dominantCurrency(subscriptions, fallbackCurrency)
        val reportSubscriptions = subscriptions.filter { it.currency == dominantCurrency }
        val reportHistory = renewalHistory.filter { it.currency == dominantCurrency }

        fun totalFor(month: YearMonth): Double = reportHistory
            .filter { YearMonth.from(LocalDate.parse(it.confirmedOn)) == month }
            .sumOf { it.amountPaid }

        val monthlyTrend = (5 downTo 0).map { offset ->
            val month = currentMonth.minusMonths(offset.toLong())
            ReportMonth(
                label = month.format(monthFormatter),
                amount = totalFor(month)
            )
        }

        val categoryBreakdown = reportSubscriptions
            .groupBy { it.category }
            .map { (category, items) ->
                CategorySpend(
                    category = category,
                    monthlyTotal = items.sumOf { it.monthlyPrice }
                )
            }
            .sortedByDescending { it.monthlyTotal }

        val subscriptionLookup = subscriptions.associateBy { it.id }
        val lifetimeSpend = renewalHistory
            .groupBy { it.subscriptionId }
            .mapNotNull { (subscriptionId, entries) ->
                val subscription = subscriptionLookup[subscriptionId] ?: return@mapNotNull null
                SubscriptionLifetimeSpend(
                    subscriptionId = subscriptionId,
                    name = subscription.name,
                    icon = subscription.icon,
                    currency = entries.firstOrNull()?.currency ?: subscription.currency,
                    totalPaid = entries.sumOf { it.amountPaid }
                )
            }
            .sortedByDescending { it.totalPaid }

        // Derive the "headline" currency from the user's actual subscriptions rather than hardcoding £.
        return ReportUiState(
            currentMonthLabel = currentMonth.format(monthFormatter),
            currentMonthTotal = totalFor(currentMonth),
            lastMonthLabel = lastMonth.format(monthFormatter),
            lastMonthTotal = totalFor(lastMonth),
            monthlyTrend = monthlyTrend,
            categoryBreakdown = categoryBreakdown,
            lifetimeSpend = lifetimeSpend,
            dominantCurrency = dominantCurrency
        )
    }

    private fun dominantCurrency(
        subscriptions: List<Subscription>,
        fallbackCurrency: String
    ): String = subscriptions
        .groupingBy { it.currency }
        .eachCount()
        .maxByOrNull { it.value }
        ?.key
        ?: fallbackCurrency

    private companion object {
        private const val TAG = "SubscriptionViewModel"

        /**
         * Builds a (language -> storageKey -> localized label) map for all AppLanguage
         * values. Runs once at ViewModel construction and is then immutable. Uses
         * createConfigurationContext directly rather than LocaleManager.wrap because we
         * explicitly do NOT want to mutate the JVM-global Locale.setDefault() from data
         * layer code (LocaleManager.wrap does that intentionally for UI contexts; here
         * it would be a side effect).
         */
        fun buildCategoryLabelsByLanguage(
            app: Application
        ): Map<AppLanguage, Map<String, String>> =
            AppLanguage.entries.associateWith { language ->
                val locale = Locale.forLanguageTag(language.storageValue)
                val config = Configuration(app.resources.configuration).apply {
                    setLocale(locale)
                    setLayoutDirection(locale)
                }
                val localizedContext = app.createConfigurationContext(config)
                Category.entries.associate { category ->
                    category.storageValue to localizedContext.getString(
                        categoryLabelRes(category)
                    )
                }
            }
    }
}
