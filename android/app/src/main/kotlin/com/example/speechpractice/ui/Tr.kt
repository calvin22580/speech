package com.example.speechpractice.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.speechpractice.core.AdultText
import com.example.speechpractice.core.ContentPack
import com.example.speechpractice.data.Repo

/**
 * The language picked for the grown-ups' screens (Update Brief 4, 3.4). [code] is Compose state, so every screen that
 * shows translated text is redrawn when an adult picks another language. Children's screens never call [tr].
 */
object AdultLanguage {
    var code by mutableStateOf(AdultText.ENGLISH.code); private set
    var rtl by mutableStateOf(false); private set

    /** Applies the saved choice. A draft language falls back to English when drafts are switched off. */
    fun apply(pack: ContentPack, repo: Repo) {
        val l = AdultText.pick(pack.adultLanguages, repo.setting(AdultText.SETTING), repo.setting(AdultText.DRAFTS_SETTING) == "on")
        AdultText.use(l)
        code = l.code
        rtl = l.rtl
    }
}

/** Grown-ups' screen text in the language picked (English when there is no translation). */
fun tr(english: String): String { AdultLanguage.code; return AdultText.t(english) }

/** Grown-ups' screen text with values in it: trf("{name} practised {n} words", "name" to name, "n" to n). */
fun trf(template: String, vararg values: Pair<String, Any?>): String { AdultLanguage.code; return AdultText.f(template, *values) }
