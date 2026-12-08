import Foundation

/// Measuring how the app is used (Update Brief 4, 3.6). Anonymous counts kept on this device for the adult: sessions,
/// minutes and days used each week (worked out from the practice already saved), which games were played, which
/// features were opened (counted as they are opened) and which settings are switched on.
///
/// Nothing leaves the device by itself, and the app has no internet access. When the adult switches on "Share anonymous
/// usage with the developer" (off by default), the grown-ups' home screen offers last week's counts once a week. They are
/// sent only if the adult presses Send, from their own email or messaging app, and they show exactly what goes. The counts
/// never include names, words, accuracy, recordings or anything that identifies the device.
/// Kept in step with android/core's Usage.kt.
public enum Usage {
    /// Device setting: "on" when the adult has chosen to share. Absent (off) by default. Set up in step 1's adult settings.
    public static let shareSetting = AdultSettings.usageSharingKey
    /// Device setting per week (+ that Monday): features opened, "away=1;weekly_summary=2".
    public static let featuresPrefix = "usage_features:"
    /// Device setting per week (+ that Monday): "sent" or "skipped" once that week has been offered.
    public static let offeredPrefix = "usage_offered:"
    /// The most one session counts for, so a game left open doesn't count for hours.
    public static let maxSessionMin = 60
    public static let maxFeedback = 1000
    /// Email subjects. What is sent stays in English: it is read by the developer.
    public static let usageSubject = "Speech Practice: anonymous usage counts"
    public static let feedbackSubject = "Speech Practice feedback"
    private static let dayMs: Int64 = 86_400_000

    /// Features that are counted when they are opened, in the order they are listed. Ids are the same on both apps.
    public static let features: [(id: String, name: String)] = [
        ("progress", "Progress"),
        ("weekly_summary", "Weekly summary"),
        ("new_words_check", "New words check"),
        ("coaching_cards", "Coaching cards"),
        ("session_planner", "Session planner"),
        ("away", "Away from the screen"),
        ("certificates", "Certificates"),
        ("own_words", "Own words and pictures"),
        ("setup_code_create", "Making a setup code"),
        ("setup_code_scan", "Scanning or typing a code"),
        ("group_overview", "Group overview"),
        ("impact_report", "Group impact report"),
        ("profile_export", "Export profile"),
        ("profile_import", "Import profile"),
        ("sticker_book", "Sticker book"),
        ("garden", "Garden"),
        ("feedback", "Send feedback"),
    ]
    private static let featureIds = Set(features.map(\.id))

    public static func featuresKey(_ weekStart: String) -> String { featuresPrefix + weekStart }
    public static func offeredKey(_ weekStart: String) -> String { offeredPrefix + weekStart }

    public static func decode(_ stored: String?) -> [String: Int] {
        var out: [String: Int] = [:]
        for p in (stored ?? "").split(separator: ";") {
            let kv = p.split(separator: "=", omittingEmptySubsequences: false)
            if kv.count == 2, let n = Int(kv[1]) { out[String(kv[0])] = n }
        }
        return out
    }

