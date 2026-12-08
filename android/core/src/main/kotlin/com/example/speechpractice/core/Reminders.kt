package com.example.speechpractice.core

/**
 * The grown-up's practice reminder (Update Brief 4, 2.11): off by default, at the time and on the days the grown-up
 * picks, with friendly wording and no guilt. It goes to the grown-up only, is made on the device, and is skipped on a
 * day when the practice has already happened. The time and days are kept in [AdultSettings]. Kept in step with
 * ios/SpeechCore/Reminders.swift.
 */
object Reminders {
    const val TITLE = "Speech practice"
    /** The time offered when reminders are first switched on: 4:30 in the afternoon. */
    const val DEFAULT_MINUTES = 16 * 60 + 30
    val WEEKDAYS = setOf(0, 1, 2, 3, 4)
    val WEEKEND = setOf(5, 6)
    val DAY_SHORT = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    /** At most this many children are named; with more, the reminder names nobody. */
    const val MAX_NAMES = 2

    /** "4:30 pm", "12:00 pm" (midday), "12:15 am". */
    fun timeLabel(minutes: Int): String {
        val m = minutes.coerceIn(0, 1439)
        val h = m / 60
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "$h12:" + (if (m % 60 < 10) "0" else "") + "${m % 60} " + if (h < 12) "am" else "pm"
    }

    /** "every day", "weekdays", "weekends", "Mondays", or "Mon, Wed and Fri". */
    fun daysLabel(days: Set<Int>): String {
        val d = days.filter { it in 0..6 }.sorted()
        return when {
            d.size == 7 || d.isEmpty() -> "every day"
            d.toSet() == WEEKDAYS -> "weekdays"
            d.toSet() == WEEKEND -> "weekends"
            d.size == 1 -> listOf("Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")[d[0]]
            else -> d.dropLast(1).joinToString(", ") { DAY_SHORT[it] } + " and " + DAY_SHORT[d.last()]
        }
    }

    /** "Weekdays at 4:30 pm", or "Off". */
    fun summary(s: AdultSettings): String {
        val m = s.reminderMinutes ?: return "Off"
        return daysLabel(s.reminderDays).replaceFirstChar { it.uppercase() } + " at " + timeLabel(m)
    }

    /**
     * The children the reminder names: the child this device is kept for, otherwise every child when there are one or
     * two (archived children left out). With more children it names nobody.
     */
    fun named(profiles: List<Profile>, lockedProfileId: String?): List<Profile> {
        profiles.firstOrNull { it.id == lockedProfileId }?.let { return listOf(it) }
        val current = profiles.filter { it.archivedAt == null }
        return if (current.size in 1..MAX_NAMES) current else emptyList()
    }

    /** "Time for a quick 3-minute practice with Alfie?" First names only. */
    fun message(names: List<String>): String {
        val first = names.map { WeeklySummary.firstName(it) }
        return when (first.size) {
            // The reminder is for the grown-up, so it follows the language picked for the grown-ups' screens (3.4).
            0 -> AdultText.t("Time for a quick 3-minute practice?")
            1 -> AdultText.f("Time for a quick 3-minute practice with {name}?", "name" to first[0])
            else -> AdultText.f(
                "Time for a quick 3-minute practice with {names}?",
                "names" to AdultText.f("{list} and {last}", "list" to first.dropLast(1).joinToString(", "), "last" to first.last()),
            )
        }
    }

    /** 0 = Monday … 6 = Sunday. */
    fun weekday(day: String): Int = Math.floorMod(Dates.dayNumber(day) + 3, 7).toInt()

    /** Whether the reminder is on for this day of the week. */
    fun onDay(s: AdultSettings, day: String) = s.reminderMinutes != null && weekday(day) in s.reminderDays.ifEmpty { AdultSettings.ALL_DAYS }

    /**
     * Whether today's practice has already happened, so the reminder is skipped: every child it names has practised, or,
     * when it names nobody, any child has.
     */
    fun alreadyPractised(namedIds: List<String>, practisedToday: Set<String>): Boolean =
        if (namedIds.isEmpty()) practisedToday.isNotEmpty() else namedIds.all { it in practisedToday }

    /**
     * The next [count] days (yyyy-mm-dd) the reminder shows, starting today. Today is left out once its time has passed
     * ([nowMinutes] is minutes after local midnight) or when [skipToday] (the practice has already happened).
     */
    fun upcoming(s: AdultSettings, today: String, nowMinutes: Int, skipToday: Boolean, count: Int): List<String> {
        val at = s.reminderMinutes ?: return emptyList()
        val out = mutableListOf<String>()
        var i = if (skipToday || nowMinutes >= at) 1 else 0
        while (out.size < count && i < 7 * (count + 1)) {
            val d = Dates.addDays(today, i)
            if (onDay(s, d)) out += d
            i++
        }
        return out
    }
}
