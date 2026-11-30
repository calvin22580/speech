package com.example.speechpractice

import android.app.Application

/** Holds the single [AppState] so it survives activity recreation. */
class SpeechApp : Application() {
    val state: AppState by lazy { AppState(this) }
}
