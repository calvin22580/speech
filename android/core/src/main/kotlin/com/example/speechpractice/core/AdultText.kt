package com.example.speechpractice.core

/**
 * Adult screens in other languages (Update Brief 4, 3.4). Text on the grown-ups' screens goes through [t] (or [f] for
 * text with values in it), keyed by the English wording, so English is always the fallback and a translator sees the
 * wording as it appears on screen. Children's content (target words, phrases, the bird's voice) is never translated.
 *
 * Languages come from the content pack (content/adult_languages.json and content/adult_text.csv). A language whose
 * translation has not been checked by a native speaker is hidden unless an adult switches on "Show languages that still
 * need checking" in Settings.
 */
object AdultText {
    data class Language(
        val code: String,
        /** The language's own name, for example "Polski". */
        val name: String,
        /** Its name in English, for example "Polish". */
        val english: String,
        /** Written right to left (Arabic, Urdu): the grown-ups' screens are mirrored. */
        val rtl: Boolean = false,
        /** Checked by a native speaker. Until then the language is a draft and hidden unless drafts are shown. */
        val reviewed: Boolean = false,
        /** English wording to translated wording. Anything missing stays in English. */
        val strings: Map<String, String> = emptyMap(),
    )

    val ENGLISH = Language("en", "English", "English", rtl = false, reviewed = true)

    /** Device setting: the language code picked for the grown-ups' screens. */
    const val SETTING = "adult_language"

    /** Device setting: "on" shows languages that still need a native speaker's check. */
    const val DRAFTS_SETTING = "adult_language_drafts"

    @Volatile
    var language: Language = ENGLISH
        private set

    fun use(l: Language?) { language = l ?: ENGLISH }

    val rtl: Boolean get() = language.rtl

    /** The wording in the language picked, or the English when there is no translation. */
    fun t(english: String): String = language.strings[english]?.takeIf { it.isNotBlank() } ?: english

    /** Text with values in it: the template is translated, then each {name} is filled in. */
    fun f(template: String, vararg values: Pair<String, Any?>): String {
        var s = t(template)
        for ((k, v) in values) s = s.replace("{$k}", v?.toString() ?: "")
        return s
    }

    /** The languages to offer: English first, then checked ones, plus the rest when [drafts] is on. */
    fun offered(all: List<Language>, drafts: Boolean): List<Language> =
        listOf(ENGLISH) + all.filter { it.code != ENGLISH.code && (it.reviewed || drafts) }

    /** The language to use for a saved setting: English when it isn't offered (for example, drafts were switched off). */
    fun pick(all: List<Language>, code: String?, drafts: Boolean): Language = offered(all, drafts).firstOrNull { it.code == code } ?: ENGLISH

    /** How a language is shown in the picker: "Polski (Polish)", with a note while it needs checking. */
    fun label(l: Language): String = when {
        l.code == ENGLISH.code -> l.name
        l.reviewed -> "${l.name} (${l.english})"
        else -> "${l.name} (${l.english}, needs native speaker review)"
    }

    /** Share of [keys] with a translation, as a whole percentage (for the content report). */
    fun coverage(l: Language, keys: Collection<String>): Int =
        if (keys.isEmpty()) 0 else (keys.count { !l.strings[it].isNullOrBlank() } * 100 / keys.size)
}
