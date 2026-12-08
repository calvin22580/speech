import SpeechCore
import SwiftUI

struct PromptRequest {
    let item: PracticeItem
    let actionLabel: String
    let actionEmoji: String
    let onStep: (PracticeItem) -> Void
    var shownAt: Int64
    var key: Int
    /// A new word zooms in first; repeats and retries stay docked at the side.
    var intro = true
    /// A sentence said with the word in a talking game ("I found a cat"), shown and modelled instead of the word.
    var frame: String? = nil
    /// Set for a listening step in a talking game (Sound Tower): the sounds to pick from.
    var choices: [String]? = nil
}

/// One Sound Tower: the listening step (the word, and the sounds to pick from), then the talking floors, lowest first.
struct TowerPlan {
    let listen: PracticeItem?
    let choices: [String]
    let floors: [PracticeItem]
}

/// Someone taking turns in a game: a child with their own sounds, or a grown-up joining in.
struct Player: Identifiable {
    let id: Int
    let name: String
    let avatar: Avatar?
    let item: String?
    let guest: Bool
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
    /// Everyone taking turns, in seat order. One player in an ordinary game.
    let players: [Player]
    /// Whose turn it is (an index into `players`). It changes when the next word comes up, so the banner still shows
    /// the player who is finishing their move in the game.
    @Published var turn = 0
    /// Set in a listening game: the grown-up's choice of sounds to compare. Nil in a talking game.
    var listening: ListeningPlan?
    /// Whether listening answers go into progress, from the grown-up's listening settings (for Sound Tower's listening step).
    var listenSave = true
    /// True while the card asks which sound the player hears.
    var listeningStep: Bool { listening != nil || prompt?.choices != nil }
    /// True when a grown-up is scoring this game.
    var scored: Bool { runner.session.scored }
    /// Who took the step that has just finished (the turn may already have moved on to the next player).
    private(set) var stepPlayer = 0
    /// How many steps fill the row of stars. Open-ended games set their own.
    @Published var goal: Int
    /// Stars filled in the row, when a game counts something other than words said (Pairs: pairs found).
    @Published var shown: Int?

    @Published var prompt: PromptRequest?
    @Published var stepsDone = 0
    @Published var retryOffer = false
    /// The child's own check of their recording for the word on screen (Update Brief 4, 2.3), kept with the trial.
    var selfCheck: SelfCheck = .none
    /// Pictures of the words said so far, in order, for the end screen ("Look at all the words you said!").
    private(set) var said: [String] = []
    var modelPlayed = false
    private var keys = 0
    private var ending = false
    private(set) var ended = false

    init(app: AppState, runner: SessionRunner, profile: Profile, players: [Player], theme: Int, onEnd: @escaping (Bool) -> Void) {
        self.app = app; self.runner = runner; self.profile = profile; self.onEnd = onEnd; self.players = players
        steps = runner.steps
        goal = runner.steps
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
    var isGroup: Bool { players.count > 1 }
    var currentPlayer: Player { players[min(turn, players.count - 1)] }
    /// True when this turn is not scored or logged: a grown-up joining in, or a card from another child's sounds.
    var freeTurn: Bool { !runner.turnIsLogged }

    /// Shows the shared practice prompt. With no item the engine picks the next one. `onStep` runs once the step's
    /// trial(s) are complete; the game then plays its reaction. `frame` is a sentence to say with the word ("I found a cat",
    /// talking games): it is shown and modelled instead of the word, and the trial still records the word. `choices` turns
    /// the step into a listening step (Sound Tower): the sounds to pick from.
    func showPrompt(_ item: PracticeItem? = nil, label: String = "I said it!", emoji: String = "sf:checkmark", frame: String? = nil, choices: [String]? = nil, onStep: @escaping (PracticeItem) -> Void) {
        if runner.isFinished || ending || ended { return }
        let it: PracticeItem
        if let item { runner.present(item); it = item } else { it = runner.currentOrNext() }
        if turn != runner.seatIndex { turn = runner.seatIndex }
        modelPlayed = false
        selfCheck = .none
        keys += 1
        prompt = PromptRequest(item: it, actionLabel: label, actionEmoji: emoji, onStep: onStep, shownAt: Dates.nowMs(), key: keys, frame: frame, choices: choices)
    }

    /// A listening step inside a talking game (Sound Tower): the app says `item` and the player picks the sound from `choices`.
    func listen(_ item: PracticeItem, choices: [String], onStep: @escaping (PracticeItem) -> Void) {
        showPrompt(item, label: "", emoji: "", choices: choices, onStep: onStep)
    }

    /// The player whose turn it is now (an index into `players`).
    var playerNow: Int { runner.seatIndex }

    /// Sound Tower: a word from the list of the player whose turn it is, climbed through the levels (see `TowerRules`).
    func nextTower() -> TowerPlan? {
        let seq = runner.seat.sequencer
        if runner.isFinished || seq.isEmpty { return nil }
        let drawn = seq.next()
        guard let target = seq.targets.first(where: { $0.id == drawn.targetId }) else { return nil }
        var rng = SystemRandomNumberGenerator()
        let base = TowerRules.baseWord(app.engine, target, drawn, ageBand: runner.seat.profile.ageBand, using: &rng)
        let listen = TowerRules.listenStep(app.pack, target, base, using: &rng)
        return TowerPlan(listen: listen?.item, choices: listen?.choices ?? [], floors: TowerRules.floors(app.engine, app.pack, target, base, using: &rng))
    }

    func drawBoard(_ n: Int) -> [PracticeItem] { preloaded(runner.drawBoard(n)) }
    /// Words for the player whose turn it is to choose between.
    func drawForTurn(_ n: Int) -> [PracticeItem] { preloaded(runner.drawForTurn(n)) }
    /// Starts decoding the pictures of words that are about to be dealt, so a full board appears without a stutter.
    private func preloaded(_ items: [PracticeItem]) -> [PracticeItem] {
        Media.shared.preload(items.map(\.image))
        return items
    }
    /// Hands the go to the next player (silly sentences: a go is a whole sentence).
    func passTurn() { runner.endTurn(); if turn != runner.seatIndex { turn = runner.seatIndex } }
    /// In these games the player makes their move after saying the word, so the turn banner changes with the next word.
    private var movesAfterWord: Bool { ["ladder", "rocket"].contains(runner.session.gameId) }

    /// Open-ended games (Pairs, the caterpillar) decide for themselves when they are over.
    func finishNow() { runner.finishNow(); ending = true; objectWillChange.send() }
    /// A player's name, for end-of-game results.
    func name(_ i: Int) -> String { players[min(max(i, 0), players.count - 1)].name }

    /// The game calls this when its ending animation has finished.
    func gameEnded() { endGame(finished: true) }
    /// Straight back to the child's home screen, skipping the reward screen (the stars and stickers are still given).
    /// A game that is already over (the caterpillar with its tail on) still counts as finished.
    func goHome() { if !ended { quitToHub(app, self, finished: runner.isFinished) } }

    func effect(_ e: Effect) { app.voice.effect(e) }
    func say(_ text: String) { app.voice.speak(text) }
    /// Says a line and waits until it has been said in full (or `atMost` has passed), so the next thing never talks over it.
    func sayAndWait(_ text: String, atMost ms: Int = 9000) async {
        final class Once { var done = false }
        let once = Once()
        await withCheckedContinuation { (k: CheckedContinuation<Void, Never>) in
            let finish = { if !once.done { once.done = true; k.resume() } }
            app.voice.speak(text) { DispatchQueue.main.async { finish() } }
            DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(ms)) { finish() }
        }
    }

    /// Reaction pacing (GAM-06): reactions last 3 seconds or less, shorter in calm mode.
    func pause(_ ms: Int) async { try? await Task.sleep(nanoseconds: UInt64(calm ? ms / 3 : ms) * 1_000_000) }

    /// Listening games: the player picked the right sound. `firstTry` is false if they needed another listen first.
    func completeListening(firstTry: Bool) {
        guard let p = prompt, listeningStep,
              runner.completeListening(correct: firstTry, save: listening?.save ?? listenSave, presentedAt: p.shownAt) else { return }
        closeStep(p)
    }

