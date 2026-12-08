package com.example.speechpractice.core

import kotlin.math.ceil
import kotlin.random.Random

/** Where trials go the moment they complete (ENG-10). Implemented by the data layer. */
interface TrialSink {
    fun write(trial: Trial)
    fun rescore(trialId: String, result: Result, scoredAt: Long)
}

/**
 * One player's seat in a session (MP-01: 1–4 seats). A guest seat is a grown-up joining in: they take a turn and say
 * the word as a model for the children, but nothing is logged for them. A guest borrows a child's profile and word list.
 */
class Seat(val profile: Profile, val sequencer: ItemSequencer, val guest: Boolean = false)

data class StepOutcome(
    val trial: Trial,
    /** True when this item needs another repetition ("Say it 3 times", ENG-05). */
    val repeatSameItem: Boolean,
    /** True when the step (one game action) is complete. */
    val stepDone: Boolean,
    val gameDone: Boolean,
)

/**
 * Game framework rules that are the same in every game (GAM-01, GAM-02, ENG-04/05/10, SCR-04/05/07).
 * Games only decide what happens between items; this class decides what an item is, when the
 * game ends and what is logged.
 */
class SessionRunner(
    val session: Session,
    private val seats: List<Seat>,
    private val sink: TrialSink,
    private val clock: () -> Long = System::currentTimeMillis,
    private val tzOffsetMin: () -> Int = { 0 },
    private val newId: () -> String,
) {
    private val settings = (seats.firstOrNull { !it.guest } ?: seats.first()).profile.settings
    val trialsTarget: Int = settings.trialsPerGame
    val repetitions: Int = settings.repetitions
    /** Game steps (balloons, mounds, rocket parts…). Each step is one item said [repetitions] times. */
    val steps: Int = ceil(trialsTarget / repetitions.toDouble()).toInt()

    var countedTrials = 0; private set
    var stepsDone = 0; private set
    private var currentSeat = 0
    private var currentItem: PracticeItem? = null
    private var repIndex = 1
    private var retryPending = false
    private var retryUsedForItem = false
    private val log = ArrayList<Trial>()
    val trials: List<Trial> get() = log

    /** Words used up by grown-ups joining in. They count towards the length of the game, not towards anyone's practice. */
    private var guestTrials = 0

    /** Open-ended games (Pairs) carry on past the usual practice amount until the game itself says it is over. */
    var openEnded = false
    private var closed = false
    /** Ends the game now: an open-ended game that is over, or a game that finishes early (the caterpillar gets its tail). */
    fun finishNow() { closed = true }
    val isFinished get() = closed || (!openEnded && countedTrials + guestTrials >= trialsTarget)
    /** How many steps a player takes before the turn passes on (Pairs: two cards). One in most games. */
    var stepsPerTurn = 1
    private var stepsThisTurn = 0
    /** Passes the turn on early. */
    fun endTurn() {
        stepsThisTurn = 0
        if (seats.size > 1 && currentItem == null) currentSeat = (currentSeat + 1) % seats.size
    }
    val seat get() = seats[currentSeat]
    val seatIndex get() = currentSeat
    val seatCount get() = seats.size
    val isGroup get() = seats.size > 1

    /** Practice trials logged for one child in this game (retries are extra and not counted). */
    fun countedFor(profileId: String) = log.count { it.profileId == profileId && !it.isRetry } + (listened[profileId] ?: 0)
    /** Listening goes that were played but not saved to the child's progress. */
    private val listened = HashMap<String, Int>()

    /**
     * Listening games: the child picked the sound they heard. One go for each word, with no repeats or retries. It is saved
     * as a scored trial only when [save] is on and the go is the child's own; a grown-up's go is never saved.
     */
    fun completeListening(correct: Boolean, save: Boolean, presentedAt: Long): Boolean =
        completeListening(if (correct) Result.CORRECT else Result.NOT_YET, CompletedBy.LISTENING, save, presentedAt)

    /**
     * A listening answer. Without scoring the app marks it ([CompletedBy.LISTENING]: right first time or not). With
     * scoring on, the grown-up's button gives the result, the same three as in talking games, and it is always saved.
     */
    fun completeListening(result: Result, by: CompletedBy, save: Boolean, presentedAt: Long): Boolean {
        val item = currentItem ?: return false
        if (isFinished) return false
        if (seat.guest) {
            guestTrials++
        } else {
            if (save) {
                val now = clock()
                val trial = Trial(
                    id = newId(), sessionId = session.id, profileId = seat.profile.id, targetId = item.targetId,
                    itemId = item.itemId, customItemId = item.customItemId, itemText = item.display,
                    soundId = item.soundId, position = item.position, level = item.level, promptMode = item.promptMode,
                    modelPlayed = true, repetitionIndex = 1, isRetry = false, result = result,
                    completedBy = by, presentedAt = presentedAt, completedAt = now, scoredAt = now,
                    tzOffsetMin = tzOffsetMin(), gameId = session.gameId, seat = currentSeat,
                )
                sink.write(trial)
                log.add(trial)
            } else {
                listened[seat.profile.id] = (listened[seat.profile.id] ?: 0) + 1
            }
            countedTrials++
        }
        finishStep()
        return true
    }

    /**
     * False when this turn is not anyone's practice: a grown-up joining in, or a child saying a card that belongs to
     * another child's sounds (shared boards such as Pairs). The word is still said, but nothing is logged.
     */
    val turnIsLogged get() = !seat.guest && (currentItem?.let { seat.sequencer.owns(it.targetId) } ?: true)

    /** Finishes a turn that is not logged (see [turnIsLogged]): the game moves on. */
    fun completeUnlogged(): Boolean {
        if (isFinished || currentItem == null || turnIsLogged) return false
        guestTrials += repsThisStep()
        finishStep()
        return true
    }

    /** Repetitions for the current step: the last step may be shorter so the total is exact. */
    private fun repsThisStep() = if (openEnded) repetitions else minOf(repetitions, trialsTarget - stepsDone * repetitions).coerceAtLeast(1)

    /** The item for the next step (or the same item again for a repetition or retry). */
    fun currentOrNext(): PracticeItem {
        currentItem?.let { return it }
        val item = seats[currentSeat].sequencer.next()
        currentItem = item
        repIndex = 1
        retryUsedForItem = false
        return item
    }

    /** Pre-draws items for a board (Pairs). They are then presented with [present]. */
    fun drawBoard(n: Int): List<PracticeItem> {
        // With several children the board is shared out between their word lists, so everyone meets their own sounds.
        val children = seats.filter { !it.guest }.distinctBy { it.profile.id }
        if (children.size < 2) return seats[currentSeat].sequencer.take(n)
        val start = children.indexOfFirst { it.profile.id == seat.profile.id }.coerceAtLeast(0)
        return (0 until n).flatMap { i -> children[(start + i) % children.size].sequencer.take(1) }
    }

    /** Words for the player whose turn it is, to choose from (Feed the Monster). */
    fun drawForTurn(n: Int): List<PracticeItem> = seats[currentSeat].sequencer.take(n)

    /** Presents a specific pre-drawn item for the next step. */
    fun present(item: PracticeItem) {
        currentItem = item
        repIndex = 1
        retryUsedForItem = false
    }

    val repetitionLabel get() = if (repsThisStep() > 1) "$repIndex/${repsThisStep()}" else null
    val canRetry get() = retryPending

    /**
     * Completes the current attempt. In independent play [result] is UNSCORED and [by] CHILD_TAP;
     * in scored play the adult's tap completes the trial (SCR-04). [selfCheck] is the child's own check of their
     * recording, when they made one (Update Brief 4, 2.3).
     */
    fun complete(result: Result, by: CompletedBy, modelPlayed: Boolean, presentedAt: Long, selfCheck: SelfCheck = SelfCheck.NONE): StepOutcome {
        check(!isFinished || retryPending) { "Game already finished" }
        check(turnIsLogged) { "This turn is completed with completeUnlogged()" }
        val item = currentItem ?: error("No item presented")
        val now = clock()
        val isRetry = retryPending
        retryPending = false
        val trial = Trial(
            id = newId(), sessionId = session.id, profileId = seats[currentSeat].profile.id, targetId = item.targetId,
            itemId = item.itemId, customItemId = item.customItemId, itemText = item.display,
            soundId = item.soundId, position = item.position, level = item.level, promptMode = item.promptMode,
            modelPlayed = modelPlayed, repetitionIndex = repIndex, isRetry = isRetry, result = result, completedBy = by,
            presentedAt = presentedAt, completedAt = now, scoredAt = if (result.isScored || result == Result.SKIPPED) now else null,
            tzOffsetMin = tzOffsetMin(), gameId = session.gameId, seat = currentSeat, selfCheck = selfCheck,
        )
        sink.write(trial) // ENG-10: written immediately
        log.add(trial)
        if (isRetry) {
            // A retry is an extra trial, flagged, outside the practice amount (SCR-07).
            return StepOutcome(trial, repeatSameItem = false, stepDone = true, gameDone = isFinished).also { finishStep() }
        }
        countedTrials++
        val more = repIndex < repsThisStep() && !isFinished
        if (!more && result == Result.NOT_YET && session.scored && !retryUsedForItem) retryPending = true
        return if (more) {
            repIndex++
            StepOutcome(trial, repeatSameItem = true, stepDone = false, gameDone = false)
        } else {
            val out = StepOutcome(trial, repeatSameItem = false, stepDone = true, gameDone = isFinished)
            if (!retryPending) finishStep()
            out
        }
    }

    /** SCR-07: bring the same item back once, straight away. */
    fun requestRetry(): PracticeItem? {
        if (!retryPending) return null
        retryUsedForItem = true
        return currentItem
    }

    /** Declines a pending retry (the adult moved on). */
    fun dismissRetry() {
        if (retryPending) {
            retryPending = false
            finishStep()
        }
    }

    /** An adult hid the word on the card: it is not offered again this game. False if it is the only word left. */
    fun hideCurrentItem(): Boolean {
        val item = currentItem ?: return false
        if (item.isSoundCard) return false
        return seats[currentSeat].sequencer.remove(item.identity)
    }

    private fun finishStep() {
        stepsDone++
        currentItem = null
        stepsThisTurn++
        if (stepsThisTurn >= stepsPerTurn) {
            stepsThisTurn = 0
            if (seats.size > 1) currentSeat = (currentSeat + 1) % seats.size
        }
    }

    /** SCR-05: re-mark the last scored trial. */
    fun undoLast(newResult: Result): Trial? {
        val idx = log.indexOfLast { it.completedBy == CompletedBy.ADULT_SCORE }
        if (idx < 0) return null
        val now = clock()
        val updated = log[idx].copy(result = newResult, scoredAt = now, scoreEdited = true)
        log[idx] = updated
        sink.rescore(updated.id, newResult, now)
        return updated
    }

    val lastScored get() = log.lastOrNull { it.completedBy == CompletedBy.ADULT_SCORE }

    /** SCR-08 adult summary: counts by target. */
    fun summary(): Map<String, Stats.Counts> = log.groupBy { it.targetId }.mapValues { (_, t) -> Stats.counts(t) }
}

