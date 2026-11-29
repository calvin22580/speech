import SpeechCore
import SwiftUI

struct PromptRequest {
    let item: PracticeItem
    let actionLabel: String
    let actionEmoji: String
    let onStep: (PracticeItem) -> Void
    var shownAt: Int64
    var key: Int
}

/**
 What a game sees (GAM-01). Games ask for the shared practice prompt and react when the trial completes; they never touch
 the engine, the database or reports.
 */
final class GameHost: ObservableObject {
    let app: AppState
    let runner: SessionRunner
    let profile: Profile
    let steps: Int
    let calm: Bool
    let theme: Int // 0...2, from the world map (GAM-07)
    let ageBand: AgeBand?
    let avatarEmoji: String
    private let onEnd: (Bool) -> Void

    @Published var prompt: PromptRequest?
    @Published var stepsDone = 0
    @Published var retryOffer = false
    var modelPlayed = false
    private var keys = 0
    private var ending = false
    private(set) var ended = false

    init(app: AppState, runner: SessionRunner, profile: Profile, theme: Int, onEnd: @escaping (Bool) -> Void) {
        self.app = app; self.runner = runner; self.profile = profile; self.onEnd = onEnd
        steps = runner.steps
        calm = app.calm(profile)
        self.theme = theme
        ageBand = profile.ageBand
        avatarEmoji = app.avatar(profile.avatarId).emoji
    }

    var isLastStep: Bool { stepsDone >= steps - 1 }
    /// True while the practice prompt is showing; games ignore taps then.
    var busy: Bool { prompt != nil }
    var finished: Bool { runner.isFinished }

    /// Shows the shared practice prompt. With no item the engine picks the next one. `onStep` runs once the step's
    /// trial(s) are complete; the game then plays its reaction.
    func showPrompt(_ item: PracticeItem? = nil, label: String = "I said it!", emoji: String = "🗣️", onStep: @escaping (PracticeItem) -> Void) {
        if runner.isFinished || ending || ended { return }
        let it: PracticeItem
        if let item { runner.present(item); it = item } else { it = runner.currentOrNext() }
        modelPlayed = false
        keys += 1
        prompt = PromptRequest(item: it, actionLabel: label, actionEmoji: emoji, onStep: onStep, shownAt: Dates.nowMs(), key: keys)
    }

    func drawBoard(_ n: Int) -> [PracticeItem] { runner.drawBoard(n) }

    /// The game calls this when its ending animation has finished.
    func gameEnded() { endGame(finished: true) }

    func effect(_ e: Effect) { app.voice.effect(e) }
    func say(_ text: String) { app.voice.speak(text) }

    /// Reaction pacing (GAM-06): reactions last 3 seconds or less, shorter in calm mode.
    func pause(_ ms: Int) async { try? await Task.sleep(nanoseconds: UInt64(calm ? ms / 3 : ms) * 1_000_000) }

    func complete(_ result: TrialResult, by: CompletedBy) {
        guard var p = prompt, let out = runner.complete(result, by: by, modelPlayed: modelPlayed, presentedAt: p.shownAt) else { return }
        app.voice.effect(.pop) // SCR-06: the same positive reaction whatever the score
        if out.repeatSameItem {
            modelPlayed = false
            keys += 1
            p.shownAt = Dates.nowMs(); p.key = keys
            prompt = p
            return
        }
        if runner.canRetry { retryOffer = true; return }
        closeStep(p)
    }

    func closeStep(_ p: PromptRequest) {
        retryOffer = false
        runner.dismissRetry()
        prompt = nil
        stepsDone = runner.stepsDone
        p.onStep(p.item)
        if runner.isFinished { ending = true }
    }

    func retry() {
        guard var p = prompt, runner.requestRetry() != nil else { return }
        retryOffer = false
        modelPlayed = false
        keys += 1
        p.shownAt = Dates.nowMs(); p.key = keys
        prompt = p
    }

    func endGame(finished: Bool) {
        if ended { return }
        ended = true
        onEnd(finished)
    }
}

