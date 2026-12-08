import Foundation

/// The grown-up's practice reminder (Update Brief 4, 2.11): off by default, at the time and on the days the grown-up
/// picks, with friendly wording and no guilt. It goes to the grown-up only, is made on the device, and is skipped on a
/// day when the practice has already happened. The time and days are kept in `AdultSettings`. Kept in step with
/// android/core/Reminders.kt.
public enum Reminders {
    public static let title = "Speech practice"
    /// The time offered when reminders are first switched on: 4:30 in the afternoon.
    public static let defaultMinutes = 16 * 60 + 30
    public static let weekdays: Set<Int> = [0, 1, 2, 3, 4]
    public static let weekend: Set<Int> = [5, 6]
    public static let dayShort = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
    /// At most this many children are named; with more, the reminder names nobody.
    public static let maxNames = 2

    /// "4:30 pm", "12:00 pm" (midday), "12:15 am".
    public static func timeLabel(_ minutes: Int) -> String {
        let m = min(max(minutes, 0), 1439)
        let h = m / 60
        let h12 = h % 12 == 0 ? 12 : h % 12
        return "\(h12):" + (m % 60 < 10 ? "0" : "") + "\(m % 60) " + (h < 12 ? "am" : "pm")
    }

    /// "every day", "weekdays", "weekends", "Mondays", or "Mon, Wed and Fri".
    public static func daysLabel(_ days: Set<Int>) -> String {
        let d = days.filter { (0...6).contains($0) }.sorted()
        if d.count == 7 || d.isEmpty { return "every day" }
        if Set(d) == weekdays { return "weekdays" }
        if Set(d) == weekend { return "weekends" }
        if d.count == 1 { return ["Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays"][d[0]] }
        return d.dropLast().map { dayShort[$0] }.joined(separator: ", ") + " and " + dayShort[d.last!]
    }

    /// "Weekdays at 4:30 pm", or "Off".
    public static func summary(_ s: AdultSettings) -> String {
        guard let m = s.reminderMinutes else { return "Off" }
        let days = daysLabel(s.reminderDays)
        return String(days.prefix(1)).uppercased() + String(days.dropFirst()) + " at " + timeLabel(m)
    }

    /// The children the reminder names: the child this device is kept for, otherwise every child when there are one or
    /// two (archived children left out). With more children it names nobody.
    public static func named(_ profiles: [Profile], lockedProfileId: String?) -> [Profile] {
        if let locked = profiles.first(where: { $0.id == lockedProfileId }) { return [locked] }
        let current = profiles.filter { $0.archivedAt == nil }
        return (1...maxNames).contains(current.count) ? current : []
    }

    /// "Time for a quick 3-minute practice with Alfie?" First names only.
    public static func message(_ names: [String]) -> String {
        let first = names.map { WeeklySummary.firstName($0) }
        switch first.count {
        // The reminder is for the grown-up, so it follows the language picked for the grown-ups' screens (3.4).
        case 0: return AdultText.t("Time for a quick 3-minute practice?")
        case 1: return AdultText.f("Time for a quick 3-minute practice with {name}?", [("name", first[0])])
        default:
            let names = AdultText.f("{list} and {last}", [("list", first.dropLast().joined(separator: ", ")), ("last", first.last!)])
            return AdultText.f("Time for a quick 3-minute practice with {names}?", [("names", names)])
        }
    }

    /// 0 = Monday … 6 = Sunday.
    public static func weekday(_ day: String) -> Int { Dates.weekday(day) }

    /// Whether the reminder is on for this day of the week.
    public static func onDay(_ s: AdultSettings, _ day: String) -> Bool {
        s.reminderMinutes != nil && (s.reminderDays.isEmpty ? AdultSettings.allDays : s.reminderDays).contains(weekday(day))
    }

    /// Whether today's practice has already happened, so the reminder is skipped: every child it names has practised,
    /// or, when it names nobody, any child has.
    public static func alreadyPractised(_ namedIds: [String], _ practisedToday: Set<String>) -> Bool {
        namedIds.isEmpty ? !practisedToday.isEmpty : namedIds.allSatisfy { practisedToday.contains($0) }
    }

    /// The next `count` days (yyyy-mm-dd) the reminder shows, starting today. Today is left out once its time has passed
    /// (`nowMinutes` is minutes after local midnight) or when `skipToday` (the practice has already happened).
    public static func upcoming(_ s: AdultSettings, today: String, nowMinutes: Int, skipToday: Bool, count: Int) -> [String] {
        guard let at = s.reminderMinutes else { return [] }
        var out: [String] = []
        var i = skipToday || nowMinutes >= at ? 1 : 0
        while out.count < count && i < 7 * (count + 1) {
            let d = Dates.addDays(today, i)
            if onDay(s, d) { out.append(d) }
            i += 1
        }
        return out
    }
}
