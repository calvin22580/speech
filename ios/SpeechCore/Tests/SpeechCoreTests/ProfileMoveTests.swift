import Foundation
import XCTest
@testable import SpeechCore

// Update Brief 4, 3.3: moving profiles. Kept in step with android/core/src/test/.../ProfileMoveTest.kt.

/// Made with Python (hashlib PBKDF2, zlib raw deflate, cryptography AES-GCM), so both apps are checked against a third.
private let reference =
    "U1BNT1ZFAQAAA+gAAQIDBAUGBwgJCgsMDQ4PZGVmZ2hpamtsbW5vWuCCPDfZCfoeLsm76o5HJTelOwyog4APvnJZ+RuCP0/VkDOpoTY2z7d5JgDTnll3QTi0z2ngjhElwOr3" +
    "KHCMnQpO+djQ4QK3Y60xI9qLanVbMiszp5+4uvFS2ZMBt1jKyTnve+UDB64YiANRMx7fsZTHI1o2cvBflk5eav6wxfHMeMlU6C7XCVqEMgdQe9HW3gQ/mYei7R9fHXZfGXO78a8KRQ=="
private let referenceJson =
    "{\"type\":\"speech-practice-profiles\",\"format\":1,\"createdAt\":1765152000000,\"appVersion\":\"test\",\"recordings\":false," +
    "\"tables\":{\"profiles\":{\"columns\":[\"id\",\"nickname\"],\"rows\":[[\"p1\",\"Zoë\"]]}}}"

private func s(_ v: String) -> ProfileMove.Value { .text(v) }
private func i(_ v: Int64) -> ProfileMove.Value { .int(v) }

private func bundle() -> ProfileMove.Bundle {
    let null = ProfileMove.Value.null
    let tables: ProfileMove.Tables = [
        "profiles": [
            ["id": s("a"), "nickname": s("Alfie"), "grp": s("Robins"), "growth_level": i(2), "archived_at": null],
            ["id": s("b"), "nickname": s("Maya"), "grp": s("Robins"), "growth_level": i(0), "archived_at": null],
        ],
        "targets": [
            ["id": s("ta"), "profile_id": s("a"), "sound_id": s("k"), "started_at": i(100), "ended_at": null, "achieved_at": null],
            ["id": s("tb"), "profile_id": s("b"), "sound_id": s("s"), "started_at": i(100), "ended_at": null, "achieved_at": null],
        ],
        "custom_items": [
            ["id": s("c-shared"), "profile_id": null, "text": s("kite")],
            ["id": s("c-b"), "profile_id": s("b"), "text": s("sun")],
        ],
        "sessions": [["id": s("s1"), "game_id": s("ladder")], ["id": s("s2"), "game_id": s("pairs")]],
        "session_players": [
            ["session_id": s("s1"), "seat": i(0), "profile_id": s("a")],
            ["session_id": s("s1"), "seat": i(1), "profile_id": s("b")],
            ["session_id": s("s2"), "seat": i(0), "profile_id": s("b")],
        ],
        "trials": [
            ["id": s("r1"), "session_id": s("s1"), "profile_id": s("a"), "target_id": s("ta"), "custom_item_id": s("c-shared")],
            ["id": s("r2"), "session_id": s("s1"), "profile_id": s("b"), "target_id": s("tb"), "custom_item_id": null],
            ["id": s("r3"), "session_id": s("s2"), "profile_id": s("b"), "target_id": s("tb"), "custom_item_id": null],
        ],
        "new_words_checks": [["id": s("n1"), "profile_id": s("a"), "target_id": s("ta")]],
        "target_history": [["id": s("h1"), "profile_id": s("a"), "target_id": s("ta"), "description": s("Targets updated")]],
        "handover_notes": [["id": s("o1"), "profile_id": s("a"), "text": s("Mirror cue for /k/ – “café”")]],
        "reward_state": [["profile_id": s("a"), "data": s("{\"stars\":5}"), "updated_at": i(1)]],
    ]
    return ProfileMove.Bundle(createdAt: 1_765_152_000_000, appVersion: "1.0.0 (9)", tables: tables)
}

private func profile(_ id: String, _ name: String, archived: Int64? = nil) -> Profile {
    Profile(id: id, nickname: name, avatarId: "fox", createdAt: 0, updatedAt: 0, archivedAt: archived)
}