struct GameScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let gameId: String
    let scored: Bool
    @State private var host: GameHost?
    @State private var empty = false

    var body: some View {
        Group {
            if let host {
                GamePlayView(host: host, gameId: gameId, scored: scored)
            } else if empty {
                VStack(spacing: 16) {
                    Text("🙂 Ask your grown-up to choose your sounds.").font(.system(size: 26))
                    BigButton("Map", "🗺️") { app.back() }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity).background(Palette.bg.ignoresSafeArea())
            } else {
                Palette.bg.ignoresSafeArea()
            }
        }
        .onAppear(perform: start)
    }

    private func start() {
        guard host == nil else { return }
        guard let profile = app.repo.profile(profileId) else { app.home(); return }
        let reward = app.repo.rewards(profileId)
        let targets = app.repo.targets(profileId).filter(\.active)
        let seq = app.engine.sequencer(targets, ageBand: profile.ageBand, custom: app.repo.customItems(profileId))
        if seq.isEmpty { empty = true; return }
        let session = Session(id: app.repo.newId(), gameId: gameId, themeId: "\(gameId)-\(reward.currentWorld % 3)", startedAt: Dates.nowMs(),
                              scored: scored, scoringMode: profile.settings.scoringButtons, appVersion: app.appVersion,
                              contentVersion: app.pack.version, players: [profileId])
        app.repo.startSession(session)
        let runner = SessionRunner(session: session, seats: [Seat(profile: profile, sequencer: seq)], sink: app.repo,
                                   tzOffsetMin: { [app] in app.tzOffsetMin() }, newId: { [app] in app.repo.newId() })
        let appRef = app
        var hostRef: GameHost?
        let h = GameHost(app: app, runner: runner, profile: profile, theme: reward.currentWorld % 3) { finished in
            if let hr = hostRef { finishGame(appRef, hr, finished) }
        }
        hostRef = h
        host = h
    }
}

/// Quitting keeps the trials already done (GAM-04).
func quitToHub(_ app: AppState, _ host: GameHost) {
    app.voice.stop()
    host.endGameSilently()
    app.repo.endSession(host.runner.session.id, reason: "quit")
    let before = app.repo.rewards(host.profile.id)
    let today = app.repo.trialsSince(host.profile.id, app.startOfTodayMs())
    let res = app.rewards.applyGame(before, trialsCompleted: host.runner.countedTrials, finished: false, todayTrials: today,
                                    dailyGoal: host.profile.settings.dailyGoal, today: app.today())
    app.repo.saveRewards(res.state)
    app.changed()
    app.back()
}

func finishGame(_ app: AppState, _ host: GameHost, _ finishedAllTrials: Bool) {
    app.voice.stop()
    let finished = finishedAllTrials && host.runner.isFinished
    app.repo.endSession(host.runner.session.id, reason: finished ? "finished" : "quit")
    let before = app.repo.rewards(host.profile.id)
    let today = app.repo.trialsSince(host.profile.id, app.startOfTodayMs())
    let res = app.rewards.applyGame(before, trialsCompleted: host.runner.countedTrials, finished: finished, todayTrials: today,
                                    dailyGoal: host.profile.settings.dailyGoal, today: app.today())
    app.repo.saveRewards(res.state)
    app.changed()
    let s = host.runner.session
    app.replace(.reward(host.profile.id, GameFinish(sessionId: s.id, gameId: s.gameId, trials: host.runner.countedTrials, finished: finished,
                                                     scored: s.scored, summary: host.runner.summary(), sticker: res.sticker,
                                                     goalSticker: res.goalSticker, newWorld: res.newWorld, goalReachedToday: res.goalSticker != nil)))
}

extension GameHost {
    /// Marks the game as over without showing the reward screen (used by "Change game").
    func endGameSilently() { if !ended { ended = true } }
}

struct GamePlayView: View {
    @EnvironmentObject var app: AppState
    @ObservedObject var host: GameHost
    let gameId: String
    let scored: Bool
    @State private var paused = false
    @State private var help = false

