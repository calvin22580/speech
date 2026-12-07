package com.example.speechpractice.core

import kotlin.random.Random

/**
 * The session planner for schools (Update Brief 4, 1.5): a grown-up picks up to four children and a game (or "Surprise
 * me") and the game starts straight away with each child's own sounds. Kept in step with ios/SpeechCore/SessionPlanner.swift.
 */
object SessionPlanner {
    const val MAX_CHILDREN = SavedSession.MAX_CHILDREN

    /** A child's latest practice session, shown on the picker so the grown-up can see who is due. */
    data class LastSession(val day: String, val words: Int)

    /** The latest session in a child's trials: its day and how many words were practised in it. Null if none. */
    fun lastSession(trials: List<Trial>): LastSession? {
        val latest = trials.filter { it.source != TrialSource.NEW_WORDS_CHECK }.groupBy { it.sessionId }
            .maxByOrNull { (_, ts) -> ts.maxOf { it.completedAt } } ?: return null
        val end = latest.value.maxBy { it.completedAt }
        return LastSession(end.localDay, latest.value.size)
    }

    /** "Last session today · 24 words", "Last session 3 Dec (4 days ago) · 18 words", or "No sessions yet". */
    fun describe(last: LastSession?, today: String): String {
        if (last == null) return "No sessions yet"
        val days = (Dates.dayNumber(today) - Dates.dayNumber(last.day)).toInt()
        val whenText = when {
            days <= 0 -> "today"
            days == 1 -> "yesterday"
            else -> {
                val d = SetupText.date(last.day)
                (if (last.day.take(4) == today.take(4)) d.substringBeforeLast(' ') else d) + " ($days days ago)"
            }
        }
        return "Last session $whenText · ${last.words} word${if (last.words == 1) "" else "s"}"
    }

    /** Tapping a child adds them (up to four) or takes them out. The first child picked leads the game. */
    fun toggle(selected: List<String>, id: String): List<String> = when {
        id in selected -> selected - id
        selected.size >= MAX_CHILDREN -> selected
        else -> selected + id
    }

    /** The game to play: the one chosen, or any game for "Surprise me" (or a game this version doesn't have). */
    fun pickGame(gameId: String, random: Random = Random.Default): String =
        if (gameId != SavedSession.SURPRISE && gameId in Games.names) gameId else Games.names.keys.toList()[random.nextInt(Games.names.size)]

    /**
     * Who plays, in order: the chosen children who can still practise (still on the device, not archived, with sounds
     * chosen), at most four. The first leads the game; the rest take turns with them. Empty if nobody can play.
     */
    fun players(childIds: List<String>, canPlay: (String) -> Boolean): List<String> = childIds.distinct().filter(canPlay).take(MAX_CHILDREN)

    /** A saved session's name, tidied. Null if there is nothing left to call it. */
    fun cleanName(name: String): String? = name.trim().replace(Regex("\\s+"), " ").take(SavedSession.MAX_NAME).ifBlank { null }
}