    func complete(_ result: TrialResult, by: CompletedBy) {
        if listeningStep {
            // A grown-up scoring a listening game: the same buttons as for talking, and the score is always saved (Undo can
            // change it). A grown-up's own go is not scored: picking the sound moves it on, as without scoring.
            if by != .adultScore { completeListening(firstTry: true); return }
            guard !freeTurn, let p = prompt, runner.completeListening(result: result, by: .adultScore, save: true, presentedAt: p.shownAt) else { return }
            app.voice.effect(.pop)
            closeStep(p)
            return
        }
        if freeTurn {
            // Said, but nobody's practice: the player's own button or any of the grown-up's buttons moves the game on.
            guard by == .childTap || by == .adultScore, let p = prompt, runner.completeUnlogged() else { return }
            app.voice.effect(.pop)
            closeStep(p)
            return
        }
        guard var p = prompt, let out = runner.complete(result, by: by, modelPlayed: modelPlayed, presentedAt: p.shownAt, selfCheck: selfCheck) else { return }
        selfCheck = .none
        app.voice.effect(.pop) // SCR-06: the same positive reaction whatever the score
        if out.repeatSameItem {
            modelPlayed = false
            keys += 1
            p.shownAt = Dates.nowMs(); p.key = keys; p.intro = false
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
        stepPlayer = turn
        if !movesAfterWord && turn != runner.seatIndex { turn = runner.seatIndex }
        if !said.contains(p.item.image) { said.append(p.item.image) }
        p.onStep(p.item)
        if runner.isFinished { ending = true }
    }

    func retry() {
        guard var p = prompt, runner.requestRetry() != nil else { return }
        retryOffer = false
        modelPlayed = false
        selfCheck = .none
        keys += 1
        p.shownAt = Dates.nowMs(); p.key = keys; p.intro = false
        prompt = p
    }

    /// True when the word on the card is a built-in word an adult could hide (not a sound card or one of their own words).
    var canHideWord: Bool { prompt?.item.itemId != nil && !freeTurn && runner.seat.sequencer.poolSize > 1 }

    /// An adult hid the word from the card: it is saved as hidden for this sound, skipped now and not shown again.
    func hideCurrentWord() {
        guard let p = prompt, let id = p.item.itemId, runner.hideCurrentItem() else { return }
        if var t = app.repo.targets(runner.seat.profile.id).first(where: { $0.id == p.item.targetId }) {
            t.hiddenItemIds.insert(id)
            app.repo.saveTarget(t)
        }
        var out = runner.complete(.skipped, by: .adultScore, modelPlayed: modelPlayed, presentedAt: p.shownAt)
        while out?.repeatSameItem == true { out = runner.complete(.skipped, by: .adultScore, modelPlayed: modelPlayed, presentedAt: p.shownAt) }
        closeStep(p)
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
        guard var profile = app.repo.profile(profileId) else { app.home(); return }
        let reward = app.repo.rewards(profileId)
        // Listening games use the sounds the grown-up chose to compare. With scoring on, the game stays a listening game
        // and the grown-up scores each answer with the usual buttons.
        let plan = ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(profileId)))
        var listening = plan.ready && ListeningRules.games.contains(gameId)
            && app.repo.setting(ListeningRules.modeKey(profileId, gameId)) == "listen"
        var seq = app.engine.sequencer(listening ? ListeningRules.targets(plan, profileId: profileId, now: Dates.nowMs()) : [], ageBand: profile.ageBand, custom: [], theme: profile.theme)
        if seq.isEmpty {
            listening = false
            seq = app.engine.sequencer(app.repo.targets(profileId).filter(\.active), ageBand: profile.ageBand, custom: app.repo.customItems(profileId), theme: profile.theme)
        }
        if seq.isEmpty { empty = true; return }
        // In a listening game each word is heard once: there is nothing to say three times. In Sound Tower each floor is
        // said once, as the climb already says the word at every level.
        let oneEach = listening || gameId == "tower"
        if oneEach { profile.settings.repetitions = 1 }
        // Seats: this child first, then anyone chosen on the "Who's playing?" row (other children, or a grown-up joining in).
        var seats = [Seat(profile: profile, sequencer: seq)]
        var players = [Player(id: 0, name: profile.nickname, avatar: app.avatar(profile.avatarId), item: reward.equippedItem, guest: false)]
        for other in app.party(for: profileId) where seats.count < AppState.maxPlayers {
            if other == AppState.grownUp {
                seats.append(Seat(profile: profile, sequencer: seq, guest: true))
                players.append(Player(id: seats.count - 1, name: "Grown-up", avatar: nil, item: nil, guest: true))
            } else if var p = app.repo.profile(other), !seats.contains(where: { !$0.guest && $0.profile.id == p.id }) {
                var s = app.engine.sequencer(app.repo.targets(p.id).filter(\.active), ageBand: p.ageBand, custom: app.repo.customItems(p.id), theme: p.theme)
                if listening {
                    // Another child listens for their own chosen sounds, or this child's if they have none.
                    let theirs = ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(p.id)))
                    s = app.engine.sequencer(ListeningRules.targets(theirs.ready ? theirs : plan, profileId: p.id, now: Dates.nowMs()), ageBand: p.ageBand, custom: [], theme: p.theme)
                }
                if oneEach { p.settings.repetitions = 1 }
                if s.isEmpty { continue }
                seats.append(Seat(profile: p, sequencer: s))
                players.append(Player(id: seats.count - 1, name: p.nickname, avatar: app.avatar(p.avatarId), item: app.repo.rewards(p.id).equippedItem, guest: false))
            }
        }
        // Describe and find takes two: a child on their own gets a grown-up joining in (Update Brief 4, 2.7).
        if TalkingGames.needsPartner(gameId, seats: seats.count) {
            seats.append(Seat(profile: profile, sequencer: seq, guest: true))
            players.append(Player(id: seats.count - 1, name: "Grown-up", avatar: nil, item: nil, guest: true))
        }
        let session = Session(id: app.repo.newId(), gameId: gameId, themeId: "\(gameId)-\(reward.currentWorld % 3)", startedAt: Dates.nowMs(),
                              scored: scored, scoringMode: profile.settings.scoringButtons, appVersion: app.appVersion,
                              contentVersion: app.pack.version, players: seats.filter { !$0.guest }.map(\.profile.id))
        app.repo.startSession(session)
        let runner = SessionRunner(session: session, seats: seats, sink: app.repo,
                                   tzOffsetMin: { [app] in app.tzOffsetMin() }, newId: { [app] in app.repo.newId() })
        // Pairs: two cards each turn, and the game runs until the board is empty.
        if gameId == "pairs" { runner.stepsPerTurn = 2; runner.openEnded = true }
        if gameId == "sentences" { runner.stepsPerTurn = 9999 }
        // Sound Tower: a whole tower each turn, and the game says when it is over (after a tower, never half-way up).
        if gameId == "tower" { runner.stepsPerTurn = 9999; runner.openEnded = true }
        // Caterpillar: it grows until the child gives it a tail.
        if gameId == "caterpillar" { runner.openEnded = true }
        let appRef = app
        var hostRef: GameHost?
        let h = GameHost(app: app, runner: runner, profile: profile, players: players, theme: reward.currentWorld % 3) { finished in
            if let hr = hostRef { finishGame(appRef, hr, finished) }
        }
        hostRef = h
        if listening { h.listening = plan }
        h.listenSave = plan.save
        host = h
    }
}

/// Quitting keeps the trials already done (GAM-04).
func quitToHub(_ app: AppState, _ host: GameHost, finished: Bool = false) {
    app.voice.stop()
    host.endGameSilently()
    app.repo.endSession(host.runner.session.id, reason: finished ? "finished" : "quit")
    _ = applyRewards(app, host, finished: finished)
    app.changed()
    app.back()
}

func finishGame(_ app: AppState, _ host: GameHost, _ finishedAllTrials: Bool) {
    app.voice.stop()
    let finished = finishedAllTrials && host.runner.isFinished
    app.repo.endSession(host.runner.session.id, reason: finished ? "finished" : "quit")
    let res = applyRewards(app, host, finished: finished)
    app.changed()
    let s = host.runner.session
    app.replace(.reward(host.profile.id, GameFinish(sessionId: s.id, gameId: s.gameId, trials: host.runner.countedTrials, finished: finished,
                                                     scored: s.scored, summary: host.runner.summary(), sticker: res.sticker,
                                                     goalSticker: res.goalSticker, newWorld: res.newWorld, goalReachedToday: res.goalSticker != nil,
                                                     words: host.said)))
}