    var body: some View {
        let barLeft = app.barOnLeft
        HStack(spacing: 0) {
            if scored && barLeft { ScoringBar(host: host) }
            ZStack(alignment: .top) {
                gameView
                // GAM-04 shell: pause in a corner and progress as a row of stars, never numbers.
                HStack {
                    SmallRound(emoji: "⏸️", label: "Pause") { paused = true }
                    SmallRound(emoji: "❓", label: "How to play") { help = true }
                    Spacer()
                }
                .padding(8)
                StarProgress(done: host.stepsDone, total: host.steps).padding(.top, 14)
                if let p = host.prompt { PracticePrompt(host: host, p: p, scored: scored).id(p.key) }
                if help { HelpOverlay(gameId: gameId, calm: host.calm) { help = false } }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            if scored && !barLeft { ScoringBar(host: host) }
        }
        .background(Palette.bg.ignoresSafeArea())
        .onAppear {
            if app.repo.setting(SettingKey.seenGame(host.profile.id, gameId)) == nil {
                help = true
                app.repo.setSetting(SettingKey.seenGame(host.profile.id, gameId), "1")
            }
        }
        .onChange(of: help) { if $0 { app.voice.speak(S.rules[gameId] ?? "") } }
        .onChange(of: host.stepsDone) { _ in
            // Fallback in case a game's ending animation never reports back.
            guard host.runner.isFinished else { return }
            let h = host
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: h.calm ? 1_500_000_000 : 4_500_000_000)
                h.endGame(finished: true)
            }
        }
        .sheet(isPresented: $paused) {
            VStack(spacing: 14) {
                Text("⏸️ Paused").font(.system(size: 28, weight: .bold))
                BigButton("Keep playing", "▶️", color: Palette.correct, fill: true) { paused = false }
                BigButton("Change game", "🗺️", fill: true) { paused = false; quitToHub(app, host) }
                BigButton("Finish now", "🏁", color: Palette.accent, fill: true) { paused = false; host.endGame(finished: false) }
            }
            .padding(24)
            .presentationDetents([.medium])
            .interactiveDismissDisabled(false)
        }
    }

    @ViewBuilder private var gameView: some View {
        switch gameId {
        case "ladder": LadderClimb(c: host)
        case "balloon": BalloonPop(c: host)
        case "monster": FeedTheMonster(c: host)
        case "dig": TreasureDig(c: host)
        case "rocket": RocketBuilder(c: host)
        default: PairsGame(c: host)
        }
    }
}

final class DoneFlag { var done = false }

struct SmallRound: View {
    let emoji: String
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(emoji).font(.system(size: 30)).frame(width: 64, height: 64).background(Circle().fill(Color.white).shadow(radius: 2))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

struct StarProgress: View {
    let done: Int
    let total: Int
    var body: some View {
        // Up to 25 stars shown; with more steps each star stands for several.
        let shown = min(total, 25)
        let filled = total == 0 ? 0 : done * shown / total
        HStack(spacing: 0) {
            ForEach(0..<shown, id: \.self) { i in Text(i < filled ? "⭐" : "☆").font(.system(size: 18)).foregroundColor(Palette.accent) }
        }
        .accessibilityElement(children: .ignore).accessibilityLabel("Game progress: \(done) of \(total)")
    }
}

/// ENG-06/07: the same practice prompt in every game.
struct PracticePrompt: View {
    @EnvironmentObject var app: AppState
    @ObservedObject var host: GameHost
    let p: PromptRequest
    let scored: Bool
    @State private var ready = false
    @State private var zoom: CGFloat = 0.2

    private var item: PracticeItem { p.item }

    private func playModel(_ then: (() -> Void)? = nil) {
        host.modelPlayed = true
        app.voice.speak(item.display, onDone: then)
    }

    var body: some View {
        ZStack {
            Color.black.opacity(0.35).ignoresSafeArea()
            VStack(spacing: 10) {
                Text(item.image).font(.system(size: 120)).accessibilityLabel(item.word)
                if host.profile.settings.writtenWord || item.level == .sentence {
                    Text(item.display).font(.system(size: 26, design: .rounded)).multilineTextAlignment(.center).foregroundColor(Palette.ink)
                }
                if host.runner.repetitionsThisStep > 1 {
                    let n = host.runner.repetitionIndex
                    HStack {
                        ForEach(0..<host.runner.repetitionsThisStep, id: \.self) { i in
                            Text(i < n - 1 ? "🟢" : (i == n - 1 ? "🔵" : "⚪")).font(.system(size: 22))
                        }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Say it \(n) of \(host.runner.repetitionsThisStep)")
                }
                HStack(spacing: 16) {
                    Text(S.sayIt).font(.system(size: 30, weight: .bold, design: .rounded)).foregroundColor(Palette.primary).bounce(host.calm)
                    Button { playModel() } label: { Text("👂").font(.system(size: 32)).frame(width: 64, height: 64).background(Circle().fill(Palette.accent)) }
                        .buttonStyle(.plain).accessibilityLabel("Hear it again")
                }
                if !scored {
                    // SCR-04: with adult scoring on, the child's button is hidden and the game waits for the adult.
                    BigButton(p.actionLabel, p.actionEmoji, color: Palette.correct, height: 88, enabled: ready) {
                        if ready { host.complete(.unscored, by: .childTap) }
                    }
                }
                if host.retryOffer {
                    HStack {
                        Button("🔁 Try again") { host.retry() }.buttonStyle(.bordered).font(.system(size: 18))
                        Button("Next ▶") { host.closeStep(p) }.buttonStyle(.bordered).font(.system(size: 18))
                    }
                    .task(id: p.key) {
                        try? await Task.sleep(nanoseconds: 3_000_000_000)
                        if host.retryOffer && host.prompt?.key == p.key { host.closeStep(p) }
                    }
                }
            }
            .padding(24)
            .frame(minWidth: 300)
            .background(RoundedRectangle(cornerRadius: 32).fill(Color.white))
            .scaleEffect(zoom)
        }
        .task {
            if host.calm { zoom = 1 } else { withAnimation(.easeOut(duration: 0.35)) { zoom = 1 } }
            if item.promptMode == .listenAndCopy {
                let flag = DoneFlag()
                playModel { flag.done = true }
                var waited = 0
                while !flag.done && waited < 8000 {
                    try? await Task.sleep(nanoseconds: 100_000_000)
                    waited += 100
                }
                try? await Task.sleep(nanoseconds: 1_000_000_000) // ENG-07: active 1 s after the model ends
            } else {
                try? await Task.sleep(nanoseconds: 1_500_000_000) // or 1.5 s after the picture appears
            }
            ready = true
        }
    }
}

/// SCR-02: on the left or right edge, buttons at least 64 points tall, each with icon, word and colour.
struct ScoringBar: View {
    @ObservedObject var host: GameHost
    @State private var undo = false

