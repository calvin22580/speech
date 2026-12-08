import SwiftUI
import SpeechCore

// The session planner for schools (Update Brief 4, 1.5). From the grown-ups' home screen: pick up to four children (from
// a group if there are groups) and a game or "Surprise me", and the game starts straight away with each child's own
// sounds, with no walk along the map. Sessions can be saved by name and started again in one tap. Adults only.
// Kept in step with the Android SessionPlanner.kt.

extension AppState {
    /// True when planned sessions start with the grown-up scoring each turn (the default).
    var sessionScored: Bool { repo.setting(SettingKey.sessionScored) != "off" }

    /// Whether a child can join a session: still on the device, not archived, with at least one sound chosen.
    func canJoinSession(_ profileId: String) -> Bool {
        guard let p = repo.profile(profileId), p.archivedAt == nil else { return false }
        return repo.targets(profileId).contains { $0.active }
    }

    /// Starts a planned session: the first child who can play leads, the others take turns, and the game opens straight
    /// away. False if none of the children can play.
    @discardableResult
    func startSession(_ childIds: [String], gameId: String, scored: Bool? = nil) -> Bool {
        let players = SessionPlanner.players(childIds) { canJoinSession($0) }
        guard let lead = players.first else { return false }
        let game = SessionPlanner.pickGame(gameId)
        setParty(Array(players.dropFirst()), for: lead)
        // A planned session practises each child's own sounds, so the game opens as a talking game even if the first
        // child last played it in Listening.
        if ListeningRules.games.contains(game) { repo.setSetting(ListeningRules.modeKey(lead, game), "talk") }
        go(.play(lead, game, scored ?? sessionScored))
        return true
    }
}

private let cannotPlay = "None of these children can play right now. Each child needs at least one sound chosen."

/// On the grown-ups' home screen: "Start a session", and each saved session as a one-tap button.
struct SessionStarter: View {
    @EnvironmentObject var app: AppState
    let profiles: [Profile]
    @State private var problem: String?

    var body: some View {
        let _ = app.version
        if profiles.contains(where: { $0.archivedAt == nil }) {
            Flow {
                Button { app.go(.sessionPlanner) } label: {
                    Label(tr("Start a session"), systemImage: "person.3.fill").frame(minHeight: 36)
                }
                .buttonStyle(.borderedProminent)
                ForEach(app.repo.savedSessions()) { s in
                    Button {
                        if !app.startSession(s.childIds, gameId: s.gameId) { problem = cannotPlay }
                    } label: {
                        Label(s.name, systemImage: "play.fill").frame(minHeight: 36)
                    }
                    .buttonStyle(.bordered)
                    .accessibilityLabel("Start \(s.name)")
                }
            }
            .padding(.top, 8)
            .alert(problem ?? "", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {
                Button(tr("OK"), role: .cancel) {}
            }
        }
    }
}

struct SessionPlannerScreen: View {
    @EnvironmentObject var app: AppState
    @State private var group: String?
    @State private var selected: [String] = []
    @State private var game = SavedSession.surprise
    @State private var editing: SavedSession?
    @State private var naming = false
    @State private var name = ""
    @State private var deleting: SavedSession?
    @State private var problem: String?

