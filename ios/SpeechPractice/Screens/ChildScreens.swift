import SpeechCore
import SwiftUI

let gameEmoji = ["ladder": "🪜", "balloon": "🎈", "monster": "👾", "dig": "⛏️", "rocket": "🚀", "pairs": "🃏"]
let worldNames: [(String, String)] = [("Sunny Meadow", "🌻"), ("Ocean Bay", "🐳"), ("Starry Space", "🪐")]

func positionShort(_ p: Position) -> String {
    switch p {
    case .initial: return "Start"
    case .medial: return "Middle"
    case .final: return "End"
    }
}

// MARK: - First-run setup (J1)

struct WelcomeScreen: View {
    @EnvironmentObject var app: AppState
    @State private var step = 0
    @State private var gate = false
    @State private var nickname = ""
    @State private var avatar = ""
    @State private var group = ""
    @State private var age: AgeBand?
    @State private var sound: String?
    @State private var positions: Set<Position> = [.initial]
    @State private var level: Level = .words
    @State private var mode: PromptMode = .listenAndCopy
    @State private var pin = ""
    @State private var recovery: String?

    private func finish() {
        let p = app.repo.createProfile(nickname: nickname, avatarId: avatar.isEmpty ? app.pack.avatars[0].id : avatar, group: group.isEmpty ? nil : group, ageBand: age)
        if let sid = sound, let s = app.pack.soundById[sid] {
            let ps = s.isCluster ? [Position.initial] : s.positionList.filter { positions.contains($0) }
            for pos in ps { app.repo.newTarget(p.id, sound: s.id, position: pos, level: level, mode: mode) }
        }
        app.repo.setSetting(SettingKey.setupDone, "1")
        app.lockAdult()
        app.changed()
        app.resetTo(.whoIsPlaying)
    }

    var body: some View {
        AdultScaffold(title: "Set up", onBack: step > 1 ? { step -= 1 } : nil) {
            switch step {
            case 0:
                Spacer(minLength: 24)
                Text("👋 Welcome").font(.system(size: 34, weight: .bold))
                Text("Short, fun games that help children practise their speech sounds.").font(.system(size: 18))
                Button { gate = true } label: { Text("Set up").font(.title2.bold()).frame(minWidth: 160, minHeight: 56) }
                    .buttonStyle(.borderedProminent).padding(.top, 24)
                HelpText("A grown-up sets up the app. It takes about a minute.")
            case 1:
                SectionTitle("Your privacy")
                Text(S.privacy).font(.system(size: 18))
                Text(S.intendedPurpose).font(.system(size: 14)).foregroundColor(Palette.muted).padding(.top, 8)
                Button("Continue") { step = 2 }.buttonStyle(.borderedProminent).padding(.top, 16)
            case 2:
                SectionTitle("Add a child")
                ProfileFields(nickname: $nickname, avatar: $avatar, group: $group, age: $age)
                Button("Next: choose a sound") { step = 3 }.buttonStyle(.borderedProminent)
                    .disabled(nickname.trimmingCharacters(in: .whitespaces).isEmpty)
            case 3:
                SectionTitle("First sound to practise")
                HelpText("You can add more sounds and change these at any time.")
                SoundGrid(selected: Set([sound].compactMap { $0 }), targetableOnly: true) { id in sound = sound == id ? nil : id }
                if let sid = sound, let s = app.pack.soundById[sid] {
                    if !s.isCluster {
                        SectionTitle("Word position")
                        HelpText(S.positionHelp)
                        HStack {
                            ForEach(s.positionList, id: \.self) { p in
                                Chip(positionShort(p), positions.contains(p)) { if positions.contains(p) { positions.remove(p) } else { positions.insert(p) } }
                            }
                        }
                    }
                    LevelPicker(level: $level, cluster: s.isCluster)
                    PromptModePicker(mode: $mode)
                }
                Button("Next") { step = 4 }.buttonStyle(.borderedProminent).padding(.top, 8)
                    .disabled(!(sound.flatMap { app.pack.soundById[$0] }.map { $0.isCluster || !positions.intersection($0.positionList).isEmpty } ?? false))
            default:
                SectionTitle("Adult PIN (optional)")
                HelpText("A 4-digit PIN keeps curious children out of the adult area. Useful in schools.")
                if let recovery {
                    Text("Write down this recovery code. It is shown only once:")
                    Text(recovery).font(.system(size: 30, weight: .bold)).textSelection(.enabled)
                    HelpText("If you forget the PIN, you'll need this code. Resetting the PIN never deletes data.")
                    BigButton("Hand to child", "🙌", action: finish).padding(.top, 20)
                } else {
                    SecureField("PIN", text: $pin).keyboardType(.numberPad).textFieldStyle(.roundedBorder).frame(maxWidth: 200)
                        .onChange(of: pin) { pin = String($0.filter(\.isNumber).prefix(4)) }
                    HStack {
                        Button("Set PIN") { recovery = app.setPin(pin) }.buttonStyle(.borderedProminent).disabled(pin.count != 4)
                        Button("Skip", action: finish).buttonStyle(.bordered)
                    }
                }
            }
        }
        .sheet(isPresented: $gate) {
            AdultGateView(onDismiss: { gate = false }, onPass: { gate = false; step = 1 })
        }
    }
}