    public static func encode(_ counts: [String: Int]) -> String {
        counts.filter { $0.value > 0 }.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: ";")
    }

    /// The stored counts with one more opening of `feature`. Unknown features are ignored.
    public static func count(_ stored: String?, _ feature: String) -> String? {
        guard featureIds.contains(feature) else { return stored }
        var c = decode(stored)
        c[feature, default: 0] += 1
        return encode(c)
    }

    /// A saved session: its game and when it started and ended.
    public struct SessionTime: Equatable {
        public let gameId: String
        public let startedAt: Int64
        public let endedAt: Int64?
        public init(gameId: String, startedAt: Int64, endedAt: Int64?) { self.gameId = gameId; self.startedAt = startedAt; self.endedAt = endedAt }
    }

    public struct Week: Equatable {
        public let fromDay: String
        public let toDay: String
        public let sessions: Int
        public let days: Int
        public let minutes: Int
        public let awayLogs: Int
        /// Game id and sessions, most played first.
        public let games: [Pair]
        /// Feature id and times opened, in `features` order.
        public let features: [Pair]
        /// Setting switched on, with how many children have it (0 for a device-wide setting).
        public let switches: [Pair]
    }

    public struct Pair: Equatable {
        public let name: String
        public let count: Int
        public init(_ name: String, _ count: Int) { self.name = name; self.count = count }
    }

    /// The window of start times to read for a week, a day wider on each side so every time zone is covered.
    public static func window(_ weekStart: String) -> (from: Int64, to: Int64) {
        ((Dates.dayNumber(weekStart) - 1) * dayMs, (Dates.dayNumber(weekStart) + 8) * dayMs)
    }

    /// The counts for the week starting `weekStart` (a Monday), with sessions placed on local days by `tzOffsetMin`.
    public static func week(_ weekStart: String, sessions: [SessionTime], tzOffsetMin: Int, features counted: [String: Int], switches: [Pair]) -> Week {
        let toDay = Dates.addDays(weekStart, 6)
        let inWeek = sessions.filter { let d = Dates.localDay($0.startedAt, tzOffsetMin); return d >= weekStart && d <= toDay }
        let away = inWeek.filter { $0.gameId == AwayFromScreen.gameId }
        let games = inWeek.filter { $0.gameId != AwayFromScreen.gameId }
        let cap = Int64(maxSessionMin) * 60_000
        let ms = games.reduce(Int64(0)) { sum, s in sum + (s.endedAt.map { min(max($0 - s.startedAt, 0), cap) } ?? 0) }
        var perGame: [String: Int] = [:]
        for g in games { perGame[g.gameId, default: 0] += 1 }
        return Week(
            fromDay: weekStart, toDay: toDay, sessions: games.count, days: Set(games.map { Dates.localDay($0.startedAt, tzOffsetMin) }).count,
            minutes: Int((ms + 30_000) / 60_000), awayLogs: away.count,
            games: perGame.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }.map { Pair($0.key, $0.value) },
            features: features.compactMap { f in counted[f.id].flatMap { $0 > 0 ? Pair(f.id, $0) : nil } },
            switches: switches
        )
    }

    /// The settings switched on: for each child setting, how many (not archived) children have it; device-wide settings
    /// are listed with 0. `language` is the English name of the grown-ups' language when it isn't English.
    public static func switches(profiles: [Profile], targets: [Target], reminder: Bool, seasonalOff: Bool, pin: Bool,
                                coachingAutomatic: Bool, language: String?) -> [Pair] {
        let kids = profiles.filter { $0.archivedAt == nil }
        let ids = Set(kids.map(\.id))
        let listenFirst = Set(targets.filter { $0.listenFirst && $0.active && ids.contains($0.profileId) }.map(\.profileId)).count
        let perChild = [
            Pair("Calm mode", kids.filter { $0.settings.calmMode }.count),
            Pair("\"First, then\" board", kids.filter { $0.settings.firstThen }.count),
            Pair("Record and listen back", kids.filter { $0.settings.recordPlayback }.count),
            Pair("Child checks their own word", kids.filter { $0.settings.childSelfCheck }.count),
            Pair("Voice trigger", kids.filter { $0.settings.voiceTrigger }.count),
            Pair("Written word under the picture", kids.filter { $0.settings.writtenWord }.count),
            Pair("Favourite theme", kids.filter { $0.theme != nil }.count),
            Pair("Listen first", listenFirst),
        ].filter { $0.count > 0 }
        var device: [Pair] = []
        if reminder { device.append(Pair("Daily practice reminder", 0)) }
        if coachingAutomatic { device.append(Pair("Coaching cards shown automatically", 0)) }
        if pin { device.append(Pair("Adult PIN", 0)) }
        if seasonalOff { device.append(Pair("Seasonal map pictures switched off", 0)) }
        if let language { device.append(Pair("Grown-ups' screens in \(language)", 0)) }
        return perChild + device
    }

    /// The week to offer for sending: last week (Monday to Sunday before `today`), if sharing is on and it hasn't been offered.
    public static func due(today: String, shareOn: Bool, offered: (String) -> String?) -> String? {
        guard shareOn else { return nil }
        let last = Dates.addDays(Dates.weekStart(today), -7)
        return offered(offeredKey(last)) == nil ? last : nil
    }

    /// The text that is sent, exactly as the adult sees it first. Always in English, because it goes to the developer.
    public static func text(_ w: Week, appVersion: String, platform: String, gameName: (String) -> String) -> String {
        var out = [
            usageSubject,
            "Week: \(SetupText.date(w.fromDay)) to \(SetupText.date(w.toDay))",
            "App: \(appVersion), \(platform)",
            "",
            "Sessions: \(w.sessions)",
            "Days used: \(w.days)",
            "Minutes: \(w.minutes)",
            "Practice logged away from the screen: \(w.awayLogs)",
        ]
        if !w.games.isEmpty {
            out += ["", "Games played (sessions):"] + w.games.map { "- \(gameName($0.name)): \($0.count)" }
        }
        if !w.features.isEmpty {
            let names = Dictionary(uniqueKeysWithValues: features.map { ($0.id, $0.name) })
            out += ["", "Features opened:"] + w.features.map { "- \(names[$0.name] ?? $0.name): \($0.count)" }
        }
        if !w.switches.isEmpty {
            out += ["", "Switched on:"] + w.switches.map { $0.count == 0 ? "- \($0.name)" : "- \($0.name): \($0.count) \($0.count == 1 ? "child" : "children")" }
        }
        out += ["", "No names, words, scores, recordings or device details are included."]
        return out.joined(separator: "\n")
    }

    /// The feedback message: a rating out of 5 and the adult's own words.
    public static func feedback(rating: Int?, message: String, appVersion: String, platform: String) -> String {
        var out = ["Speech Practice feedback"]
        if let rating { out.append("Rating: \(rating) out of 5") }
        out += ["App: \(appVersion), \(platform)", "", String(message.trimmingCharacters(in: .whitespacesAndNewlines).prefix(maxFeedback))]
        return out.joined(separator: "\n")
    }
}
