package com.example.speechpractice

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.example.speechpractice.data.openForSmokeTest
import com.example.speechpractice.screens.*
import com.example.speechpractice.ui.AppTheme
import com.example.speechpractice.ui.calmColours
import com.example.speechpractice.ui.LocalAppState
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var app: AppState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app = (application as? SpeechApp)?.state ?: AppState(applicationContext)
        if (savedInstanceState == null) intent?.getStringExtra("smoke")?.let { app.openForSmokeTest(it) } // debug builds only
        val store = com.example.speechpractice.data.Store(applicationContext, app)
        store.refresh()
        com.example.speechpractice.data.Reminder.schedule(applicationContext, app.repo)
        setContent {
            AppTheme {
              CompositionLocalProvider(LocalAppState provides app, com.example.speechpractice.ui.LocalStore provides store) {
                val screen = app.screen
                // Every screen works upright or sideways (testers asked for upright play). The smoke test can pin any screen sideways.
                val pinSideways = remember { intent?.getBooleanExtra("smokeLandscape", false) == true }
                LaunchedEffect(screen.child) {
                    requestedOrientation = if (pinSideways) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                }
                // ADL-04 inactivity lock.
                LaunchedEffect(Unit) { while (true) { delay(15_000); app.checkAdultLock() } }
                BackHandler(enabled = true) { if (!screen.child || screen !is Screen.WhoIsPlaying) app.back() }
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope { while (true) { awaitPointerEvent(); if (app.adultUnlocked) app.adultInput() } }
                }) {
                    // Calm mode's softer colours on that child's screens (Update Brief 4, 2.9).
                    val soft = remember(screen) { app.softColours(screen) }
                    // Held sideways, a phone's punch-hole camera sits at one side, outside the status and navigation bars
                    // that the screens already leave room for. Keep every screen clear of it; upright it is inside the status bar.
                    val camera = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                    Box(Modifier.fillMaxSize().windowInsetsPadding(camera).calmColours(soft)) { Route(app, screen) }
                    KeyboardDone()
                }
              }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        app.checkAdultLock(background = true)
        app.voice.stop()
    }
}

@Composable
fun Route(app: AppState, screen: Screen) {
    when (screen) {
        Screen.Welcome -> WelcomeScreen(app)
        Screen.WhoIsPlaying -> WhoIsPlayingScreen(app)
        is Screen.Hub -> HubScreen(app, screen.profileId)
        is Screen.Play -> GameScreen(app, screen.profileId, screen.gameId, screen.scored)
        is Screen.Reward -> RewardScreen(app, screen.profileId, screen.result)
        is Screen.Stickers -> StickerBookScreen(app, screen.profileId)
        is Screen.Garden -> GardenScreen(app, screen.profileId)
        Screen.AdultHome -> AdultHomeScreen(app)
        is Screen.ProfileDetail -> ProfileDetailScreen(app, screen.profileId)
        is Screen.TargetEditor -> TargetEditorScreen(app, screen.profileId, screen.targetId)
        is Screen.Progress -> ProgressScreen(app, screen.profileId)
        Screen.BulkAdd -> BulkAddScreen(app)
        Screen.GroupOverview -> GroupOverviewScreen(app)
        Screen.ImpactReport -> ImpactReportScreen(app)
        is Screen.ProfileExport -> ProfileExportScreen(app, screen.profileId)
        Screen.ProfileImport -> ProfileImportScreen(app)
        is Screen.Usage -> UsageScreen(app, screen.weekStart)
        Screen.Feedback -> FeedbackScreen(app)
        is Screen.GettingStarted -> GettingStartedScreen(app, screen.profileId, screen.answer)
        Screen.DeviceSettings -> DeviceSettingsScreen(app)
        Screen.About -> AboutScreen(app)
        is Screen.CustomWords -> CustomWordsScreen(app, screen.profileId)
        is Screen.CheckWords -> NewWordsCheckScreen(app, screen.profileId, screen.targetId)
        Screen.SetupCodeCreate -> SetupCodeCreateScreen(app)
        Screen.SetupCodeShow -> SetupCodeShowScreen(app)
        is Screen.SetupCodeScan -> SetupCodeScanScreen(app, screen.profileId)
        Screen.CoachingCards -> CoachingCardsScreen(app)
        Screen.SessionPlanner -> SessionPlannerScreen(app)
        is Screen.Away -> AwayScreen(app, screen.profileId)
        is Screen.WeeklySummary -> WeeklySummaryScreen(app, screen.profileId, screen.toDay)
        is Screen.Certificates -> CertificatesScreen(app, screen.profileId)
        is Screen.Certificate -> CertificateScreen(app, screen.profileId, screen.certId)
    }
}

/** A way to put the keyboard away on any screen: a "Done" button sits just above it while it is up. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.KeyboardDone() {
    if (!WindowInsets.isImeVisible) return
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    androidx.compose.material3.Button(
        onClick = { keyboard?.hide(); focus.clearFocus() },
        modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd).imePadding().padding(10.dp),
    ) { androidx.compose.material3.Text("Done") }
}
