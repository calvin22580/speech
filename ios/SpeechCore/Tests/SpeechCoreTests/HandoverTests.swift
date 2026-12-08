import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 3.2: handover notes. Kept in step with android/core/src/test/.../HandoverTest.kt.
final class HandoverTests: XCTestCase {
    // 7 Dec 2026, 21:00 UTC; the UK is on GMT then.
    private let at: Int64 = 1_796_677_200_000

    private func note(_ id: String, _ text: String, author: String = "Mum", at: Int64? = nil, archived: Int64? = nil) -> HandoverNote {
        HandoverNote(id: id, profileId: "p1", text: text, author: author, at: at ?? self.at, tzOffsetMin: 0, archivedAt: archived)
    }

    func testANoteIsTrimmedAndNeedsText() throws {
        XCTAssertNil(Handover.newNote(id: "n", profileId: "p1", text: "   ", author: "Mum", at: at, tzOffsetMin: 0))
        let n = try XCTUnwrap(Handover.newNote(id: "n", profileId: "p1", text: "  He needs the mirror cue for /f/  ", author: "  Miss Khan ", at: at, tzOffsetMin: 60))
        XCTAssertEqual("He needs the mirror cue for /f/", n.text)
        XCTAssertEqual("Miss Khan", n.author)
        XCTAssertEqual(60, n.tzOffsetMin)
        XCTAssertNil(n.archivedAt)
        XCTAssertEqual(HandoverNote.maxText, Handover.newNote(id: "n", profileId: "p1", text: String(repeating: "a", count: 400), author: "", at: at, tzOffsetMin: 0)?.text.count)
        XCTAssertEqual(Handover.maxAuthor, Handover.newNote(id: "n", profileId: "p1", text: "x", author: String(repeating: "b", count: 80), at: at, tzOffsetMin: 0)?.author.count)
    }

    func testNotesAreDatedAndSigned() {
        XCTAssertEqual("M", Handover.initial("mum"))
        XCTAssertEqual("K", Handover.initial(" (Kim)"))
        XCTAssertEqual("", Handover.initial("  "))
        XCTAssertEqual("Mum · 7 Dec 2026", Handover.signature(note("a", "x")))
        XCTAssertEqual("A grown-up · 7 Dec 2026", Handover.signature(note("a", "x", author: " ")))
        XCTAssertEqual("Note for the next adult from Mum: \u{201C}Use the mirror\u{201D}", Handover.historyLine(note("a", "Use the mirror")))
        XCTAssertEqual("Note for the next adult: \u{201C}Use the mirror\u{201D}", Handover.historyLine(note("a", "Use the mirror", author: "")))
        XCTAssertNil(Handover.takenDown(note("a", "x"), tzOffsetMin: 0))
        XCTAssertEqual("Taken down 9 Dec 2026", Handover.takenDown(note("a", "x", archived: at + 2 * 86_400_000), tzOffsetMin: 0))
    }

    func testTheSessionCardShowsPinnedNotesForEachChildWhenScored() {
        let alfie = [note("old", "Older", at: at - 1000), note("new", "Newer"), note("gone", "Taken down", archived: at)]
        let bea = [note("b", "Bea's note")]
        let children: [(name: String, notes: [HandoverNote])] = [("Alfie", alfie), ("Cara", []), ("Bea", bea)]
        let groups = Handover.forSession(scored: true, children: children)
        XCTAssertEqual(["Alfie", "Bea"], groups.map(\.name))
        XCTAssertEqual(["new", "old"], groups[0].notes.map(\.id))
        // Not on a session without the adult scoring screen, and nothing when nobody has a note.
        XCTAssertTrue(Handover.forSession(scored: false, children: children).isEmpty)
        XCTAssertTrue(Handover.forSession(scored: true, children: [("Cara", [])]).isEmpty)
    }
}
