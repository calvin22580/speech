package com.example.speechpractice.core

import kotlin.random.Random

/**
 * Made-up practice history for testing and demonstrations. It is only ever written to a new child created for it
 * (named "Demo"), never mixed into a real child's records, so testers can see progress charts, the review flag and
 * exports without playing for weeks.
 *
 * Shape: about five practice days a week over [days] days, one or two games a day, roughly every third game scored by
 * an adult, with accuracy improving over time so the charts and the "ready for review" note have something to show.
 */
object DemoData {
    const val NICKNAME = "Demo"
    private const val DAY = 86_400_000L

    class History(val sessions: List<Session>, val trials: List<Trial>)

    /** Sound targets for the demo child: the first two launch sounds in the pack, start of word, single words. */
    fun targets(pack: ContentPack, profileId: String, startedAt: Long, newId: () -> String): List<Target> =
        pack.targetableSounds.filter { !it.cluster }.take(2).map { s ->
            Target(newId(), profileId, s.id, Position.INITIAL, Level.WORDS, PromptMode.LISTEN_AND_COPY, startedAt = startedAt)
        }

    fun history(
        profileId: String,
        targets: List<Target>,
        engine: PracticeEngine,
        ageBand: AgeBand?,
        nowMs: Long,
        tzOffsetMin: Int,
        appVersion: String,
        contentVersion: String,
        newId: () -> String,
        days: Int = 28,
        random: Random = Random.Default,
    ): History {
        val sessions = mutableListOf<Session>()
        val trials = mutableListOf<Trial>()
        if (targets.isEmpty()) return History(sessions, trials)
        val seq = engine.sequencer(targets, ageBand, emptyList(), random)
        if (seq.isEmpty) return History(sessions, trials)
        val off = tzOffsetMin * 60_000L
        val todayMidnight = Math.floorDiv(nowMs + off, DAY) * DAY - off
        var gameCount = 0

        for (daysAgo in days downTo 1) {
            if (random.nextDouble() > 0.72) continue // about five days a week
            val progress = 1.0 - (daysAgo - 1).toDouble() / days // 0 → 1 as the weeks go by
            val games = if (random.nextDouble() < 0.35) 2 else 1
            var clock = todayMidnight - daysAgo * DAY + (16 * 60 + random.nextInt(0, 90)) * 60_000L
            repeat(games) {
                gameCount++
                val scored = gameCount % 3 == 0
                val gameId = Games.names.keys.elementAt(random.nextInt(Games.names.size))
                val session = Session(
                    id = newId(), gameId = gameId, themeId = "$gameId-0", startedAt = clock, scored = scored,
                    scoringMode = ScoringMode.THREE, note = if (scored && gameCount % 2 == 0) "Demo note: good focus today." else "",
                    appVersion = appVersion, contentVersion = contentVersion, players = listOf(profileId),
                )
                val count = random.nextInt(12, 21)
                repeat(count) {
                    val item = seq.next()
                    val presented = clock
                    clock += random.nextLong(9_000, 25_000)
                    val result = if (!scored) Result.UNSCORED else pickResult(progress, random)
                    trials += Trial(
                        id = newId(), sessionId = session.id, profileId = profileId, targetId = item.targetId,
                        itemId = item.itemId, customItemId = null, itemText = item.display, soundId = item.soundId,
                        position = item.position, level = item.level, promptMode = item.promptMode, modelPlayed = true,
                        result = result, completedBy = if (scored) CompletedBy.ADULT_SCORE else CompletedBy.CHILD_TAP,
                        presentedAt = presented, completedAt = clock, scoredAt = if (scored) clock else null,
                        tzOffsetMin = tzOffsetMin, gameId = gameId,
                    )
                }
                sessions += session.copy(endedAt = clock, endReason = "finished")
                clock += random.nextLong(10, 40) * 60_000L
            }
        }
        return History(sessions, trials)
    }

    /** Two new words checks on the first target (24 and 10 days ago), so testers can see the check line and report section. */
    fun checks(pack: ContentPack, target: Target, nowMs: Long, tzOffsetMin: Int, newId: () -> String): List<NewWordsCheckResult> {
        val words = NewWordsCheck.words(pack, target)
        val runs = listOf(24 to "CNHCNNHNCN", 10 to "CCHCNCCHCN")
        return runs.flatMap { (daysAgo, pattern) ->
            words.mapIndexed { i, w ->
                val r = when (pattern[i % pattern.length]) { 'C' -> Result.CORRECT; 'H' -> Result.WITH_HELP; else -> Result.NOT_YET }
                NewWordsCheckResult(newId(), target.profileId, target.id, target.soundId, target.position, w.text, r, nowMs - daysAgo * DAY + i * 20_000L, tzOffsetMin)
            }
        }
    }

    private fun pickResult(progress: Double, random: Random): Result {
        val correct = 0.35 + 0.55 * progress
        val withHelp = (1 - correct) * 0.6
        val r = random.nextDouble()
        return when {
            r < correct -> Result.CORRECT
            r < correct + withHelp -> Result.WITH_HELP
            else -> Result.NOT_YET
        }
    }
}
