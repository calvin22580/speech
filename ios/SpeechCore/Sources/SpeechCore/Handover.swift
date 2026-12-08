import Foundation

/// Handover notes (Update Brief 4, 3.2): a pinned "Notes for the next adult" box on each child's profile, shown at the start
/// of every scored session with that child until dismissed for that session. Taking a note down archives it, so every note
/// stays in the child's history, dated and signed.
public enum Handover {
    /// The longest name an adult can sign a note with.
    public static let maxAuthor = 40

    /// Quick names to sign with; the adult can type any name instead.
    public static let suggestions = ["Mum", "Dad", "Teacher", "Teaching assistant", "Therapist", "Grandparent"]

    /// Setting: the name last used on this device, filled in for the next note.
    public static let authorKey = "handover_author"

    /// A new note, trimmed to fit, or nil when there is no text.
    public static func newNote(id: String, profileId: String, text: String, author: String, at: Int64, tzOffsetMin: Int) -> HandoverNote? {
        let t = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(HandoverNote.maxText))
        if t.isEmpty { return nil }
        let a = String(author.trimmingCharacters(in: .whitespacesAndNewlines).prefix(maxAuthor))
        return HandoverNote(id: id, profileId: profileId, text: t, author: a, at: at, tzOffsetMin: tzOffsetMin)
    }

    /// The note's "icon": the first letter of the name it is signed with, or "" for an unsigned note.
    public static func initial(_ author: String) -> String {
        guard let c = author.trimmingCharacters(in: .whitespaces).first(where: { $0.isLetter || $0.isNumber }) else { return "" }
        return String(c).uppercased()
    }

    /// Who wrote it and when: "Mum · 7 Dec 2026". An unsigned note is "A grown-up".
    public static func signature(_ n: HandoverNote) -> String {
        let who = n.author.trimmingCharacters(in: .whitespaces)
        return "\(who.isEmpty ? "A grown-up" : who) · \(SetupText.date(Dates.localDay(n.at, n.tzOffsetMin)))"
    }

    /// The note's line in the child's history: "Note for the next adult from Mum: …".
    public static func historyLine(_ n: HandoverNote) -> String {
        let who = n.author.trimmingCharacters(in: .whitespaces)
        return "Note for the next adult" + (who.isEmpty ? "" : " from \(who)") + ": \u{201C}\(n.text)\u{201D}"
    }

    /// When a note was taken down, for the history: "Taken down 9 Dec 2026", or nil while it is still pinned.
    public static func takenDown(_ n: HandoverNote, tzOffsetMin: Int) -> String? {
        n.archivedAt.map { "Taken down " + SetupText.date(Dates.localDay($0, tzOffsetMin)) }
    }

    /// One child's pinned notes, for the card at the start of a session.
    public struct Group: Equatable {
        public let name: String
        public let notes: [HandoverNote]
        public init(name: String, notes: [HandoverNote]) { self.name = name; self.notes = notes }
    }

    /// The card at the start of a session: pinned notes for each child playing, in seat order, newest first. Only in a
    /// scored session, where the adult scoring screen is shown; empty when nobody has a note.
    public static func forSession(scored: Bool, children: [(name: String, notes: [HandoverNote])]) -> [Group] {
        guard scored else { return [] }
        return children.map { c in Group(name: c.name, notes: c.notes.filter { $0.archivedAt == nil }.sorted { $0.at > $1.at }) }
            .filter { !$0.notes.isEmpty }
    }
}