// MARK: - Who's playing?

struct WhoIsPlayingScreen: View {
    @EnvironmentObject var app: AppState
    @StateObject private var gated = Gated()
    @State private var groupFilter: String?

    var body: some View {
        let _ = app.version
        let profiles = app.repo.profiles()
        let locked = app.lockedProfileId
        let groups = Array(Set(profiles.compactMap(\.group))).sorted()
        let shown = profiles.filter { (locked == nil || $0.id == locked) && (groupFilter == nil || $0.group == groupFilter) }
        VStack(alignment: .leading) {
            HStack {
                Text("Who's playing?").font(.system(size: 34, weight: .bold, design: .rounded))
                    .onTapGesture { app.voice.speak(S.whoIsPlaying) }
                Spacer()
                AdultsButton { gated.run(app) { app.go(.adultHome) } }
            }
            if !groups.isEmpty && locked == nil {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        Chip("Everyone", groupFilter == nil) { groupFilter = nil }
                        ForEach(groups, id: \.self) { g in Chip(g, groupFilter == g) { groupFilter = g } }
                    }
                }
            }
            if shown.isEmpty {
                Spacer()
                Text("Ask a grown-up to add you. 🙂").font(.system(size: 26)).frame(maxWidth: .infinity)
                Spacer()
            } else {
                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 16)], spacing: 16) {
                        ForEach(shown) { p in
                            Button {
                                let last = app.repo.setting(SettingKey.lastProfile)
                                let open = {
                                    app.voice.effect(.tap)
                                    app.repo.setSetting(SettingKey.lastProfile, p.id)
                                    app.repo.touchProfile(p.id)
                                    app.changed()
                                    app.go(.hub(p.id))
                                }
                                // ADL-06: in "only adults switch" mode, choosing a different child needs the gate.
                                if app.adultsSwitch, let last, last != p.id { gated.run(app, open) } else { open() }
                            } label: {
                                VStack {
                                    AvatarBubble(avatar: app.avatar(p.avatarId), size: 110, item: app.repo.rewards(p.id).equippedItem)
                                    Text(p.nickname).font(.system(size: 22, weight: .bold, design: .rounded)).foregroundColor(Palette.ink).lineLimit(1)
                                }
                                .padding(12).frame(maxWidth: .infinity)
                                .background(RoundedRectangle(cornerRadius: 24).fill(Color.white))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Play as \(p.nickname)")
                        }
                    }
                    .padding(8)
                }
            }
        }
        .padding(16)
        .background(Palette.bg.ignoresSafeArea())
        .onAppear { app.voice.speak(S.whoIsPlaying) }
        .gateSheet(gated)
    }
}

// MARK: - Game hub

