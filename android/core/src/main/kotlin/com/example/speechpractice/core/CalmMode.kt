package com.example.speechpractice.core

/**
 * Low-stimulation mode (Update Brief 4, 2.9). Calm mode was already a per-child setting that stops most movement and
 * all confetti; this adds quieter sound effects and softer colours, and the optional "First, then" board. The bird's
 * voice is never made quieter. Kept in step with ios/SpeechCore/CalmMode.swift.
 */
object CalmMode {
    /** Sound effects play at this share of the child's effects volume. */
    const val EFFECTS_SCALE = 0.5f
    /** How much colour the child's screens keep (1 is full colour). */
    const val SATURATION = 0.6f

    /** The effects volume to play at: the child's own, halved in calm mode. */
    fun effectsVolume(s: ProfileSettings) = s.effectsVolume.coerceIn(0f, 1f) * (if (s.calmMode) EFFECTS_SCALE else 1f)

    /** The voice is never turned down by calm mode. */
    fun voiceVolume(s: ProfileSettings) = s.voiceVolume.coerceIn(0f, 1f)
}

/** The "First, then" board shown before a game: first the game, then the reward, each ticked when done. */
object FirstThen {
    enum class Prize { STICKER, STARS }

    const val FIRST = "First"
    const val THEN = "Then"

    /** What the child will get at the end of a finished game: a sticker, or only stars once today's stickers are used up. */
    fun prize(state: RewardState, today: String): Prize =
        if (state.stickerDay != today || state.stickersToday < RewardRules.STICKERS_PER_DAY) Prize.STICKER else Prize.STARS

    /** What the child got: a sticker if one was won, otherwise stars. */
    fun got(sticker: String?): Prize = if (sticker != null) Prize.STICKER else Prize.STARS

    fun name(p: Prize) = if (p == Prize.STICKER) "Sticker" else "Stars"

    /**
     * The sticker a finished game will give next, picked the same way as the reward itself (so the board shows the real
     * sticker, never a mystery), or null once today's stickers are used up.
     */
    fun nextSticker(pack: ContentPack, state: RewardState, today: String): String? {
        if (prize(state, today) == Prize.STARS || pack.stickerPacks.isEmpty()) return null
        val stickers = pack.stickerPacks[Math.floorMod(state.currentWorld, pack.stickerPacks.size)].stickers
        if (stickers.isEmpty()) return null
        val owned = state.stickers.toSet()
        return stickers.firstOrNull { it !in owned } ?: stickers[state.completedGames % stickers.size]
    }

    /** What the bird says over the board. */
    fun spoken(game: String, p: Prize) =
        "First, ${if (game.endsWith("?") || game.endsWith("!")) game else "$game."} Then, ${if (p == Prize.STICKER) "a sticker" else "stars"}."
}
