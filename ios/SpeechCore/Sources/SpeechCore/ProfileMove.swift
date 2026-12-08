import CommonCrypto
import CryptoKit
import Foundation

/// Moving children to another device (Update Brief 4, 3.3). One child, several or a whole group go into a single file
/// locked with a password the adult chooses: their profile, targets and target history, sessions and trials, new words
/// checks, handover notes, custom words and rewards. The file works between iPhone, iPad and Android.
///
/// The file: "SPMOVE", format 1, PBKDF2-HMAC-SHA256 iterations (4 bytes), salt (16), nonce (12), then AES-256-GCM of the
/// compressed (raw deflate) JSON, with the header as authenticated data. The JSON holds rows of the database tables as
/// columns and values, so both apps read and write them the same way. Kept in step with ProfileMove.kt.
///
/// Nothing is ever deleted on the receiving device: rows are only added, and on a merge the older targets are ended
/// (kept, with their data) rather than replaced.
public enum ProfileMove {
    public static let fileExtension = "speechprofile"
    public static let minPassword = 6
    public static let iterations = 310_000
    public static let format = 1
    static let magic = Array("SPMOVE".utf8)
    static let headerSize = 6 + 1 + 4 + 16 + 12
    /// A file asking for more than this is not one of ours (and would take minutes to open).
    static let maxIterations = 5_000_000

    /// The tables that hold a child's records, in the order they are added.
    public static let tables = [
        "profiles", "targets", "target_history", "custom_items", "sessions", "session_players", "trials",
        "new_words_checks", "handover_notes", "reward_state",
    ]

    /// Which columns hold ids, and what kind of record each points to (for "Keep as a copy", which gives new ids).
    public static let ids: [String: [String: String]] = [
        "profiles": ["id": "profile"],
        "targets": ["id": "target", "profile_id": "profile"],
        "target_history": ["id": "history", "profile_id": "profile", "target_id": "target"],
        "custom_items": ["id": "custom", "profile_id": "profile"],
        "sessions": ["id": "session"],
        "session_players": ["session_id": "session", "profile_id": "profile"],
        "trials": ["id": "trial", "session_id": "session", "profile_id": "profile", "target_id": "target", "custom_item_id": "custom"],
        "new_words_checks": ["id": "check", "profile_id": "profile", "target_id": "target"],
        "handover_notes": ["id": "note", "profile_id": "profile"],
        "reward_state": ["profile_id": "profile"],
    ]

    /// One value in a database row.
    public enum Value: Equatable, Hashable, Sendable {
        case text(String), int(Int64), real(Double), null
        public var string: String? { if case let .text(s) = self { return s }; return nil }
        public var int64: Int64? {
            switch self {
            case let .int(i): return i
            case let .real(d): return Int64(d)
            default: return nil
            }
        }
        public var isNull: Bool { self == .null }
    }

    /// One database row: column name to value.
    public typealias Row = [String: Value]
    /// Rows by table name.
    public typealias Tables = [String: [Row]]

    public enum MoveError: Error, Equatable {
        case notAFile, wrongPassword, tooNew
        public var message: String {
            switch self {
            case .notAFile: return "This isn't a Speech Practice profile file."
            case .wrongPassword: return "The password doesn't match this file."
            case .tooNew: return "This file was made by a newer version of the app. Update the app, then try again."
            }
        }
    }

    /// What a file holds.
    public struct Bundle {
        public let createdAt: Int64
        public let appVersion: String
        public let tables: Tables
        public init(createdAt: Int64, appVersion: String, tables: Tables) { self.createdAt = createdAt; self.appVersion = appVersion; self.tables = tables }
        public var children: [Row] { tables["profiles"] ?? [] }
        public func names() -> [String] { children.map { $0["nickname"]?.string ?? "" } }
    }

    // MARK: - password and file name

