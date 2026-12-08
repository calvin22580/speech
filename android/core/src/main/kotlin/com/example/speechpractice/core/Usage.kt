package com.example.speechpractice.core

/**
 * Measuring how the app is used (Update Brief 4, 3.6). Anonymous counts kept on this device for the adult: sessions,
 * minutes and days used each week (worked out from the practice already saved), which games were played, which
 * features were opened (counted as they are opened) and which settings are switched on.
 *
 * Nothing leaves the device by itself, and the app has no internet access. When the adult switches on "Share anonymous
 * usage with the developer" (off by default), the grown-ups' home screen offers last week's counts once a week. They are
 * sent only if the adult presses Send, from their own email or messaging app, and they show exactly what goes. The counts
 * never include names, words, accuracy, recordings or anything that identifies the device.
 */
object Usage {
    /** Device setting: "on" when the adult has chosen to share. Absent (off) by default. Set up in step 1's adult settings. */
    const val SHARE_SETTING = AdultSettings.USAGE_SHARING
    /** Device setting per week (+ that Monday): features opened, "away=1;weekly_summary=2". */
    const val FEATURES_PREFIX = "usage_features:"
    /** Device setting per week (+ that Monday): "sent" or "skipped" once that week has been offered. */
    const val OFFERED_PREFIX = "usage_offered:"
    /** The most one session counts for, so a game left open doesn't count for hours. */
    const val MAX_SESSION_MIN = 60
    const val MAX_FEEDBACK = 1000
    /** Email subjects. What is sent stays in English: it is read by the developer. */
    const val USAGE_SUBJECT = "Speech Practice: anonymous usage counts"
    const val FEEDBACK_SUBJECT = "Speech Practice feedback"
    /** The platform name in what is sent (the iPhone app sends "iPhone" or "iPad"). */
    const val ANDROID = "Android"
    private const val DAY_MS = 86_400_000L

    /** Features that are counted when they are opened, in the order they are listed. Ids are the same on both apps. */
    val FEATURES: List<Pair<String, String>> = listOf(
        "progress" to "Progress",
        "weekly_summary" to "Weekly summary",
        "new_words_check" to "New words check",
        "coaching_cards" to "Coaching cards",
        "session_planner" to "Session planner",
        "away" to "Away from the screen",
        "certificates" to "Certificates",
        "own_words" to "Own words and pictures",
        "setup_code_create" to "Making a setup code",
        "setup_code_scan" to "Scanning or typing a code",
        "group_overview" to "Group overview",
        "impact_report" to "Group impact report",
        "profile_export" to "Export profile",
        "profile_import" to "Import profile",
        "sticker_book" to "Sticker book",
        "garden" to "Garden",
        "feedback" to "Send feedback",
    )
    private val featureIds = FEATURES.map { it.first }.toSet()

    fun featuresKey(weekStart: String) = FEATURES_PREFIX + weekStart
    fun offeredKey(weekStart: String) = OFFERED_PREFIX + weekStart

    fun decode(stored: String?): Map<String, Int> =
        stored.orEmpty().split(";").mapNotNull { p -> p.split("=").takeIf { it.size == 2 }?.let { (k, v) -> v.toIntOrNull()?.let { k to it } } }.toMap()

    fun encode(counts: Map<String, Int>): String = counts.filterValues { it > 0 }.toSortedMap().entries.joinToString(";") { "${it.key}=${it.value}" }

    /** The stored counts with one more opening of [feature]. Unknown features are ignored. */
    fun count(stored: String?, feature: String): String? {
        if (feature !in featureIds) return stored
        val c = decode(stored).toMutableMap()
        c[feature] = (c[feature] ?: 0) + 1
        return encode(c)
    }

    /** A saved session: its game and when it started and ended. */
    data class SessionTime(val gameId: String, val startedAt: Long, val endedAt: Long?)

    data class Week(
        val fromDay: String,
        val toDay: String,
        val sessions: Int,
        val days: Int,
        val minutes: Int,
        val awayLogs: Int,
        /** Game id to sessions, most played first. */
        val games: List<Pair<String, Int>>,
        /** Feature id to times opened, in [FEATURES] order. */
        val features: List<Pair<String, Int>>,
        /** Setting switched on, with how many children have it (0 for a device-wide setting). */
        val switches: List<Pair<String, Int>>,
    )

    /** The window of start times to read for a week, a day wider on each side so every time zone is covered. */
    fun window(weekStart: String): Pair<Long, Long> =
        (Dates.dayNumber(weekStart) - 1) * DAY_MS to (Dates.dayNumber(weekStart) + 8) * DAY_MS

