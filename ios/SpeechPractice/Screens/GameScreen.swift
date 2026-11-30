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
    let avatar: Avatar
    let item: String?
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
        avatar = app.avatar(profile.avatarId)
        item = app.repo.rewards(profile.id).equippedItem
    }

    var isLastStep: Bool { stepsDone >= steps - 1 }
    /// True while the practice prompt is showing; games ignore taps then.
    var busy: Bool { prompt != nil }
    var finished: Bool { runner.isFinished }

    /// Shows the shared practice prompt. With no item the engine picks the next one. `onStep` runs once the step's
    /// trial(s) are complete; the game then plays its reaction.
    func showPrompt(_ item: PracticeItem? = nil, label: String = "I said it!", emoji: String = "sf:checkmark", onStep: @escaping (PracticeItem) -> Void) {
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
                    Pip(pose: .listen, size: 130)
                    Text(S.noTargets).font(.brand(26)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                    BigButton("Back", "sf:arrow.left") { app.back() }
                }
                .padding(24)
                .frame(maxWidth: .infinity, maxHeight: .infinity).background(Theme.cream.ignoresSafeArea())
                .onAppear { app.voice.speak(S.noTargets) }
            } else {
                Theme.cream.ignoresSafeArea()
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
                HStack(alignment: .top, spacing: 10) {
                    RoundButton(symbol: "pause.fill", label: "Pause") { paused = true }
                    RoundButton(symbol: "questionmark", label: "How to play") { help = true }
                    Spacer(minLength: 4)
                    StarProgress(done: host.stepsDone, total: host.steps)
                    Spacer(minLength: 4)
                }
                .padding(10)
                if let p = host.prompt { PracticePrompt(host: host, p: p, scored: scored).id(p.key) }
                if help { HelpOverlay(gameId: gameId, calm: host.calm) { help = false; app.voice.stop() } }
                if paused { pauseCard }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            if scored && !barLeft { ScoringBar(host: host) }
        }
        .background(Theme.cream.ignoresSafeArea())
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
                try? await Task.sleep(nanoseconds: h.calm ? 1_500_000_000 : 5_000_000_000)
                h.endGame(finished: true)
            }
        }
    }

    private var pauseCard: some View {
        ZStack {
            Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.45).ignoresSafeArea()).onTapGesture { paused = false }
            VStack(spacing: 12) {
                Text("Paused").font(.brand(30, .black)).foregroundColor(Theme.ink)
                BigButton("Keep playing", "sf:play.fill", color: Theme.brand, height: 64, fill: true) { paused = false }
                BigButton("Change game", "sf:square.grid.2x2.fill", color: Theme.sky, height: 64, fill: true) { paused = false; quitToHub(app, host) }
                BigButton("Finish now", "sf:flag.checkered", height: 64, fill: true) { paused = false; host.endGame(finished: false) }
            }
            .padding(24)
            .frame(width: 360)
            .card(radius: 32)
        }
        .accessibilityAddTraits(.isModal)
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

struct StarProgress: View {
    let done: Int
    let total: Int
    var body: some View {
        // Up to 20 stars shown; with more steps each star stands for several.
        let shown = max(1, min(total, 15))
        let filled = total == 0 ? 0 : done * shown / total
        HStack(spacing: 2) {
            ForEach(0..<shown, id: \.self) { i in Star(size: 18, filled: i < filled) }
        }
        .padding(.horizontal, 14).frame(height: 40)
        .background(Capsule().fill(Color.white.opacity(0.9)).shadow(color: Theme.shadow, radius: 4, y: 2))
        .accessibilityElement(children: .ignore).accessibilityLabel("Game progress: \(done) of \(total)")
    }
}

/// ENG-06/07: the same practice prompt in every game. Picture on the left, "Say it!" and the buttons on the right.
struct PracticePrompt: View {
    @EnvironmentObject var app: AppState
    @ObservedObject var host: GameHost
    let p: PromptRequest
    let scored: Bool
    @State private var ready = false
    @State private var zoom: CGFloat = 0.2
    @State private var speaking = false

    private var item: PracticeItem { p.item }

    private func playModel(_ then: (() -> Void)? = nil) {
        host.modelPlayed = true
        speaking = true
        app.voice.speak(item.display) { speaking = false; then?() }
    }