struct HubScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    @StateObject private var gated = Gated()
    @State private var setupGame: String?

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId) {
            hub(profile)
        } else {
            Color.clear.onAppear { app.home() }
        }
    }

    @ViewBuilder private func hub(_ profile: Profile) -> some View {
        let targets = app.repo.targets(profileId).filter(\.active)
        let reward = app.repo.rewards(profileId)
        let today = app.repo.trialsSince(profileId, app.startOfTodayMs())
        let goal = profile.settings.dailyGoal
        let worlds = app.rewards.worldsUnlocked(reward)
        let calm = app.calm(profile)
        let ent = app.entitlements()
        HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 8) {
                AvatarBubble(avatar: app.avatar(profile.avatarId), size: 96, item: reward.equippedItem)
                Text(profile.nickname).font(.system(size: 22, weight: .bold, design: .rounded))
                RainbowGoal(progress: Double(today) / Double(max(goal, 1))).frame(width: 170)
                    .onTapGesture { app.voice.speak(today >= goal ? S.goalReached : "Keep going to fill your rainbow!") }
                HStack { Text("🫙").font(.system(size: 40)); Text("⭐ \(reward.stars)").font(.system(size: 24, weight: .bold)) }
                    .accessibilityElement(children: .ignore).accessibilityLabel("\(reward.stars) stars")
                Button { app.go(.stickers(profileId)) } label: { Text("📒 Stickers").font(.system(size: 20)).frame(minHeight: 64) }.buttonStyle(.bordered)
                Spacer()
                Button {
                    let go = { app.resetTo(.whoIsPlaying) }
                    if app.adultsSwitch || app.lockedProfileId != nil { gated.run(app, go) } else { go() }
                } label: { Text("🔄 Switch player").font(.system(size: 18)).frame(minHeight: 64) }.buttonStyle(.bordered)
            }
            .frame(width: 210)
            VStack(alignment: .leading) {
                HStack {
                    ForEach(0..<3, id: \.self) { i in
                        let open = i < worlds
                        Button {
                            if open { var r = reward; r.currentWorld = i; app.repo.saveRewards(r); app.changed() }
                        } label: {
                            Text(open ? worldNames[i].1 : "🔒").font(.system(size: 34)).frame(width: 72, height: 72)
                                .background(Circle().fill(open ? Palette.worlds[i] : Color.gray.opacity(0.4)))
                                .overlay(Circle().stroke(Palette.ink, lineWidth: i == reward.currentWorld ? 4 : 0))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(open ? worldNames[i].0 : "\(worldNames[i].0), locked")
                        if i < 2 { Text("···").font(.system(size: 24)).foregroundColor(Palette.muted) }
                    }
                    Spacer()
                    AdultsButton { gated.run(app) { app.go(.profileDetail(profileId)) } }
                }
                if today >= goal { Text("🌈 Practice done for today. Time for a break!").font(.system(size: 20)).padding(6) }
                if targets.isEmpty {
                    Spacer()
                    Text("🙂 Ask your grown-up to choose your sounds.").font(.system(size: 24)).frame(maxWidth: .infinity)
                    Spacer()
                } else {
                    ScrollView {
                        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: 3), spacing: 12) {
                            ForEach(Games.ids, id: \.self) { g in
                                let allowed = ent.canPlay(g)
                                Button {
                                    app.voice.effect(.tap)
                                    setupGame = g
                                } label: {
                                    VStack {
                                        Text(gameEmoji[g] ?? "🎲").font(.system(size: 56)).bounce(calm || !allowed)
                                        Text(Games.name(g)).font(.system(size: 18, weight: .bold, design: .rounded)).foregroundColor(Palette.ink).multilineTextAlignment(.center)
                                    }
                                    .padding(12).frame(maxWidth: .infinity, minHeight: 130)
                                    .background(RoundedRectangle(cornerRadius: 28).fill(Color.white.opacity(allowed ? 1 : 0.5)))
                                }
                                .buttonStyle(.plain)
                                .disabled(!allowed)
                                .accessibilityLabel(Games.name(g))
                            }
                        }
                        .padding(4)
                    }
                }
            }
        }
        .padding(12)
        .background(Palette.worlds[reward.currentWorld % 3].opacity(0.25).ignoresSafeArea())
        .onAppear {
            app.applyVolumes(profile)
            app.voice.speak(targets.isEmpty ? S.noTargets : (today >= goal ? S.goalReached : S.hello(profile.nickname)))
        }
        .sheet(item: Binding(get: { setupGame.map { GameId(id: $0) } }, set: { setupGame = $0?.id })) { g in
            GameSetupView(profile: profile, targets: targets, gameId: g.id, gated: gated) { setupGame = nil }
                .environmentObject(app)
        }
        .gateSheet(gated)
    }
}

struct GameId: Identifiable { let id: String }