    /** The counts for the week starting [weekStart] (a Monday), with sessions placed on local days by [tzOffsetMin]. */
    fun week(weekStart: String, sessions: List<SessionTime>, tzOffsetMin: Int, features: Map<String, Int>, switches: List<Pair<String, Int>>): Week {
        val toDay = Dates.addDays(weekStart, 6)
        val inWeek = sessions.filter { Dates.localDay(it.startedAt, tzOffsetMin) in weekStart..toDay }
        val (away, games) = inWeek.partition { it.gameId == AwayFromScreen.GAME_ID }
        val minutes = games.sumOf { s -> s.endedAt?.let { ((it - s.startedAt).coerceIn(0L, MAX_SESSION_MIN * 60_000L)) } ?: 0L }
        return Week(
            weekStart, toDay, games.size, games.map { Dates.localDay(it.startedAt, tzOffsetMin) }.toSet().size,
            ((minutes + 30_000L) / 60_000L).toInt(), away.size,
            games.groupingBy { it.gameId }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value },
            FEATURES.mapNotNull { (id, _) -> features[id]?.takeIf { it > 0 }?.let { id to it } },
            switches,
        )
    }

    /**
     * The settings switched on: for each child setting, how many (not archived) children have it; device-wide settings
     * are listed with 0. [language] is the English name of the grown-ups' language when it isn't English.
     */
    fun switches(
        profiles: List<Profile>, targets: List<Target>, reminder: Boolean, seasonalOff: Boolean, pin: Boolean,
        coachingAutomatic: Boolean, language: String?,
    ): List<Pair<String, Int>> {
        val kids = profiles.filter { it.archivedAt == null }
        val ids = kids.map { it.id }.toSet()
        val listenFirst = targets.filter { it.listenFirst && it.active && it.profileId in ids }.map { it.profileId }.toSet().size
        val perChild = listOf(
            "Calm mode" to kids.count { it.settings.calmMode },
            "\"First, then\" board" to kids.count { it.settings.firstThen },
            "Record and listen back" to kids.count { it.settings.recordPlayback },
            "Child checks their own word" to kids.count { it.settings.childSelfCheck },
            "Voice trigger" to kids.count { it.settings.voiceTrigger },
            "Written word under the picture" to kids.count { it.settings.writtenWord },
            "Favourite theme" to kids.count { it.theme != null },
            "Listen first" to listenFirst,
        ).filter { it.second > 0 }
        val device = listOfNotNull(
            ("Daily practice reminder" to 0).takeIf { reminder },
            ("Coaching cards shown automatically" to 0).takeIf { coachingAutomatic },
            ("Adult PIN" to 0).takeIf { pin },
            ("Seasonal map pictures switched off" to 0).takeIf { seasonalOff },
            language?.let { "Grown-ups' screens in $it" to 0 },
        )
        return perChild + device
    }

    /** The week to offer for sending: last week (Monday to Sunday before [today]), if sharing is on and it hasn't been offered. */
    fun due(today: String, shareOn: Boolean, offered: (String) -> String?): String? {
        if (!shareOn) return null
        val last = Dates.addDays(Dates.weekStart(today), -7)
        return last.takeIf { offered(offeredKey(it)) == null }
    }

    private fun line(name: String, n: Int) = "- $name: $n"

    /** The text that is sent, exactly as the adult sees it first. Always in English, because it goes to the developer. */
    fun text(w: Week, appVersion: String, platform: String, gameName: (String) -> String): String {
        val out = ArrayList<String>()
        out += USAGE_SUBJECT
        out += "Week: ${SetupText.date(w.fromDay)} to ${SetupText.date(w.toDay)}"
        out += "App: $appVersion, $platform"
        out += ""
        out += "Sessions: ${w.sessions}"
        out += "Days used: ${w.days}"
        out += "Minutes: ${w.minutes}"
        out += "Practice logged away from the screen: ${w.awayLogs}"
        if (w.games.isNotEmpty()) {
            out += ""
            out += "Games played (sessions):"
            w.games.forEach { (id, n) -> out += line(gameName(id), n) }
        }
        if (w.features.isNotEmpty()) {
            out += ""
            out += "Features opened:"
            val names = FEATURES.toMap()
            w.features.forEach { (id, n) -> out += line(names[id] ?: id, n) }
        }
        if (w.switches.isNotEmpty()) {
            out += ""
            out += "Switched on:"
            w.switches.forEach { (name, n) -> out += if (n == 0) "- $name" else "- $name: $n ${if (n == 1) "child" else "children"}" }
        }
        out += ""
        out += "No names, words, scores, recordings or device details are included."
        return out.joinToString("\n")
    }

    /** The feedback message: a rating out of 5 and the adult's own words. */
    fun feedback(rating: Int?, message: String, appVersion: String, platform: String): String = listOfNotNull(
        "Speech Practice feedback",
        rating?.let { "Rating: $it out of 5" },
        "App: $appVersion, $platform",
        "",
        message.trim().take(MAX_FEEDBACK),
    ).joinToString("\n")
}
