import Foundation

/// Milestone certificates and "Mark this sound as achieved" (Update Brief 4, 2.10). A printable A4 certificate for each
/// vehicle unlocked, each caterpillar finished, and each sound a grown-up marks as achieved. A certificate shows the
/// child's first name, their character and the achievement, and nothing else about the child. Kept in step with
/// android/core's Certificates.kt.
public enum Certificates {
    public enum Kind: Int, Sendable { case achieved, vehicle, caterpillar }

    public struct Certificate: Identifiable, Equatable, Sendable {
        /// "ach:<target id>", "veh:<vehicle number>" or "cat:<session id>": the same certificate keeps the same id.
        public let id: String
        public var kind: Kind
        /// The day it was earned, yyyy-mm-dd.
        public let day: String
        /// The sound ("/k/ at the start of words") or the vehicle's name. Unused for a caterpillar.
        public let name: String
        /// Words practised (vehicle) or caterpillar parts.
        public let count: Int
        /// The achievement's picture: a vehicle picture, or an emoji.
        public var picture: String
        /// A caterpillar grown with other players.
        public var together = false

        /// Drawn when there is no picture file: vehicles have their own drawings, so a car stands in for them.
        public var emoji: String { kind == .vehicle ? "🚗" : picture }

        /// The line in the list of certificates.
        public var label: String {
            switch kind {
            case .achieved: return "Achieved: \(name)"
            case .vehicle: return "\(name) (\(count) words)"
            case .caterpillar: return together ? "Caterpillar, \(count) words said" : "Caterpillar, \(count) parts long"
            }
        }

        /// The achievement, as written on the certificate.
        public func sentence(_ first: String) -> String {
            switch kind {
            case .achieved: return "\(first) has achieved \(name)."
            case .vehicle: return "\(first) has practised \(count) words and unlocked the \(name.lowercased())."
            case .caterpillar: return together ? "\(first) helped grow a caterpillar, saying \(count) words." : "\(first) grew a caterpillar \(count) parts long."
            }
        }
    }