private func ids(_ rows: [ProfileMove.Row]?, _ col: String = "id") -> [ProfileMove.Value] { (rows ?? []).map { $0[col] ?? .null } }

final class ProfileMoveTests: XCTestCase {
    func testOpensAFileMadeElsewhere() throws {
        let data = Data(base64Encoded: reference)!
        XCTAssertEqual(referenceJson, try ProfileMove.open(data, password: "café-123"))
        XCTAssertThrowsError(try ProfileMove.open(data, password: "cafe-123")) { XCTAssertEqual($0 as? ProfileMove.MoveError, .wrongPassword) }
        let b = try ProfileMove.fromJson(try ProfileMove.open(data, password: "café-123"))
        XCTAssertEqual(["Zoë"], b.names())
    }

    func testLockAndUnlock() throws {
        let json = ProfileMove.toJson(bundle())
        let data = try ProfileMove.seal(json, password: "secret1", iterations: 1000)
        XCTAssertEqual(json, try ProfileMove.open(data, password: "secret1"))
        XCTAssertThrowsError(try ProfileMove.open(data, password: "secret2")) { XCTAssertEqual($0 as? ProfileMove.MoveError, .wrongPassword) }
        // Any change to the file, header included, is caught.
        for idx in [8, 20, data.count - 1] {
            var bad = [UInt8](data)
            bad[idx] ^= 1
            XCTAssertThrowsError(try ProfileMove.open(Data(bad), password: "secret1")) { XCTAssertEqual($0 as? ProfileMove.MoveError, .wrongPassword) }
        }
        XCTAssertThrowsError(try ProfileMove.open(Data("hello, this is a text file with nothing in it at all".utf8), password: "secret1")) {
            XCTAssertEqual($0 as? ProfileMove.MoveError, .notAFile)
        }
        XCTAssertThrowsError(try ProfileMove.open(Data(count: 10), password: "secret1")) { XCTAssertEqual($0 as? ProfileMove.MoveError, .notAFile) }
        // A newer format is refused with a helpful message.
        var newer = [UInt8](data)
        newer[6] = 2
        XCTAssertThrowsError(try ProfileMove.open(Data(newer), password: "secret1")) { XCTAssertEqual($0 as? ProfileMove.MoveError, .tooNew) }
        // The same contents locked twice look different (random salt and nonce).
        XCTAssertNotEqual(data, try ProfileMove.seal(json, password: "secret1", iterations: 1000))
    }

    func testJsonKeepsEveryValue() throws {
        let b = bundle()
        let back = try ProfileMove.fromJson(ProfileMove.toJson(b))
        XCTAssertEqual(b.createdAt, back.createdAt)
        XCTAssertEqual("1.0.0 (9)", back.appVersion)
        for t in ProfileMove.tables { XCTAssertEqual(b.tables[t] ?? [], back.tables[t] ?? [], t) }
        XCTAssertEqual(Set(["Alfie", "Maya"]), Set(back.names()))
        XCTAssertThrowsError(try ProfileMove.fromJson("{\"type\":\"something else\"}"))
        XCTAssertThrowsError(try ProfileMove.fromJson("not json"))
        XCTAssertThrowsError(try ProfileMove.fromJson("{\"type\":\"speech-practice-profiles\",\"format\":2,\"tables\":{}}")) {
            XCTAssertEqual($0 as? ProfileMove.MoveError, .tooNew)
        }
        // A file written by the Android app reads the same.
        let android = "{\"type\":\"speech-practice-profiles\",\"format\":1,\"createdAt\":5,\"appVersion\":\"a\",\"recordings\":false,\"tables\":" +
            "{\"profiles\":{\"columns\":[\"id\",\"nickname\",\"growth_level\",\"archived_at\"],\"rows\":[[\"a\",\"Alfie\",2,null]]}}}"
        XCTAssertEqual([["id": s("a"), "nickname": s("Alfie"), "growth_level": i(2), "archived_at": .null]], try ProfileMove.fromJson(android).tables["profiles"])
    }