/// Stars, stickers and the daily goal for every child who played, each from their own words. Returns the result for the
/// child whose game it is, for the reward screen.
func applyRewards(_ app: AppState, _ host: GameHost, finished: Bool) -> RewardRules.GameReward {
    var mine: RewardRules.GameReward?
    for id in host.runner.session.players {
        guard let p = id == host.profile.id ? host.profile : app.repo.profile(id) else { continue }
        let before = app.repo.rewards(id)
        let today = app.repo.trialsSince(id, app.startOfTodayMs())
        let res = app.rewards.applyGame(before, trialsCompleted: host.runner.countedFor(id), finished: finished, todayTrials: today,
                                        dailyGoal: p.settings.dailyGoal, today: app.today())
        app.repo.saveRewards(res.state)
        if id == host.profile.id { mine = res }
    }
    if let mine { return mine }
    let before = app.repo.rewards(host.profile.id)
    return app.rewards.applyGame(before, trialsCompleted: 0, finished: false, todayTrials: 0, dailyGoal: host.profile.settings.dailyGoal, today: app.today())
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
    @StateObject private var gated = Gated()
    @State private var paused = false
    @State private var help = false
    /// The "First, then" board (Update Brief 4, 2.9) comes before everything else, the first-time "how to play" card included.
    @State private var board = false
    /// Listen first (Update Brief 4, 2.8), after the board: the words, and the children who hear them.
    @State private var hear = false
    @State private var hearWords: [PackItem] = []
    @State private var hearIds: [String] = []
    /// The first-time "how to play" card waits until the board and listen first are done.
    @State private var helpAfterBoard = false
    /// Coaching card for the grown-up (Update Brief 4, 1.3). The game waits underneath while it is open.
    @State private var coaching: CoachingRequest?
    @State private var lastSound: String?
    /// Handover notes (Update Brief 4, 3.2): each playing child's pinned notes, loaded once; open until "Got it".
    @State private var handover: [Handover.Group]?
    @State private var noteOpen = false

    var body: some View {
        let barLeft = app.barOnLeft
        let onHelp = helpAction
        GeometryReader { outer in
            // Held upright, the word card sits under the game and the grown-up's buttons run along the bottom.
            if outer.size.height > outer.size.width {
                // The grown-up's buttons run along the top or the bottom, whichever was chosen.
                VStack(spacing: 0) {
                    if scored && barLeft { ScoringBar(host: host, wide: true, onHelp: onHelp) }
                    play(below: true)
                    if scored && !barLeft { ScoringBar(host: host, wide: true, onHelp: onHelp) }
                }
            } else {
                HStack(spacing: 0) {
                    if scored && barLeft { ScoringBar(host: host, onHelp: onHelp) }
                    play(below: false)
                    if scored && !barLeft { ScoringBar(host: host, onHelp: onHelp) }
                }
            }
        }
        .background(Theme.cream.ignoresSafeArea())
        .overlay {
            if board {
                FirstThenBoard(gameId: gameId, profile: host.profile) {
                    board = false
                    app.voice.stop()
                    if !hear { afterOpening() }
                }
            } else if hear {
                ListenFirstOverlay(words: hearWords, calm: app.calm(host.profile)) {
                    hear = false
                    // Heard (or skipped by a grown-up): not again for these children for a while, so "Again" goes straight in.
                    let now = String(Dates.nowMs())
                    for id in hearIds { app.repo.setSetting(ListenFirst.heardKey(id), now) }
                    afterOpening()
                }
            }
        }
        .gateSheet(gated)
        .sheet(item: $coaching) { r in CoachingSheet(request: r).environmentObject(app) }
        .onDisappear { Mic.restoreSession() }
        .onAppear {
            app.applyVolumes(host.profile)
            board = host.profile.settings.firstThen
            // Listen first: for each child here whose targets have it on, unless they heard it in the last 20 minutes.
            // Talking games only.
            if host.listening == nil && hearWords.isEmpty {
                let now = Dates.nowMs()
                let due = host.runner.session.players.filter { ListenFirst.due(heardAt: app.repo.setting(ListenFirst.heardKey($0)).flatMap { Int64($0) }, now: now) }
                let theirs = due.flatMap { id in app.repo.targets(id).filter(\.active) }
                hearIds = due.filter { id in theirs.contains { $0.profileId == id && $0.listenFirst } }
                hearWords = ListenFirst.words(app.pack, engine: app.engine, targets: theirs, ageBand: host.profile.ageBand)
                hear = !hearWords.isEmpty
            }
            // Handover notes: on the scoring screen until dismissed for this session, after the "First, then" board,
            // listen first and the first-time "how to play" card.
            if handover == nil {
                let groups = Handover.forSession(scored: scored, children: host.runner.session.players.map { id in
                    (name: app.repo.profile(id)?.nickname ?? "", notes: app.repo.handoverNotes(id))
                })
                handover = groups
                noteOpen = !groups.isEmpty
            }
            var firstTime = false
            if app.repo.setting(SettingKey.seenGame(host.profile.id, gameId)) == nil {
                if board || hear { helpAfterBoard = true } else { help = true }
                firstTime = true
                app.repo.setSetting(SettingKey.seenGame(host.profile.id, gameId), "1")
            }
            if let s = app.coachOnOpen { app.coachOnOpen = nil; coaching = CoachingRequest(soundId: s, automatic: false) }
            else if !firstTime { coachIfNew() }
        }
        .onChange(of: help) { if $0 { app.voice.speak(S.rules[gameId] ?? "") } else { coachIfNew() } }
        .onChange(of: host.prompt?.key) { _ in coachIfNew() }
        .task(id: host.prompt?.key) {
            // Store screenshots only (see AutoPlay): the first few words are answered automatically.
            guard AutoPlay.steps > 0, let key = host.prompt?.key, host.stepsDone < AutoPlay.steps else { return }
            try? await Task.sleep(nanoseconds: 2_800_000_000)
            if host.prompt?.key == key && !host.retryOffer { host.complete(.unscored, by: .childTap) }
        }
        .onChange(of: host.stepsDone) { _ in
            // Safety net in case a game's ending never reports back. Long, because the child may still be taking their last turn.
            guard host.runner.isFinished else { return }
            let h = host
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 45_000_000_000)
                h.endGame(finished: true)
            }
        }
    }

    /// Help on the grown-up's bar opens the card for the word on screen (or the last one). Talking games only.
    private var helpAction: (() -> Void)? {
        guard host.listening == nil, !app.pack.coachingCards.isEmpty else { return nil }
        return {
            let first = app.repo.targets(host.profile.id).first { $0.active }?.soundId
            if let s = host.prompt?.item.soundId ?? lastSound ?? first { coaching = CoachingRequest(soundId: s, automatic: false) }
        }
    }

    /// After the "First, then" board and listen first: the first-time "how to play" card, or a coaching card.
    private func afterOpening() {
        if helpAfterBoard { helpAfterBoard = false; help = true } else { coachIfNew() }
    }

    /// By itself just before the grown-up scores a sound for the first time (after the first-time "how to play" card).
    private func coachIfNew() {
        guard let p = host.prompt, host.listening == nil else { return }
        lastSound = p.item.soundId
        guard scored, !help, !board, !hear, !noteOpen, !host.freeTurn, coaching == nil else { return }
        let s = p.item.soundId
        if Coaching.showAutomatically(app.pack, soundId: s, automaticOn: app.coachingAutomatic, alreadyShown: app.coachingShown(s)) {
            coaching = CoachingRequest(soundId: s, automatic: true)
        }
    }

    private func play(below: Bool) -> some View {
        GeometryReader { geo in
            // The word card lives in a panel at the side (or underneath when upright), so the game stays in view while a word is up.
            let dock = below ? min(max(geo.size.height * 0.3, 216), 320) : min(max(geo.size.width * 0.27, scored ? 156 : 172), 230)
            ZStack(alignment: .topLeading) {
                if below {
                    VStack(spacing: 0) {
                        gameView.frame(maxWidth: .infinity, maxHeight: .infinity).clipped().background(edgeFill)
                        DockIdle(host: host, below: true).frame(height: dock)
                    }
                } else {
                    HStack(spacing: 0) {
                        gameView.frame(maxWidth: .infinity, maxHeight: .infinity).clipped().background(edgeFill)
                        DockIdle(host: host).frame(width: dock)
                    }
                }
                if let p = host.prompt {
                    if host.listening != nil || p.choices != nil {
                        ListeningPrompt(host: host, p: p, dock: dock, below: below, scored: scored).id(p.key)
                    } else {
                        PracticePrompt(host: host, p: p, scored: scored, dock: dock, below: below, gated: gated).id(p.key)
                    }
                }
                // GAM-04 shell: pause in a corner and progress as a row of stars, never numbers.
                // Drawn above the word card so pausing and going home always work, even while a word is showing.
                HStack(alignment: .top, spacing: 10) {
                    RoundButton(symbol: "pause.fill", label: "Pause") { paused = true }
                    RoundButton(symbol: "questionmark", label: "How to play") { help = true }
                    Spacer(minLength: 4)
                    StarProgress(done: host.shown ?? host.stepsDone, total: host.goal, star: below && geo.size.width < 420 ? 11 : 17)
                    Spacer(minLength: 4)
                }
                .padding(10)
                .frame(width: below ? geo.size.width : geo.size.width - dock)
                if help {
                    HelpOverlay(gameId: gameId, calm: host.calm) { help = false; app.voice.stop() }
                } else if noteOpen && !board && !hear, let groups = handover {
                    HandoverCard(groups: groups) { noteOpen = false; coachIfNew() }
                }
                if paused { pauseCard }
            }
        }
    }

    /// The world carries on under the notch and status area, so no plain strip shows beside or above the game.
    @ViewBuilder private var edgeFill: some View {
        if scored && app.barOnLeft { Color.clear } else {
            WorldBackground(world: gameId == "rocket" ? 2 : host.theme).ignoresSafeArea(.container, edges: [.top, .leading])
        }
    }

    private var pauseCard: some View {
        ZStack {
            Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.45).ignoresSafeArea()).onTapGesture { paused = false }
            VStack(spacing: 12) {
                Text("Paused").font(.brand(30, .black)).foregroundColor(Theme.ink)
                BigButton("Keep playing", "sf:play.fill", color: Theme.brand, height: 64, fill: true) { paused = false }
                BigButton("Home", "sf:house.fill", color: Theme.sky, height: 64, fill: true) { paused = false; quitToHub(app, host) }
                BigButton("Finish now", "sf:flag.checkered", height: 64, fill: true) { paused = false; host.endGame(finished: false) }
            }
            .padding(24)
            .frame(maxWidth: 360)
            .card(radius: 32)
            .padding(.horizontal, 12)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityAddTraits(.isModal)
    }

    @ViewBuilder private var gameView: some View {
        switch gameId {
        case "ladder": LadderClimb(c: host)
        case "balloon": BalloonPop(c: host)
        case "monster": FeedTheMonster(c: host)
        case "dig": TreasureDig(c: host)
        case "rocket": RocketBuilder(c: host)
        case "hide": HideAndSeek(c: host)
        case "caterpillar": CaterpillarGame(c: host)
        case "sentences": SillySentences(c: host)
        case "busy": BusyPicture(c: host)
        case "box": WhatsInTheBox(c: host)
        case "describe": DescribeAndFind(c: host)
        case "tower": SoundTower(c: host)
        default: PairsGame(c: host)
        }
    }
}