    /// Why a password can't be used, or nil when it is fine.
    public static func passwordProblem(_ password: String, _ confirm: String) -> String? {
        if password.count < minPassword { return "Use at least \(minPassword) letters or numbers." }
        if password != confirm { return "The two passwords are different." }
        return nil
    }

    /// "Alfie-8-Dec-2026.speechprofile", "Year-1-Robins-8-Dec-2026.speechprofile" or "3-children-…".
    public static func fileName(_ names: [String], group: String?, today: String) -> String {
        let who = group ?? (names.count == 1 ? names[0] : "\(names.count) children")
        var safe = who.replacingOccurrences(of: "[^A-Za-z0-9]+", with: "-", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        if safe.isEmpty { safe = "children" }
        return "\(safe)-\(SetupText.date(today).replacingOccurrences(of: " ", with: "-")).\(fileExtension)"
    }

    // MARK: - JSON

    private static func jsonValue(_ v: Value) -> Any {
        switch v {
        case let .text(s): return s
        case let .int(i): return NSNumber(value: i)
        case let .real(d): return NSNumber(value: d)
        case .null: return NSNull()
        }
    }

    private static func value(_ a: Any) -> Value? {
        switch a {
        case is NSNull: return .null
        case let s as String: return .text(s)
        case let n as NSNumber:
            if CFGetTypeID(n) == CFBooleanGetTypeID() { return .int(n.boolValue ? 1 : 0) }
            return CFNumberIsFloatType(n as CFNumber) ? .real(n.doubleValue) : .int(n.int64Value)
        default: return nil
        }
    }

    public static func toJson(_ b: Bundle) -> String {
        var t: [String: Any] = [:]
        for name in tables {
            let rows = b.tables[name] ?? []
            let columns = Array(Set(rows.flatMap(\.keys))).sorted()
            t[name] = ["columns": columns, "rows": rows.map { r in columns.map { jsonValue(r[$0] ?? .null) } }] as [String: Any]
        }
        let top: [String: Any] = [
            "type": "speech-practice-profiles", "format": format, "createdAt": NSNumber(value: b.createdAt), "appVersion": b.appVersion,
            "recordings": false, "tables": t,
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: top, options: [.sortedKeys]) else { return "{}" }
        return String(decoding: data, as: UTF8.self)
    }

    public static func fromJson(_ text: String) throws -> Bundle {
        guard let any = try? JSONSerialization.jsonObject(with: Data(text.utf8)), let m = any as? [String: Any],
              m["type"] as? String == "speech-practice-profiles" else { throw MoveError.notAFile }
        if ((m["format"] as? NSNumber)?.intValue ?? 0) > format { throw MoveError.tooNew }
        guard let t = m["tables"] as? [String: Any] else { throw MoveError.notAFile }
        var out: Tables = [:]
        for name in tables {
            guard let tm = t[name] as? [String: Any] else { continue }
            guard let columns = tm["columns"] as? [String], let rows = tm["rows"] as? [Any] else { throw MoveError.notAFile }
            out[name] = try rows.map { r in
                guard let values = r as? [Any], values.count == columns.count else { throw MoveError.notAFile }
                var row: Row = [:]
                for (c, v) in zip(columns, values) {
                    guard let cell = value(v) else { throw MoveError.notAFile }
                    row[c] = cell
                }
                return row
            }
        }
        return Bundle(createdAt: (m["createdAt"] as? NSNumber)?.int64Value ?? 0, appVersion: m["appVersion"] as? String ?? "", tables: out)
    }

    // MARK: - the locked file

    public static func randomBytes(_ n: Int) -> [UInt8] { (0..<n).map { _ in UInt8.random(in: 0...255) } }

    private static func key(_ password: String, _ salt: [UInt8], _ iterations: Int) -> SymmetricKey {
        let size = 32
        var out = [UInt8](repeating: 0, count: size)
        // The password goes in as UTF-8, as on Android.
        let length = password.utf8.count
        _ = CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), password, length, salt, salt.count,
                                 CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), UInt32(iterations), &out, size)
        return SymmetricKey(data: out)
    }

    /// Locks `json` with `password`. Salt and nonce are random unless given (tests).
    public static func seal(_ json: String, password: String, iterations: Int = ProfileMove.iterations,
                            salt: [UInt8] = randomBytes(16), nonce: [UInt8] = randomBytes(12)) throws -> Data {
        precondition(salt.count == 16 && nonce.count == 12)
        var header = magic + [UInt8(format)]
        header += [UInt8(truncatingIfNeeded: iterations >> 24), UInt8(truncatingIfNeeded: iterations >> 16),
                   UInt8(truncatingIfNeeded: iterations >> 8), UInt8(truncatingIfNeeded: iterations)]
        header += salt + nonce
        let plain = try deflate(Data(json.utf8))
        let box = try AES.GCM.seal(plain, using: key(password, salt, iterations), nonce: AES.GCM.Nonce(data: nonce), authenticating: Data(header))
        return Data(header) + box.ciphertext + box.tag
    }

    /// Unlocks a file made by `seal`: the JSON inside.
    public static func open(_ data: Data, password: String) throws -> String {
        let bytes = [UInt8](data)
        guard bytes.count >= headerSize + 16, Array(bytes[0..<6]) == magic else { throw MoveError.notAFile }
        if Int(bytes[6]) > format { throw MoveError.tooNew }
        let iterations = Int(bytes[7]) << 24 | Int(bytes[8]) << 16 | Int(bytes[9]) << 8 | Int(bytes[10])
        guard iterations >= 1, iterations <= maxIterations else { throw MoveError.notAFile }
        let salt = Array(bytes[11..<27])
        let nonce = Array(bytes[27..<39])
        let header = Data(bytes[0..<headerSize])
        let body = bytes[headerSize...]
        let plain: Data
        do {
            let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: nonce), ciphertext: Data(body.dropLast(16)), tag: Data(body.suffix(16)))
            plain = try AES.GCM.open(box, using: key(password, salt, iterations), authenticating: header)
        } catch {
            throw MoveError.wrongPassword
        }
        guard let inflated = try? inflate(plain), let text = String(data: inflated, encoding: .utf8) else { throw MoveError.notAFile }
        return text
    }

    /// Raw deflate (no zlib header), as Android's Deflater writes with "nowrap".
    public static func deflate(_ data: Data) throws -> Data { try (data as NSData).compressed(using: .zlib) as Data }
    public static func inflate(_ data: Data) throws -> Data { try (data as NSData).decompressed(using: .zlib) as Data }

    // MARK: - one child's records

    /// The rows that belong to one child in a file: their own records, the games they played (with only their own seats)
    /// and any shared custom words their trials used.
    public static func childRows(_ b: Bundle, _ profileId: String) -> Tables {
        let pid = Value.text(profileId)
        func own(_ t: String) -> [Row] { (b.tables[t] ?? []).filter { $0["profile_id"] == pid } }
        let trials = own("trials")
        let seats = own("session_players")
        let sessionIds = Set((trials + seats).compactMap { $0["session_id"] })
        let customIds = Set(trials.compactMap { $0["custom_item_id"] }.filter { !$0.isNull })
        return [
            "profiles": (b.tables["profiles"] ?? []).filter { $0["id"] == pid },
            "targets": own("targets"),
            "target_history": own("target_history"),
            "custom_items": (b.tables["custom_items"] ?? []).filter { $0["profile_id"] == pid || customIds.contains($0["id"] ?? .null) },
            "sessions": (b.tables["sessions"] ?? []).filter { sessionIds.contains($0["id"] ?? .null) },
            "session_players": seats,
            "trials": trials,
            "new_words_checks": own("new_words_checks"),
            "handover_notes": own("handover_notes"),
            "reward_state": own("reward_state"),
        ]
    }

    /// "Keep as a copy": every record gets a new id (so nothing clashes with the child already here) and a new name.
    public static func asCopy(_ rows: Tables, nickname: String, newId: () -> String) -> Tables {
        var map: [String: String] = [:]
        func swap(_ kind: String, _ v: Value?) -> Value? {
            guard let v, case let .text(s) = v else { return v }
            let k = kind + "\u{1}" + s
            if let n = map[k] { return .text(n) }
            let n = newId()
            map[k] = n
            return .text(n)
        }
        var out: Tables = [:]
        for name in tables {
            guard let list = rows[name] else { continue }
            let cols = ids[name] ?? [:]
            out[name] = list.map { r in
                var m = r
                for (c, kind) in cols.sorted(by: { $0.key < $1.key }) where m[c] != nil { m[c] = swap(kind, m[c]) }
                if name == "profiles" { m["nickname"] = .text(copyName(nickname)) }
                return m
            }
        }
        return out
    }

    public static func copyName(_ nickname: String) -> String {
        String(nickname.trimmingCharacters(in: .whitespaces).prefix(Profile.maxNickname - 7)).trimmingCharacters(in: .whitespaces) + " (copy)"
    }

    /// For a merge into a child here with a different id: the file's records are moved over to `localId`.
    public static func retarget(_ rows: Tables, localId: String) -> Tables {
        guard let from = rows["profiles"]?.first?["id"], from != .text(localId) else { return rows }
        var out: Tables = [:]
        for (name, list) in rows {
            out[name] = list.map { r in
                var m = r
                if m["profile_id"] == from { m["profile_id"] = .text(localId) }
                if name == "profiles" && m["id"] == from { m["id"] = .text(localId) }
                return m
            }
        }
        return out
    }

    /// True when the file's targets were set more recently than the targets already here ("keep the newest targets"):
    /// the latest time a target was started, ended or marked as achieved, on each side.
    public static func incomingTargetsNewer(_ local: [Target], _ incoming: [Row]) -> Bool {
        guard let mine = local.map({ max($0.startedAt, $0.endedAt ?? 0, $0.achievedAt ?? 0) }).max() else { return true }
        guard let theirs = incoming.map({ r in ["started_at", "ended_at", "achieved_at"].map { r[$0]?.int64 ?? 0 }.max() ?? 0 }).max() else { return false }
        return theirs > mine
    }

    /// Rewards travel in their own plain form (the two apps store them a little differently): a "reward_state" row whose
    /// data is this JSON. Written with the keys in the same order as the Android app.
    public static func rewardRow(_ r: RewardState, updatedAt: Int64) -> Row {
        func q(_ s: String) -> String {
            guard let d = try? JSONSerialization.data(withJSONObject: [s], options: [.fragmentsAllowed]) else { return "\"\"" }
            let a = String(decoding: d, as: UTF8.self)
            return String(a.dropFirst().dropLast())
        }
        func num(_ d: Double) -> String { d == d.rounded() && abs(d) < 1e15 ? String(format: "%.1f", d) : "\(d)" }
        let placements = r.placements.map { "{\"sticker\":\(q($0.sticker)),\"x\":\(num($0.x)),\"y\":\(num($0.y)),\"page\":\($0.page)}" }
        var s = "{\"stars\":\(r.stars),\"stickers\":[\(r.stickers.map(q).joined(separator: ","))],\"completedGames\":\(r.completedGames),"
        s += "\"currentWorld\":\(r.currentWorld),\"equippedItem\":\(r.equippedItem.map(q) ?? "null"),\"goalDays\":[\(r.goalDays.sorted().map(q).joined(separator: ","))],"
        s += "\"placements\":[\(placements.joined(separator: ","))],\"stickerDay\":\(r.stickerDay.map(q) ?? "null"),\"stickersToday\":\(r.stickersToday ?? 0)}"
        return ["profile_id": .text(r.profileId), "data": .text(s), "updated_at": .int(updatedAt)]
    }

    /// The rewards in a "reward_state" row from a file, for `profileId`. Anything missing or unreadable counts as none.
    public static func rewardsFrom(_ row: Row, profileId: String) -> RewardState {
        var r = RewardState(profileId: profileId)
        guard let text = row["data"]?.string, let any = try? JSONSerialization.jsonObject(with: Data(text.utf8)), let m = any as? [String: Any] else { return r }
        func n(_ k: String) -> Int { (m[k] as? NSNumber)?.intValue ?? 0 }
        func strs(_ k: String) -> [String] { (m[k] as? [Any])?.compactMap { $0 as? String } ?? [] }
        r.stars = n("stars")
        r.stickers = strs("stickers")
        r.completedGames = n("completedGames")
        r.currentWorld = n("currentWorld")
        r.equippedItem = m["equippedItem"] as? String
        r.goalDays = Set(strs("goalDays"))
        r.placements = ((m["placements"] as? [Any]) ?? []).compactMap { p in
            guard let pm = p as? [String: Any], let sticker = pm["sticker"] as? String else { return nil }
            return StickerPlacement(sticker: sticker, x: (pm["x"] as? NSNumber)?.doubleValue ?? 0.5, y: (pm["y"] as? NSNumber)?.doubleValue ?? 0.5,
                                    page: (pm["page"] as? NSNumber)?.intValue ?? 0)
        }
        r.stickerDay = m["stickerDay"] as? String
        r.stickersToday = n("stickersToday")
        return r
    }

    /// Rewards after a merge. Rewards are for effort and never go down: the fuller sticker book is kept whole (its
    /// stickers and where they are placed), with the higher star and game counts and every goal day from both.
    public static func mergeRewards(_ local: RewardState, _ incoming: RewardState) -> RewardState {
        let incomingFuller = incoming.stars > local.stars || (incoming.stars == local.stars && incoming.stickers.count > local.stickers.count)
        var keep = incomingFuller ? incoming : local
        keep.profileId = local.profileId
        keep.stars = max(local.stars, incoming.stars)
        keep.completedGames = max(local.completedGames, incoming.completedGames)
        keep.currentWorld = local.currentWorld
        keep.equippedItem = local.equippedItem ?? incoming.equippedItem
        keep.goalDays = local.goalDays.union(incoming.goalDays)
        keep.stickerDay = local.stickerDay
        keep.stickersToday = local.stickersToday
        return keep
    }

    /// Which child here a child in the file is: the same child moved before (same id), or one with the same name.
    public static func match(_ child: Row, _ here: [Profile]) -> Profile? {
        if let id = child["id"]?.string, let p = here.first(where: { $0.id == id }) { return p }
        guard let name = child["nickname"]?.string?.trimmingCharacters(in: .whitespaces).lowercased() else { return nil }
        return here.first { $0.archivedAt == nil && $0.nickname.trimmingCharacters(in: .whitespaces).lowercased() == name }
    }

    /// History lines added to the child's records on the receiving device.
    public static func historyLine(merged: Bool, copy: Bool) -> String {
        merged ? "Progress merged from another device" : copy ? "Copied from another device" : "Moved from another device"
    }

    /// What the file holds, for the screen before importing: "2 children: Alfie and Maya. Made on 8 Dec 2026."
    public static func describe(_ b: Bundle, tzOffsetMin: Int) -> String {
        let names = b.names()
        let who: String
        switch names.count {
        case 0: who = "No children"
        case 1: who = "1 child: \(names[0])"
        default: who = "\(names.count) children: " + names.dropLast().joined(separator: ", ") + " and " + names[names.count - 1]
        }
        let words = (b.tables["trials"] ?? []).count
        return "\(who). \(words) words practised" + (b.createdAt > 0 ? ". Made on \(SetupText.date(Dates.localDay(b.createdAt, tzOffsetMin)))." : ".")
    }
}
