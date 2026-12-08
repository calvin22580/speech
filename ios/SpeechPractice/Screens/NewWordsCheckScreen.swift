import SwiftUI
import SpeechCore

/// What Pip asks for each picture. Pip never says the word first.
let whatsThis = "What's this?"

/// Update Brief 4, 1.2: the new words check. One picture at a time, no game and no timer. Pip asks "What's this?" and the
/// adult scores the answer. Each word is saved straight away in its own table (never a practice trial) and earns the child
/// one star for trying; nothing else is won. Kept in step with the Android NewWordsCheckScreen.
struct NewWordsCheckScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let targetId: String

    @State private var words: [CheckWord] = []
    @State private var index = 0
    @State private var correct = 0
    @State private var withHelp = 0
    @State private var notYet = 0
    @State private var loaded = false

    var body: some View {
        let profile = app.repo.profile(profileId)
        let target = app.repo.targets(profileId).first { $0.id == targetId }
        Group {
            if let profile, let target {
                content(profile, target)
            } else {
                Color.clear.onAppear { app.back() }
            }
        }
        .onAppear {
            guard !loaded, let target else { return }
            loaded = true
            words = NewWordsCheck.words(app.pack, target).shuffled()
        }
        .onDisappear { app.voice.stop() }
    }

    private var done: Int { correct + withHelp + notYet }

    @ViewBuilder private func content(_ profile: Profile, _ target: Target) -> some View {
        let calm = app.calm(profile)
        let three = profile.settings.scoringButtons == .three
        let word = index < words.count ? words[index] : nil
        VStack(alignment: .leading, spacing: 8) {
            // Grown-up strip: what is being checked, how far through, and a way out at any time (words so far are kept).
            HStack(spacing: 12) {
                Button(word == nil && loaded ? "Done" : "Stop") { app.back() }.buttonStyle(.bordered).frame(minHeight: 48)
                VStack(alignment: .leading, spacing: 1) {
                    Text(tr("New words check")).font(.brand(18, .black)).foregroundColor(Theme.ink)
                    Text("\(ReportHtml.targetLabel(app.pack, target)) · \(min(index + 1, words.count)) of \(words.count)")
                        .font(.scaled(14)).foregroundColor(Theme.inkSoft).lineLimit(2)
                }
                Spacer()
                HStack(spacing: 4) {
                    Text("⭐").font(.system(size: 22))
                    Text("\(done)").font(.brand(22, .black)).foregroundColor(Theme.ink)
                    Text("/\(words.count)").font(.scaled(16)).foregroundColor(Theme.inkSoft)
                }
                .accessibilityElement(children: .ignore).accessibilityLabel("\(done) stars")
            }
            if let word {
                Text(trf("Show the picture and let {name} name it. Don't say the word first. Score what you hear.", ("name", profile.nickname)))
                    .font(.scaled(14)).foregroundColor(Theme.inkSoft)
                GeometryReader { g in
                    let upright = g.size.height > g.size.width
                    let side = max(120, upright ? min(g.size.width * 0.8, g.size.height - 200, 360) : min(g.size.height * 0.9, g.size.width * 0.5, 360))
                    let layout = upright ? AnyLayout(VStackLayout(spacing: 20)) : AnyLayout(HStackLayout(spacing: 28))
                    layout {
                        VStack(spacing: 6) {
                            Button { app.voice.speak(whatsThis) } label: {
                                Text(whatsThis).font(.brand(24, .black)).foregroundColor(Theme.ink)
                                    .padding(.horizontal, 18).padding(.vertical, 10)
                                    .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color.white))
                                    .frame(minWidth: 64, minHeight: 64)
                            }
                            .buttonStyle(.plain)
                            Pip(pose: .wave, size: upright ? 96 : 120, calm: calm)
                        }
                        PictureCard(ref: word.image, size: side).accessibilityLabel(tr("Picture to name"))
                    }
                    .frame(width: g.size.width, height: g.size.height)
                }
                // Scoring: the same three (or two) choices as in the games.
                HStack(spacing: 10) {
                    ScoreButton(icon: "checkmark", label: "Correct", color: Palette.correct, enabled: true) { score(.correct, profile, target) }
                    if three { ScoreButton(icon: "hands.sparkles.fill", label: "With help", color: Palette.help, enabled: true) { score(.withHelp, profile, target) } }
                    ScoreButton(icon: "arrow.clockwise", label: "Not yet", color: Palette.notYet, enabled: true) { score(.notYet, profile, target) }
                }
            } else if loaded {
                Upright { upright in
                    let layout = upright ? AnyLayout(VStackLayout(spacing: 20)) : AnyLayout(HStackLayout(spacing: 28))
                    layout {
                        Pip(pose: .cheer, size: 150, calm: calm)
                        VStack(spacing: 8) {
                            Text(tr("Great trying!")).font(.brand(34, .black)).foregroundColor(Theme.ink)
                            Text("You earned \(done) \(done == 1 ? "star" : "stars").").font(.scaled(20)).foregroundColor(Theme.inkSoft)
                            if done > 0 {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(tr("For grown-ups")).font(.scaled(14, weight: .bold)).foregroundColor(Theme.inkSoft)
                                    Text("\(correct) of \(done) correct" + (withHelp > 0 ? ", \(withHelp) with help" : "") + ".")
                                        .font(.scaled(18)).foregroundColor(Theme.ink)
                                    Text(tr("Saved in Progress as a new words check. It is kept separate from practice accuracy."))
                                        .font(.scaled(14)).foregroundColor(Theme.inkSoft)
                                }
                                .padding(14).frame(maxWidth: 420, alignment: .leading)
                                .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.white))
                            }
                            Button(tr("Done")) { app.back() }.buttonStyle(.borderedProminent).frame(minHeight: 52).padding(.top, 8)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .onAppear { app.voice.speak("Great trying!") }
            } else {
                Spacer()
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Theme.cream.ignoresSafeArea())
        .onChange(of: index) { _ in if index < words.count { app.voice.speak(whatsThis) } }
        .onChange(of: loaded) { _ in if !words.isEmpty { app.voice.speak(whatsThis) } }
    }

    private func score(_ r: TrialResult, _ profile: Profile, _ target: Target) {
        guard index < words.count else { return }
        let w = words[index]
        let now = Dates.nowMs()
        app.repo.saveCheckResult(NewWordsCheckResult(id: app.repo.newId(), profileId: profile.id, targetId: target.id, soundId: target.soundId,
                                                     position: target.position, word: w.text, result: r, completedAt: now,
                                                     tzOffsetMin: app.tzOffsetMin(ms: now)))
        // A star for every word, whatever the answer: the reward is for trying.
        var rw = app.repo.rewards(profile.id)
        rw.stars += 1
        app.repo.saveRewards(rw)
        switch r {
        case .correct: correct += 1
        case .withHelp: withHelp += 1
        default: notYet += 1
        }
        app.voice.effect(.coin)
        index += 1
        app.changed()
    }
}
