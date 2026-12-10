package com.outflow.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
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
import com.outflow.data.confirmRenewal
import com.outflow.data.totalsByCurrency
import com.outflow.data.recurringTotals
import com.outflow.data.RecurringTotal
import com.outflow.data.safeMoneySum
import com.outflow.data.SubscriptionValidation
import com.outflow.data.RescueArchive
import kotlinx.coroutines.flow.flowOn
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

data class CurrencyReport(
    val currency: String,
    val currentMonthLabel: String,
    val currentMonthTotal: Double,
    val lastMonthLabel: String,
    val lastMonthTotal: Double,
    val monthlyTrend: List<ReportMonth>,
    val categoryBreakdown: List<CategorySpend>
)

data class ReportUiState(
    val currencies: List<CurrencyReport> = emptyList(),
    val lifetimeSpend: List<SubscriptionLifetimeSpend> = emptyList()
)

data class HomeUiState(
    val subscriptions: List<Subscription> = emptyList(),
    val recurringTotals: List<RecurringTotal> = emptyList(),
    val subscriptionCount: Int = 0,
    val hasInvalidRecords: Boolean = false,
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
    internal var editorDraft by mutableStateOf<SubscriptionDraft?>(null)
        private set

    internal fun openEditor(existing: Subscription?) {
        editorDraft = SubscriptionDraft(existing, settings.value)
    }

    internal fun closeEditor() { editorDraft = null }

    private val mutationLock = Mutex()
    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy
    private val _hasFullRecovery = MutableStateFlow(java.io.File(app.filesDir, "pre_restore_full.json").exists())
    val hasFullRecovery: StateFlow<Boolean> = _hasFullRecovery
    private val _hasOlderRecovery = MutableStateFlow(java.io.File(app.filesDir, "pre_restore_full.json.previous").exists())
    val hasOlderRecovery: StateFlow<Boolean> = _hasOlderRecovery


    private val dismissedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val notifiedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val importMessage = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val settings = MutableStateFlow(preferences.getSettings())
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

    val uiState: StateFlow<HomeUiState> = combine(
        visibleInputs,
        settings,
        repository.allRenewalHistory,
        crashLogPresent
    ) { inputs, appSettings, effectiveHistory, hasCrash ->
        val today = LocalDate.now()
        val categoryLabels = categoryLabelsByLanguage[appSettings.language] ?: emptyMap()
        val pending = inputs.subscriptions.filter { subscription ->
            if (subscription.id in inputs.dismissedIds) return@filter false
            val renewal = runCatching { LocalDate.parse(subscription.renewalDate) }.getOrNull()
            (renewal != null && !renewal.isAfter(today)) || subscription.id in inputs.notifiedIds
        }
        val activeSubscriptions = inputs.subscriptions.filterNot { it in pending }
        val visiblePending = pending
            .filter { it.matchesSearch(inputs.searchQuery, categoryLabels) }
            .sortedBy { it.renewalDate }
        val visibleActive = activeSubscriptions
            .filter { it.matchesSearch(inputs.searchQuery, categoryLabels) }
            .sortedBy { it.renewalDate }
        HomeUiState(
            subscriptions = visibleActive,
            recurringTotals = recurringTotals(inputs.subscriptions).ifEmpty {
                listOf(RecurringTotal(appSettings.defaultCurrency, 0.0, 0.0))
            },
            subscriptionCount = inputs.subscriptions.size,
            hasInvalidRecords = inputs.subscriptions.any { runCatching { SubscriptionValidation.requireValid(it) }.isFailure } ||
                effectiveHistory.any { !SubscriptionValidation.validMoney(it.amountPaid) || !SubscriptionValidation.validCurrency(it.currency) ||
                    runCatching { SubscriptionValidation.date(it.confirmedOn) }.isFailure },
            pendingRenewals = visiblePending,
            importMessage = inputs.importMessage,
            searchQuery = inputs.searchQuery,
            settings = appSettings,
            renewalHistory = effectiveHistory,
            report = buildReport(inputs.subscriptions, effectiveHistory, appSettings.defaultCurrency),
            hasPreImportBackup = CsvManager.hasPreImportBackup(app),
            hasCrashLog = hasCrash
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(settings = preferences.getSettings()))

    fun markNotified(subscriptionId: Long, token: String) = viewModelScope.launch {
        mutationLock.withLock {
            val accepted = withContext(Dispatchers.IO) {
                val subscription = database.subscriptionDao().getById(subscriptionId) ?: return@withContext false
                NotificationHelper.acceptsReminderTap(getApplication(), token, subscription)
            }
            if (accepted) notifiedIds.value = notifiedIds.value + subscriptionId
        }
    }

    fun dismissPending(subscriptionId: Long) {
        dismissedIds.value = dismissedIds.value + subscriptionId
        notifiedIds.value = notifiedIds.value - subscriptionId
    }

    fun renewSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            val updated = try { database.confirmRenewal(subscription) }
                catch (error: Exception) {
                    Log.e(TAG, "Renewal failed", error)
                    publishImportMessage(getApplication<Application>().getString(R.string.operation_failed))
                    return@withLock
                } ?: return@withLock
            dismissedIds.value = dismissedIds.value - updated.id
            notifiedIds.value = notifiedIds.value - updated.id
            NotificationHelper.cancelReminder(getApplication(), updated.id)
            NotificationHelper.cancelTrialReminder(getApplication(), updated.id)
            NotificationHelper.scheduleReminder(getApplication(), updated)
        }
    }

    fun addSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            try {
                val id = repository.insert(subscription)
                runCatching { NotificationHelper.scheduleReminder(getApplication(), subscription.copy(id = id)) }
                    .onFailure { Log.w(TAG, "Reminder scheduling failed after save", it) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                Log.e(TAG, "Subscription save failed", error)
                publishImportMessage(getApplication<Application>().getString(R.string.operation_failed))
            }
        }
    }

    fun updateSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            try {
                repository.update(subscription)
                runCatching {
                    NotificationHelper.cancelReminder(getApplication(), subscription.id)
                    NotificationHelper.cancelTrialReminder(getApplication(), subscription.id)
                    NotificationHelper.scheduleReminder(getApplication(), subscription)
                }.onFailure { Log.w(TAG, "Reminder scheduling failed after update", it) }
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                Log.e(TAG, "Subscription update failed", error)
                publishImportMessage(getApplication<Application>().getString(R.string.operation_failed))
            }
        }
    }

    fun deleteSubscription(subscription: Subscription) = viewModelScope.launch {
        mutationLock.withLock {
            notifiedIds.value = notifiedIds.value - subscription.id
            database.withTransaction {
                repository.deleteRenewalHistoryForSubscription(subscription.id)
                repository.delete(subscription)
            }
            NotificationHelper.cancelReminder(getApplication(), subscription.id)
            NotificationHelper.cancelTrialReminder(getApplication(), subscription.id)
        }
    }

    fun exportCsvToUri(uri: Uri) = launchBackupOperation { context ->
        val subscriptions = repository.allSubscriptions.first()
        CsvManager.exportToUri(context, subscriptions, uri)
        val backupAt = LocalDateTime.now().toString()
        preferences.setLastBackupAt(backupAt)
        settings.value = preferences.getSettings()
        val message = context.getString(R.string.csv_backup_saved_count, subscriptions.size, backupDisplayName(context, uri))
        publishImportMessage(message)
        NotificationHelper.notifyBackupResult(context, message)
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
        val message = context.getString(R.string.full_backup_saved_count, snapshot.subscriptions.size, snapshot.history.size, backupDisplayName(context, uri))
        publishImportMessage(message)
        NotificationHelper.notifyBackupResult(context, message)
    }

    fun exportRescueArchive(uri: Uri) = launchBackupOperation { context ->
        RescueArchive.exportReadable(context, uri, database)
        val message = context.getString(R.string.rescue_saved)
        publishImportMessage(message)
        NotificationHelper.notifyBackupResult(context, message)
    }

    fun importFullBackup(uri: Uri) = launchBackupOperation { context ->
        restoreFull(context, fullBackupStore.read(uri))
    }

    fun restoreFullRecovery() = launchBackupOperation { context ->
        restoreFull(context, fullBackupStore.readRecovery())
    }

    fun restoreOlderRecovery() = launchBackupOperation { context ->
        restoreFull(context, fullBackupStore.readOlderRecovery())
    }

    private fun backupDisplayName(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()?.take(200) ?: uri.lastPathSegment?.substringAfterLast('/')?.take(200) ?: "—"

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
                val message = context.getString(R.string.full_backup_failed)
                publishImportMessage(message)
                NotificationHelper.notifyBackupResult(context, message)
            } finally {
                _hasFullRecovery.value = fullBackupStore.hasRecovery()
                _hasOlderRecovery.value = fullBackupStore.hasOlderRecovery()
                _backupBusy.value = false
            }
        }
    }

    private suspend fun restoreFull(context: Context, backup: FullBackup) {
        val previous = fullBackupStore.restore(backup)
        _hasFullRecovery.value = true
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
        reconcile { NotificationHelper.requestReconciliation(context) }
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

    fun resetDatabase() = launchBackupOperation { context ->
            fullBackupStore.saveRecovery(fullBackupStore.snapshot())
            _hasFullRecovery.value = true
            repository.allSubscriptions.first().forEach { subscription ->
                NotificationHelper.cancelReminder(context, subscription.id)
                NotificationHelper.cancelTrialReminder(context, subscription.id)
            }
            database.withTransaction {
                repository.deleteAllRenewalHistory()
                repository.deleteAllSubscriptions()
            }
            CrashHandler.clearCrashLogs(context)
            dismissedIds.value = emptySet()
            notifiedIds.value = emptySet()
            importMessage.value = null
            crashLogPresent.value = false
            NotificationHelper.requestReconciliation(context)
    }

    private suspend fun importCsvInternal(context: Context, uri: Uri) {
        val parsed = CsvManager.import(context, uri)
        if (parsed.skippedRows > 0) {
            publishImportMessage(context.getString(R.string.csv_backup_invalid, parsed.skippedRows))
            return
        }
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

        var remindersOk = true
        fun reconcile(action: () -> Unit) {
            try { action() } catch (error: Exception) {
                remindersOk = false
                Log.w(TAG, "Reminder reconciliation after CSV restore failed", error)
            }
        }
        existingSubscriptions.forEach { subscription ->
            reconcile { NotificationHelper.cancelReminder(context, subscription.id) }
            reconcile { NotificationHelper.cancelTrialReminder(context, subscription.id) }
        }

        dismissedIds.value = emptySet()
        notifiedIds.value = emptySet()
        insertedSubscriptions.forEach { subscription ->
            reconcile { NotificationHelper.scheduleReminder(context, subscription) }
        }

        reconcile { NotificationHelper.requestReconciliation(context) }
        val message = if (!remindersOk) {
            context.getString(R.string.full_backup_restored_reminder_warning, insertedSubscriptions.size, 0)
        } else if (importResult.skippedRows > 0) {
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
        val byCurrency = subscriptions.groupBy { it.currency }
        val historyByCurrency = renewalHistory.groupBy { it.currency }
        val currencies = (byCurrency.keys + historyByCurrency.keys).ifEmpty { setOf(fallbackCurrency) }.sorted()
        val reports = currencies.map { currency ->
            val history = historyByCurrency[currency].orEmpty()
            val dated = history.groupBy { runCatching { YearMonth.from(LocalDate.parse(it.confirmedOn)) }.getOrNull() }
            fun totalFor(month: YearMonth) = dated[month].orEmpty().map { it.amountPaid }.safeMoneySum()
            val months = (5 downTo 0).map { offset ->
                val month = currentMonth.minusMonths(offset.toLong())
                ReportMonth(month.format(monthFormatter), totalFor(month))
            }
            val categories = byCurrency[currency].orEmpty().groupBy { it.category }.map { (category, items) ->
                CategorySpend(category, recurringTotals(items).single().monthly)
            }.sortedByDescending { it.monthlyTotal }
            CurrencyReport(currency, currentMonth.format(monthFormatter), totalFor(currentMonth),
                lastMonth.format(monthFormatter), totalFor(lastMonth), months, categories)
        }

        val subscriptionLookup = subscriptions.associateBy { it.id }
        val lifetimeSpend = renewalHistory
            .groupBy { it.subscriptionId }
            .flatMap { (subscriptionId, entries) ->
                val subscription = subscriptionLookup[subscriptionId] ?: return@flatMap emptyList()
                entries.totalsByCurrency().map { (currency, amount) ->
                    SubscriptionLifetimeSpend(subscriptionId, subscription.name, subscription.icon, currency, amount)
                }
            }
            .sortedWith(compareBy<SubscriptionLifetimeSpend> { it.currency }.thenByDescending { it.totalPaid })

        return ReportUiState(reports, lifetimeSpend)
    }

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