final class DoneFlag { var done = false }

struct StarProgress: View {
    let done: Int
    let total: Int
    var star: CGFloat = 17
    var body: some View {
        // One star for every word, so a star fills each time a word is practised. More than twelve go on two rows. A very
        // long game shows the count and ten stars that fill and start again.
        let few = total <= 30
        let shown = few ? max(1, total) : 10
        let filled = few ? min(done, shown) : (done > 0 && done % 10 == 0 ? 10 : done % 10)
        let perRow = shown > 12 ? (shown + 1) / 2 : shown
        let size = shown > 12 ? min(star, 11) : star
        HStack(spacing: 6) {
            if !few { Text("\(done)").font(.brand(16, .black)).foregroundColor(Theme.ink) }
            VStack(spacing: 1) {
                ForEach(0..<((shown + perRow - 1) / perRow), id: \.self) { r in
                    HStack(spacing: 2) {
                        ForEach((r * perRow)..<min((r + 1) * perRow, shown), id: \.self) { i in Star(size: size, filled: i < filled) }
                    }
                }
            }
        }
        .padding(.horizontal, star < 17 ? 8 : 12).frame(height: 40)
        .background(Capsule().fill(Color.white.opacity(0.9)).shadow(color: Theme.shadow, radius: 4, y: 2))
        .accessibilityElement(children: .ignore).accessibilityLabel("Game progress: \(done) of \(total)")
    }
}

/// The side panel between words: Pip waits there, so the panel never jumps in and out.
struct DockIdle: View {
    @ObservedObject var host: GameHost
    var below = false
    var body: some View {
        let arrange = below ? AnyLayout(HStackLayout(spacing: 14)) : AnyLayout(VStackLayout(spacing: 6))
        return ZStack {
            Theme.cream
            if host.prompt == nil {
                arrange {
                    if host.isGroup && !host.finished { TurnBanner(player: host.currentPlayer) }
                    Pip(pose: host.finished ? .cheer : .wave, size: host.isGroup ? 84 : 110, calm: host.calm)
                    Text(host.finished ? "You did it!" : "Your go!").font(.brand(22, .black)).foregroundColor(Theme.brand)
                }
            }
        }
        .frame(maxWidth: below ? .infinity : nil, maxHeight: .infinity)
        .overlay(alignment: below ? .top : .leading) { Rectangle().fill(Theme.line).frame(width: below ? nil : 1, height: below ? 1 : nil) }
        .background(Theme.cream.ignoresSafeArea())
    }
}

/// Whose turn it is, when more than one person is playing: their animal friend and name.
struct TurnBanner: View {
    let player: Player
    var body: some View {
        HStack(spacing: 6) {
            if let a = player.avatar { AvatarBubble(avatar: a, size: 34, item: nil) } else {
                Image(systemName: "person.fill").font(.system(size: 16, weight: .bold)).foregroundColor(.white)
                    .frame(width: 34, height: 34).background(Circle().fill(Theme.inkSoft))
            }
            Text(player.name).font(.brand(17, .black)).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.6)
        }
        .padding(.leading, 4).padding(.trailing, 12).padding(.vertical, 4)
        .background(Capsule().fill(player.guest ? Theme.inkSoft : Theme.grape))
        .accessibilityElement(children: .ignore).accessibilityLabel("\(player.name)'s turn")
    }
}

/// A word picture that acts out its two-word phrase: recoloured for "red", bigger or smaller for "big" and "little",
/// moving for "jumping" or "spinning". Plain words are drawn as they are.
struct WordPicture: View {
    let item: PracticeItem
    let size: CGFloat
    var calm = false
    @State private var on = false

    private var kind: String { String((item.effect ?? "").split(separator: ":").first ?? "") }
    private var value: String { String((item.effect ?? "").split(separator: ":").dropFirst().first ?? "") }

