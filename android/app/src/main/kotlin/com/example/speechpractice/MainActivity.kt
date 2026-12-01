package com.example.speechpractice

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.example.speechpractice.data.openForSmokeTest
import com.example.speechpractice.screens.*
import com.example.speechpractice.ui.AppTheme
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
        com.example.speechpractice.data.Reminder.schedule(applicationContext, com.example.speechpractice.data.Reminder.hour(app.repo))
        setContent {
            AppTheme {
              CompositionLocalProvider(LocalAppState provides app, com.example.speechpractice.ui.LocalStore provides store) {
                val screen = app.screen
                // Every screen works upright or sideways (testers asked for upright play). The smoke test can pin the child area sideways.
                val pinSideways = remember { intent?.getBooleanExtra("smokeLandscape", false) == true }
                LaunchedEffect(screen.child) {
                    requestedOrientation = if (screen.child && pinSideways) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                }
                // ADL-04 inactivity lock.
                LaunchedEffect(Unit) { while (true) { delay(15_000); app.checkAdultLock() } }
                BackHandler(enabled = true) { if (!screen.child || screen !is Screen.WhoIsPlaying) app.back() }
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope { while (true) { awaitPointerEvent(); if (app.adultUnlocked) app.adultInput() } }
                }) {
                    Route(app, screen)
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
        Screen.AdultHome -> AdultHomeScreen(app)
        is Screen.ProfileDetail -> ProfileDetailScreen(app, screen.profileId)
        is Screen.TargetEditor -> TargetEditorScreen(app, screen.profileId, screen.targetId)
        is Screen.Progress -> ProgressScreen(app, screen.profileId)
        Screen.BulkAdd -> BulkAddScreen(app)
        Screen.GroupOverview -> GroupOverviewScreen(app)
        Screen.DeviceSettings -> DeviceSettingsScreen(app)
        Screen.About -> AboutScreen(app)
        is Screen.CustomWords -> CustomWordsScreen(app, screen.profileId)
    }
}
