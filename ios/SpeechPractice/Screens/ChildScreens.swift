import SpeechCore
import SwiftUI
import UIKit

let worldNames: [(String, String)] = [("Sunny Meadow", "🌻"), ("Ocean Bay", "🐳"), ("Starry Space", "🪐")]
let worldSymbols = ["sun.max.fill", "drop.fill", "moon.stars.fill"]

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
    // Update Brief 4, 3.5, switched off unless content/no_therapist.json turns it on: "Has a therapist given you targets?"
    @State private var answer: Bool?
    @State private var withCode = false

    private var guideOn: Bool { app.noTherapistOn }
    private var onGuide: Bool { guideOn && answer == false && !withCode }

    private func finish(startGame: Bool = false) {
        let p = app.repo.createProfile(nickname: nickname, avatarId: avatar.isEmpty ? app.pack.avatars[0].id : avatar, group: group.isEmpty ? nil : group, ageBand: age)
        if onGuide, let sid = sound {
            app.startGentle(p.id, soundId: sid)
        } else if !withCode, let sid = sound, let s = app.pack.soundById[sid] {
            // A sound with one place only (clusters, "ng", some vowels) always uses that place.
            let ps = s.positionList.count == 1 ? s.positionList : s.positionList.filter { positions.contains($0) }
            let lvl: Level = s.card == nil && level == .isolation ? .words : level
            for pos in ps { app.repo.newTarget(p.id, sound: s.id, position: pos, level: lvl, mode: mode) }
        }
        app.repo.setSetting(SettingKey.setupDone, "1")
        app.lockAdult()
        app.changed()
        // The first game is one of the two in the free version, so it works on every plan.
        if startGame { app.resetTo(.whoIsPlaying, .hub(p.id), .play(p.id, "ladder", false)) } else { app.resetTo(.whoIsPlaying) }
    }

    /// "Yes" with a setup code: the child is added without sounds and the grown-up goes straight to scanning the code.
    private func finishWithCode() {
        let p = app.repo.createProfile(nickname: nickname, avatarId: avatar.isEmpty ? app.pack.avatars[0].id : avatar, group: group.isEmpty ? nil : group, ageBand: age)
        app.repo.setSetting(SettingKey.setupDone, "1")
        app.changed()
        // Still past the adult gate from setting up.
        app.resetTo(.whoIsPlaying, .adultHome, .profileDetail(p.id), .setupCodeScan(p.id))
    }

    /// Step 6 is the therapist question (and the guide), between adding the child and the PIN or the sound choice.
    private func previous(_ s: Int) -> Int {
        switch s {
        case 3: return guideOn ? 6 : 2
        case 6: return 2
        case 4: return guideOn && (withCode || answer == false) ? 6 : 3
        default: return s - 1
        }
    }

    var body: some View {
        AdultScaffold(title: "Set up", onBack: step > 1 ? { step = previous(step) } : nil) {
            switch step {
            case 0:
                VStack(spacing: 14) {
                    Pip(pose: .wave, size: 170)
                    Text(tr("Welcome to Speech Practice")).font(.brandScaled(30, .black)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                    Text(tr("Short, joyful games that help children practise their speech sounds, with every word drawn and spoken clearly."))
                        .font(.brandScaled(17)).foregroundColor(Theme.inkSoft).multilineTextAlignment(.center).frame(maxWidth: 460)
                    BigButton("Set up", "sf:arrow.right", height: 64) { gate = true }.padding(.top, 10)
                    HelpText("A grown-up sets up the app. It takes about a minute.").multilineTextAlignment(.center).frame(maxWidth: 460)
                    HStack(spacing: 18) {
                        Label(tr("No adverts"), systemImage: "nosign")
                        Label(tr("No tracking"), systemImage: "eye.slash")
                        Label(tr("Works offline"), systemImage: "wifi.slash")
                    }
                    .font(.brandScaled(13, .bold)).foregroundColor(Theme.brandDark).padding(.top, 6)
                }
                .frame(maxWidth: .infinity).padding(.top, 28)
            case 1:
                SectionTitle("Your privacy")
                Text(S.privacy).font(.system(size: 18))
                Text(S.intendedPurpose).font(.system(size: 14)).foregroundColor(Palette.muted).padding(.top, 8)
                Button(tr("Continue")) { step = 2 }.buttonStyle(.borderedProminent).padding(.top, 16)
            case 2:
                SectionTitle("Add a child")
                ProfileFields(nickname: $nickname, avatar: $avatar, group: $group, age: $age)
                Button(tr(guideOn ? "Next" : "Next: choose a sound")) { step = guideOn ? 6 : 3 }.buttonStyle(.borderedProminent)
                    .disabled(nickname.trimmingCharacters(in: .whitespaces).isEmpty)
            case 6:
                if let c = app.pack.noTherapist {
                    NoTherapistNotice(content: c)
                    TherapistQuestion(content: c, answer: answer) { answer = $0 }
                    if answer == true {
                        HelpText(NoTherapist.text(c.yesHelp, name: nickname))
                        Flow {
                            Button(tr("Scan or type a setup code")) { withCode = true; step = 4 }.buttonStyle(.borderedProminent)
                            Button(tr("Choose the sounds myself")) { withCode = false; step = 3 }.buttonStyle(.bordered)
                        }
                    } else if answer == false {
                        NoTherapistGuide(content: c, name: nickname, sound: $sound)
                        Button(tr("Next")) { withCode = false; step = 4 }.buttonStyle(.borderedProminent).padding(.top, 12).disabled(sound == nil)
                    }
                }
            case 3:
                SectionTitle("First sound to practise")
                HelpText("You can add more sounds and change these at any time.")
                SoundGrid(selected: Set([sound].compactMap { $0 }), targetableOnly: true) { id in
                    sound = sound == id ? nil : id
                    if let d = app.pack.soundById[id] {
                        if d.card == nil && level == .isolation { level = .words }
                        let kept = positions.intersection(d.positionList)
                        positions = kept.isEmpty ? Set(d.positionList.prefix(1)) : kept
                    }
                }
                if let sid = sound, let s = app.pack.soundById[sid] {
                    if s.positionList.count > 1 {
                        SectionTitle("Word position")
                        HelpText(S.positionHelp)
                        HStack {
                            ForEach(s.positionList, id: \.self) { p in
                                Chip(positionShort(p), positions.contains(p)) { if positions.contains(p) { positions.remove(p) } else { positions.insert(p) } }
                            }
                        }
                    }
                    LevelPicker(level: $level, noIsolation: s.card == nil)
                    PromptModePicker(mode: $mode)
                }
                Button(tr("Next")) { step = 4 }.buttonStyle(.borderedProminent).padding(.top, 8)
                    .disabled(!(sound.flatMap { app.pack.soundById[$0] }.map { $0.positionList.count == 1 || !positions.intersection($0.positionList).isEmpty } ?? false))
            case 5:
                SectionTitle("Your first game together")
                HelpText("About five minutes is plenty. Here is all you need to know.")
                VStack(alignment: .leading, spacing: 12) {
                    firstTip("1", "Sit together", "Hold the device so you can both see it, with the sound turned up.")
                    firstTip("2", "Listen, then copy", "Pip says each word. \(nickname.trimmingCharacters(in: .whitespaces)) says it back. Say it yourself too if that helps.")
                    firstTip("3", "Tap the big button", "After each go, tap it to carry on. Every try counts, so there is nothing to get wrong.")
                    firstTip("4", "Stop while it is fun", "A few minutes most days works better than one long session.")
                }
                .padding(.top, 6)
                if withCode {
                    BigButton("Scan or type the setup code", "sf:arrow.right", height: 64) { finishWithCode() }.padding(.top, 18)
                } else {
                    BigButton("Start the first game", "sf:play.fill", height: 64) { finish(startGame: true) }.padding(.top, 18)
                }
                Button(tr("Not now")) { finish() }.buttonStyle(.bordered).padding(.top, 6)
                if onGuide, let c = app.pack.noTherapist { NoTherapistNotice(content: c) }
            default:
                SectionTitle("Adult PIN (optional)")
                HelpText("A 4-digit PIN keeps curious children out of the adult area. Useful in schools.")
                if let recovery {
                    Text(tr("Write down this recovery code. It is shown only once:"))
                    Text(recovery).font(.system(size: 30, weight: .bold)).textSelection(.enabled)
                    HelpText("If you forget the PIN, you'll need this code. Resetting the PIN never deletes data.")
                    Button(tr("Next")) { step = 5 }.buttonStyle(.borderedProminent).padding(.top, 20)
                } else {
                    SecureField(tr("PIN"), text: $pin).keyboardType(.numberPad).textFieldStyle(.roundedBorder).frame(maxWidth: 200)
                        .onChange(of: pin) { pin = String($0.filter(\.isNumber).prefix(4)) }
                    HStack {
                        Button(tr("Set PIN")) { recovery = app.setPin(pin) }.buttonStyle(.borderedProminent).disabled(pin.count != 4)
                        Button(tr("Skip")) { step = 5 }.buttonStyle(.bordered)
                    }
                }
            }
        }
        .sheet(isPresented: $gate) {
            AdultGateView(onDismiss: { gate = false }, onPass: { gate = false; step = 1 })
        }
    }

    private func firstTip(_ number: String, _ title: String, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Text(number).font(.brandScaled(18, .black)).foregroundColor(.white)
                .frame(width: 34, height: 34).background(Circle().fill(Theme.brandButton))
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.brandScaled(18, .bold)).foregroundColor(Theme.ink)
                Text(text).font(.brandScaled(16)).foregroundColor(Theme.inkSoft).fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

// MARK: - The map: a land bigger than the screen to drag around; each game is a place, and the child's friend rides to it

/// The favourite theme's pictures (Update Brief 4, 2.6) and the season's (2.4) dotted about the map's land, clear of the
/// places and the road, with this week's visitor among them. Only the visitor can be tapped.
private struct MapScenery: View {
    let theme: [String]
    let season: [String]
    let visitor: VisitorDef?
    let world: Int
    let calm: Bool
    let land: CGSize
    let places: [CGPoint]
    let d: CGFloat

    var body: some View {
        let deco = d * 0.42
        let scenery = World.scenery(w: Double(land.width), h: Double(land.height), places: places.map { (Double($0.x), Double($0.y)) },
                                    d: Double(d), size: Double(deco), visitor: visitor != nil, theme: theme, season: season)
        ZStack {
            ForEach(Array(scenery.pictures.enumerated()), id: \.offset) { _, p in
                Art(name: p.name).frame(width: deco, height: deco)
                    .position(x: CGFloat(p.x), y: CGFloat(p.y))
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            if let visitor, let spot = scenery.visitor {
                MapVisitor(visitor: visitor, world: world, size: d * 0.5, calm: calm)
                    .id(visitor.id)
                    .position(x: CGFloat(spot.0), y: CGFloat(spot.1))
            }
        }
        .frame(width: land.width, height: land.height)
    }
}

struct GameMap: View {
    @EnvironmentObject var app: AppState
    let games: [String]
    let allowed: (String) -> Bool
    /// What a locked place still needs ("500 words" for Sound Tower), shown under its name.
    var lockNote: (String) -> String? = { _ in nil }
    let avatar: Avatar
    let item: String?
    let rockets: [[Int]]
    let start: String?
    let calm: Bool
    var vehicle: String? = nil
    var paint = 0
    var style = 0
    /// Which world the map is in: 0 garden (hills and a winding path), 1 water (islands and bridges), 2 space (planets).
    var world = 0
    /// The child's favourite theme: its pictures are dotted about the land (Update Brief 4, 2.6).
    var theme: String? = nil
    /// The child's garden (Update Brief 4, 2.5): drawn as its own place, with the garden friend, when `games` includes it.
    var garden: GardenLook? = nil
    /// The season's touches and pictures (nil when the grown-up switched them off) and this week's visitor (Update Brief 4, 2.4).
    var season: World.Look? = nil
    var visitor: VisitorDef? = nil
    let onArrive: (String) -> Void
    @State private var at: String?
    @State private var walking = false
    @State private var left = false
    /// The top left corner of the part of the land on show. Dragging moves it, and it follows the child's friend.
    @State private var cam = CGPoint.zero
    @State private var dragFrom: CGPoint?
    @State private var dragging = false

    /// The land is always wider and taller than the space it is shown in, so there is somewhere to explore.
    private func land(_ size: CGSize) -> CGSize {
        CGSize(width: max(size.width * 1.5, CGFloat(games.count + 1) * 132), height: max(size.height * 1.2, 500))
    }

    private func placeName(_ g: String) -> String { g == Garden.place ? Garden.name : Games.name(g) }

    private func clamp(_ p: CGPoint, _ land: CGSize, _ view: CGSize) -> CGPoint {
        CGPoint(x: min(max(p.x, 0), max(land.width - view.width, 0)), y: min(max(p.y, 0), max(land.height - view.height, 0)))
    }

    private func centred(on p: CGPoint, _ land: CGSize, _ view: CGSize) -> CGPoint {
        clamp(CGPoint(x: p.x - view.width / 2, y: p.y - view.height / 2), land, view)
    }

    /// How far down the land each place sits, so the way between them wanders instead of going up and down evenly.
    private static let heights: [CGFloat] = [0.3, 0.68, 0.4, 0.72, 0.27, 0.6, 0.36, 0.7, 0.31, 0.64]

    private func points(_ size: CGSize) -> [CGPoint] {
        let n = games.count
        return (0..<n).map { i in
            CGPoint(x: size.width * CGFloat(i + 1) / CGFloat(n + 1), y: size.height * GameMap.heights[i % GameMap.heights.count])
        }
    }

    /// The winding garden path: it bends one way and then the other between each pair of places.
    private func gardenPath(_ pts: [CGPoint], _ size: CGSize, _ d: CGFloat) -> Path {
        Path { p in
            guard let first = pts.first, let last = pts.last else { return }
            p.move(to: CGPoint(x: 0, y: first.y + d * 0.3))
            p.addQuadCurve(to: first, control: CGPoint(x: first.x * 0.5, y: first.y - d * 0.3))
            for i in 1..<pts.count {
                let a = pts[i - 1], b = pts[i]
                let dx = b.x - a.x
                let w = d * 0.5 * (i % 2 == 0 ? 1 : -1)
                p.addCurve(to: b, control1: CGPoint(x: a.x + dx * 0.4, y: a.y + w), control2: CGPoint(x: b.x - dx * 0.4, y: b.y - w))
            }
            p.addQuadCurve(to: CGPoint(x: size.width, y: last.y - d * 0.3), control: CGPoint(x: (last.x + size.width) / 2, y: last.y + d * 0.3))
        }
    }

    /// The ground under the places, different in every world.
    private func scenery(_ pts: [CGPoint], _ size: CGSize, _ d: CGFloat, _ look: Int) -> some View {
        let kind = world % 3
        // The everyday colours belong to the world. A map look earned in the garage recolours the land.
        let land: Color = look > 0 ? MapStyle.ground[look] : (kind == 1 ? Color(hex: 0xF4DC96) : Color(hex: 0x86D072))
        let dark: Color = look > 0 ? MapStyle.tree[look] : Color(hex: 0x3F9A4B)
        let planets: [Color] = [Color(hex: 0xF29E4C), Color(hex: 0x7BC6F2), Color(hex: 0xE87CA8), Color(hex: 0x9C8CF0), Color(hex: 0x6FD3B0), Color(hex: 0xF2D15C)]
        return Canvas { ctx, sz in
            func spot(_ k: Int) -> CGPoint {
                CGPoint(x: (CGFloat(k) * 0.618034 + 0.07).truncatingRemainder(dividingBy: 1) * sz.width,
                        y: (CGFloat(k) * 0.381966 + 0.19).truncatingRemainder(dividingBy: 1) * sz.height)
            }
            // The newer looks (Autumn, Candy, Lavender) wash the sky and scatter leaves, sprinkles or flowers about.
            if let sky = MapStyle.sky[look] { ctx.fill(Path(CGRect(origin: .zero, size: sz)), with: .color(sky.opacity(0.6))) }
            if let c = MapStyle.sprinkle[look] {
                for k in 0..<60 {
                    let x = (CGFloat(k) * 0.754877 + 0.13).truncatingRemainder(dividingBy: 1) * sz.width
                    let y = (CGFloat(k) * 0.569840 + 0.31).truncatingRemainder(dividingBy: 1) * sz.height
                    let r: CGFloat = d * (k % 4 == 0 ? 0.05 : 0.035)
                    if look == 5 {
                        ctx.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r * 0.6, width: r * 2, height: r * 1.2)), with: .color(c.opacity(0.8)))
                    } else if look == 6 {
                        var bit = Path(); bit.move(to: CGPoint(x: x - r, y: y - r * 0.4)); bit.addLine(to: CGPoint(x: x + r, y: y + r * 0.4))
                        ctx.stroke(bit, with: .color(c.opacity(0.85)), style: StrokeStyle(lineWidth: r * 0.7, lineCap: .round))
                    } else {
                        for a in 0..<4 {
                            let ang = CGFloat(a) * .pi / 2
                            ctx.fill(Path(ellipseIn: CGRect(x: x + r * 0.6 * cos(ang) - r * 0.55, y: y + r * 0.6 * sin(ang) - r * 0.55, width: r * 1.1, height: r * 1.1)), with: .color(c.opacity(0.75)))
                        }
                        ctx.fill(Path(ellipseIn: CGRect(x: x - r * 0.4, y: y - r * 0.4, width: r * 0.8, height: r * 0.8)), with: .color(Color(hex: 0xFFE27A)))
                    }
                }
            }
            switch kind {
            case 0:
                // Rolling hills, one under every place, with trees dotted about.
                for (i, p) in pts.enumerated() {
                    let w: CGFloat = d * 2.5, h: CGFloat = d * 1.5
                    let hill = CGRect(x: p.x - w / 2, y: p.y - h * 0.42, width: w, height: h)
                    ctx.fill(Path(ellipseIn: hill.offsetBy(dx: 0, dy: d * 0.07)), with: .color(dark.opacity(0.55)))
                    ctx.fill(Path(ellipseIn: hill), with: .color(land.opacity(i % 2 == 0 ? 1 : 0.9)))
                    ctx.fill(Path(ellipseIn: CGRect(x: p.x - w * 0.36, y: p.y - h * 0.38, width: w * 0.5, height: h * 0.3)), with: .color(Color.white.opacity(0.14)))
                    ctx.seasonHill(season, hill, d)
                }
                for k in 0..<30 {
                    let c = spot(k)
                    let onHill = pts.contains { p in abs(p.x - c.x) < d * 1.1 && abs(p.y + d * 0.3 - c.y) < d * 0.6 }
                    let near = pts.contains { p in hypot(p.x - c.x, p.y - c.y) < d * 0.75 }
                    if !onHill || near { continue }
                    let r: CGFloat = d * (k % 3 == 0 ? 0.12 : 0.09)
                    ctx.fill(Path(CGRect(x: c.x - r * 0.16, y: c.y, width: r * 0.32, height: r * 1.1)), with: .color(Color(hex: 0x8A5A3C)))
                    ctx.seasonTree(season, k, c.x, c.y, r, dark)
                }
            case 1:
                ctx.seasonWater(season, pts, d, sz)
                // Wooden bridges from island to island, then the islands on top of their ends.
                for i in 1..<max(pts.count, 1) {
                    var bridge = Path()
                    bridge.move(to: pts[i - 1])
                    bridge.addLine(to: pts[i])
                    ctx.stroke(bridge, with: .color(Color(hex: 0x7A4E2E)), style: StrokeStyle(lineWidth: d * 0.24, lineCap: .butt))
                    ctx.stroke(bridge, with: .color(Color(hex: 0xC99A62)), style: StrokeStyle(lineWidth: d * 0.17, lineCap: .butt, dash: [d * 0.07, d * 0.025]))
                }
                for p in pts {
                    let w: CGFloat = d * 1.75, h: CGFloat = d * 1.4
                    let isle = CGRect(x: p.x - w / 2, y: p.y - h * 0.47, width: w, height: h)
                    ctx.seasonShore(season, isle, d)
                    ctx.fill(Path(ellipseIn: isle), with: .color(land))
                    ctx.fill(Path(ellipseIn: isle.insetBy(dx: d * 0.2, dy: d * 0.18)), with: .color(Color.white.opacity(0.16)))
                    ctx.seasonIsland(season, isle, d)
                }
            default:
                ctx.seasonSky(season, pts, d, sz)
                // A dotted flight path, then a planet for every place.
                for i in 1..<max(pts.count, 1) {
                    var way = Path()
                    way.move(to: pts[i - 1])
                    way.addQuadCurve(to: pts[i], control: CGPoint(x: (pts[i - 1].x + pts[i].x) / 2, y: min(pts[i - 1].y, pts[i].y) - d * 0.3))
                    ctx.stroke(way, with: .color(Color.white.opacity(0.75)), style: StrokeStyle(lineWidth: max(3, d * 0.03), lineCap: .round, dash: [1, max(10, d * 0.1)]))
                }
                for (i, p) in pts.enumerated() {
                    let r: CGFloat = d * 0.62
                    let colour = look > 0 ? MapStyle.ground[look] : planets[i % planets.count]
                    if i % 2 == 1 {
                        var ring = Path(ellipseIn: CGRect(x: -r * 1.5, y: -r * 0.36, width: r * 3, height: r * 0.72))
                        ring = ring.applying(CGAffineTransform(rotationAngle: -0.3)).applying(CGAffineTransform(translationX: p.x, y: p.y))
                        ctx.stroke(ring, with: .color(Color.white.opacity(0.7)), lineWidth: max(4, d * 0.05))
                    }
                    ctx.fill(Path(ellipseIn: CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)), with: .color(colour))
                    ctx.fill(Path(ellipseIn: CGRect(x: p.x - r * 0.8, y: p.y - r * 0.85, width: r * 0.7, height: r * 0.5)), with: .color(Color.white.opacity(0.22)))
                    ctx.fill(Path(ellipseIn: CGRect(x: p.x + r * 0.45, y: p.y + r * 0.5, width: r * 0.3, height: r * 0.22)), with: .color(Color.black.opacity(0.12)))
                    ctx.fill(Path(ellipseIn: CGRect(x: p.x - r * 0.75, y: p.y + r * 0.35, width: r * 0.22, height: r * 0.16)), with: .color(Color.black.opacity(0.12)))
                }
            }
        }
        .allowsHitTesting(false)
    }

    /// Sized so a place name never touches the circle in the row below, and the last place stays clear of the edge.
    private func diameter(_ size: CGSize, _ view: CGSize) -> CGFloat {
        let n = CGFloat(games.count + 1)
        let fits = min((size.height * 0.42 - 30) / 0.78, size.width / n * 1.5)
        // Several places should be in view at once, however small the screen.
        return max(64, min(fits, 200, view.width * 0.36, view.height * 0.5))
    }

    private func rocketColours(_ numbers: [Int]) -> [Int: Color] {
        var out: [Int: Color] = [:]
        for (i, n) in numbers.prefix(RocketPart.count).enumerated() { out[i] = RocketPart.palette[abs(n) % RocketPart.palette.count] }
        return out
    }

    private var here: String { at ?? start ?? games.first(where: allowed) ?? games.first ?? "" }

    var body: some View {
        GeometryReader { geo in
            let size = land(geo.size)
            let pts = points(size)
            let d = diameter(size, geo.size)
            let hereIdx = games.firstIndex(of: here) ?? 0
            let look = min(max(style, 0), MapStyle.ground.count - 1)
            Group {
                Group {
                    ZStack {
                        // No painted board: the world itself is the map, with its own kind of ground under each place.
                        scenery(pts, size, d, look)
                        if world % 3 == 0 {
                            let path = gardenPath(pts, size, d)
                            path.stroke(Color(hex: 0xB98F5E), style: StrokeStyle(lineWidth: max(20, d * 0.2), lineCap: .round, lineJoin: .round))
                            path.stroke(look > 0 ? MapStyle.road[look] : Color(hex: 0xE9D9B0), style: StrokeStyle(lineWidth: max(15, d * 0.15), lineCap: .round, lineJoin: .round))
                        }

                        // The favourite theme's pictures and the season's dotted about the land, clear of the places and the
                        // road, and this week's visitor somewhere among them.
                        MapScenery(theme: Themes.decorations(app.pack, theme), season: season?.pictures(world) ?? [], visitor: visitor,
                                   world: world, calm: calm, land: size, places: pts, d: d)

                        ForEach(Array(games.enumerated()), id: \.element) { i, g in
                            let ok = allowed(g)
                            Button { walk(to: g) } label: {
                                VStack(spacing: 4) {
                                    ZStack(alignment: .topTrailing) {
                                        Group {
                                            if g == Garden.place, let garden {
                                                ZStack(alignment: .bottom) {
                                                    Color(hex: 0xDFF3CF)
                                                    GardenFriend(friend: garden.friend, level: garden.level, size: d * 0.62, calm: true)
                                                }
                                            } else {
                                                Art(name: "game_" + g)
                                            }
                                        }
                                        .frame(width: d * 0.78, height: d * 0.78)
                                            .background(Color.white).clipShape(Circle())
                                            .overlay(Circle().stroke(Color.white, lineWidth: max(4, d * 0.05)))
                                            .shadow(color: Theme.shadow, radius: 6, y: 4)
                                            .saturation(ok ? 1 : 0)
                                        if !ok {
                                            Image(systemName: "lock.fill").font(.system(size: max(12, d * 0.13), weight: .heavy)).foregroundColor(.white)
                                                .padding(d * 0.06).background(Circle().fill(Theme.inkSoft))
                                        }
                                    }
                                    Text(placeName(g)).font(.brand(max(12, min(17, d * 0.13)), .black)).foregroundColor(Theme.ink)
                                        .lineLimit(1).minimumScaleFactor(0.6)
                                        .padding(.horizontal, 10).padding(.vertical, 3)
                                        .background(Capsule().fill(Color.white.opacity(0.92)))
                                        .frame(maxWidth: d * 1.15)
                                    if !ok, let note = lockNote(g) {
                                        Label(note, systemImage: "lock.fill").font(.brand(12, .black)).foregroundColor(.white)
                                            .padding(.horizontal, 8).padding(.vertical, 2).background(Capsule().fill(Theme.inkSoft))
                                    }
                                }
                                .opacity(ok ? 1 : 0.75)
                            }
                            .buttonStyle(SquishStyle())
                            .disabled(!ok || walking)
                            .accessibilityLabel(ok ? placeName(g) : "\(placeName(g)), locked" + (lockNote(g).map { " until \($0)" } ?? ""))
                            .position(pts[i])
                        }

                        // Rockets the child has built are parked beside the rocket place.
                        if let ri = games.firstIndex(of: "rocket") {
                            ForEach(Array(rockets.suffix(3).enumerated()), id: \.offset) { k, colours in
                                RocketView(colors: rocketColours(colours))
                                    .frame(width: d * 0.26, height: d * 0.46)
                                    .shadow(color: Theme.shadow, radius: 3, y: 2)
                                    .position(x: pts[ri].x + d * (0.52 + 0.24 * CGFloat(k)), y: pts[ri].y + d * 0.1)
                                    .allowsHitTesting(false)
                            }
                        }

                        // The child's friend waits at the place they last chose and rides along the road to the next one.
                        // In space they fly from planet to planet: tipped forward, and higher off the ground on the way.
                        VehicleRider(avatar: avatar, item: item, vehicle: vehicle, paint: paint, size: d * (vehicle == nil ? 0.68 : 0.6), left: left)
                            .rotationEffect(.degrees(world % 3 == 2 && walking ? (left ? 14 : -14) : 0))
                            .position(x: pts[hereIdx].x - d * 0.4, y: pts[hereIdx].y - d * (vehicle == nil ? 0.3 : 0.2) - (world % 3 == 2 && walking ? d * 0.25 : 0))
                            .allowsHitTesting(false)
                    }
                    .frame(width: size.width, height: size.height)
                    .offset(x: -cam.x, y: -cam.y)
                }
                .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)
                .contentShape(Rectangle())
                .onAppear { cam = centred(on: pts[hereIdx], size, geo.size) }
                .onChange(of: geo.size) { now in
                    let s = land(now)
                    cam = centred(on: points(s)[hereIdx], s, now)
                }
                .onChange(of: here) { g in
                    let to = centred(on: pts[games.firstIndex(of: g) ?? 0], size, geo.size)
                    if calm { cam = to } else { withAnimation(.easeInOut(duration: 0.7)) { cam = to } }
                }
                .simultaneousGesture(
                    DragGesture(minimumDistance: 8)
                        .onChanged { v in
                            let from = dragFrom ?? cam
                            dragFrom = from
                            dragging = true
                            cam = clamp(CGPoint(x: from.x - v.translation.width, y: from.y - v.translation.height), size, geo.size)
                        }
                        .onEnded { v in
                            let from = dragFrom ?? cam
                            dragFrom = nil
                            // Glide on a little after the finger lifts.
                            let end = clamp(CGPoint(x: from.x - v.predictedEndTranslation.width, y: from.y - v.predictedEndTranslation.height), size, geo.size)
                            withAnimation(.easeOut(duration: 0.4)) { cam = end }
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) { dragging = false }
                        }
                )
            }
            .clipShape(RoundedRectangle(cornerRadius: 30, style: .continuous))
        }
    }

    /// Rides along the road, one place at a time, then opens the game.
    private func walk(to g: String) {
        guard !walking, !dragging, let to = games.firstIndex(of: g) else { return }
        app.voice.effect(.tap)
        let from = games.firstIndex(of: here) ?? to
        if from == to || calm { at = g; onArrive(g); return }
        walking = true
        left = to < from
        let stops = Array(stride(from: from, through: to, by: to > from ? 1 : -1).dropFirst())
        // Unhurried: about three quarters of a second from one place to the next.
        let each = vehicle == nil ? 800 : 700
        Task { @MainActor in
            for k in stops {
                withAnimation(.linear(duration: Double(each) / 1000)) { at = games[k] }
                await sleepMs(each)
            }
            await sleepMs(120)
            walking = false
            left = false
            onArrive(g)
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
        let calm = UIAccessibility.isReduceMotionEnabled
        ZStack {
            WorldBackground(world: 0, dim: 0.25)
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 12) {
                    Pip(pose: .wave, size: 64, calm: calm)
                    // The title steps down in size on narrow phones rather than being cut short.
                    ViewThatFits(in: .horizontal) {
                        Text("Who's playing?").font(.brand(36, .black)).lineLimit(1).fixedSize()
                        Text("Who's playing?").font(.brand(26, .black)).lineLimit(1).fixedSize()
                        Text("Who's playing?").font(.brand(19, .black)).lineLimit(1).fixedSize()
                    }
                    .foregroundColor(Theme.ink)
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
                    Text("Ask a grown-up to add you.").font(.brand(26)).foregroundColor(Theme.ink).padding(24).panel().frame(maxWidth: .infinity)
                    Spacer()
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 18) {
                            ForEach(shown) { p in
                                Button {
                                    let last = app.repo.setting(SettingKey.lastProfile)
                                    let open = {
                                        app.voice.effect(.pop)
                                        app.repo.setSetting(SettingKey.lastProfile, p.id)
                                        app.repo.touchProfile(p.id)
                                        app.changed()
                                        app.go(.hub(p.id))
                                    }
                                    // ADL-06: in "only adults switch" mode, choosing a different child needs the gate.
                                    if app.adultsSwitch, let last, last != p.id { gated.run(app, open) } else { open() }
                                } label: {
                                    VStack(spacing: 10) {
                                        AvatarBubble(avatar: app.avatar(p.avatarId), size: 124, item: app.repo.rewards(p.id).equippedItem)
                                        Text(p.nickname).font(.brand(24, .black)).foregroundColor(Theme.ink).lineLimit(1).minimumScaleFactor(0.6)
                                    }
                                    .padding(.horizontal, 22).padding(.vertical, 18).frame(width: 190)
                                    .card(radius: 34)
                                }
                                .buttonStyle(SquishStyle())
                                .accessibilityLabel("Play as \(p.nickname)")
                            }
                        }
                        .padding(.horizontal, 6).padding(.vertical, 14)
                    }
                    .frame(maxHeight: .infinity)
                }
            }
            .padding(16)
        }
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
    @State private var garage = false
    /// Back after a week or more away: a warm welcome by name, with no mention of the days missed (Update Brief 4, 2.5).
    @State private var welcome = false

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
        let world = app.mapWorld ?? reward.currentWorld % 3
        let ride = app.vehicle(profileId)
        // Calm mode has no surprise pop-ups: a new vehicle or map look is shown on the reward screen instead (Update Brief 4, 2.9).
        let fresh = profile.settings.calmMode ? nil : app.newVehicle(profileId)
        // A new map look (500, 900 and 1300 words) is shown after any new vehicle.
        let freshLook = fresh == nil && !profile.settings.calmMode ? app.newMapLook(profileId) : nil
        let words = app.totalWords(profileId)
        let gardenLevel = app.gardenLevel(profileId)
        // The map follows the seasons, unless the grown-up switched that off, and has a visitor each week (Update Brief 4, 2.4).
        let season = World.look(app.pack, day: app.seasonDay ?? app.today(), on: app.repo.adultSettings().seasonalDecorations)
        let visitor = World.visitor(app.pack, day: app.seasonDay ?? app.today(), avatarId: profile.avatarId)
        GeometryReader { geo in
        // Held upright, the child's panel becomes a strip across the top and the map runs down the screen.
        let upright = geo.size.height > geo.size.width
        let knob: CGFloat = geo.size.width < 430 ? 44 : 60
        let mapWidth = upright ? geo.size.width : geo.size.width - 216
        let arrange = upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(alignment: .top, spacing: 14))
        let panelRow = upright ? AnyLayout(HStackLayout(spacing: 10)) : AnyLayout(VStackLayout(spacing: 8))
        ZStack {
            WorldBackground(world: world, dim: 0.12)
            arrange {
                // The child's own panel: friend, today's rainbow, stars and stickers.
                panelRow {
                    VStack(spacing: upright ? 2 : 8) {
                        AvatarBubble(avatar: app.avatar(profile.avatarId), size: upright ? 60 : 92, item: reward.equippedItem)
                        Text(profile.nickname).font(.brand(upright ? 15 : 22, .black)).foregroundColor(Theme.ink).lineLimit(1).minimumScaleFactor(0.6)
                    }
                    .frame(maxWidth: upright ? 68 : nil)
                    VStack(spacing: upright ? 2 : 8) {
                    RainbowGoal(progress: Double(today) / Double(max(goal, 1))).frame(width: upright ? 84 : 150)
                        .onTapGesture { app.voice.speak(today >= goal ? "Your rainbow is full!" : "Keep going to fill your rainbow!") }
                    HStack(spacing: 6) { Star(size: 26); Text("\(reward.stars)").font(.brand(24, .black)).foregroundColor(Theme.ink) }
                        .accessibilityElement(children: .ignore).accessibilityLabel("\(reward.stars) stars")
                    }
                    if !upright { Spacer(minLength: 0) }
                    VStack(spacing: upright ? 2 : 8) {
                    Button { app.voice.effect(.tap); app.go(.stickers(profileId)) } label: {
                        HStack(spacing: 8) { Art(name: "sp_book").frame(width: 38, height: 38); Text("Stickers").font(.brand(18, .black)).foregroundColor(Theme.ink) }
                            .frame(maxWidth: .infinity, minHeight: 60)
                    }
                    .buttonStyle(ChunkyButtonStyle(color: .white, dark: Theme.line, radius: 20, depth: 4))
                    Button {
                        let go = { app.resetTo(.whoIsPlaying) }
                        if app.adultsSwitch || app.lockedProfileId != nil { gated.run(app, go) } else { go() }
                    } label: {
                        Label("Change player", systemImage: "person.2.fill").font(.brand(14, .bold)).foregroundColor(Theme.inkSoft).lineLimit(1).minimumScaleFactor(0.7)
                            .frame(maxWidth: .infinity, minHeight: 48).contentShape(Rectangle())  // the whole strip is tappable, not just the words
                    }
                    .buttonStyle(.plain)
                    }
                }
                .padding(upright ? 10 : 14).frame(width: upright ? nil : 190)
                .frame(maxWidth: upright ? .infinity : nil, maxHeight: upright ? nil : .infinity).panel(radius: 32)

                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: knob < 50 ? 6 : 10) {
                        ForEach(0..<3, id: \.self) { i in
                            let open = i < worlds
                            Button {
                                if open { var r = reward; r.currentWorld = i; app.repo.saveRewards(r); app.voice.effect(.tap); app.changed() }
                            } label: {
                                Image(systemName: open ? worldSymbols[i] : "lock.fill").font(.system(size: knob * 0.4, weight: .heavy)).foregroundColor(.white)
                                    .frame(width: knob, height: knob)
                                    .background(Circle().fill(open ? Theme.worldDeep[i] : Color(hex: 0x9AA5B1)))
                                    .overlay(Circle().stroke(Color.white, lineWidth: i == reward.currentWorld ? 5 : 0))
                                    .shadow(color: Theme.shadow, radius: 5, y: 3)
                            }
                            .buttonStyle(SquishStyle())
                            .accessibilityLabel(open ? worldNames[i].0 : "\(worldNames[i].0), locked")
                        }
                        // The garage: every vehicle the child has earned.
                        Button { app.voice.effect(.tap); garage = true } label: {
                            Group {
                                if let ride { Art(name: ride).hueRotation(paintTurn(app.paint(profileId))).padding(5) }
                                else { Image(systemName: "car.fill").font(.system(size: knob * 0.4, weight: .heavy)).foregroundColor(Theme.sky) }
                            }
                            .frame(width: knob, height: knob)
                            .background(Circle().fill(Color.white))
                            .overlay(Circle().stroke(Theme.sun, lineWidth: 3))
                            .shadow(color: Theme.shadow, radius: 5, y: 3)
                        }
                        .buttonStyle(SquishStyle())
                        .accessibilityLabel("My garage")
                        Spacer()
                        if mapWidth > 620 { Pip(pose: today >= goal ? .cheer : .wave, size: 70, calm: calm) }
                        AdultsButton { gated.run(app) { app.go(.profileDetail(profileId)) } }
                    }
                    if welcome {
                        Text(Garden.welcome(profile.nickname)).font(.brand(18, .bold)).foregroundColor(Theme.ink)
                            .lineLimit(2).minimumScaleFactor(0.7)
                            .padding(.horizontal, 16).padding(.vertical, 8).panel(radius: 18)
                    }
                    if today >= 50 {
                        Text(S.wordsToday(profile.nickname, today / 50 * 50)).font(.brand(18, .bold)).foregroundColor(Theme.ink)
                            .lineLimit(2).minimumScaleFactor(0.7)
                            .padding(.horizontal, 16).padding(.vertical, 8).panel(radius: 18)
                    }
                    if targets.isEmpty {
                        Spacer()
                        Text("Ask your grown-up to choose your sounds.").font(.brand(24)).foregroundColor(Theme.ink).padding(24).panel().frame(maxWidth: .infinity)
                        Spacer()
                    } else {
                        // The games, then the child's garden as the last stop on the road (Update Brief 4, 2.5).
                        // Sound Tower opens at 500 words; until then its place shows how many words it needs.
                        GameMap(games: Games.ids + [Garden.place], allowed: { $0 == Garden.place || (ent.canPlay($0) && ($0 != "tower" || TowerRules.unlocked(words))) },
                                lockNote: { $0 == "tower" && !TowerRules.unlocked(words) ? "\(TowerRules.unlockWords) words" : nil },
                                avatar: app.avatar(profile.avatarId), item: reward.equippedItem,
                                rockets: app.parkedRockets(profileId), start: app.mapPlace(profileId), calm: calm,
                                vehicle: ride, paint: app.paint(profileId), style: app.mapStyle(profileId), world: world, theme: profile.theme,
                                garden: GardenLook(friend: Garden.friend(profile.avatarId), level: gardenLevel), season: season, visitor: visitor) { g in
                            app.setMapPlace(profileId, g)
                            if g == Garden.place { app.go(.garden(profileId)) } else { setupGame = g }
                        }
                        .frame(maxHeight: .infinity)
                    }
                }
            }
            .padding(12)
            if let fresh {
                NewVehicleCard(vehicle: fresh, calm: calm) { app.voice.effect(.pop); app.sawVehicle(profileId, fresh) }
                    .onAppear { app.voice.speak("You got a new vehicle!") }
            } else if let freshLook {
                NewMapLookCard(look: freshLook, calm: calm) { app.voice.effect(.pop); app.sawMapLook(profileId, freshLook) }
                    .onAppear { app.voice.speak("You got a new map!") }
            }
        }
        .frame(width: geo.size.width, height: geo.size.height)
        }
        .onAppear {
            welcome = app.arrive(profileId)
            app.applyVolumes(profile)
            if fresh == nil && freshLook == nil {
                // Every fifty words in a day earns a "well done", said once.
                let fifty = today / 50 * 50
                let mark = "\(app.startOfTodayMs()):\(fifty)"
                if targets.isEmpty { app.voice.speak(S.noTargets) }
                else if welcome { app.voice.speak(Garden.welcomeSpoken) }
                else if fifty >= 50 && app.repo.setting("fifty_" + profileId) != mark {
                    app.repo.setSetting("fifty_" + profileId, mark)
                    app.voice.speak(S.wordsTodaySpoken(fifty))
                } else { app.voice.speak("Hello! Let's play.") }
            }
            if app.showGarageOnOpen { app.showGarageOnOpen = false; garage = true }
        }
        .sheet(isPresented: $garage) {
            GarageView(profile: profile) { garage = false }.environmentObject(app)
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
    /// Who else is taking turns: other children's ids, or a grown-up joining in.
    @State private var others: [String] = []
    @State private var listening = false

    /// The grown-up's listening choices: a listening game needs at least two sounds to compare.
    private var plan: ListeningPlan { ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(profile.id))) }

    /// Under every game that has both: listening (an ear) or talking (a speech bubble).
    @ViewBuilder private var modeRow: some View {
        if ListeningRules.games.contains(gameId) {
            let ready = plan.ready
            HStack(spacing: 8) {
                modeButton("Talking", "bubble.left.fill", on: !listening) { listening = false }
                modeButton("Listening", "ear.fill", on: listening) { listening = true }
                    .opacity(ready ? 1 : 0.4).disabled(!ready)
            }
            .onAppear { listening = ready && app.repo.setting(ListeningRules.modeKey(profile.id, gameId)) == "listen" }
            if !ready {
                Text(tr("Listening: a grown-up chooses the sounds first.")).font(.brand(12, .bold)).foregroundColor(Theme.inkSoft)
            }
        }
    }

    private func modeButton(_ name: String, _ symbol: String, on: Bool, _ pick: @escaping () -> Void) -> some View {
        Button {
            app.voice.effect(.tap)
            pick()
            app.repo.setSetting(ListeningRules.modeKey(profile.id, gameId), listening ? "listen" : "talk")
        } label: {
            Label(name, systemImage: symbol).font(.brand(14, .black)).foregroundColor(on ? .white : Theme.ink)
                .padding(.horizontal, 12).frame(minHeight: 40)
                .background(Capsule().fill(on ? Theme.skyButton : Color.white))
                .overlay(Capsule().stroke(on ? Color.clear : Theme.line, lineWidth: 2))
        }
        .buttonStyle(SquishStyle())
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func toggle(_ id: String) {
        if let i = others.firstIndex(of: id) { others.remove(at: i) } else if others.count < AppState.maxPlayers - 1 { others.append(id) }
        app.voice.effect(.tap)
    }

    private func playerButton(_ id: String, name: String, avatar: Avatar?) -> some View {
        let on = others.contains(id)
        return Button { toggle(id) } label: {
          VStack(spacing: 1) {
            ZStack {
                if let avatar { AvatarBubble(avatar: avatar, size: 42, item: nil) } else {
                    Image(systemName: "person.fill").font(.system(size: 19, weight: .bold)).foregroundColor(.white)
                        .frame(width: 42, height: 42).background(Circle().fill(Theme.inkSoft))
                }
            }
            .opacity(on ? 1 : 0.45)
            .overlay(Circle().stroke(Theme.sun, lineWidth: on ? 4 : 0))
            .overlay(alignment: .bottomTrailing) {
                if on { Image(systemName: "checkmark.circle.fill").font(.system(size: 16)).foregroundColor(Theme.brand).background(Circle().fill(Color.white)) }
            }
            .frame(width: 48, height: 48)
            playerName(name, on: on)
          }
        }
        .buttonStyle(SquishStyle())
        .accessibilityLabel(name).accessibilityValue(on ? "Playing" : "Not playing").accessibilityHint("Tap to add or take out of this game")
    }

    /// The player's name in small letters under their picture, so it is clear who is being added.
    private func playerName(_ name: String, on: Bool) -> some View {
        Text(name).font(.brand(11, .bold)).foregroundColor(on ? Theme.ink : Theme.inkSoft).lineLimit(1).minimumScaleFactor(0.7)
            .frame(width: 58)
    }

    /// "Who's playing?": this child, then other children and a grown-up to tap in. Up to four take turns.
    private var playersRow: some View {
        let friends = app.lockedProfileId == nil ? app.repo.profiles().filter { $0.id != profile.id }.prefix(12) : []
        return HStack(spacing: 6) {
            Image(systemName: "person.2.fill").font(.system(size: 15, weight: .bold)).foregroundColor(Theme.inkSoft).accessibilityHidden(true)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 4) {
                    VStack(spacing: 1) {
                        AvatarBubble(avatar: app.avatar(profile.avatarId), size: 42, item: nil).overlay(Circle().stroke(Theme.sun, lineWidth: 4))
                            .frame(width: 48, height: 48)
                        playerName(profile.nickname, on: true)
                    }
                    .accessibilityElement(children: .ignore).accessibilityLabel(profile.nickname + ", playing")
                    playerButton(AppState.grownUp, name: "Grown-up", avatar: nil)
                    ForEach(Array(friends)) { p in playerButton(p.id, name: p.nickname, avatar: app.avatar(p.avatarId)) }
                }
                .padding(.vertical, 2).padding(.horizontal, 2)
            }
        }
    }

    var body: some View {
        GeometryReader { geo in
        let upright = geo.size.height > geo.size.width
        let arrange = upright ? AnyLayout(VStackLayout(spacing: 12)) : AnyLayout(HStackLayout(spacing: 20))
        arrange {
            Art(name: "game_" + gameId).frame(width: upright ? 130 : 170, height: upright ? 130 : 170).background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: 32, style: .continuous)).shadow(color: Theme.shadow, radius: 8, y: 4)
            VStack(spacing: 9) {
                Text(Games.name(gameId)).font(.brand(26, .black)).foregroundColor(Theme.ink)
                HStack(spacing: 8) {
                    ForEach(targets) { t in
                        let s = app.pack.soundById[t.soundId]
                        PictureCard(ref: s?.emoji ?? "", size: 46).accessibilityLabel(s?.label ?? "")
                    }
                }
                playersRow
                modeRow
                BigButton(S.letsPlay, "sf:play.fill", height: 72, fill: true) {
                    app.barOnLeft = left
                    app.setParty(others, for: profile.id)
                    onDismiss()
                    app.go(.play(profile.id, gameId, scored))
                }
                Toggle(isOn: Binding(get: { scored }, set: { on in
                    if app.adultUnlocked { app.adultInput(); scored = on } else {
                        // The grown-up's check opens over the map, so once it is passed the game starts straight away with scoring on.
                        let l = left, o = others
                        onDismiss()
                        gated.run(app) {
                            app.barOnLeft = l
                            app.setParty(o, for: profile.id)
                            app.go(.play(profile.id, gameId, on))
                        }
                    }
                })) { Label(tr("Adult scoring"), systemImage: "lock.fill").font(.brand(15, .bold)).foregroundColor(Theme.inkSoft) }
                .tint(Theme.brand)
                if scored {
                    HStack {
                        Text(tr("Scoring bar")).font(.brand(14)).foregroundColor(Theme.inkSoft)
                        // Held upright the bar runs along the top or bottom; sideways it sits at the left or right.
                        Chip(upright ? "Top" : "Left", left) { left = true }
                        Chip(upright ? "Bottom" : "Right", !left) { left = false }
                    }
                }
            }
            .frame(maxWidth: 380)
        }
        .padding(upright ? 16 : 24)
        .frame(width: geo.size.width, height: geo.size.height)
        }
        .background(Theme.cream.ignoresSafeArea())
        .overlay(alignment: .topTrailing) { RoundButton(symbol: "xmark", label: "Close", size: 48, action: onDismiss).padding(12) }
        .presentationDetents([.large])
        .onAppear {
            left = app.barOnLeft
            others = app.party(for: profile.id)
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
    @State private var stars = 0
    @State private var burst = 0
    @State private var summary = false
    /// Calm mode: a vehicle earned in this game is shown here, where rewards are expected, rather than popping up on the map.
    @State private var calmVehicle: Int?
    @State private var thenTicked = false

    var body: some View {
        let _ = app.version
        let profile = app.repo.profile(profileId)
        let reward = app.repo.rewards(profileId)
        let today = app.repo.trialsSince(profileId, app.startOfTodayMs())
        let goal = max(profile?.settings.dailyGoal ?? 60, 1)
        let calm = app.calm(profile)
        let starCount = min(result.trials, 10)
        ZStack(alignment: .topTrailing) {
            WorldBackground(world: reward.currentWorld % 3, dim: 0.3)
            ConfettiBurst(key: burst, calm: calm, count: 48)
            Upright { upright in
              AnyLayout(upright ? AnyLayout(VStackLayout(spacing: 6)) : AnyLayout(HStackLayout(spacing: 14))).callAsFunction {
                Pip(pose: .cheer, size: upright ? 92 : 116, calm: calm)
                VStack(spacing: 8) {
                    HStack(spacing: 4) {
                        ForEach(0..<starCount, id: \.self) { i in
                            Star(size: 28, filled: i < stars).scaleEffect(i < stars ? 1 : 0.7)
                        }
                    }
                    .accessibilityElement(children: .ignore).accessibilityLabel("\(result.trials) words practised")
                    if !result.words.isEmpty {
                        // The words come back as big pictures here, where there is room to look at them properly.
                        Text(S.allTheWords).font(.brand(18, .black)).foregroundColor(Theme.ink)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(Array(result.words.enumerated()), id: \.offset) { _, w in PictureCard(ref: w, size: 70) }
                            }
                            .padding(.horizontal, 4).padding(.vertical, 5)
                        }
                        .frame(maxWidth: 460)
                    }
                    HStack(spacing: 14) {
                        if let s = result.sticker { StickerView(ref: s, size: 84).scaleEffect(shown ? 1 : 0.2).rotationEffect(.degrees(shown ? -6 : -40)) }
                        if let g = result.goalSticker { StickerView(ref: g, size: 84).scaleEffect(shown ? 1 : 0.2).rotationEffect(.degrees(shown ? 6 : 40)) }
                        if let v = calmVehicle { Art(name: VehicleRules.ids[v]).frame(width: 84, height: 84) }
                        RainbowGoal(progress: Double(today) / Double(goal)).frame(width: 120)
                        if result.newWorld {
                            Label("New world!", systemImage: "map.fill").font(.brand(18, .black)).foregroundColor(Theme.ink)
                        }
                    }
                    HStack(spacing: 14) {
                        BigButton("Again", "sf:arrow.clockwise", color: Theme.sky, height: 60) { app.replace(.play(profileId, result.gameId, result.scored)) }
                        BigButton("Home", "sf:house.fill", height: 60) { app.back() }
                    }
                }
                .padding(.horizontal, 18).padding(.vertical, 12).panel(radius: 32)
              }
              .padding(.horizontal, 8)
            }
            if result.scored {
                Button { gated.run(app) { summary = true } } label: {
                    Label("Adult summary", systemImage: "lock.fill").font(.brand(15, .bold)).padding(.horizontal, 16).frame(minHeight: 44)
                        .background(Capsule().fill(Color.white.opacity(0.92)))
                }
                .buttonStyle(.plain).foregroundColor(Theme.inkSoft).padding()
            }
        }
        .overlay(alignment: .topLeading) {
            // The "First, then" board, both parts ticked (Update Brief 4, 2.9).
            if profile?.settings.firstThen == true { FirstThenDone(gameId: result.gameId, sticker: result.sticker, thenDone: thenTicked).padding(10) }
        }
        .contentShape(Rectangle())
        .onTapGesture { shown = true; stars = starCount } // RWD-09: animations are short and a tap skips them
        .onAppear {
            app.voice.effect(.cheer)
            Haptics.success()
            let vehicle = profile?.settings.calmMode == true ? app.newVehicle(profileId) : nil
            calmVehicle = vehicle
            let lines = [S.praise.randomElement(), result.words.isEmpty ? nil : S.allTheWords, result.sticker.map { _ in S.sticker }, result.newWorld ? S.newWorld : nil,
                         result.goalReachedToday ? "Your rainbow is full!" : nil, vehicle.map { _ in "You got a new vehicle!" }, S.grownUpCanSee].compactMap { $0 }
            app.voice.speak(lines: lines)
            if let vehicle { app.sawVehicle(profileId, vehicle) }
            DispatchQueue.main.asyncAfter(deadline: .now() + (calm ? 0 : 0.9)) { thenTicked = true }
            if calm { shown = true; stars = starCount; return }
            burst += 1
            withAnimation(.spring(response: 0.7, dampingFraction: 0.55).delay(0.5)) { shown = true }
            for i in 0..<starCount {
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.12 * Double(i)) {
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.5)) { stars = max(stars, i + 1) }
                }
            }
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

    /// Listening answers and Sound Tower's other levels have their own ids ("listen:k:initial", "<target>@sentence").
    private func label(_ tid: String, _ targets: [String: Target]) -> String {
        if let heard = ListeningRules.parts(tid) {
            let alone = heard.place == ListeningRules.alone
            return "Listening: " + ReportHtml.soundPlace(app.pack, heard.sound, alone ? .initial : Position(rawValue: heard.place) ?? .initial)
                + (alone ? " (on its own)" : "")
        }
        if let level = TowerRules.levelOf(tid) {
            guard var t = targets[TowerRules.baseTargetId(tid)] else { return "Target" }
            t.level = level
            return ReportHtml.targetLabel(app.pack, t)
        }
        return targets[tid].map { ReportHtml.targetLabel(app.pack, $0) } ?? "Target"
    }

    var body: some View {
        let targets = Dictionary(uniqueKeysWithValues: app.repo.targets(profileId).map { ($0.id, $0) })
        NavigationStack {
            Form {
                ForEach(result.summary.keys.sorted(), id: \.self) { tid in
                    let c = result.summary[tid]!
                    Section(label(tid, targets)) {
                        Text(trf("Trials {total} · Correct {correct} · With help {withHelp} · Not yet {notYet} · Skipped {skipped}", ("total", c.total), ("correct", c.correct), ("withHelp", c.withHelp), ("notYet", c.notYet), ("skipped", c.skipped)))
                        Text(trf("% Correct {correct} · % With help {withHelp} · % Not yet {notYet}", ("correct", Stats.whole(c.pctCorrect)), ("withHelp", Stats.whole(c.pctWithHelp)), ("notYet", Stats.whole(c.pctNotYet))))
                            .foregroundColor(Palette.muted)
                    }
                }
                Section(tr("Session note (optional)")) {
                    TextField(tr("e.g. tired today, used a mirror"), text: $note, axis: .vertical).lineLimit(3...6)
                }
            }
            .navigationTitle(tr("Adult summary")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Close"), action: onDismiss) }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Save")) {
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
    /// Earlier layouts of the book, so "Undo" can step back.
    @State private var history: [[StickerPlacement]] = []
    @State private var alive = false
    @State private var dressPop: CGFloat = 1

    private func popDress(_ calm: Bool) {
        guard !calm else { return }
        dressPop = 1.25
        withAnimation(.spring(response: 0.35, dampingFraction: 0.45)) { dressPop = 1 }
    }

    private func save(_ reward: RewardState, _ placements: [StickerPlacement]) {
        history.append(reward.placements)
        if history.count > 30 { history.removeFirst() }
        var r = reward
        r.placements = placements
        app.repo.saveRewards(r)
        app.changed()
    }

    var body: some View {
        let _ = app.version
        let reward = app.repo.rewards(profileId)
        // The favourite theme's dress-up items come first (Update Brief 4, 2.6).
        let items = Themes.dressUp(app.pack, stars: reward.stars, theme: app.repo.profile(profileId)?.theme, wearing: reward.equippedItem)
        let open = StickerBook.pagesOpen(reward)
        let tray = StickerBook.tray(reward)
        let full = StickerBook.isFull(reward, page: page)
        let me = app.repo.profile(profileId)
        let calm = app.calm(me)
        Upright { upright in
        AnyLayout(upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 12))).callAsFunction {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 10) {
                    RoundButton(symbol: "house.fill", label: "Home", size: 64) { app.back() }
                    // The title is dropped on small phones rather than cut short.
                    ViewThatFits(in: .horizontal) {
                        Text("My sticker book").font(.brand(22, .black)).foregroundColor(Theme.ink).lineLimit(1).fixedSize()
                        Color.clear.frame(width: 1, height: 1)
                    }
                    Spacer()
                    if !history.isEmpty {
                        RoundButton(symbol: "arrow.uturn.backward", label: "Undo", size: 48) {
                            guard let last = history.popLast() else { return }
                            var r = reward
                            r.placements = last
                            app.repo.saveRewards(r)
                            holding = nil
                            app.voice.effect(.flip)
                            app.changed()
                        }
                    }
                    ForEach(0..<StickerBook.pages, id: \.self) { i in
                        let unlocked = i < open
                        Button { if unlocked { page = i; holding = nil; app.voice.effect(.flip) } else { app.voice.speak("Fill this page to open the next one.") } } label: {
                            Image(systemName: unlocked ? worldSymbols[i % 3] : "lock.fill").font(.system(size: 17, weight: .heavy)).foregroundColor(.white)
                                .frame(width: 46, height: 46).background(Circle().fill(unlocked ? Theme.worldDeep[i % 3] : Color(hex: 0x9AA5B1)))
                                .overlay(Circle().stroke(Theme.ink, lineWidth: page == i ? 3 : 0))
                        }
                        .buttonStyle(SquishStyle()).accessibilityLabel(unlocked ? "Page \(i + 1)" : "Page \(i + 1), locked")
                    }
                }
                // RWD-02: tap a sticker in the tray, then tap the page to stick it. Tap a sticker on the page to pick it up again.
                GeometryReader { geo in
                    ZStack(alignment: .topLeading) {
                        WorldBackground(world: page % 3, dim: page >= 3 ? 0.35 : 0.1)
                        Color.clear.contentShape(Rectangle())
                            .gesture(SpatialTapGesture().onEnded { e in
                                guard let s = holding, !full else { return }
                                let x = min(max(e.location.x / max(geo.size.width, 1), 0.06), 0.94)
                                let y = min(max(e.location.y / max(geo.size.height, 1), 0.1), 0.9)
                                save(reward, reward.placements + [StickerPlacement(sticker: s, x: x, y: y, page: page)])
                                holding = nil
                                app.voice.effect(.sticker)
                                Haptics.thud()
                            })
                        ForEach(Array(reward.placements.enumerated()).filter { $0.element.page == page }, id: \.offset) { idx, pl in
                            Button {
                                // Picking a sticker up takes it off the page and puts it back in the child's hand.
                                var next = reward.placements
                                next.remove(at: idx)
                                save(reward, next)
                                holding = pl.sticker
                                app.voice.effect(.pop)
                            } label: {
                                StickerView(ref: pl.sticker, size: 62)
                                    // A full page "comes alive": its stickers gently bob.
                                    .offset(y: full && alive && !calm ? (idx % 2 == 0 ? -5 : 5) : 0)
                                    .rotationEffect(.degrees(full && alive && !calm ? (idx % 2 == 0 ? 4 : -4) : 0))
                            }
                            .buttonStyle(SquishStyle())
                            .accessibilityLabel("Sticker on the page").accessibilityHint("Tap to pick it up")
                            .position(x: pl.x * geo.size.width, y: pl.y * geo.size.height)
                        }
                        if holding != nil || full {
                            Text(full ? (page + 1 < StickerBook.pages ? "Page full! A new page is open." : "Page full!") : "Tap the page to stick it")
                                .font(.brand(16, .bold)).foregroundColor(Theme.ink)
                                .padding(.horizontal, 14).padding(.vertical, 6).background(Capsule().fill(Color.white.opacity(0.9))).padding(10)
                                .allowsHitTesting(false)
                        }
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("My stickers").font(.brand(18, .black)).foregroundColor(Theme.ink)
                ScrollView {
                    if reward.stickers.isEmpty {
                        Text("Play a game to win your first sticker!").font(.brand(15)).foregroundColor(Theme.inkSoft).padding(.top, 8)
                    } else if tray.isEmpty && holding == nil {
                        Text("All stuck in! Play again tomorrow to win more.").font(.brand(15)).foregroundColor(Theme.inkSoft).padding(.top, 8)
                    }
                    // Upright, the tray runs the full width, so it fits as many stickers across as there is room for (a tablet shows a lot more than three).
                    LazyVGrid(columns: upright ? [GridItem(.adaptive(minimum: 68), spacing: 8)] : Array(repeating: GridItem(.flexible()), count: 3), spacing: 8) {
                        if let h = holding, !tray.contains(h) {
                            // A sticker just picked up from the page waits here until it is stuck down again.
                            StickerView(ref: h, size: 60).frame(minWidth: 64, minHeight: 64).overlay(Circle().stroke(Theme.sun, lineWidth: 4))
                        }
                        ForEach(Array(tray.enumerated()), id: \.offset) { i, s in
                            let held = holding == s && tray.firstIndex(of: s) == i
                            Button { holding = held ? nil : s; app.voice.effect(.tap) } label: {
                                StickerView(ref: s, size: 60).frame(minWidth: 64, minHeight: 64)
                                    .overlay(Circle().stroke(Theme.sun, lineWidth: held ? 4 : 0))
                            }
                            .buttonStyle(SquishStyle())
                            .accessibilityLabel("Sticker")
                        }
                    }
                    .padding(4)
                }
                if !items.isEmpty {
                    Text("Dress up").font(.brand(18, .black)).foregroundColor(Theme.ink)
                    HStack(spacing: 8) {
                    // The child's own character wears what they pick, with a little pop each time.
                    AvatarBubble(avatar: app.avatar(me?.avatarId ?? ""), size: 62, item: reward.equippedItem)
                        .scaleEffect(dressPop)
                        .accessibilityLabel("My character")
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack {
                            Button { var r = reward; r.equippedItem = nil; app.repo.saveRewards(r); app.changed(); popDress(calm) } label: {
                                Image(systemName: "xmark").font(.system(size: 22, weight: .heavy)).foregroundColor(Theme.inkSoft).frame(width: 60, height: 60)
                                    .background(Circle().fill(Theme.paper))
                            }.buttonStyle(SquishStyle()).accessibilityLabel("Nothing")
                            ForEach(items) { it in
                                Button { var r = reward; r.equippedItem = it.emoji; app.repo.saveRewards(r); app.voice.effect(.pop); app.changed(); popDress(calm) } label: {
                                    WearableItem(emoji: it.emoji, size: 50).frame(width: 60, height: 60)
                                        .background(Circle().fill(Theme.paper))
                                        .overlay(Circle().stroke(Theme.sun, lineWidth: reward.equippedItem == it.emoji ? 4 : 0))
                                }.buttonStyle(SquishStyle()).accessibilityLabel(dressName(it.id))
                                .accessibilityAddTraits(reward.equippedItem == it.emoji ? .isSelected : [])
                            }
                        }
                        .padding(4)
                    }
                    }
                }
            }
            .padding(12).frame(width: upright ? nil : 236, height: upright ? (UIDevice.current.userInterfaceIdiom == .pad ? 380 : 280) : nil)
            .frame(maxWidth: upright ? .infinity : nil, maxHeight: upright ? nil : .infinity).card(radius: 28)
        }
        }
        .padding(12)
        .background(Theme.cream.ignoresSafeArea())
        .onAppear {
            page = min(page, open - 1)
            withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) { alive = true }
        }
    }
}

/// A name VoiceOver can read for a dress-up item ("cap", "top hat", "dino"), from its id in the content pack.
private func dressName(_ id: String) -> String {
    let n = id.hasPrefix("t_") ? String(id.dropFirst(2)) : id
    switch n {
    case "tophat": return "top hat"
    case "party": return "party hat"
    default: return n.replacingOccurrences(of: "_", with: " ")
    }
}