    var body: some View {
        let inner = size * 0.86
        ZStack {
            picture(inner)
            if kind == "sparkle" {
                ForEach(0..<5, id: \.self) { i in
                    Star(size: size * (i % 2 == 0 ? 0.16 : 0.11))
                        .scaleEffect(on ? 1 : 0.3).opacity(on ? 1 : 0.35)
                        .animation(calm ? nil : .easeInOut(duration: 0.55).repeatForever(autoreverses: true).delay(Double(i) * 0.14), value: on)
                        .offset(x: size * [-0.3, 0.28, -0.12, 0.32, 0.02][i], y: size * [-0.28, -0.3, 0.3, 0.18, -0.36][i])
                }
            }
            if value == "sleep" {
                Text("z z z").font(.brand(size * 0.13, .black)).foregroundColor(Theme.sky)
                    .offset(x: size * 0.2, y: -size * 0.3 - (on ? size * 0.05 : 0)).opacity(on ? 1 : 0.4)
                    .animation(calm ? nil : .easeInOut(duration: 1.2).repeatForever(autoreverses: true), value: on)
            }
        }
        .frame(width: size, height: size)
        .background(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous).fill(Color.white))
        .clipShape(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous).stroke(Theme.line, lineWidth: 1))
        .overlay(alignment: .topLeading) { stemBadge }
        .shadow(color: Theme.shadow, radius: size * 0.05, y: size * 0.03)
        .onAppear { on = true }
    }

    @ViewBuilder private func picture(_ inner: CGFloat) -> some View {
        switch kind {
        case "color":
            // Greyscale picture with the colour screened over it: white stays white, everything else takes the colour.
            Picture(item.image, size: inner).saturation(0).contrast(1.25).brightness(-0.05)
                .overlay { Color(hexString: value).blendMode(.screen) }
                .compositingGroup()
        case "scale":
            let k = CGFloat(Double(value) ?? 1)
            Picture(item.image, size: inner).scaleEffect(on || calm ? k : 1, anchor: k < 1 ? .bottom : .center)
                .animation(calm ? nil : .spring(response: 0.6, dampingFraction: 0.55).delay(0.25), value: on)
        case "anim":
            moving(Picture(item.image, size: inner * 0.8), inner)
        default:
            Picture(item.image, size: inner)
        }
    }

    @ViewBuilder private func moving(_ pic: Picture, _ inner: CGFloat) -> some View {
        let go = on && !calm
        let loop = Animation.easeInOut(duration: 0.45).repeatForever(autoreverses: true)
        switch value {
        case "jump": pic.offset(y: go ? -inner * 0.16 : inner * 0.06).animation(calm ? nil : loop, value: on)
        case "bounce": pic.scaleEffect(x: go ? 0.94 : 1.06, y: go ? 1.08 : 0.9, anchor: .bottom).offset(y: go ? -inner * 0.1 : inner * 0.04).animation(calm ? nil : loop, value: on)
        case "spin": pic.rotationEffect(.degrees(go ? 360 : (calm ? 30 : 0))).animation(calm ? nil : .linear(duration: 1.6).repeatForever(autoreverses: false), value: on)
        case "wobble": pic.rotationEffect(.degrees(go ? 12 : -12), anchor: .bottom).animation(calm ? nil : loop, value: on)
        case "dance": pic.rotationEffect(.degrees(go ? 10 : -10)).offset(x: go ? inner * 0.08 : -inner * 0.08).animation(calm ? nil : loop, value: on)
        case "run": pic.rotationEffect(.degrees(8)).offset(x: go ? inner * 0.2 : -inner * 0.2).animation(calm ? nil : .easeInOut(duration: 0.7).repeatForever(autoreverses: true), value: on)
        case "fly": pic.offset(x: go ? inner * 0.08 : -inner * 0.08, y: go ? -inner * 0.18 : -inner * 0.02).animation(calm ? nil : .easeInOut(duration: 0.9).repeatForever(autoreverses: true), value: on)
        case "fall": pic.rotationEffect(.degrees(go ? 100 : (calm ? 70 : 0))).offset(y: go ? inner * 0.2 : -inner * 0.2).animation(calm ? nil : .easeIn(duration: 1.1).repeatForever(autoreverses: false), value: on)
        case "hide":
            // Peeps out from behind a bush drawn in front of it.
            ZStack(alignment: .bottom) {
                pic.offset(y: go ? inner * 0.34 : (calm ? inner * 0.3 : 0)).animation(calm ? nil : .easeInOut(duration: 1.1).repeatForever(autoreverses: true), value: on)
                HStack(spacing: -inner * 0.12) {
                    ForEach(0..<3, id: \.self) { _ in Circle().fill(Theme.brand).frame(width: inner * 0.42, height: inner * 0.42) }
                }
                .offset(y: inner * 0.2)
            }
            .frame(width: inner, height: inner)
        case "sleep": pic.rotationEffect(.degrees(go || calm ? 80 : 0)).offset(y: inner * 0.08).animation(calm ? nil : .easeInOut(duration: 0.8), value: on)
        default: pic
        }
    }

    /// A small symbol for the carrier phrase ("I can see a…" shows an eye), so the child has a cue for the opener.
    @ViewBuilder private var stemBadge: some View {
        if let icon = item.stemIcon {
            let symbol: String = ["eye": "eye.fill", "me": "person.fill", "point": "hand.point.right.fill", "hold": "hand.raised.fill",
                                  "look": "eyes", "give": "gift.fill", "want": "heart.fill"][icon] ?? "bubble.left.fill"
            Image(systemName: symbol).font(.system(size: size * 0.11, weight: .bold)).foregroundColor(.white)
                .frame(width: size * 0.22, height: size * 0.22).background(Circle().fill(Theme.sky))
                .padding(size * 0.04)
                .accessibilityHidden(true)
        }
    }
}

/// The listening version of the word card: the app says a word or a sound, and the player taps the sound they heard.
/// The right sound glows green. A wrong one glows blue, and the word is said again for another go.
struct ListeningPrompt: View {
    @EnvironmentObject var app: AppState
    @ObservedObject var host: GameHost
    let p: PromptRequest
    let dock: CGFloat
    var below = false
    var scored = false
    @State private var options: [String] = []
    @State private var right: String?
    @State private var wrong: String?
    @State private var firstTry = true
    @State private var again = false
    @State private var speaking = false

    private var item: PracticeItem { p.item }

    /// Where in the word to listen, shown under the ear.
    private var hint: String {
        if item.isSoundCard { return "Which sound is it?" }
        switch item.position {
        case .initial: return "Which sound is at the start?"
        case .medial: return "Which sound is in the middle?"
        case .final: return "Which sound is at the end?"
        }
    }

    /// Says the word or sound, after an opening line if there is one.
    private func say(_ opener: String? = nil) {
        speaking = true
        let done = { speaking = false }
        if item.isSoundCard {
            let sound = { app.voice.speakSound(item.soundId, fallback: item.display, onDone: done) }
            if let opener { app.voice.speak(opener) { sound() } } else { sound() }
        } else {
            app.voice.speak(lines: (opener.map { [$0] } ?? []) + [item.display], onDone: done)
        }
    }

    private func pick(_ sound: String) {
        guard right == nil, wrong == nil else { return }
        if sound == item.soundId {
            right = sound
            host.effect(.sticker); Haptics.success()
            // With a grown-up scoring, the right sound lights up and waits for their score; otherwise the game moves on.
            if scored && !host.freeTurn { return }
            Task { @MainActor in
                await sleepMs(host.calm ? 500 : 900)
                if host.prompt?.key == p.key { host.completeListening(firstTry: firstTry) }
            }
        } else {
            wrong = sound
            firstTry = false
            again = true
            host.effect(.tap); Haptics.thud()
            say("Let's have another listen.")
            Task { @MainActor in
                await sleepMs(1500)
                wrong = nil
            }
        }
    }

