import Foundation

/// The weekly summary for parents (Update Brief 4, 1.4): a plain-English page about one child's week, separate from the
/// detailed report. Words and days practised, each sound's accuracy against the week before, the latest new words check,
/// rewards earned, and one idea to try away from the screen. Positive, factual wording only: a drop in accuracy is never
/// called out. Kept in step with android/core/WeeklySummary.kt.
public enum WeeklySummary {
    public static let downNote = "Accuracy varies from week to week; keep practising."
    public static let foot = "Figures come from practice in the app, scored by a grown-up. This is a practice tool, not an assessment."
    public static let dayNames = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]

    /// 0 = Monday … 6 = Sunday. 1970-01-01 was a Thursday.
    public static func weekday(_ day: String) -> Int {
        let n = (Dates.dayNumber(day) + 3) % 7
        return Int(n < 0 ? n + 7 : n)
    }

    /// The last day of the week the home screen shows: the latest `summaryDay` (0 = Monday … 6 = Sunday) on or before `today`.
    public static func periodEnd(_ today: String, summaryDay: Int) -> String {
        let back = ((weekday(today) - min(max(summaryDay, 0), 6)) % 7 + 7) % 7
        return Dates.addDays(today, -back)
    }

    /// Setting that remembers the last week whose summary was opened or put away on the home screen.
    public static func seenKey(_ profileId: String) -> String { "summary_seen:\(profileId)" }

    /// The week (its last day) to offer on the home screen, or nil. A summary appears on the chosen day and stays until
    /// it is opened or put away, until the next one replaces it. Only for a child who had practised by then.
    public static func due(_ today: String, summaryDay: Int, seen: String?, firstPractice: String?) -> String? {
        let end = periodEnd(today, summaryDay: summaryDay)
        guard seen != end, let first = firstPractice, first <= end else { return nil }
        return end
    }

    /// The name on the summary and its file: the first name only.
    public static func firstName(_ nickname: String) -> String {
        nickname.split(whereSeparator: { $0.isWhitespace }).first.map(String.init) ?? AdultText.t("Your child")
    }

    /// "/k/ at the start of words", or "/sp/" for a cluster.
    public static func targetName(_ pack: ContentPack, _ t: Target) -> String {
        let sound = SetupText.sound(pack, t.soundId)
        return (pack.soundById[t.soundId]?.isCluster ?? false) ? sound : "\(sound) \(SetupText.place(t.position))"
    }

    public struct TargetLine: Equatable {
        public let name: String
        public let lastWeek: Stats.Counts
        public let thisWeek: Stats.Counts
        public var last: String? { lastWeek.pctCorrect.map { Stats.whole($0) } }
        public var now: String? { thisWeek.pctCorrect.map { Stats.whole($0) } }
        /// True only when both weeks were scored and this week's whole-number figure is lower.
        public var down: Bool {
            guard lastWeek.scored > 0, thisWeek.scored > 0 else { return false }
            return (Int(Stats.whole(thisWeek.pctCorrect).dropLast()) ?? 0) < (Int(Stats.whole(lastWeek.pctCorrect).dropLast()) ?? 0)
        }
    }

    public struct CheckLine: Equatable {
        public let name: String
        public let day: String
        public let counts: Stats.Counts
    }

    public struct Rewards: Equatable {
        public let stars: Int
        public let vehicles: [String]
        public let stickers: Int
        public let items: [AvatarItem]
        public var any: Bool { stars > 0 || !vehicles.isEmpty || stickers > 0 || !items.isEmpty }
    }

    public struct Summary: Equatable {
        public let child: String
        public let fromDay: String
        public let toDay: String
        public let words: Int
        public let days: Int
        public let targets: [TargetLine]
        public let check: CheckLine?
        public let rewards: Rewards
        public let idea: String?
    }

    /// The summary of the 7 days ending `toDay`. `trials` are all the child's practice trials, in the app and away from the
    /// screen; `finishedGames` has one local day for each finished game (for stickers); `starsNow` is the child's star
    /// count today, used to work out which dress-up items were opened that week.
    public static func build(_ pack: ContentPack, nickname: String, targets: [Target], trials: [Trial], checks: [NewWordsCheckResult],
                             finishedGames: [String], goalDays: Set<String>, starsNow: Int, toDay: String, idea: String?, theme: String? = nil) -> Summary {
        let from = Dates.addDays(toDay, -6)
        let lastFrom = Dates.addDays(toDay, -13), lastTo = Dates.addDays(toDay, -7)
        let practice = trials.filter { $0.source != .newWordsCheck }
        let week = practice.filter { $0.localDay >= from && $0.localDay <= toDay }
        // Accuracy uses in-app practice only, like the reports.
        let inApp = practice.filter { $0.source == .game }
        let lines: [TargetLine] = targets.filter { $0.active && $0.status == .active && !ListeningRules.isListening($0.id) }.compactMap { t in
            let mine = inApp.filter { $0.targetId == t.id }
            let last = Stats.counts(mine.filter { $0.localDay >= lastFrom && $0.localDay <= lastTo })
            let now = Stats.counts(mine.filter { $0.localDay >= from && $0.localDay <= toDay })
            return last.scored == 0 && now.scored == 0 ? nil : TargetLine(name: targetName(pack, t), lastWeek: last, thisWeek: now)
        }
        let byId = Dictionary(targets.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        let check = NewWordsCheck.runs(checks.filter { $0.localDay <= toDay }).last.map { r -> CheckLine in
            let first = r.words[0]
            let name = byId[r.targetId].map { targetName(pack, $0) }
                ?? targetName(pack, Target(id: "", profileId: "", soundId: first.soundId, position: first.position, level: .words, startedAt: 0))
            return CheckLine(name: name, day: r.day, counts: r.counts)
        }
        let checksInWeek = checks.filter { $0.localDay >= from && $0.localDay <= toDay }.count
        let starsAfter = practice.filter { $0.localDay > toDay }.count + checks.filter { $0.localDay > toDay }.count
        let starsEnd = max(starsNow - starsAfter, 0)
        let starsWeek = week.count + checksInWeek
        let starsStart = max(starsEnd - starsWeek, 0)
        let wordsBefore = practice.filter { $0.localDay < from }.count
        let vehicles = (VehicleRules.unlocked(wordsBefore)..<max(VehicleRules.unlocked(wordsBefore), VehicleRules.unlocked(wordsBefore + week.count))).map { VehicleRules.names[$0] }
        var perDay: [String: Int] = [:]
        for d in finishedGames where d >= from && d <= toDay { perDay[d, default: 0] += 1 }
        let gameStickers = perDay.values.reduce(0) { $0 + min($1, RewardRules.stickersPerDay) }
        let stickers = gameStickers + goalDays.filter { $0 >= from && $0 <= toDay }.count
        // Dress-up items the child can actually wear: the everyday ones and their favourite theme's (Update Brief 4, 2.6).
        let items = pack.avatarItems.filter { $0.stars > starsStart && $0.stars <= starsEnd && ($0.theme == nil || $0.theme == theme) }
        return Summary(child: firstName(nickname), fromDay: from, toDay: toDay, words: week.count, days: Stats.practiceDays(week), targets: lines,
                       check: check, rewards: Rewards(stars: starsWeek, vehicles: vehicles, stickers: stickers, items: items), idea: idea)
    }

    /// One idea to try away from the screen: a word hunt if there is one, otherwise a routine card's first sentence.
    public static func idea<R: RandomNumberGenerator>(_ pack: ContentPack, _ targets: [Target], words: (Target) -> [PackItem], using random: inout R) -> String? {
        if let h = AwayFromScreen.wordHunts(pack, targets, words: words, using: &random).randomElement(using: &random) {
            return AwayFromScreen.huntText(pack, h)
        }
        guard let card = AwayFromScreen.routineCards(pack, targets, words: words, using: &random).randomElement(using: &random) else { return nil }
        return AdultText.f("{routine}: try saying “{sentence}”", [("routine", AdultText.t(card.routine.name)), ("sentence", card.sentences[0])])
    }

    public enum Style: String { case title, dates, big, heading, label, text, note }

    public struct Line: Equatable {
        public let style: Style
        public let text: String
        public init(_ style: Style, _ text: String) { self.style = style; self.text = text }
    }

    /// "1 Dec to 7 Dec 2026", or "29 Dec 2025 to 4 Jan 2026" across a new year.
    public static func dates(_ from: String, _ to: String) -> String {
        let f = SetupText.date(from)
        let short = from.prefix(4) == to.prefix(4) ? String(f[..<(f.lastIndex(of: " ") ?? f.endIndex)]) : f
        return AdultText.f("{from} to {to}", [("from", short), ("to", SetupText.date(to))])
    }

    /// "{n} word practised" or "{n} words practised", translated. Translations use wording that suits any number.
    private static func count(_ n: Int, _ one: String, _ many: String) -> String { AdultText.f(n == 1 ? one : many, [("n", n)]) }

    /// Everything on the summary, in order, for the screen, the picture and the PDF.
    public static func lines(_ s: Summary) -> [Line] {
        var out: [Line] = [Line(.title, AdultText.f("{child}'s week", [("child", s.child)])), Line(.dates, dates(s.fromDay, s.toDay))]
        if s.words == 0 {
            out.append(Line(.text, AdultText.t("No practice this week. A few minutes together, whenever suits you, is a great start.")))
        } else {
            out.append(Line(.big, count(s.words, "{n} word practised", "{n} words practised")))
            out.append(Line(.big, count(s.days, "{n} day of practice", "{n} days of practice")))
        }
        if !s.targets.isEmpty {
            out.append(Line(.heading, AdultText.t("Accuracy (% Correct)")))
            for t in s.targets {
                out.append(Line(.label, t.name))
                if let last = t.last, let now = t.now {
                    out.append(Line(.text, AdultText.f("Last week {last} → this week {now}", [("last", last), ("now", now)])))
                } else if let now = t.now {
                    out.append(Line(.text, AdultText.f("This week {now}", [("now", now)])))
                } else {
                    out.append(Line(.text, AdultText.f("Last week {last}. No scored practice this week.", [("last", t.last ?? "–")])))
                }
                if t.down { out.append(Line(.note, AdultText.t(downNote))) }
            }
        }
        if let c = s.check {
            out.append(Line(.heading, AdultText.t("New words check")))
            out.append(Line(.label, c.name))
            out.append(Line(.text, AdultText.f("{date}: {correct} of {scored} words Correct ({percent})", [("date", SetupText.date(c.day)), ("correct", c.counts.correct), ("scored", c.counts.scored), ("percent", Stats.whole(c.counts.pctCorrect))])))
        }
        out.append(Line(.heading, AdultText.t("Rewards this week")))
        if !s.rewards.any { out.append(Line(.text, AdultText.f("Stars, stickers and vehicles appear here as {child} practises.", [("child", s.child)]))) }
        if s.rewards.stars > 0 { out.append(Line(.text, "⭐ " + count(s.rewards.stars, "{n} star", "{n} stars"))) }
        if s.rewards.stickers > 0 { out.append(Line(.text, "🌟 " + count(s.rewards.stickers, "{n} sticker", "{n} stickers"))) }
        for v in s.rewards.vehicles { out.append(Line(.text, "🚗 " + AdultText.f("New vehicle: {name}", [("name", v)]))) }
        if !s.rewards.items.isEmpty { out.append(Line(.text, AdultText.t("New dress-up items:") + " " + s.rewards.items.map(\.emoji).joined(separator: " "))) }
        if let idea = s.idea {
            out.append(Line(.heading, AdultText.t("Try this week, away from the screen")))
            out.append(Line(.text, idea))
        }
        out.append(Line(.note, AdultText.t(foot)))
        return out
    }

    /// The summary as a one-page PDF, in large friendly text.
    public static func html(appName: String, _ lines: [Line]) -> String {
        var sb = """
        <!doctype html><html\(AdultText.rtl ? " dir=\"rtl\"" : "")><head><meta charset="utf-8"><style>
        @page { size: A4; margin: 16mm; }
        body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; color: #1d2b24; font-size: 15pt; }
        .title { font-size: 30pt; font-weight: 800; color: #157A52; margin: 0; } .dates { font-size: 14pt; color: #555; margin: 2pt 0 12pt; }
        .big { font-size: 22pt; font-weight: 700; margin: 4pt 0; } .heading { font-size: 17pt; font-weight: 800; margin: 16pt 0 4pt; border-bottom: 2px solid #157A52; }
        .label { font-weight: 700; margin: 8pt 0 0; } .text { margin: 2pt 0; } .note { font-size: 12pt; color: #555; margin: 3pt 0; }
        .app { font-size: 10pt; color: #777; margin-top: 18pt; }
        </style></head><body>
        """
        for l in lines { sb += "<p class=\(l.style.rawValue)>\(ReportHtml.h(l.text))</p>" }
        sb += "<p class=app>\(ReportHtml.h(appName))</p></body></html>"
        return sb
    }
}