    func testOneChildsRecords() {
        let a = ProfileMove.childRows(bundle(), "a")
        XCTAssertEqual([s("a")], ids(a["profiles"]))
        XCTAssertEqual([s("r1")], ids(a["trials"]))
        // The shared game comes along, with only Alfie's seat; Maya's own game does not.
        XCTAssertEqual([s("s1")], ids(a["sessions"]))
        XCTAssertEqual([i(0)], ids(a["session_players"], "seat"))
        // A shared custom word Alfie used comes along; Maya's own word does not.
        XCTAssertEqual([s("c-shared")], ids(a["custom_items"]))
        XCTAssertEqual(1, a["handover_notes"]?.count)
        XCTAssertEqual(1, a["reward_state"]?.count)
        let b = ProfileMove.childRows(bundle(), "b")
        XCTAssertEqual([s("s1"), s("s2")], ids(b["sessions"]))
        XCTAssertEqual([s("c-b")], ids(b["custom_items"]))
        XCTAssertEqual(0, b["handover_notes"]?.count)
    }

    func testACopyGetsNewIdsThatStillFitTogether() {
        var n = 0
        let copy = ProfileMove.asCopy(ProfileMove.childRows(bundle(), "a"), nickname: "Alfie") { n += 1; return "new\(n)" }
        let p = copy["profiles"]![0]
        XCTAssertEqual(s("Alfie (copy)"), p["nickname"])
        let pid = p["id"]
        XCTAssertNotEqual(s("a"), pid)
        let target = copy["targets"]![0]
        XCTAssertEqual(pid, target["profile_id"])
        let trial = copy["trials"]![0]
        XCTAssertNotEqual(s("r1"), trial["id"])
        XCTAssertEqual(pid, trial["profile_id"])
        XCTAssertEqual(target["id"], trial["target_id"])
        XCTAssertEqual(copy["sessions"]![0]["id"], trial["session_id"])
        XCTAssertEqual(trial["session_id"], copy["session_players"]![0]["session_id"])
        XCTAssertEqual(copy["custom_items"]![0]["id"], trial["custom_item_id"])
        XCTAssertEqual(target["id"], copy["new_words_checks"]![0]["target_id"])
        XCTAssertEqual(target["id"], copy["target_history"]![0]["target_id"])
        XCTAssertEqual(pid, copy["reward_state"]![0]["profile_id"])
        // Everything else is kept as it was.
        XCTAssertEqual(s("Mirror cue for /k/ – “café”"), copy["handover_notes"]![0]["text"])
        XCTAssertEqual("Long name her (copy)", ProfileMove.copyName("Long name here"))
        XCTAssertLessThanOrEqual(ProfileMove.copyName("Abcdefghijklmnopqrst").count, Profile.maxNickname)
    }

    func testMergingMovesRecordsToTheChildHere() {
        let rows = ProfileMove.retarget(ProfileMove.childRows(bundle(), "a"), localId: "here")
        XCTAssertEqual(s("here"), rows["profiles"]![0]["id"])
        XCTAssertEqual(s("here"), rows["trials"]![0]["profile_id"])
        XCTAssertEqual(s("here"), rows["session_players"]![0]["profile_id"])
        XCTAssertEqual(s("r1"), rows["trials"]![0]["id"])
    }

    func testNewestTargetsWin() {
        let local = [Target(id: "t", profileId: "a", soundId: "k", position: .initial, level: .words, startedAt: 500)]
        XCTAssertTrue(ProfileMove.incomingTargetsNewer(local, [["started_at": i(600)]]))
        XCTAssertFalse(ProfileMove.incomingTargetsNewer(local, [["started_at": i(400), "ended_at": .null]]))
        XCTAssertTrue(ProfileMove.incomingTargetsNewer(local, [["started_at": i(400), "achieved_at": i(700)]]))
        XCTAssertFalse(ProfileMove.incomingTargetsNewer(local, []))
        XCTAssertTrue(ProfileMove.incomingTargetsNewer([], [["started_at": i(1)]]))
    }

