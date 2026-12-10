package com.outflow

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.outflow.data.OutflowDatabase
import com.outflow.data.FullBackupStore
import com.outflow.data.RescueArchive
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.outflow.data.AppTheme
import com.outflow.data.LocaleManager
import com.outflow.data.PreferenceManager
import com.outflow.notifications.NotificationHelper
import com.outflow.notifications.ReminderWorker
import com.outflow.ui.OutflowApp
import com.outflow.ui.OnboardingScreen
import com.outflow.ui.OutflowTheme
import com.outflow.ui.SubscriptionViewModel
import com.outflow.util.CrashHandler

class MainActivity : ComponentActivity() {
    private var appReady = false
    private var rescueMessage by mutableStateOf<Int?>(null)
    private var rescueBusy by mutableStateOf(false)
    private val rescueLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) lifecycleScope.launch {
            rescueBusy = true
            val result = withContext(Dispatchers.IO) {
                runCatching { RescueArchive.exportUnreadable(applicationContext, uri) }
            }
            rescueBusy = false
            rescueMessage = if (result.isSuccess) R.string.rescue_saved else R.string.full_backup_failed
        }
    }
    private val viewModel: SubscriptionViewModel by viewModels()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { if (appReady) NotificationHelper.requestReconciliation(this) }

    override fun attachBaseContext(newBase: Context) {
        val preferences = PreferenceManager(newBase)
        super.attachBaseContext(LocaleManager.wrap(newBase, preferences.getLanguage()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Install the crash handler as early as possible so we capture anything
        // that happens during startup. Phase 6 — local-only crash logs.
        CrashHandler.install(this)

        installSplashScreen()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContent {
            OutflowTheme(appTheme = PreferenceManager(this@MainActivity).getSettings().appTheme) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val db = OutflowDatabase.getInstance(applicationContext)
                    FullBackupStore(applicationContext, db, PreferenceManager(applicationContext))
                        .reconcileInterruptedRestore()
                }
            }
            if (result.isFailure) {
                android.util.Log.e("Outflow", "Database open failed; no destructive recovery", result.exceptionOrNull())
                setContent {
                    OutflowTheme(appTheme = PreferenceManager(this@MainActivity).getSettings().appTheme) {
                        Surface(Modifier.fillMaxSize()) {
                            Column(
                                Modifier.fillMaxSize().padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(stringResource(R.string.database_open_failed), style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(16.dp))
                                Text(stringResource(R.string.database_open_failed_body))
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { recreate() }, enabled = !rescueBusy) { Text(stringResource(R.string.database_retry)) }
                                Text(stringResource(R.string.rescue_hint), style = MaterialTheme.typography.bodySmall)
                                Button(onClick = { rescueLauncher.launch("outflow-rescue.zip") }, enabled = !rescueBusy) {
                                    Text(stringResource(R.string.rescue_export))
                                }
                                if (rescueBusy) CircularProgressIndicator()
                                rescueMessage?.let { Text(stringResource(it)) }
                            }
                        }
                    }
                }
                return@launch
            }
            showApp()
        }
    }

    private fun showApp() {
        appReady = true
        NotificationHelper.createChannel(this)
        // Phase 6 — apply the user's preference rather than unconditionally scheduling.
        // If the user turned the weekly backup nudge off (default), this cancels any
        // previously scheduled work; if on, it safely updates the existing schedule.
        NotificationHelper.requestReconciliation(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationHelper.notificationsAllowed(this)) {
            val prefs = getSharedPreferences("outflow_notification_permission", MODE_PRIVATE)
            if (!prefs.getBoolean("requested", false)) {
                prefs.edit().putBoolean("requested", true).apply()
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        consumeReminderTap(intent)

        // Read onboarding state from SharedPreferences synchronously on the main
        // thread BEFORE first composition, so we render the correct screen on
        // the first frame. Previously we read `uiState.settings.onboardingCompleted`
        // via the StateFlow — which starts with a default HomeUiState where
        // onboardingCompleted = false — causing the onboarding screen to flash
        // for one frame on every launch until the flow emitted the real value.
        // SharedPreferences first read is in-memory cached and fast on main.
        val initialOnboardingCompleted =
            PreferenceManager(this).getSettings().onboardingCompleted

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val useLightSystemBars = uiState.settings.appTheme == AppTheme.CLASSIC_MINIMALIST

            // Local mirror of onboarding state. Seeded synchronously (no flash) and
            // flipped when the user finishes onboarding. We never revert to reading
            // from the flow to decide the gate, because the flow's default value
            // would briefly lie to us whenever the activity is recreated.
            var onboardingCompleted by remember { mutableStateOf(initialOnboardingCompleted) }

            LaunchedEffect(uiState.settings.language) {
                if (LocaleManager.currentLanguageTag(this@MainActivity) != uiState.settings.language.storageValue) {
                    recreate()
                }
            }

            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = useLightSystemBars
                    isAppearanceLightNavigationBars = useLightSystemBars
                }
            }

            OutflowTheme(appTheme = uiState.settings.appTheme) {
                if (onboardingCompleted) {
                    OutflowApp(viewModel = viewModel)
                } else {
                    OnboardingScreen(onComplete = {
                        viewModel.completeOnboarding()
                        onboardingCompleted = true
                    })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (appReady) NotificationHelper.requestReconciliation(this)
    }

    private fun consumeReminderTap(intent: Intent) {
        val id = runCatching { intent.getLongExtra(ReminderWorker.EXTRA_NOTIFIED_SUB_ID, -1L) }.getOrDefault(-1L)
        val token = runCatching { intent.getStringExtra(ReminderWorker.EXTRA_REMINDER_TAP_TOKEN) }.getOrNull()
        // Consume once: recreating an Activity must not undo a user's dismissal.
        intent.removeExtra(ReminderWorker.EXTRA_NOTIFIED_SUB_ID)
        intent.removeExtra(ReminderWorker.EXTRA_REMINDER_TAP_TOKEN)
        if (id > 0 && token != null) viewModel.markNotified(id, token)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!appReady) return
        consumeReminderTap(intent)
    }
}
