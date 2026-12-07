package com.example.speechpractice.core

/**
 * Child self-check (Update Brief 4, 2.3). With "Child checks their own word" on, after the child records a word and hears
 * it back, Pip asks "Did that sound right?" and the child taps thumbs up or "Try again" (an ear). Either way the child
 * gets a star. Then the grown-up scores as usual, and the child's answer is kept with the trial. Kept in step with
 * ios/SpeechCore/ChildSelfCheck.swift.
 */
object ChildSelfCheck {
    const val QUESTION = "Did that sound right?"
    const val YES = "Yes"
    const val TRY_AGAIN = "Try again"
    const val NOTE = "When the child checks their own word, they listen back to their recording and tap thumbs up or try again before the adult scores. " +
        "Agreement compares the two: thumbs up with Correct, try again with Not yet. Words scored With help are left out."

    /**
     * Whether the child and the grown-up agreed about one word: thumbs up with Correct, try again with Not yet. Null when
     * there is nothing to compare: no self-check, not scored, or With help (said with the grown-up's help, so neither
     * answer is clearly right).
     */
    fun agrees(t: Trial): Boolean? = when {
        t.selfCheck == SelfCheck.NONE -> null
        t.result == Result.CORRECT -> t.selfCheck == SelfCheck.THUMBS_UP
        t.result == Result.NOT_YET -> t.selfCheck == SelfCheck.TRY_AGAIN
        else -> null
    }

    data class Agreement(val compared: Int, val agreed: Int) {
        val pct get() = Stats.pct(agreed, compared)
        /** "Child agreed with adult: 75%". */
        val line get() = "Child agreed with adult: ${Stats.whole(pct)}"
        val detail get() = "$agreed of $compared ${if (compared == 1) "word" else "words"} checked by both"
    }

    /** Agreement over [trials], or null when no word was checked by both the child and the grown-up. */
    fun agreement(trials: List<Trial>): Agreement? {
        val a = trials.mapNotNull { agrees(it) }
        return if (a.isEmpty()) null else Agreement(a.size, a.count { it })
    }

    /** True when any trial has the child's own check, so reports show the section (and nothing changes otherwise). */
    fun any(trials: List<Trial>) = trials.any { it.selfCheck != SelfCheck.NONE }

    /** Talking turns only, for a child with the setting on and Record and listen back working. */
    fun on(settings: ProfileSettings, recordOn: Boolean, listening: Boolean) = settings.childSelfCheck && recordOn && !listening
}