/// The game setup pop-up: big "Let's play", today's targets as pictures, and the gated scoring switch.
struct GameSetupView: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let targets: [Target]
    let gameId: String
    @ObservedObject var gated: Gated
    let onDismiss: () -> Void
    @State private var scored = false
    @State private var left = false

    var body: some View {
        VStack(spacing: 14) {
            Text("\(gameEmoji[gameId] ?? "") \(Games.name(gameId))").font(.system(size: 26, weight: .bold, design: .rounded))
            HStack {
                ForEach(targets) { t in
                    let s = app.pack.soundById[t.soundId]
                    Text(s?.emoji ?? "").font(.system(size: 40)).accessibilityLabel(s?.label ?? "")
                }
            }
            BigButton(S.letsPlay, "▶️", color: Palette.correct, height: 96, fill: true) {
                app.barOnLeft = left
                onDismiss()
                app.go(.play(profile.id, gameId, scored))
            }
            Divider()
            Toggle("🔒 Adult scoring", isOn: Binding(get: { scored }, set: { on in
                if app.adultUnlocked { app.adultInput(); scored = on } else { onDismiss(); gated.run(app) { scored = on } }
            }))
            if scored {
                HStack {
                    Text("Scoring bar:")
                    Chip("Left", left) { left = true }
                    Chip("Right", !left) { left = false }
                }
            }
            Button("Close", action: onDismiss)
        }
        .padding(24)
        .presentationDetents([.medium, .large])
        .onAppear {
            left = app.barOnLeft
            app.voice.speak(S.rules[gameId] ?? "")
        }
    }
}

// MARK: - Reward screen

struct RewardScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let result: GameFinish
    @StateObject private var gated = Gated()
    @State private var shown = false
    @State private var summary = false

    var body: some View {
        let _ = app.version
        let profile = app.repo.profile(profileId)
        let today = app.repo.trialsSince(profileId, app.startOfTodayMs())
        let goal = max(profile?.settings.dailyGoal ?? 60, 1)
        let calm = app.calm(profile)
        ZStack(alignment: .topTrailing) {
            VStack(spacing: 16) {
                HStack(spacing: 0) {
                    ForEach(0..<min(result.trials, 10), id: \.self) { _ in Text("⭐").font(.system(size: 40)) }
                    if result.trials > 10 { Text("+").font(.system(size: 40)) }
                }
                .scaleEffect(shown ? 1 : 0.3)
                HStack {
                    if let s = result.sticker { Text(s).font(.system(size: 110)).scaleEffect(shown ? 1 : 0.3) }
                    if let g = result.goalSticker { Text(g).font(.system(size: 110)).scaleEffect(shown ? 1 : 0.3) }
                    RainbowGoal(progress: Double(today) / Double(goal)).frame(width: 160)
                }
                if result.newWorld { Text("🗺️ New world!").font(.system(size: 28, weight: .bold)) }
                HStack(spacing: 16) {
                    BigButton("Play again", "🔁", color: Palette.correct) { app.replace(.play(profileId, result.gameId, result.scored)) }
                    BigButton("Map", "🗺️") { app.back() }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            if result.scored {
                Button("🔒 Adult summary") { gated.run(app) { summary = true } }.buttonStyle(.bordered).padding()
            }
        }
        .background(Palette.bg.ignoresSafeArea())
        .contentShape(Rectangle())
        .onTapGesture { shown = true } // RWD-09: animations are short and a tap skips them
        .onAppear {
            app.voice.effect(.cheer)
            let lines = [S.praise.randomElement(), result.sticker.map { _ in S.sticker }, result.newWorld ? S.newWorld : nil,
                         result.goalReachedToday ? S.goalReached : nil, S.grownUpCanSee].compactMap { $0 }
            app.voice.speak(lines.joined(separator: " "))
            if calm { shown = true } else { withAnimation(.spring(response: 0.7, dampingFraction: 0.6)) { shown = true } }
        }
        .sheet(isPresented: $summary) { AdultSummaryView(profileId: profileId, result: result) { summary = false }.environmentObject(app) }
        .gateSheet(gated)
    }
}

/// SCR-08/09: neutral counts per target, plus a session note.
struct AdultSummaryView: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let result: GameFinish
    let onDismiss: () -> Void
    @State private var note = ""

    var body: some View {
        let targets = Dictionary(uniqueKeysWithValues: app.repo.targets(profileId).map { ($0.id, $0) })
        NavigationStack {
            Form {
                ForEach(result.summary.keys.sorted(), id: \.self) { tid in
                    let c = result.summary[tid]!
                    Section(targets[tid].map { ReportHtml.targetLabel(app.pack, $0) } ?? "Target") {
                        Text("Trials \(c.total) · Correct \(c.correct) · With help \(c.withHelp) · Not yet \(c.notYet) · Skipped \(c.skipped)")
                        Text("% Correct \(Stats.whole(c.pctCorrect)) · % With help \(Stats.whole(c.pctWithHelp)) · % Not yet \(Stats.whole(c.pctNotYet))")
                            .foregroundColor(Palette.muted)
                    }
                }
                Section("Session note (optional)") {
                    TextField("e.g. tired today, used a mirror", text: $note, axis: .vertical).lineLimit(3...6)
                }
            }
            .navigationTitle("Adult summary").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close", action: onDismiss) }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let n = note.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !n.isEmpty { app.repo.setSessionNote(result.sessionId, String(n.prefix(500))) }
                        onDismiss()
                    }
                }
            }
        }
    }
}