    var body: some View {
        GeometryReader { geo in
            let side = min(geo.size.height * 0.62, geo.size.width * 0.34, 300)
            ZStack {
                Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.4).ignoresSafeArea())
                HStack(spacing: 24) {
                    VStack(spacing: 8) {
                        Button { playModel() } label: { PictureCard(ref: item.image, size: side) }
                            .buttonStyle(SquishStyle())
                            .accessibilityLabel(item.word).accessibilityHint("Tap to hear it")
                        if host.profile.settings.writtenWord || item.level == .sentence {
                            Text(item.display).font(.word(item.level == .sentence ? 22 : 30)).multilineTextAlignment(.center)
                                .foregroundColor(Theme.ink).lineLimit(2).minimumScaleFactor(0.6).frame(maxWidth: side + 60)
                        }
                    }
                    VStack(spacing: 14) {
                        HStack(spacing: 14) {
                            Pip(pose: speaking ? .wave : .listen, size: 76, calm: host.calm)
                            Text(S.sayIt).font(.brand(34, .black)).foregroundColor(Theme.brand).bounce(host.calm)
                            RoundButton(symbol: "speaker.wave.2.fill", label: "Hear it again", color: Theme.sky, tint: .white) { playModel() }
                        }
                        if host.runner.repetitionsThisStep > 1 {
                            let n = host.runner.repetitionIndex
                            HStack(spacing: 8) {
                                ForEach(0..<host.runner.repetitionsThisStep, id: \.self) { i in
                                    Circle().fill(i < n - 1 ? Theme.brand : (i == n - 1 ? Theme.sun : Theme.line)).frame(width: 20, height: 20)
                                }
                            }
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel("Say it \(n) of \(host.runner.repetitionsThisStep)")
                        }
                        if !scored {
                            // SCR-04: with adult scoring on, the child's button is hidden and the game waits for the adult.
                            BigButton(p.actionLabel, p.actionEmoji, color: Theme.brand, height: 84, enabled: ready) {
                                if ready { host.complete(.unscored, by: .childTap) }
                            }
                        }
                        if host.retryOffer {
                            HStack(spacing: 12) {
                                BigButton("Again", "sf:arrow.counterclockwise", color: Theme.sky, height: 56) { host.retry() }
                                BigButton("Next", "sf:arrow.right", height: 56) { host.closeStep(p) }
                            }
                            .task(id: p.key) {
                                try? await Task.sleep(nanoseconds: 3_000_000_000)
                                if host.retryOffer && host.prompt?.key == p.key { host.closeStep(p) }
                            }
                        }
                    }
                    .frame(minWidth: 250)
                }
                .padding(22)
                .card(radius: 36, fill: Theme.cream)
                .scaleEffect(zoom)
                .frame(width: geo.size.width, height: geo.size.height)
            }
        }
        .task {
            if host.calm { zoom = 1 } else { withAnimation(.spring(response: 0.4, dampingFraction: 0.7)) { zoom = 1 } }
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
            Label("Grown-up", systemImage: "person.fill").font(.brand(13, .bold)).foregroundColor(Theme.inkSoft)
            ScoreButton(icon: "checkmark", label: "Correct", color: Palette.correct, enabled: active) { host.complete(.correct, by: .adultScore) }
            if three { ScoreButton(icon: "hands.sparkles.fill", label: "With help", color: Palette.help, enabled: active) { host.complete(.withHelp, by: .adultScore) } }
            ScoreButton(icon: "arrow.clockwise", label: "Not yet", color: Palette.notYet, enabled: active) { host.complete(.notYet, by: .adultScore) }
            Spacer(minLength: 0)
            HStack(spacing: 6) {
                MiniScoreButton(icon: "forward.end.fill", label: "Skip", enabled: active) { host.complete(.skipped, by: .adultScore) }
                MiniScoreButton(icon: "arrow.uturn.backward", label: "Undo", enabled: host.runner.lastScored != nil) { undo = true }
            }
        }
        .padding(8)
        .frame(width: 150)
        .frame(maxHeight: .infinity)
        .background(Color.white.shadow(color: Theme.shadow, radius: 6).ignoresSafeArea())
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
            VStack(spacing: 3) {
                Image(systemName: icon).font(.system(size: 22, weight: .heavy))
                Text(label).font(.brand(15, .black))
            }
            .foregroundColor(.white)
            .frame(maxWidth: .infinity, minHeight: 66)
        }
        .buttonStyle(ChunkyButtonStyle(color: color, dark: color.opacity(0.7), radius: 18, depth: 4, enabled: enabled))
        .disabled(!enabled)
        .accessibilityLabel(label)
    }
}

struct MiniScoreButton: View {
    let icon: String
    let label: String
    let enabled: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            VStack(spacing: 2) {
                Image(systemName: icon).font(.system(size: 16, weight: .bold))
                Text(label).font(.brand(12, .bold))
            }
            .foregroundColor(enabled ? Theme.ink : Theme.inkSoft.opacity(0.5))
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Theme.paper))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Theme.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(label)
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
            Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.45).ignoresSafeArea())
            HStack(spacing: 20) {
                ZStack(alignment: .bottomTrailing) {
                    Art(name: "game_" + gameId).frame(width: 190, height: 190).clipShape(RoundedRectangle(cornerRadius: 30, style: .continuous))
                    Image(systemName: "hand.point.up.left.fill").font(.system(size: 54)).foregroundColor(.white)
                        .shadow(color: .black.opacity(0.35), radius: 4, y: 2)
                        .offset(x: 6, y: down ? 2 : 22)
                }
                VStack(spacing: 14) {
                    HStack(alignment: .center, spacing: 10) {
                        Pip(pose: .wave, size: 72, calm: calm)
                        Text(S.rules[gameId] ?? "").font(.brand(22)).foregroundColor(Theme.ink).multilineTextAlignment(.leading)
                            .frame(maxWidth: 300, alignment: .leading).fixedSize(horizontal: false, vertical: true)
                    }
                    BigButton("Got it", "sf:hand.thumbsup.fill", color: Theme.brand, action: onClose)
                }
            }
            .padding(24)
            .card(radius: 36, fill: Theme.cream)
        }
        .onAppear {
            guard !calm else { return }
            withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) { down = true }
        }
    }
}