    private func symbolText(_ symbol: String, side: CGFloat) -> some View {
        let lines = symbol.split(separator: " ").map(String.init)
        let longest = lines.map(\.count).max() ?? 1
        let fit: CGFloat = lines.count > 1 ? 0.28 : (longest >= 3 ? 0.32 : 0.44)
        return Text(lines.joined(separator: "\n")).font(.word(side * fit)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
            .lineLimit(lines.count).minimumScaleFactor(0.5)
    }

    private func optionButton(_ sound: String, side: CGFloat) -> some View {
        let isRight = right == sound, isWrong = wrong == sound
        let glow: Color = isRight ? Color(hex: 0x2FBF5B) : (isWrong ? Theme.sky : Color.clear)
        return Button { pick(sound) } label: {
            // Clusters show two examples, one above the other ("sp" / "st"); longer vowels ("igh") a little smaller.
            symbolText(app.pack.symbol(sound), side: side)
                .frame(width: side, height: side)
                .background(RoundedRectangle(cornerRadius: side * 0.26, style: .continuous).fill(Color.white))
                .overlay(RoundedRectangle(cornerRadius: side * 0.26, style: .continuous).stroke(isRight || isWrong ? glow : Theme.line, lineWidth: isRight || isWrong ? 6 : 2))
                .shadow(color: isRight || isWrong ? glow.opacity(0.9) : Theme.shadow, radius: isRight || isWrong ? 12 : 3, y: isRight || isWrong ? 0 : 2)
                .scaleEffect(isRight ? 1.08 : 1)
        }
        .buttonStyle(SquishStyle())
        .animation(.spring(response: 0.3, dampingFraction: 0.6), value: right)
        .animation(.easeOut(duration: 0.2), value: wrong)
        .accessibilityLabel(app.pack.soundById[sound]?.label ?? sound)
    }

    var body: some View {
        GeometryReader { geo in
            let gameW = below ? geo.size.width : geo.size.width - dock
            let gameH = below ? geo.size.height - dock : geo.size.height
            let dockW = below ? geo.size.width : dock
            let dockH = below ? dock : geo.size.height
            let count = CGFloat(max(options.count, 2))
            // Side panel: two columns of sounds. Underneath: one row.
            let side = below ? min((dockW * 0.62 - 8 * (count - 1)) / count, dockH - 40, 92)
                : min((dock - 28) / 2, (dockH * 0.5) / ceil(count / 2) - 8, 86)
            let arrange = below ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(spacing: 8))
            arrange {
                VStack(spacing: 6) {
                    if host.isGroup { TurnBanner(player: host.currentPlayer) }
                    Button { say() } label: {
                        ZStack(alignment: .bottomTrailing) {
                            if item.isSoundCard {
                                Image(systemName: "ear.fill").font(.system(size: 40, weight: .bold)).foregroundColor(Theme.sky)
                                    .frame(width: 78, height: 78).background(Circle().fill(Color.white))
                            } else {
                                PictureCard(ref: item.image, size: 78)
                            }
                            Image(systemName: "speaker.wave.2.fill").font(.system(size: 14, weight: .bold)).foregroundColor(.white)
                                .frame(width: 30, height: 30).background(Circle().fill(Theme.sky)).offset(x: 6, y: 6)
                        }
                        .scaleEffect(speaking && !host.calm ? 1.06 : 1)
                        .animation(.easeInOut(duration: 0.3), value: speaking)
                    }
                    .buttonStyle(SquishStyle())
                    .accessibilityLabel("Hear it again")
                    Text(again ? "Let's have another listen" : hint).font(.brand(15, .black)).foregroundColor(again ? Theme.sky : Theme.brand)
                        .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.7)
                }
                if below {
                    HStack(spacing: 8) { ForEach(options, id: \.self) { optionButton($0, side: side) } }
                } else {
                    LazyVGrid(columns: [GridItem(.fixed(side), spacing: 8), GridItem(.fixed(side), spacing: 8)], spacing: 8) {
                        ForEach(options, id: \.self) { optionButton($0, side: side) }
                    }
                }
                if !below { Spacer(minLength: 0) }
            }
            .padding(.horizontal, 10).padding(.top, 10).padding(.bottom, below ? 10 : 0)
            .frame(width: dockW, height: dockH)
            .offset(x: below ? 0 : gameW, y: below ? gameH : 0)
        }
        .task {
            if options.isEmpty, let choices = p.choices {
                options = choices
            } else if options.isEmpty, let plan = host.listening {
                var rng = SystemRandomNumberGenerator()
                options = ListeningRules.options(plan, correct: item.soundId, using: &rng)
            }
            await sleepMs(350)
            // Feed the Monster asks for its food by name.
            say(host.runner.session.gameId == "monster" && !item.isSoundCard ? "The monster wants to eat" : nil)
        }
    }
}

/// Who is talking, shown on the corner of the word picture: Pip while the app says the word, the child when it is their go,
/// each with a speech bubble that moves while they speak.
struct TalkerBadge: View {
    let bird: Bool
    let avatar: Avatar?
    let item: String?
    let size: CGFloat
    let lively: Bool
    let recording: Bool
    let calm: Bool
    @State private var beat = false

    var body: some View {
        HStack(alignment: .top, spacing: -size * 0.12) {
            Group {
                if bird {
                    Art(name: Pip.Pose.wave.rawValue).frame(width: size, height: size)
                        .background(Circle().fill(Color.white))
                } else if let avatar {
                    AvatarBubble(avatar: avatar, size: size, item: item)
                } else {
                    Image(systemName: "person.fill").font(.system(size: size * 0.5, weight: .bold)).foregroundColor(Theme.sky)
                        .frame(width: size, height: size).background(Circle().fill(Color.white))
                }
            }
            .shadow(color: Theme.shadow, radius: 3, y: 2)
            ZStack {
                Image(systemName: "bubble.left.fill").font(.system(size: size * 0.62)).foregroundColor(.white)
                    .shadow(color: Theme.shadow, radius: 2, y: 1)
                Image(systemName: recording ? "mic.fill" : "waveform").font(.system(size: size * 0.26, weight: .heavy))
                    .foregroundColor(bird ? Theme.sky : Theme.coral).offset(y: -size * 0.04)
            }
            .scaleEffect(lively && beat && !calm ? 1.18 : 1, anchor: .bottomLeading)
            .opacity(lively ? 1 : 0.55)
            .offset(y: -size * 0.18)
        }
        .onAppear { withAnimation(.easeInOut(duration: 0.38).repeatForever(autoreverses: true)) { beat = true } }
        .allowsHitTesting(false)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(bird ? "Pip is saying the word" : "Your turn to talk")
    }
}

/// ENG-06/07: the same practice prompt in every game. A new word zooms up in the middle while it is said, then docks in the
/// side panel with "Say it!" and the child's button, leaving the game in view. Tapping the docked picture zooms it again.
struct PracticePrompt: View {
    @EnvironmentObject var app: AppState
    @ObservedObject var host: GameHost
    let p: PromptRequest
    let scored: Bool
    let dock: CGFloat
    let below: Bool
    @ObservedObject var gated: Gated
    @State private var ready = false
    @State private var big: Bool
    @State private var speaking = false
    @StateObject private var mic = Mic()
    /// Child self-check (Update Brief 4, 2.3): Pip's "Did that sound right?" is showing, and the star for answering.
    @State private var asking = false
    @State private var starKey = 0

    init(host: GameHost, p: PromptRequest, scored: Bool, dock: CGFloat, below: Bool = false, gated: Gated) {
        self.host = host; self.p = p; self.scored = scored; self.dock = dock; self.below = below; self.gated = gated
        _big = State(initialValue: p.intro)
    }

    private var item: PracticeItem { p.item }
    /// What the child says: the word, or the sentence a talking game asks for ("I found a cat").
    private var line: String { p.frame ?? item.display }
    private var sentence: Bool { item.level == .sentence || p.frame != nil }
    private var showText: Bool { host.profile.settings.writtenWord || sentence }

    /// The settings of the child whose turn it is.
    private var turnSettings: ProfileSettings { host.runner.seat.profile.settings }
    /// Voice trigger: only in independent play (with scoring on, the grown-up's tap moves the game on).
    private var voiceOn: Bool { turnSettings.voiceTrigger && !scored && !host.freeTurn && Mic.allowed }
    private var recordOn: Bool { turnSettings.recordPlayback && !host.freeTurn && Mic.allowed }
    /// After hearing their recording, the child says whether it sounded right.
    private var selfCheckOn: Bool { ChildSelfCheck.on(turnSettings, recordOn: recordOn, listening: host.listening != nil) }

    /// Pip asks "Did that sound right?" once the child has heard their recording. The voice trigger waits for the answer.
    private func askSelfCheck() {
        asking = true
        app.voice.speak(ChildSelfCheck.question)
    }

    /// Thumbs up or try again: a star either way, and the answer goes with the grown-up's score.
    private func answerSelfCheck(_ c: SelfCheck) {
        host.selfCheck = c
        asking = false
        starKey += 1
        app.voice.effect(.sparkle)
        listenForVoice()
    }

