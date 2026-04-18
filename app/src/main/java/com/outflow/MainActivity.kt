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
    private val viewModel: SubscriptionViewModel by viewModels()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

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

        NotificationHelper.createChannel(this)
        // Phase 6 — apply the user's preference rather than unconditionally scheduling.
        // If the user turned the weekly backup nudge off (default), this cancels any
        // previously scheduled work; if on, it safely updates the existing schedule.
        NotificationHelper.applyBackupReminderPreference(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val notifiedId = intent.getLongExtra(ReminderWorker.EXTRA_NOTIFIED_SUB_ID, -1L)
        if (notifiedId != -1L) {
            viewModel.markNotified(notifiedId)
        }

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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val notifiedId = intent.getLongExtra(ReminderWorker.EXTRA_NOTIFIED_SUB_ID, -1L)
        if (notifiedId != -1L) {
            viewModel.markNotified(notifiedId)
        }
    }
}