    var body: some View {
        let active = host.prompt != nil && !host.retryOffer
        let three = host.profile.settings.scoringButtons == .three
        VStack(spacing: 8) {
            Text("Adult scoring").font(.system(size: 13)).foregroundColor(Palette.muted)
            ScoreButton(icon: "checkmark", label: "Correct", color: Palette.correct, enabled: active) { host.complete(.correct, by: .adultScore) }
            if three { ScoreButton(icon: "hands.sparkles", label: "With help", color: Palette.help, enabled: active) { host.complete(.withHelp, by: .adultScore) } }
            ScoreButton(icon: "arrow.clockwise", label: "Not yet", color: Palette.notYet, enabled: active) { host.complete(.notYet, by: .adultScore) }
            Spacer()
            Button { host.complete(.skipped, by: .adultScore) } label: { Label("Skip", systemImage: "forward.end").frame(maxWidth: .infinity, minHeight: 56) }
                .buttonStyle(.bordered).disabled(!active)
            Button { undo = true } label: { Label("Undo", systemImage: "arrow.uturn.backward").frame(maxWidth: .infinity, minHeight: 56) }
                .buttonStyle(.bordered).disabled(host.runner.lastScored == nil)
        }
        .padding(8)
        .frame(width: 150)
        .frame(maxHeight: .infinity)
        .background(Color(hex: 0xEDEFF2).ignoresSafeArea())
        .confirmationDialog("Change the last score", isPresented: $undo, titleVisibility: .visible) {
            Button("Correct") { host.runner.undoLast(.correct); host.objectWillChange.send() }
            if three { Button("With help") { host.runner.undoLast(.withHelp); host.objectWillChange.send() } }
            Button("Not yet") { host.runner.undoLast(.notYet); host.objectWillChange.send() }
            Button("Skipped") { host.runner.undoLast(.skipped); host.objectWillChange.send() }
            Button("Cancel", role: .cancel) {}
        } message: {
            if let last = host.runner.lastScored {
                Text("“\(last.itemText)” was marked \(last.result.rawValue.replacingOccurrences(of: "_", with: " ")).")
            }
        }
    }
}

struct ScoreButton: View {
    let icon: String
    let label: String
    let color: Color
    let enabled: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 24, weight: .bold))
                Text(label).font(.system(size: 15, weight: .bold))
            }
            .foregroundColor(.white)
            .frame(maxWidth: .infinity, minHeight: 72)
            .background(RoundedRectangle(cornerRadius: 16).fill(enabled ? color : Color.gray.opacity(0.5)))
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

/// GAM-05: spoken rule plus an animated hand demo, replayable from "?".
struct HelpOverlay: View {
    let gameId: String
    let calm: Bool
    let onClose: () -> Void
    @State private var down = false
    var body: some View {
        ZStack {
            Color.black.opacity(0.45).ignoresSafeArea()
            VStack(spacing: 12) {
                HStack {
                    Text(gameEmoji[gameId] ?? "🎲").font(.system(size: 80))
                    Text("👆").font(.system(size: 64)).offset(y: down ? 30 : 0)
                }
                Text(S.rules[gameId] ?? "").font(.system(size: 22, design: .rounded)).multilineTextAlignment(.center).frame(maxWidth: 420)
                BigButton("Got it", "👍", color: Palette.correct, action: onClose)
            }
            .padding(24)
            .background(RoundedRectangle(cornerRadius: 32).fill(Color.white))
        }
        .onAppear {
            guard !calm else { return }
            withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) { down = true }
        }
    }
}
