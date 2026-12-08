import Foundation

/// Low-stimulation mode (Update Brief 4, 2.9). Calm mode was already a per-child setting that stops most movement and
/// all confetti; this adds quieter sound effects and softer colours, and the optional "First, then" board. The bird's
/// voice is never made quieter. Kept in step with android/core/CalmMode.kt.
public enum CalmMode {
    /// Sound effects play at this share of the child's effects volume.
    public static let effectsScale = 0.5
    /// How much colour the child's screens keep (1 is full colour).
    public static let saturation = 0.6

    /// The effects volume to play at: the child's own, halved in calm mode.
    public static func effectsVolume(_ s: ProfileSettings) -> Double { min(max(s.effectsVolume, 0), 1) * (s.calmMode ? effectsScale : 1) }

    /// The voice is never turned down by calm mode.
    public static func voiceVolume(_ s: ProfileSettings) -> Double { min(max(s.voiceVolume, 0), 1) }
}

/// The "First, then" board shown before a game: first the game, then the reward, each ticked when done.
public enum FirstThen {
    public enum Prize: Sendable { case sticker, stars }

    public static let first = "First"
    public static let then = "Then"

    /// What the child will get at the end of a finished game: a sticker, or only stars once today's stickers are used up.
    public static func prize(_ state: RewardState, today: String) -> Prize {
        state.stickerDay != today || (state.stickersToday ?? 0) < RewardRules.stickersPerDay ? .sticker : .stars
    }

    /// What the child got: a sticker if one was won, otherwise stars.
    public static func got(_ sticker: String?) -> Prize { sticker != nil ? .sticker : .stars }

    public static func name(_ p: Prize) -> String { p == .sticker ? "Sticker" : "Stars" }

    /// The sticker a finished game will give next, picked the same way as the reward itself (so the board shows the real
    /// sticker, never a mystery), or nil once today's stickers are used up.
    public static func nextSticker(_ pack: ContentPack, _ state: RewardState, today: String) -> String? {
        guard prize(state, today: today) == .sticker, !pack.stickerPacks.isEmpty else { return nil }
        let stickers = pack.stickerPacks[Int(floorMod(Int64(state.currentWorld), Int64(pack.stickerPacks.count)))].stickers
        guard !stickers.isEmpty else { return nil }
        let owned = Set(state.stickers)
        return stickers.first { !owned.contains($0) } ?? stickers[state.completedGames % stickers.count]
    }

    /// What the bird says over the board.
    public static func spoken(_ game: String, _ p: Prize) -> String {
        "First, \(game.hasSuffix("?") || game.hasSuffix("!") ? game : game + ".") Then, \(p == .sticker ? "a sticker" : "stars")."
    }
}