/** GAM-02 for Ladder Climb: natural dice values that land the token on the top square on the last step. */
class LadderPlan(
    val squares: Int, val ladders: Map<Int, Int>, val slides: Map<Int, Int>, val rolls: List<Int>, val path: List<Int>,
    /** Presents: landing on one moves the counter a few squares on (or, now and then, back). */
    val presents: Map<Int, Int> = emptyMap(),
) {
    companion object {
        /** About 30 squares at the default practice amount; scales with the number of rolls (7.3). */
        fun boardSize(steps: Int) = if (steps <= 4) steps * 5 else (((steps * 2.2) / 10).toInt() * 10).coerceIn(20, 100)

        /** Columns on the board for a given size (the game draws the board with the same number). */
        fun columns(squares: Int) = if (squares <= 30) 6 else if (squares <= 64) 8 else 10

        /**
         * Moves the far end of a ladder or slide so it sits above or below its start on the winding board.
         * A ladder standing up reads far more clearly than one lying across the whole board.
         */
        private fun straighten(a: Int, b: Int, n: Int): Int {
            val cols = columns(n)
            fun row(s: Int) = (s - 1) / cols
            fun col(s: Int) = ((s - 1) % cols).let { if (row(s) % 2 == 0) it else cols - 1 - it }
            fun square(r: Int, c: Int) = r * cols + (if (r % 2 == 0) c else cols - 1 - c) + 1
            val up = b > a
            var r = row(b)
            if (r == row(a)) r += if (up) 1 else -1
            if (r < 0) return b
            // Slides lean one square sideways so they curve.
            val c = if (up) col(a) else if (col(a) + 1 < cols) col(a) + 1 else col(a) - 1
            val s = square(r, c)
            return if (s in 2..n - 2 && s != a && (s > a) == up) s else b
        }

        /**
         * One plan for each player on the same board. The winner lands on the top square on their last roll; the others
         * finish their rolls somewhere below it. [turns] is how many rolls each player gets.
         */
        fun createShared(turns: List<Int>, winner: Int, random: Random = Random.Default): List<LadderPlan> {
            val w = winner.coerceIn(0, turns.size - 1)
            val lead = create(turns[w].coerceAtLeast(1), random)
            return turns.mapIndexed { i, t ->
                if (i == w) lead
                else tryCreate(t.coerceAtLeast(1), lead.squares, random, maxSlides = t.coerceAtLeast(1), finish = false)
                    ?: LadderPlan(lead.squares, lead.ladders, lead.slides, List(t.coerceAtLeast(1)) { 1 }, (1..t.coerceAtLeast(1)).toList())
            }
        }

        /** Where the presents sit and where each one sends the counter. The same for every plan on a board of this size. */
        internal fun presentsFor(n: Int, ladders: Map<Int, Int>, slides: Map<Int, Int>): Map<Int, Int> {
            if (n < 16) return emptyMap()
            val taken = (ladders.keys + ladders.values + slides.keys + slides.values).toMutableSet()
            val out = LinkedHashMap<Int, Int>()
            for ((f, d) in listOf(0.18 to 2, 0.30 to -1, 0.47 to 3, 0.60 to 2, 0.76 to -2, 0.86 to 1)) {
                val a = (n * f).toInt().coerceIn(3, n - 3)
                val b = a + d
                if (b < 2 || b > n - 1 || a in taken || b in taken) continue
                out[a] = b
                taken.add(a); taken.add(b)
            }
            return out
        }

        fun create(steps: Int, random: Random = Random.Default): LadderPlan {
            // Shrink the board until the plan needs at most one slide (slides are gentle and rare, GAM-03).
            var size = boardSize(steps)
            while (true) {
                tryCreate(steps, size, random, maxSlides = 1)?.let { return it }
                size -= 1
                if (size < steps) return tryCreate(steps, steps, random, maxSlides = steps) ?: error("No ladder plan for $steps steps")
            }
        }

        private fun tryCreate(steps: Int, n: Int, random: Random, maxSlides: Int, finish: Boolean = true): LadderPlan? {
            // Three ladders and two slides, spaced along the board (scaled from a 30-square board).
            fun at(f: Double) = (n * f).toInt().coerceIn(2, n - 2)
            fun link(from: Double, to: Double) = at(from).let { a -> a to straighten(a, at(to), n) }
            val ladders = mapOf(link(0.10, 0.37), link(0.43, 0.63), link(0.70, 0.90)).filter { (a, b) -> b > a }
            val slides = mapOf(link(0.53, 0.33), link(0.83, 0.60)).filter { (a, b) -> b < a && a !in ladders }
            val presents = presentsFor(n, ladders, slides)
            fun land(p: Int) = ladders[p] ?: slides[p] ?: presents[p] ?: p
            fun cost(p: Int, d: Int) = if (slides.containsKey(p + d)) 1 else 0
            val inf = Int.MAX_VALUE / 2
            // best[r][p]: fewest slides on a path landing exactly on n from p in exactly r rolls.
            val best = Array(steps + 1) { IntArray(n + 1) { inf } }
            if (finish) best[0][n] = 0 else for (p in 0 until n) best[0][p] = 0
            for (r in 1..steps) for (p in 0 until n) for (d in 1..6) {
                if (p + d > n) continue
                val q = land(p + d)
                if ((q == n) != (finish && r == 1)) continue
                val c = cost(p, d) + best[r - 1][q]
                if (c < best[r][p]) best[r][p] = c
            }
            if (best[steps][0] > maxSlides) return null
            var budget = best[steps][0]
            val rolls = ArrayList<Int>()
            val path = ArrayList<Int>()
            var p = 0
            for (r in steps downTo 1) {
                val options = (1..6).filter { d ->
                    p + d <= n && land(p + d).let { q -> (q == n) == (finish && r == 1) && cost(p, d) + best[r - 1][q] <= budget }
                }
                if (options.isEmpty()) return null
                val pick = options.random(random)
                budget -= cost(p, pick)
                rolls.add(pick)
                p = land(p + pick)
                path.add(p)
            }
            return LadderPlan(n, ladders, slides, rolls, path, presents)
        }
    }
}

/** Treasure Dig layout (7.3): 10 = 2×5, 20 = 4×5, 30 = 5×6; more continue on another beach. */
object DigLayout {
    fun beaches(steps: Int): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var left = steps
        while (left > 0) {
            val take = minOf(left, 30)
            out.add(grid(take))
            left -= take
        }
        return out
    }

    fun grid(mounds: Int): Pair<Int, Int> = when {
        mounds <= 5 -> 1 to mounds
        mounds <= 10 -> 2 to 5
        mounds <= 15 -> 3 to 5
        mounds <= 20 -> 4 to 5
        mounds <= 25 -> 5 to 5
        else -> 5 to 6
    }
}

/** Pairs (7.3): 4 pairs for age 4–5 or unset, 6 pairs for 6–8. */
object PairsRules {
    fun pairsFor(ageBand: AgeBand?) = if (ageBand == AgeBand.OLDER) 6 else 4
}

/** Rocket Builder (7.3): one launch per 10 parts. */
object RocketRules {
    const val PARTS_PER_ROCKET = 10
    fun rockets(steps: Int) = ceil(steps / PARTS_PER_ROCKET.toDouble()).toInt()
}