    func testRewardsTravelInTheirOwnForm() {
        var r = RewardState(profileId: "a")
        r.stars = 12; r.stickers = ["s1", "s2"]; r.completedGames = 3; r.currentWorld = 1; r.equippedItem = "hat"
        r.goalDays = ["2026-12-02", "2026-12-01"]; r.placements = [StickerPlacement(sticker: "s1", x: 0.25, y: 0.5, page: 1)]
        r.stickerDay = "2026-12-02"; r.stickersToday = 2
        let row = ProfileMove.rewardRow(r, updatedAt: 99)
        XCTAssertEqual(s("a"), row["profile_id"])
        XCTAssertEqual(i(99), row["updated_at"])
        XCTAssertEqual(
            "{\"stars\":12,\"stickers\":[\"s1\",\"s2\"],\"completedGames\":3,\"currentWorld\":1,\"equippedItem\":\"hat\",\"goalDays\":[\"2026-12-01\",\"2026-12-02\"]," +
                "\"placements\":[{\"sticker\":\"s1\",\"x\":0.25,\"y\":0.5,\"page\":1}],\"stickerDay\":\"2026-12-02\",\"stickersToday\":2}",
            row["data"]?.string)
        var expected = r
        expected.profileId = "b"
        XCTAssertEqual(expected, ProfileMove.rewardsFrom(row, profileId: "b"))
        // Written by the other app, or partly missing: still read.
        let other: ProfileMove.Row = ["data": s("{\"stars\":4,\"placements\":[{\"sticker\":\"x\",\"x\":1,\"y\":0,\"page\":0},{\"s\":\"old\"}]}")]
        let o = ProfileMove.rewardsFrom(other, profileId: "c")
        XCTAssertEqual(4, o.stars)
        XCTAssertEqual([StickerPlacement(sticker: "x", x: 1, y: 0, page: 0)], o.placements)
        XCTAssertEqual(0, ProfileMove.rewardsFrom(["data": s("not json")], profileId: "d").stars)
    }

    func testRewardsNeverGoDown() {
        var here = RewardState(profileId: "a")
        here.stars = 40; here.stickers = ["x", "y"]; here.completedGames = 9; here.currentWorld = 1; here.goalDays = ["2026-12-01"]; here.equippedItem = "hat"
        var file = RewardState(profileId: "old")
        file.stars = 55; file.stickers = ["x", "y", "z"]; file.completedGames = 7; file.goalDays = ["2026-12-02"]
        let m = ProfileMove.mergeRewards(here, file)
        XCTAssertEqual("a", m.profileId)
        XCTAssertEqual(55, m.stars)
        XCTAssertEqual(["x", "y", "z"], m.stickers)
        XCTAssertEqual(9, m.completedGames)
        XCTAssertEqual(1, m.currentWorld)
        XCTAssertEqual("hat", m.equippedItem)
        XCTAssertEqual(["2026-12-01", "2026-12-02"], m.goalDays)
        var fileHere = file
        fileHere.profileId = "a"
        let back = ProfileMove.mergeRewards(fileHere, here)
        XCTAssertEqual(55, back.stars)
        XCTAssertEqual(["x", "y", "z"], back.stickers)
    }

    func testFindsTheSameChild() {
        let here = [profile("x", "Sam"), profile("a", "Alfred"), profile("y", "maya ", archived: 5)]
        XCTAssertEqual("a", ProfileMove.match(["id": s("a"), "nickname": s("Alfie")], here)?.id)
        XCTAssertEqual("x", ProfileMove.match(["id": s("q"), "nickname": s(" SAM")], here)?.id)
        XCTAssertNil(ProfileMove.match(["id": s("q"), "nickname": s("Maya")], here))
        XCTAssertNil(ProfileMove.match(["id": s("q"), "nickname": s("Zoe")], here))
    }

    func testWordsAndNames() {
        XCTAssertEqual("Use at least 6 letters or numbers.", ProfileMove.passwordProblem("abc", "abc"))
        XCTAssertEqual("The two passwords are different.", ProfileMove.passwordProblem("abcdef", "abcdeg"))
        XCTAssertNil(ProfileMove.passwordProblem("abcdef", "abcdef"))
        XCTAssertEqual("Alfie-8-Dec-2026.speechprofile", ProfileMove.fileName(["Alfie"], group: nil, today: "2026-12-08"))
        XCTAssertEqual("Year-1-Robins-8-Dec-2026.speechprofile", ProfileMove.fileName(["A", "B"], group: "Year 1 Robins", today: "2026-12-08"))
        XCTAssertEqual("2-children-8-Dec-2026.speechprofile", ProfileMove.fileName(["A", "B"], group: nil, today: "2026-12-08"))
        XCTAssertEqual("2 children: Alfie and Maya. 3 words practised. Made on 8 Dec 2025.", ProfileMove.describe(bundle(), tzOffsetMin: 0))
        XCTAssertEqual("Moved from another device", ProfileMove.historyLine(merged: false, copy: false))
    }
}