    public static let heading = "Certificate"
    public static let achievedPicture = "🏆"
    public static let caterpillarPicture = "🐛"
    private static let months = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]

    /// "7 December 2026".
    public static func longDate(_ day: String) -> String {
        let p = day.split(separator: "-").compactMap { Int($0) }
        guard p.count == 3, (1...12).contains(p[1]) else { return day }
        return "\(p[2]) \(months[p[1] - 1]) \(p[0])"
    }

    /// Sounds marked as achieved. `tzOffsetMin` is the device's, as the achieved time is kept without one.
    public static func achieved(_ pack: ContentPack, targets: [Target], tzOffsetMin: Int) -> [Certificate] {
        targets.compactMap { t in
            guard t.status == .achieved, let at = t.achievedAt else { return nil }
            return Certificate(id: "ach:\(t.id)", kind: .achieved, day: Dates.localDay(at, tzOffsetMin), name: WeeklySummary.targetName(pack, t), count: 0, picture: achievedPicture)
        }
    }

    /// One for each vehicle, on the day the child said the word that unlocked it. `trials` are all of the child's words, away from the screen included.
    public static func vehicles(_ trials: [Trial]) -> [Certificate] {
        let words = trials.sorted { $0.completedAt < $1.completedAt }
        let n = VehicleRules.unlocked(words.count)
        return (0..<n).map { i in
            let count = (i + 1) * VehicleRules.wordsEach
            return Certificate(id: "veh:\(i + 1)", kind: .vehicle, day: words[count - 1].localDay, name: VehicleRules.names[i], count: count, picture: VehicleRules.ids[i])
        }
    }

    /// One for each caterpillar the child finished (gave it its tail). The length is the words said in that game.
    public static func caterpillars(_ sessions: [Session], trials: [Trial]) -> [Certificate] {
        let bySession = Dictionary(grouping: trials.filter { !$0.isRetry }, by: \.sessionId)
        return sessions.filter { $0.gameId == "caterpillar" && $0.endReason == "finished" }.compactMap { s in
            guard let said = bySession[s.id], let last = said.max(by: { $0.completedAt < $1.completedAt }) else { return nil }
            return Certificate(id: "cat:\(s.id)", kind: .caterpillar, day: last.localDay, name: "", count: said.count, picture: caterpillarPicture,
                               together: s.players.count > 1)
        }
    }

    /// Everything the child has earned, newest first.
    public static func all(_ pack: ContentPack, targets: [Target], sessions: [Session], trials: [Trial], away: [Trial], tzOffsetMin: Int) -> [Certificate] {
        (achieved(pack, targets: targets, tzOffsetMin: tzOffsetMin) + vehicles(trials + away) + caterpillars(sessions, trials: trials)).sorted { a, b in
            if a.day != b.day { return a.day > b.day }
            if a.kind != b.kind { return a.kind.rawValue < b.kind.rawValue }
            return a.count > b.count
        }
    }

    // MARK: mark as achieved

    /// The sound moves to the Achieved list: it stops coming up in games, and all of its practice stays.
    public static func markAchieved(_ t: Target, now: Int64) -> Target {
        var a = t
        a.status = .achieved; a.achievedAt = now; a.active = false; a.endedAt = now
        return a
    }

    /// Back from the Achieved list to practise again.
    public static func practiseAgain(_ t: Target) -> Target {
        var a = t
        a.status = .active; a.achievedAt = nil; a.active = true; a.endedAt = nil
        return a
    }

    public static func achievedHistory(_ pack: ContentPack, _ t: Target) -> String { "\(WeeklySummary.targetName(pack, t)): marked as achieved" }
    public static func practiseAgainHistory(_ pack: ContentPack, _ t: Target) -> String { "\(WeeklySummary.targetName(pack, t)): moved back from Achieved to practise again" }

    private static func h(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;").replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
    }

    /// A picture for the certificate: a data: URL drawn as an image, or an emoji drawn as text.
    private static func img(_ ref: String?, _ fallback: String, _ cls: String) -> String {
        if let ref, ref.hasPrefix("data:") { return "<img class=\(cls) src=\"\(ref)\">" }
        return "<div class='\(cls) emoji'>\(h(fallback))</div>"
    }

    /// One A4 page, landscape. `character` and `prize` are data: URLs when the platform has the drawing, otherwise the
    /// emojis are used. Only the first name is used.
    public static func html(appName: String, nickname: String, _ c: Certificate, character: String?, characterEmoji: String, prize: String?) -> String {
        let first = WeeklySummary.firstName(nickname)
        return """
        <!doctype html><html><head><meta charset="utf-8"><style>
        @page { size: A4 landscape; margin: 10mm; }
        html, body { margin: 0; height: 100%; }
        body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; color: #1d2b24; }
        .frame { box-sizing: border-box; height: 180mm; overflow: hidden; page-break-inside: avoid; border: 3mm solid #1F9D6B; border-radius: 8mm; padding: 6mm; }
        .inner { box-sizing: border-box; height: 100%; border: 0.8mm solid #FFB627; border-radius: 5mm; text-align: center; padding: 8mm 14mm; display: flex; flex-direction: column; justify-content: center; }
        .heading { font-size: 18pt; letter-spacing: 6pt; text-transform: uppercase; color: #157A52; font-weight: 800; margin: 0; }
        .name { font-size: 40pt; font-weight: 800; margin: 4mm 0 2mm; }
        .pics { margin: 4mm 0; }
        .char, .prize { display: inline-block; vertical-align: middle; margin: 0 8mm; }
        img.char { width: 52mm; height: 52mm; border-radius: 50%; border: 1.5mm solid #1F9D6B; background: #fff; object-fit: contain; }
        img.prize { width: 60mm; height: 52mm; object-fit: contain; }
        .emoji { font-size: 96pt; line-height: 52mm; }
        .what { font-size: 24pt; font-weight: 700; margin: 4mm 0 2mm; }
        .date { font-size: 14pt; color: #555; margin: 2mm 0; }
        .app { font-size: 10pt; color: #777; margin-top: 4mm; }
        </style></head><body><div class=frame><div class=inner>
        <p class=heading>\(h(heading))</p>
        <p class=name>Well done, \(h(first))!</p>
        <div class=pics>\(img(character, characterEmoji, "char"))\(img(prize, c.emoji, "prize"))</div>
        <p class=what>\(h(c.sentence(first)))</p>
        <p class=date>\(h(longDate(c.day)))</p>
        <p class=app>\(h(appName))</p>
        </div></div></body></html>
        """
    }
}