    var body: some View {
        let _ = app.version
        let profiles = app.repo.profiles().filter { $0.archivedAt == nil }
        let groups = Array(Set(profiles.compactMap(\.group))).sorted()
        let saved = app.repo.savedSessions()
        let shown = profiles.filter { group == nil || $0.group == group }
        let today = app.today()
        let scored = app.sessionScored

        AdultScaffold(title: "Start a session", onBack: { app.back() }) {
            if !saved.isEmpty {
                SectionTitle("Saved sessions")
                ForEach(saved) { s in
                    CardBox {
                        Text(s.name).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                        MetaText([names(s.childIds, profiles).isEmpty ? "No children" : names(s.childIds, profiles), gameName(s.gameId)].joined(separator: " · "))
                        Flow {
                            Button(tr("Start")) { if !app.startSession(s.childIds, gameId: s.gameId, scored: scored) { problem = cannotPlay } }
                                .buttonStyle(.borderedProminent).frame(minHeight: 44)
                            Button(tr("Change")) {
                                editing = s
                                selected = s.childIds.filter { id in profiles.contains { $0.id == id } }
                                game = s.gameId
                                group = nil
                            }
                            .buttonStyle(.bordered).frame(minHeight: 44)
                            Button(tr("Delete"), role: .destructive) { deleting = s }.frame(minHeight: 44)
                        }
                        .padding(.top, 6)
                    }
                }
            }

            SectionTitle(editing.map { "Children in “\($0.name)” (\(selected.count) of \(SessionPlanner.maxChildren))" }
                         ?? "Children (\(selected.count) of \(SessionPlanner.maxChildren))")
            HelpText(trf("Pick up to {maxChildren} children. They take turns, each practising their own sounds. The number shows the order they play in.", ("maxChildren", SessionPlanner.maxChildren)))
            if !groups.isEmpty {
                Flow {
                    Chip("Everyone", group == nil) { group = nil }
                    ForEach(groups, id: \.self) { g in Chip(g, group == g) { group = g } }
                }
                .padding(.bottom, 4)
            }
            if shown.isEmpty { HelpText("No children here yet.") }
            ForEach(shown) { p in childRow(p, today: today) }

            SectionTitle("Game")
            Flow {
                Chip("Surprise me", game == SavedSession.surprise) { game = SavedSession.surprise }
                ForEach(Games.ids, id: \.self) { id in Chip(Games.name(id), game == id) { game = id } }
            }
            SwitchRow(label: "Grown-up scores each turn", isOn: scored,
                      help: "Correct, With help and Not yet buttons for each child's turn, as in a scored game.") { on in
                app.repo.setSetting(SettingKey.sessionScored, on ? nil : "off")
                app.changed()
            }
            Flow {
                Button {
                    if !app.startSession(selected, gameId: game, scored: scored) { problem = cannotPlay }
                } label: { Text(tr("Start")).font(.scaled(18, weight: .semibold)).frame(minWidth: 80, minHeight: 40) }
                .buttonStyle(.borderedProminent).disabled(selected.isEmpty)
                Button(editing == nil ? "Save this session" : "Save changes") { name = editing?.name ?? ""; naming = true }
                    .buttonStyle(.bordered).frame(minHeight: 48).disabled(selected.isEmpty)
                if editing != nil {
                    Button(tr("Start a new plan")) { editing = nil; selected = []; game = SavedSession.surprise }.frame(minHeight: 48)
                }
            }
            .padding(.top, 12)
        }
        .onAppear {
            // Back from a game lands here. If the grown-ups' area locked itself meanwhile, go back to the start rather than show it.
            if !app.adultUnlocked { app.home() }
        }
        .alert(editing == nil ? "Save this session" : "Save changes", isPresented: $naming) {
            TextField(tr("For example: Tuesday Group A"), text: $name)
            Button(tr("Save")) {
                if let clean = SessionPlanner.cleanName(name) {
                    let s = SavedSession(id: editing?.id ?? app.repo.newId(), name: clean, childIds: selected, gameId: game)
                    app.repo.saveSavedSession(s)
                    editing = s
                    app.changed()
                }
            }
            Button(tr("Cancel"), role: .cancel) {}
        } message: {
            Text("\(names(selected, app.repo.profiles())) · \(gameName(game))")
        }
        .alert(deleting.map { "Delete “\($0.name)”?" } ?? "", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } })) {
            Button(tr("Delete"), role: .destructive) {
                if let s = deleting {
                    app.repo.deleteSavedSession(s.id)
                    if editing?.id == s.id { editing = nil }
                    app.changed()
                }
                deleting = nil
            }
            Button(tr("Cancel"), role: .cancel) { deleting = nil }
        } message: {
            Text(tr("Only the saved plan is removed. The children and their practice are not changed."))
        }
        .alert(problem ?? "", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {
            Button(tr("OK"), role: .cancel) {}
        }
    }

    private func childRow(_ p: Profile, today: String) -> some View {
        let targets = app.repo.targets(p.id).filter { $0.active }
        let order = selected.firstIndex(of: p.id)
        let can = !targets.isEmpty && (order != nil || selected.count < SessionPlanner.maxChildren)
        let tap: (() -> Void)? = can ? { selected = SessionPlanner.toggle(selected, p.id) } : nil
        return CardBox(onTap: tap) {
            HStack(spacing: 10) {
                ZStack {
                    if let order {
                        Circle().fill(Theme.brand)
                        Text("\(order + 1)").font(.scaled(17, weight: .heavy)).foregroundColor(.white)
                    } else {
                        Circle().stroke(Theme.line, lineWidth: 2).padding(3)
                    }
                }
                .frame(width: 32, height: 32)
                .accessibilityLabel(order.map { "Picked, plays \($0 + 1)" } ?? "Not picked")
                AvatarBubble(avatar: app.avatar(p.avatarId), size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(p.nickname).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(targets.isEmpty ? "No sounds chosen" : targets.map { ReportHtml.targetLabel(app.pack, $0) }.joined(separator: ", "))
                    MetaText(SessionPlanner.describe(app.repo.lastSession(p.id), today: today))
                }
                Spacer(minLength: 0)
            }
        }
        .opacity(targets.isEmpty ? 0.55 : 1)
    }

    private func names(_ ids: [String], _ profiles: [Profile]) -> String {
        ids.compactMap { id in profiles.first { $0.id == id }?.nickname }.joined(separator: ", ")
    }

    private func gameName(_ id: String) -> String { id == SavedSession.surprise ? "Surprise me" : Games.name(id) }
}