    private func playModel(_ then: (() -> Void)? = nil) {
        // The microphone is closed while the app talks, so it never mistakes its own voice for the child's.
        let wasListening = mic.state == .listening
        mic.stop()
        host.modelPlayed = true
        speaking = true
        let after = {
            speaking = false
            then?()
            if wasListening { listenForVoice() }
        }
        // A sound on its own is the pure sound, said once.
        if item.isSoundCard { app.voice.speakSound(item.soundId, fallback: item.display, onDone: after) } else { app.voice.speak(line, onDone: after) }
    }

    /// Voice trigger: when the child says something and stops, it counts as pressing their button. Nothing is judged or kept.
    private func listenForVoice() {
        guard voiceOn, ready, !host.retryOffer else { return }
        mic.listen {
            guard ready, host.prompt?.key == p.key, !host.retryOffer else { return }
            host.complete(.unscored, by: .voice)
        }
    }

    /// The record button: one press starts recording, the next stops it and plays it straight back. The recording stays
    /// until the word is finished, so the child can listen again or record another go.
    private func recordPressed() {
        switch mic.state {
        case .recording:
            Haptics.thud()
            mic.stopRecording()
            mic.playTake { if selfCheckOn { askSelfCheck() } else { listenForVoice() } }
        case .playing:
            mic.stop()
        default:
            guard ready else { return }
            app.voice.stop()
            speaking = false
            Haptics.thud()
            // A new recording gets a new answer.
            asking = false
            host.selfCheck = .none
            mic.startRecording()
        }
    }

    /// True when the picture should show who is talking: recording or the voice trigger is switched on for this child.
    private var showTalker: Bool { (turnSettings.voiceTrigger || turnSettings.recordPlayback) && !host.freeTurn && Mic.allowed }

    /// Who is talking, at the top left of the picture: Pip while the app says the word, the child while it is their go.
    @ViewBuilder private func talker(_ size: CGFloat) -> some View {
        if showTalker {
            let child = host.currentPlayer
            TalkerBadge(bird: speaking, avatar: child.avatar, item: child.item, size: size,
                        lively: speaking || mic.state == .recording || mic.loud, recording: mic.state == .recording, calm: host.calm)
                .offset(x: -size * 0.3, y: -size * 0.3)
                .opacity(speaking || ready ? 1 : 0)
        }
    }

    private func setBig(_ on: Bool) {
        if host.calm { big = on } else { withAnimation(.spring(response: 0.45, dampingFraction: 0.8)) { big = on } }
    }

    var body: some View {
        GeometryReader { geo in
            let gameW = below ? geo.size.width : geo.size.width - dock
            let gameH = below ? geo.size.height - dock : geo.size.height
            let dockW = below ? geo.size.width : dock
            let dockH = below ? dock : geo.size.height
            let bigSide = min(gameH * 0.66, gameW * (below ? 0.8 : 0.62), 320)
            let small = below ? min(dockW * 0.4, dockH - (showText ? 76 : 28) - (host.isGroup ? 44 : 0))
                : min(dock - 28, geo.size.height * (showText ? 0.36 : 0.42) - 18 - (host.isGroup ? 30 : 0))
            let textW = below ? dockW * 0.46 : dock - 16
            let arrange = below ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(spacing: 8))
            ZStack(alignment: .topLeading) {
                if big {
                    // Zoomed: over the game, lightly dimmed. A tap sends it to the side straight away.
                    Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.3))
                        .frame(width: gameW, height: gameH)
                        .onTapGesture { setBig(false) }
                        .transition(.opacity)
                    VStack(spacing: 8) {
                        WordPicture(item: item, size: bigSide, calm: host.calm)
                            .overlay(alignment: .topLeading) { talker(min(bigSide * 0.3, 84)) }
                        if showText { wordText(sentence ? 24 : 34, width: gameW * 0.8) }
                    }
                    .frame(width: gameW, height: gameH)
                    .allowsHitTesting(false)
                    .transition(.scale(scale: 0.3, anchor: .trailing).combined(with: .opacity))
                }
                arrange {
                  VStack(spacing: 8) {
                    if host.isGroup { TurnBanner(player: host.currentPlayer) }
                    if !big {
                        Button { setBig(true); playModel { setBig(false) } } label: { WordPicture(item: item, size: small, calm: host.calm) }
                            .buttonStyle(SquishStyle())
                            .overlay(alignment: .topLeading) { talker(max(min(small * 0.42, 56), 34)) }
                            .accessibilityLabel(item.word).accessibilityHint("Tap to see it bigger and hear it")
                            .transition(.scale(scale: 0.6).combined(with: .opacity))
                        if showText { wordText(sentence ? 15 : 22, width: textW) }
                    } else {
                        Pip(pose: .listen, size: min(small, 120), calm: host.calm)
                    }
                  }
                  VStack(spacing: 8) {
                    HStack(spacing: 8) {
                        Text(big && item.promptMode == .listenAndCopy ? "Listen!" : S.sayIt).font(.brand(24, .black)).foregroundColor(Theme.brand)
                            .lineLimit(1).minimumScaleFactor(0.7)
                        RoundButton(symbol: "speaker.wave.2.fill", label: "Hear it again", color: Theme.sky, tint: .white, size: 64) { playModel() }
                    }
                    if recordOn {
                        // Press to start recording, press again to stop. "Listen back" stays until the word is finished.
                        HStack(spacing: 8) {
                            RoundButton(symbol: mic.state == .recording ? "stop.fill" : "mic.fill", label: mic.state == .recording ? "Stop recording" : (mic.hasTake ? "Record again" : "Record"),
                                        color: mic.state == .recording ? Theme.coral : .white, tint: mic.state == .recording ? .white : Theme.coral, size: 62) { recordPressed() }
                                .scaleEffect(mic.state == .recording && mic.loud ? 1.12 : 1)
                                .animation(.easeOut(duration: 0.1), value: mic.loud)
                            if mic.state == .recording {
                                Text("Press to stop").font(.brand(14, .black)).foregroundColor(Theme.coralText).lineLimit(2).minimumScaleFactor(0.7)
                            } else if mic.hasTake {
                                BigButton("Listen back", mic.state == .playing ? "sf:speaker.wave.2.fill" : "sf:ear.fill", color: Theme.grape, height: 50, fill: true, pad: 6) {
                                    app.voice.stop(); speaking = false
                                    mic.playTake { if !asking { listenForVoice() } }
                                }
                            }
                        }
                    }
                    // Only a recording opens the question (or the smoke test's screenshot).
                    if asking {
                        Text(ChildSelfCheck.question).font(.brand(18, .black)).foregroundColor(Theme.brand)
                            .multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.7)
                        HStack(spacing: 8) {
                            BigButton(ChildSelfCheck.yes, "sf:hand.thumbsup.fill", color: Theme.brand, height: 58, fill: true, pad: 6) { answerSelfCheck(.thumbsUp) }
                            BigButton(ChildSelfCheck.tryAgain, "sf:ear.fill", color: Theme.sky, height: 58, fill: true, pad: 6) { answerSelfCheck(.tryAgain) }
                        }
                    }
                    if starKey > 0 { SelfCheckStar(calm: host.calm).id(starKey) }
                    if mic.state == .listening {
                        // Voice trigger is listening: a small microphone that grows when it hears something.
                        Image(systemName: "mic.fill").font(.system(size: 15, weight: .bold)).foregroundColor(mic.loud ? Theme.coral : Theme.inkSoft)
                            .scaleEffect(mic.loud ? 1.4 : 1).animation(.easeOut(duration: 0.1), value: mic.loud)
                            .frame(height: 18).accessibilityLabel("Listening")
                    }
                    if host.runner.repetitionsThisStep > 1 {
                        let n = host.runner.repetitionIndex
                        HStack(spacing: 6) {
                            ForEach(0..<host.runner.repetitionsThisStep, id: \.self) { i in
                                Circle().fill(i < n - 1 ? Theme.brand : (i == n - 1 ? Theme.sun : Theme.line)).frame(width: 16, height: 16)
                            }
                        }
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel("Say it \(n) of \(host.runner.repetitionsThisStep)")
                    }
                    if host.retryOffer {
                        VStack(spacing: 4) {
                            BigButton("Again", "sf:arrow.counterclockwise", color: Theme.sky, height: 46, fill: true, pad: 8) { host.retry() }
                            BigButton("Next", "sf:arrow.right", height: 46, fill: true, pad: 8) { host.closeStep(p) }
                        }
                        .task(id: p.key) {
                            try? await Task.sleep(nanoseconds: 3_000_000_000)
                            if host.retryOffer && host.prompt?.key == p.key { host.closeStep(p) }
                        }
                    } else if !scored || host.freeTurn {
                        // SCR-04: with adult scoring on, the child's button is hidden and the game waits for the adult.
                        BigButton(p.actionLabel, p.actionEmoji, color: Theme.brand, height: 66, enabled: ready, fill: true, pad: 8) {
                            if ready { host.complete(.unscored, by: .childTap) }
                        }
                    }
                  }
                  if !below { Spacer(minLength: 0) }
                }
                .padding(.horizontal, 10).padding(.top, 10).padding(.bottom, below ? 10 : 0)
                .frame(width: dockW, height: dockH)
                .offset(x: below ? 0 : gameW, y: below ? gameH : 0)
                if host.canHideWord {
                    // For the grown-up: hide a word the child doesn't know, straight from the card (behind the adult gate).
                    Button { gated.run(app) { host.hideCurrentWord() } } label: {
                        Image(systemName: "eye.slash").font(.system(size: 15, weight: .bold)).foregroundColor(Theme.inkSoft)
                            .frame(width: 44, height: 44).contentShape(Rectangle())  // the whole square is tappable, not just the eye
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Grown-ups: hide this word")
                    .offset(x: geo.size.width - 46, y: geo.size.height - 46)
                }
            }
        }
        .task {
            if item.promptMode == .listenAndCopy {
                let flag = DoneFlag()
                playModel { flag.done = true }
                var waited = 0
                while !flag.done && waited < 8000 {
                    try? await Task.sleep(nanoseconds: 100_000_000)
                    waited += 100
                }
                if big { try? await Task.sleep(nanoseconds: 350_000_000); setBig(false) }
                try? await Task.sleep(nanoseconds: 800_000_000) // ENG-07: active about 1 s after the model ends
            } else {
                try? await Task.sleep(nanoseconds: 1_500_000_000) // or 1.5 s after the picture appears
                setBig(false)
            }
            ready = true
            listenForVoice()
        }
        .onAppear {
            if app.selfCheckOnOpen { app.selfCheckOnOpen = false; asking = true }
        }
        .onDisappear { mic.cancel() }
    }

    private func wordText(_ size: CGFloat, width: CGFloat) -> some View {
        Text(line).font(.word(size)).multilineTextAlignment(.center).foregroundColor(Theme.ink)
            .lineLimit(2).minimumScaleFactor(0.5).frame(maxWidth: width)
            .padding(.horizontal, 10).padding(.vertical, 2)
            .background(big ? Capsule().fill(Color.white.opacity(0.92)) : Capsule().fill(Color.clear))
    }
}

