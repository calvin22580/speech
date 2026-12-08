import Foundation

/// Adult screens in other languages (Update Brief 4, 3.4). Text on the grown-ups' screens goes through `t` (or `f` for
/// text with values in it), keyed by the English wording, so English is always the fallback and a translator sees the
/// wording as it appears on screen. Children's content (target words, phrases, the bird's voice) is never translated.
///
/// Languages come from the content pack (content/adult_languages.json and content/adult_text.csv). A language whose
/// translation has not been checked by a native speaker is hidden unless an adult switches on "Show languages that still
/// need checking" in Settings. Kept in step with AdultText.kt.
public enum AdultText {
    public struct Language: Decodable, Equatable, Sendable {
        public let code: String
        /// The language's own name, for example "Polski".
        public let name: String
        /// Its name in English, for example "Polish".
        public let english: String
        /// Written right to left (Arabic, Urdu): the grown-ups' screens are mirrored.
        public let rtl: Bool
        /// Checked by a native speaker. Until then the language is a draft and hidden unless drafts are shown.
        public let reviewed: Bool
        /// English wording to translated wording. Anything missing stays in English.
        public let strings: [String: String]

        public init(code: String, name: String, english: String, rtl: Bool = false, reviewed: Bool = false, strings: [String: String] = [:]) {
            self.code = code; self.name = name; self.english = english; self.rtl = rtl; self.reviewed = reviewed; self.strings = strings
        }

        enum CodingKeys: String, CodingKey { case code, name, english, rtl, status, strings }

        public init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            code = try c.decode(String.self, forKey: .code)
            name = try c.decode(String.self, forKey: .name)
            english = try c.decode(String.self, forKey: .english)
            rtl = try c.decodeIfPresent(Bool.self, forKey: .rtl) ?? false
            reviewed = (try c.decodeIfPresent(String.self, forKey: .status)) == "reviewed"
            strings = try c.decodeIfPresent([String: String].self, forKey: .strings) ?? [:]
        }
    }

    public static let english = Language(code: "en", name: "English", english: "English", rtl: false, reviewed: true)

    /// Device setting: the language code picked for the grown-ups' screens.
    public static let setting = "adult_language"
    /// Device setting: "on" shows languages that still need a native speaker's check.
    public static let draftsSetting = "adult_language_drafts"

    private static let lock = NSLock()
    private static var current = english

    public static var language: Language {
        lock.lock(); defer { lock.unlock() }
        return current
    }

    public static func use(_ l: Language?) {
        lock.lock(); defer { lock.unlock() }
        current = l ?? english
    }

    public static var rtl: Bool { language.rtl }

    /// The wording in the language picked, or the English when there is no translation.
    public static func t(_ english: String) -> String {
        if let s = language.strings[english], !s.trimmingCharacters(in: .whitespaces).isEmpty { return s }
        return english
    }

    /// Text with values in it: the template is translated, then each {name} is filled in.
    public static func f(_ template: String, _ values: [(String, Any?)]) -> String {
        var s = t(template)
        for (k, v) in values { s = s.replacingOccurrences(of: "{\(k)}", with: v.map { "\($0)" } ?? "") }
        return s
    }

    /// The languages to offer: English first, then checked ones, plus the rest when `drafts` is on.
    public static func offered(_ all: [Language], drafts: Bool) -> [Language] {
        [english] + all.filter { $0.code != english.code && ($0.reviewed || drafts) }
    }

    /// The language to use for a saved setting: English when it isn't offered (for example, drafts were switched off).
    public static func pick(_ all: [Language], code: String?, drafts: Bool) -> Language {
        offered(all, drafts: drafts).first { $0.code == code } ?? english
    }

    /// How a language is shown in the picker: "Polski (Polish)", with a note while it needs checking.
    public static func label(_ l: Language) -> String {
        if l.code == english.code { return l.name }
        return l.reviewed ? "\(l.name) (\(l.english))" : "\(l.name) (\(l.english), needs native speaker review)"
    }

    /// Share of `keys` with a translation, as a whole percentage (for the content report).
    public static func coverage(_ l: Language, _ keys: [String]) -> Int {
        keys.isEmpty ? 0 : keys.filter { !(l.strings[$0] ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }.count * 100 / keys.count
    }
}
