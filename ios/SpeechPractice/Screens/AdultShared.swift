import SpeechCore
import SwiftUI

func ageLabel(_ a: AgeBand?) -> String {
    switch a {
    case .young: return "4–5"
    case .older: return "6–8"
    case nil: return "Not set"
    }
}

func levelHelp(_ l: Level) -> String {
    switch l {
    case .isolation: return "The sound on its own, with a picture card (for example \"sss\" like a snake)."
    case .words: return "Single words."
    case .twoWord: return "Two words together, like \"red cup\"."
    case .carrier: return "A short carrier phrase, like \"I can see a cup\"."
    case .sentence: return "A whole sentence."
    }
}

func modeName(_ m: PromptMode) -> String { m == .listenAndCopy ? "Listen and copy" : "Say it yourself" }

struct ProfileFields: View {
    @EnvironmentObject var app: AppState
    @Binding var nickname: String
    @Binding var avatar: String
    @Binding var group: String
    @Binding var age: AgeBand?

    var body: some View {
        let groups = Array(Set(app.repo.profiles(includeArchived: true).compactMap(\.group))).sorted()
        VStack(alignment: .leading, spacing: 6) {
            TextField(tr("First name or nickname"), text: $nickname).textFieldStyle(.roundedBorder).font(.scaled(18))
                .onChange(of: nickname) { if $0.count > Profile.maxNickname { nickname = String($0.prefix(Profile.maxNickname)) } }
            HelpText(trf("{count}/{maxNickname}. Avoid full names.", ("count", nickname.count), ("maxNickname", Profile.maxNickname)))
            SectionTitle("Picture")
            HelpText("Children find themselves by this picture, so give each child a different one.")
            Flow(spacing: 6) {
                ForEach(app.pack.avatars) { a in
                    Button { avatar = a.id } label: {
                        AvatarBubble(avatar: a, size: 56).overlay(Circle().stroke(Palette.primary, lineWidth: a.id == avatar ? 4 : 0))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(a.name)
                    .accessibilityAddTraits(a.id == avatar ? .isSelected : [])
                }
            }
            SectionTitle("Age")
            HStack { ForEach([AgeBand.young, AgeBand.older, nil], id: \.self) { a in Chip(ageLabel(a), age == a) { age = a } } }
            HelpText("Younger children get shorter words (up to two syllables).")
            SectionTitle("Group (optional)")
            TextField(tr("For example: Class 2, Tuesday group"), text: $group).textFieldStyle(.roundedBorder)
            if !groups.isEmpty {
                Flow { ForEach(groups, id: \.self) { g in Chip(g, g == group) { group = g == group ? "" : g } } }
            }
        }
        .padding(.bottom, 12)
        .onAppear { if avatar.isEmpty { avatar = app.pack.avatars.first?.id ?? "" } }
    }
}

struct SoundGrid: View {
    @EnvironmentObject var app: AppState
    let selected: Set<String>
    let targetableOnly: Bool
    var disabled: Set<String> = []
    let onToggle: (String) -> Void

    init(selected: Set<String>, targetableOnly: Bool, disabled: Set<String> = [], onToggle: @escaping (String) -> Void) {
        self.selected = selected; self.targetableOnly = targetableOnly; self.disabled = disabled; self.onToggle = onToggle
    }

    /// Single sounds first, then clusters, then vowels, each under its own heading.
    static let groups = [("consonant", "Single sounds"), ("cluster", "Clusters (sounds that go together)"), ("vowel", "Vowels")]

    var body: some View {
        let sounds = targetableOnly ? app.pack.targetableSounds : app.pack.sounds
        let ent = app.entitlements()
        VStack(alignment: .leading, spacing: 4) {
            ForEach(Self.groups, id: \.0) { g in
                let inGroup = sounds.filter { $0.group == g.0 }
                if !inGroup.isEmpty {
                    Text(g.1).font(.scaled(14, weight: .semibold)).foregroundColor(Palette.muted).padding(.top, 6).padding(.leading, 4)
                    Flow(spacing: 8) {
                        ForEach(inGroup) { s in
                            let sel = selected.contains(s.id)
                            let allowed = !disabled.contains(s.id) && (!targetableOnly || ent.canTarget(s.id))
                            Button { if allowed { onToggle(s.id) } } label: {
                                VStack(spacing: 2) {
                                    Picture(s.emoji, size: 34).background(Circle().fill(Color.white).padding(-3))
                                    Text(shortSoundLabel(s) + (allowed ? "" : " (locked)")).font(.scaled(13, weight: .semibold)).multilineTextAlignment(.center).lineLimit(2)
                                        .foregroundColor(sel ? .white : (allowed ? Palette.ink : Palette.muted))
                                }
                                .padding(4).frame(width: 96).frame(minHeight: 84)
                                .background(RoundedRectangle(cornerRadius: 12).fill(sel ? Palette.primary : Palette.card))
                                .overlay(RoundedRectangle(cornerRadius: 12).stroke(sel ? Color.clear : Color(hex: 0xCBD2D9)))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(s.label)
                            .accessibilityAddTraits(sel ? .isSelected : [])
                        }
                    }
                }
            }
        }
    }
}

/// A short name for a sound's card in the grown-up's list: "“ee” as in key", "s-clusters".
func shortSoundLabel(_ s: SoundDef) -> String {
    if s.isVowel { return s.label.hasPrefix("vowel ") ? String(s.label.dropFirst(6)) : s.label }
    if s.isCluster, let r = s.label.range(of: " (") { return String(s.label[..<r.lowerBound]) }
    return s.label
}

/// `noIsolation`: the sound has no sound card (clusters, short vowels), so it cannot be practised on its own.
struct LevelPicker: View {
    @Binding var level: Level
    let noIsolation: Bool
    var body: some View {
        VStack(alignment: .leading) {
            SectionTitle("Level")
            Flow { ForEach(Level.allCases.filter { !(noIsolation && $0 == .isolation) }, id: \.self) { l in Chip(ReportHtml.levelName(l), l == level) { level = l } } }
            HelpText(levelHelp(level))
        }
    }
}

struct PromptModePicker: View {
    @Binding var mode: PromptMode
    var body: some View {
        VStack(alignment: .leading) {
            SectionTitle("How the word is given")
            HStack { ForEach(PromptMode.allCases, id: \.self) { m in Chip(modeName(m), m == mode) { mode = m } } }
            HelpText(mode == .listenAndCopy ? "The app says the word first, then the child copies it."
                : "The child sees the picture and names it. They can tap the ear to hear it.")
        }
    }
}

struct SliderRow: View {
    let label: String
    let value: Double
    let onChange: (Double) -> Void
    @State private var local: Double = 0
    var body: some View {
        HStack {
            Text(tr(label)).frame(width: 110, alignment: .leading)
            Slider(value: $local, in: 0...1) { editing in if !editing { onChange(local) } }.accessibilityLabel(tr(label))
            Text("\(Int(local * 100))%").frame(width: 52, alignment: .trailing).monospacedDigit()
        }
        .onAppear { local = value }
    }
}

struct MetaText: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(tr(text)).font(.scaled(14)).foregroundColor(Palette.muted) }
}