/// The star a child gets for checking their own word, whichever button they pressed. Calm mode shows it without movement.
private struct SelfCheckStar: View {
    let calm: Bool
    @State private var shown = false
    @State private var gone = false

    var body: some View {
        Image(systemName: "star.fill").font(.system(size: 44, weight: .bold)).foregroundColor(Theme.sun)
            .scaleEffect(calm ? 1 : (gone ? 1.4 : (shown ? 1 : 0.2)))
            .opacity(gone ? 0 : 1)
            .accessibilityLabel("A star for checking")
            .task {
                if calm { shown = true } else { withAnimation(.spring(response: 0.35, dampingFraction: 0.6)) { shown = true } }
                try? await Task.sleep(nanoseconds: 1_400_000_000)
                if calm { gone = true } else { withAnimation(.easeOut(duration: 0.3)) { gone = true } }
            }
    }
}

/// SCR-02: on the left or right edge, buttons at least 64 points tall, each with icon, word and colour.
struct ScoringBar: View {
    @ObservedObject var host: GameHost
    var wide = false
    /// Opens the coaching card for the sound on screen. Nil hides the Help button (listening games).
    var onHelp: (() -> Void)? = nil
    @State private var undo = false

    var body: some View {
        // Scoring is only for a child's own practice. On a grown-up's turn the buttons fade and rest.
        let active = host.prompt != nil && !host.retryOffer && !host.freeTurn
        let three = host.profile.settings.scoringButtons == .three
        let arrange = wide ? AnyLayout(HStackLayout(spacing: 8)) : AnyLayout(VStackLayout(spacing: 8))
        arrange {
            if !wide {
                // Sideways, Help sits by the "Grown-up" label; held upright there is room for it beside Skip and Undo.
                if let onHelp {
                    Button(action: onHelp) {
                        HStack(spacing: 4) {
                            Label("Grown-up", systemImage: "person.fill").font(.brand(13, .bold)).foregroundColor(Theme.inkSoft)
                            Image(systemName: "questionmark.circle.fill").font(.system(size: 20, weight: .bold)).foregroundColor(Theme.brand)
                        }
                        .padding(.vertical, 3).padding(.horizontal, 4).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Help: how to help with this sound")
                } else {
                    Label("Grown-up", systemImage: "person.fill").font(.brand(13, .bold)).foregroundColor(Theme.inkSoft)
                }
            }
            ScoreButton(icon: "checkmark", label: "Correct", color: Palette.correct, enabled: active) { host.complete(.correct, by: .adultScore) }
            if three { ScoreButton(icon: "hands.sparkles.fill", label: "With help", color: Palette.help, enabled: active) { host.complete(.withHelp, by: .adultScore) } }
            ScoreButton(icon: "arrow.clockwise", label: "Not yet", color: Palette.notYet, enabled: active) { host.complete(.notYet, by: .adultScore) }
            if !wide { Spacer(minLength: 0) }
            HStack(spacing: 6) {
                MiniScoreButton(icon: "forward.end.fill", label: "Skip", enabled: active) { host.complete(.skipped, by: .adultScore) }
                MiniScoreButton(icon: "arrow.uturn.backward", label: "Undo", enabled: host.runner.lastScored != nil) { undo = true }
                if wide, let onHelp {
                    MiniScoreButton(icon: "questionmark.circle", label: "Help", enabled: true, action: onHelp)
                        .accessibilityLabel("Help: how to help with this sound")
                }
            }
            .frame(width: wide ? (onHelp != nil ? 160 : 112) : nil)
        }
        .padding(8)
        .frame(width: wide ? nil : (UIDevice.current.userInterfaceIdiom == .pad ? 150 : 118))
        .frame(maxWidth: wide ? .infinity : nil, maxHeight: wide ? nil : .infinity)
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
            Upright { upright in
            AnyLayout(upright ? AnyLayout(VStackLayout(spacing: 14)) : AnyLayout(HStackLayout(spacing: 20))).callAsFunction {
                ZStack(alignment: .bottomTrailing) {
                    Art(name: "game_" + gameId).frame(width: upright ? 150 : 190, height: upright ? 150 : 190).clipShape(RoundedRectangle(cornerRadius: 30, style: .continuous))
                    Image(systemName: "hand.point.up.left.fill").font(.system(size: 54)).foregroundColor(.white)
                        .shadow(color: .black.opacity(0.35), radius: 4, y: 2)
                        .offset(x: 6, y: down ? 2 : 22)
                }
                VStack(spacing: 14) {
                    HStack(alignment: .center, spacing: 10) {
                        Pip(pose: .wave, size: 72, calm: calm)
                        Text(S.rules[gameId] ?? "").font(.brand(22)).foregroundColor(Theme.ink).multilineTextAlignment(.leading)
                            .frame(maxWidth: 260, alignment: .leading).fixedSize(horizontal: false, vertical: true)
                    }
                    BigButton("Got it", "sf:hand.thumbsup.fill", color: Theme.brand, action: onClose)
                }
            }
            .padding(upright ? 16 : 24)
            .card(radius: 36, fill: Theme.cream)
            .padding(.horizontal, 10)
            }
        }
        .onAppear {
            guard !calm else { return }
            withAnimation(.easeInOut(duration: 0.7).repeatForever(autoreverses: true)) { down = true }
        }
    }
}
