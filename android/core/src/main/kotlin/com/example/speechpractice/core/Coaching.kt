package com.example.speechpractice.core

/**
 * Coaching cards for the grown-up (Update Brief 4, 1.3). Kept in step with ios/SpeechCore/Coaching.swift.
 *
 * Each sound's card comes from content/coaching_cards.csv. Any part a sound leaves blank takes the default card's text,
 * and a sound with no card of its own gets the default card on its own (marked [Card.general]).
 */
object Coaching {
    const val DEFAULT = "default"

    /** A card ready to show: every part filled in. */
    data class Card(
        val soundId: String,
        val howMade: String,
        val cues: List<String>,
        val respond: String,
        val scoring: String,
        /** The side-view mouth picture, or null until it is supplied. */
        val mouth: String?,
        /** True while the wording still waits for the speech and language therapy lead's approval. */
        val draft: Boolean,
        /** True when the sound has no card of its own and these are the general tips. */
        val general: Boolean,
    )

    /** The card for a sound, or null when the content has no coaching cards at all. */
    fun card(pack: ContentPack, soundId: String): Card? = card(pack.coachingCards, soundId)

    /** The card for a sound from a list of cards (the content's own, or a test's). */
    fun card(cards: List<CoachingCard>, soundId: String): Card? {
        val d = cards.firstOrNull { it.sound == DEFAULT }
        val c = cards.firstOrNull { it.sound == soundId && soundId != DEFAULT }
        if (d == null && c == null) return null
        fun pick(own: String?, fallback: String?) = own?.takeIf { it.isNotBlank() } ?: fallback.orEmpty()
        val usesDefault = c == null || c.howMade.isBlank() || c.cues.isEmpty() || c.respond.isBlank() || c.scoring.isBlank()
        return Card(
            soundId = soundId,
            howMade = pick(c?.howMade, d?.howMade),
            cues = c?.cues?.takeIf { it.isNotEmpty() } ?: d?.cues.orEmpty(),
            respond = pick(c?.respond, d?.respond),
            scoring = pick(c?.scoring, d?.scoring),
            mouth = c?.mouth,
            draft = c?.status == "placeholder" || (usesDefault && d?.status == "placeholder"),
            general = c == null,
        )
    }

    /** Sounds listed under Settings, Help for adults: every sound that can be practised, in the content's order. */
    fun listed(pack: ContentPack): List<SoundDef> = if (pack.coachingCards.isEmpty()) emptyList() else pack.targetableSounds

    /**
     * Whether to open a sound's card by itself, just before the grown-up scores that sound for the first time: only
     * when automatic cards are on, the card has not been shown for that sound before, and there is a card to show.
     */
    fun showAutomatically(pack: ContentPack, soundId: String, automaticOn: Boolean, alreadyShown: Boolean) =
        automaticOn && !alreadyShown && card(pack, soundId) != null
}