// MARK: - Sticker book and dress-up

struct StickerBookScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    @State private var page = 0
    @State private var holding: String?
    private let scenes: [(String, Color)] = [("🌳🌼🌳", Color(hex: 0xCDEFC2)), ("🌊🐚🌊", Color(hex: 0xC4E6F5)), ("✨🌙✨", Color(hex: 0x2C3166))]

    var body: some View {
        let _ = app.version
        let reward = app.repo.rewards(profileId)
        let items = app.rewards.unlockedItems(reward.stars)
        HStack(spacing: 12) {
            VStack(alignment: .leading) {
                HStack {
                    Button { app.back() } label: { Text("🗺️ Map").font(.system(size: 20)).frame(minHeight: 64) }.buttonStyle(.bordered)
                    ForEach(0..<scenes.count, id: \.self) { i in Chip("\(i + 1)", page == i) { page = i } }
                }
                // RWD-02: tap a sticker, then tap the page to place it.
                GeometryReader { geo in
                    ZStack(alignment: .topLeading) {
                        RoundedRectangle(cornerRadius: 24).fill(scenes[page].1)
                        Text(scenes[page].0).font(.system(size: 40)).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                        ForEach(Array(reward.placements.enumerated()).filter { $0.element.page == page }, id: \.offset) { _, pl in
                            Text(pl.sticker).font(.system(size: 48)).position(x: pl.x * geo.size.width, y: pl.y * geo.size.height)
                        }
                    }
                    .contentShape(Rectangle())
                    .gesture(SpatialTapGesture().onEnded { e in
                        guard let s = holding else { return }
                        var r = reward
                        r.placements.append(StickerPlacement(sticker: s, x: e.location.x / max(geo.size.width, 1), y: e.location.y / max(geo.size.height, 1), page: page))
                        app.repo.saveRewards(r)
                        holding = nil
                        app.voice.effect(.pop)
                        app.changed()
                    })
                }
            }
            VStack(alignment: .leading) {
                Text("My stickers").font(.system(size: 20, weight: .bold))
                ScrollView {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 3)) {
                        ForEach(Array(reward.stickers.enumerated()), id: \.offset) { _, s in
                            Button { holding = s; app.voice.effect(.tap) } label: {
                                Text(s).font(.system(size: 40)).frame(minWidth: 64, minHeight: 64)
                                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Palette.primary, lineWidth: holding == s ? 3 : 0))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                if !items.isEmpty {
                    Text("Dress up").font(.system(size: 20, weight: .bold))
                    ScrollView(.horizontal) {
                        HStack {
                            Button { var r = reward; r.equippedItem = nil; app.repo.saveRewards(r); app.changed() } label: {
                                Text("🚫").font(.system(size: 36)).frame(minWidth: 64, minHeight: 64)
                            }.buttonStyle(.plain)
                            ForEach(items) { it in
                                Button { var r = reward; r.equippedItem = it.emoji; app.repo.saveRewards(r); app.changed() } label: {
                                    Text(it.emoji).font(.system(size: 36)).frame(minWidth: 64, minHeight: 64)
                                        .overlay(Circle().stroke(Palette.primary, lineWidth: reward.equippedItem == it.emoji ? 3 : 0))
                                }.buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
            .frame(width: 240)
        }
        .padding(12)
        .background(Palette.bg.ignoresSafeArea())
    }
}
