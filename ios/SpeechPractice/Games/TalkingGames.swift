import SpeechCore
import SwiftUI
import UIKit

// Talking games (Update Brief 4, 2.7): saying words in sentences. Never offered in Listening mode. Mirrors TalkingGames.kt.

/// Space under the pause button and star row.
private let topBarSpace: CGFloat = 78
/// Tablets have far more room, so fixed sizes grow there.
private let bigScale: CGFloat = UIDevice.current.userInterfaceIdiom == .pad ? 1.7 : 1

/// A busy picture colour (0xAARRGGBB).
func sceneColour(_ v: UInt32) -> Color {
    Color(.sRGB, red: Double((v >> 16) & 0xFF) / 255, green: Double((v >> 8) & 0xFF) / 255, blue: Double(v & 0xFF) / 255, opacity: Double(v >> 24) / 255)
}

extension GraphicsContext {
    /// Draws busy picture shapes, given in scene units, at `k` points per unit.
    func sceneShapes(_ shapes: [SceneShape], _ k: CGFloat) {
        for s in shapes {
            let p = s.p.map { CGFloat($0) * k }
            guard p.count >= 4 else { continue }
            let col = sceneColour(s.colour)
            switch s.kind {
            case "rect":
                let r = CGRect(x: p[0], y: p[1], width: p[2], height: p[3])
                fill(p.count > 4 && p[4] > 0 ? Path(roundedRect: r, cornerRadius: p[4]) : Path(r), with: .color(col))
            case "oval":
                fill(Path(ellipseIn: CGRect(x: p[0] - p[2], y: p[1] - p[3], width: p[2] * 2, height: p[3] * 2)), with: .color(col))
            case "grad":
                fill(Path(CGRect(x: p[0], y: p[1], width: p[2], height: p[3])),
                     with: .linearGradient(Gradient(colors: [col, sceneColour(s.colour2)]), startPoint: CGPoint(x: 0, y: p[1]), endPoint: CGPoint(x: 0, y: p[1] + p[3])))
            case "poly", "line":
                var path = Path()
                path.move(to: CGPoint(x: p[0], y: p[1]))
                var i = 2
                while i + 1 < p.count { path.addLine(to: CGPoint(x: p[i], y: p[i + 1])); i += 2 }
                if s.kind == "poly" {
                    path.closeSubpath()
                    fill(path, with: .color(col))
                } else {
                    stroke(path, with: .color(col), style: StrokeStyle(lineWidth: CGFloat(s.width) * k, lineCap: .round, lineJoin: .round))
                }
            default: break
            }
        }
    }
}

/// A word picture as a round sticker, the way pictures hide in a busy picture.
private struct SceneSticker: View {
    let item: PracticeItem
    let size: CGFloat
    var ring = false
    var body: some View {
        Picture(item.image, size: size * 0.8).clipShape(Circle())
            .frame(width: size, height: size)
            .background(Circle().fill(Color.white).shadow(color: Theme.shadow, radius: size * 0.06, y: size * 0.03))
            .overlay(Circle().stroke(Theme.sun, lineWidth: ring ? size * 0.06 : 0))
    }
}

/// A picture in its hiding place. The hinted one wiggles (calm mode: a soft glow behind it instead).
private struct HiddenSticker: View {
    let item: PracticeItem
    let size: CGFloat
    let turn: Double
    let hinted: Bool
    let calm: Bool
    @State private var on = false
    var body: some View {
        ZStack {
            if hinted && calm { Circle().fill(Theme.sun.opacity(on ? 0.7 : 0.45)).frame(width: size * 1.3, height: size * 1.3) }
            SceneSticker(item: item, size: size)
        }
        .rotationEffect(.degrees(turn + (hinted && !calm ? (on ? 9 : -9) : 0)))
        .onAppear { start() }
        .onChange(of: hinted) { _ in start() }
    }

    private func start() {
        on = false
        guard hinted else { return }
        withAnimation(.easeInOut(duration: calm ? 1.4 : 0.26).repeatForever(autoreverses: true)) { on = true }
    }
}

/// A found picture (or the one being said, ringed in yellow), risen above its hiding place, with a tick once it is done.
private struct RisenSticker: View {
    let item: PracticeItem
    let size: CGFloat
    let saying: Bool
    let done: Bool
    let calm: Bool
    @State private var up = false
    var body: some View {
        SceneSticker(item: item, size: size, ring: saying)
            .overlay(alignment: .bottomTrailing) {
                if done {
                    Image(systemName: "checkmark").font(.system(size: size * 0.18, weight: .black)).foregroundColor(.white)
                        .frame(width: size * 0.34, height: size * 0.34).background(Circle().fill(Theme.brand)).overlay(Circle().stroke(Color.white, lineWidth: 2))
                }
            }
            .scaleEffect(up ? 1.12 : 1)
            .offset(y: up ? -size * 0.45 : 0)
            .onAppear {
                if calm { up = true } else { withAnimation(.spring(response: 0.45, dampingFraction: 0.55)) { up = true } }
            }
    }
}

private struct SceneOffsetKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

// MARK: - Busy picture

/// Busy picture: pictures with the child's sounds hide around a big scene (the park, the kitchen, the beach). The child
/// scrolls, finds one, taps it and says a sentence about it ("I found a cat"), and the grown-up scores as usual. When
/// every picture is found the next scene opens. Players take turns finding, and everyone's finds count together.
struct BusyPicture: View {
    @ObservedObject var c: GameHost
    private struct Hidden: Identifiable { let spot: Int; let item: PracticeItem; var id: Int { spot } }
    @State private var round = 0
    @State private var scene: BusyScene?
    @State private var hidden: [Hidden] = []
    @State private var dealt = false
    @State private var found: [Int] = []
    @State private var finds: [Int: Int] = [:]
    @State private var looking: Int?
    @State private var hint: Int?
    @State private var quietSince = Date()
    @State private var note: String?
    @State private var confetti = 0
    @State private var ending = false
    @State private var scrolled: CGFloat = 0
    /// Columns of the scene that the arrows scroll to.
    private let columns = 24

    private func deal() {
        scene = TalkingGames.scene(c.app.pack, round: round)
        dealt = true
        found = []; hint = nil; quietSince = Date()
        guard let sc = scene else { hidden = []; return }
        let items = c.drawBoard(TalkingGames.busyCount(c.ageBand, places: sc.spots.count))
        hidden = zip(TalkingGames.hidingPlaces(sc, n: items.count), items).map { Hidden(spot: $0.0, item: $0.1) }
    }

    var body: some View {
        ZStack {
            Theme.cream.ignoresSafeArea()
            if let sc = scene {
                VStack(spacing: 4) {
                    GeometryReader { geo in
                        // The scene fills the height (or the width, if that is bigger) and scrolls to show the rest.
                        let unit = max(geo.size.height / 100, geo.size.width / CGFloat(sc.width))
                        let w = unit * CGFloat(sc.width)
                        ScrollViewReader { proxy in
                            ZStack {
                                ScrollView([.horizontal, .vertical], showsIndicators: false) {
                                    sceneView(sc, unit: unit, width: w)
                                        .background(GeometryReader { g in Color.clear.preference(key: SceneOffsetKey.self, value: -g.frame(in: .named("busy")).minX) })
                                }
                                .coordinateSpace(name: "busy")
                                .onPreferenceChange(SceneOffsetKey.self) { scrolled = $0 }
                                .onChange(of: round) { _ in proxy.scrollTo(0, anchor: .topLeading) }
                                arrows(sc, unit: unit, width: w, view: geo.size.width, proxy: proxy)
                            }
                        }
                    }
                    tray
                }
                .padding(.bottom, 6)
            } else if dealt {
                Text("No busy pictures in this version.").font(.brand(18, .bold)).foregroundColor(Theme.inkSoft)
            }
            ConfettiBurst(key: confetti, calm: c.calm, count: 26)
            if let note { GameNote(text: note) }
            if ending { Finale(c: c, art: "game_busy", title: resultTitle, rows: c.isGroup ? rows : []) }
        }
        .onAppear { if !dealt { deal() } }
        .task(id: "\(round)-\(found.count)-\(looking ?? -1)") {
            // A gentle hint when nothing has been found for a while: one hidden picture wiggles.
            while !Task.isCancelled {
                await sleepMs(1000)
                if Task.isCancelled { return }
                if looking != nil || c.busy || ending { quietSince = Date(); continue }
                if hint == nil, Date().timeIntervalSince(quietSince) > 12 {
                    hint = hidden.filter { !found.contains($0.spot) }.randomElement()?.spot
                }
            }
        }
        .task(id: found.count + round * 100) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1300)
            if let h = hidden.first(where: { !found.contains($0.spot) }), c.prompt == nil { tap(h) }
        }
    }

    private var rows: [ResultRow] { c.players.enumerated().map { i, p in ResultRow(id: i, player: p, count: finds[i] ?? 0) } }
    private var resultTitle: String {
        let total = finds.values.reduce(0, +)
        if c.isGroup { return "Together you found \(total) pictures!" }
        return total == 1 ? "You found a picture!" : "You found \(total) pictures!"
    }

    /// The scene itself: scenery, then each hiding place's picture under its cover, then pictures that have been found on top.
    private func sceneView(_ sc: BusyScene, unit: CGFloat, width: CGFloat) -> some View {
        let byspot = Dictionary(hidden.map { ($0.spot, $0) }, uniquingKeysWith: { a, _ in a })
        let colW = width / CGFloat(columns)
        return ZStack(alignment: .topLeading) {
            // Places for the arrows to scroll to.
            HStack(spacing: 0) { ForEach(0..<columns, id: \.self) { i in Color.clear.frame(width: colW, height: unit * 100).id(i) } }
            Canvas { ctx, size in ctx.sceneShapes(sc.back, size.height / 100) }
            ForEach(Array(sc.spots.enumerated()), id: \.offset) { i, sp in
                let side = unit * CGFloat(sp.size)
                ZStack(alignment: .topLeading) {
                    if let h = byspot[i], !found.contains(i), looking != i {
                        HiddenSticker(item: h.item, size: side, turn: sp.turn, hinted: hint == i, calm: c.calm)
                            .position(x: unit * CGFloat(sp.x), y: unit * CGFloat(sp.y))
                    }
                    Canvas { ctx, size in ctx.sceneShapes(sp.cover, size.height / 100) }
                }
            }
            // Found pictures (and the one being said) rise out of their hiding place.
            ForEach(hidden.filter { found.contains($0.spot) || looking == $0.spot }) { h in
                let sp = sc.spots[h.spot]
                RisenSticker(item: h.item, size: unit * CGFloat(sp.size), saying: looking == h.spot, done: found.contains(h.spot), calm: c.calm)
                    .position(x: unit * CGFloat(sp.x), y: unit * CGFloat(sp.y))
            }
            // Taps: a little bigger than the picture, so touching the bush in front of it counts too.
            ForEach(hidden.filter { !found.contains($0.spot) }) { h in
                let sp = sc.spots[h.spot]
                let side = unit * CGFloat(sp.size) * 1.3
                Button { tap(h) } label: { Color.clear.frame(width: side, height: side).contentShape(Circle()) }
                    .buttonStyle(.plain)
                    .disabled(looking != nil || c.busy || ending)
                    .position(x: unit * CGFloat(sp.x), y: unit * CGFloat(sp.y))
                    .accessibilityLabel("Something is hiding here")
            }
        }
        .frame(width: width, height: unit * 100)
        .allowsHitTesting(!ending)
    }

    /// Arrows for children who find swiping hard. The one towards a hinted picture glows.
    @ViewBuilder private func arrows(_ sc: BusyScene, unit: CGFloat, width: CGFloat, view: CGFloat, proxy: ScrollViewProxy) -> some View {
        let colW = width / CGFloat(columns)
        let hintX = hint.map { unit * CGFloat(sc.spots[$0].x) }
        HStack {
            if scrolled > 1 {
                arrow(left: true, glow: hintX.map { $0 < scrolled } ?? false) {
                    let col = max(0, Int((scrolled - view * 0.7) / colW))
                    withAnimation(.easeInOut(duration: 0.4)) { proxy.scrollTo(col, anchor: .leading) }
                }
            }
            Spacer()
            if scrolled < width - view - 1 {
                arrow(left: false, glow: hintX.map { $0 > scrolled + view } ?? false) {
                    let col = min(columns - 1, Int((scrolled + view * 0.7) / colW))
                    withAnimation(.easeInOut(duration: 0.4)) { proxy.scrollTo(col, anchor: .leading) }
                }
            }
        }
        .padding(.horizontal, 6)
    }

    private func arrow(left: Bool, glow: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: left ? "chevron.left" : "chevron.right").font(.system(size: 26, weight: .black)).foregroundColor(Theme.ink)
                .frame(width: 64, height: 64)
                .background(Circle().fill(glow ? Theme.sun : Color.white.opacity(0.9)).shadow(color: Theme.shadow, radius: 4, y: 2))
        }
        .buttonStyle(SquishStyle())
        .accessibilityLabel(left ? "Look left" : "Look right")
    }

    /// This scene's pictures along the bottom: the ones found so far, and a question mark for each still hiding.
    private var tray: some View {
        GeometryReader { geo in
            let pic = min(30, max(18, (geo.size.width - 60) / CGFloat(max(1, hidden.count)) - 4))
            let left = hidden.filter { !found.contains($0.spot) }.count
            HStack(spacing: 4) {
                Image(systemName: "eye.fill").font(.system(size: 18, weight: .bold)).foregroundColor(Theme.brand)
                ForEach(hidden.sorted { (found.firstIndex(of: $0.spot) ?? Int.max) < (found.firstIndex(of: $1.spot) ?? Int.max) }) { h in
                    if found.contains(h.spot) {
                        SceneSticker(item: h.item, size: pic)
                    } else {
                        Text("?").font(.brand(pic * 0.5, .black)).foregroundColor(Theme.inkSoft).frame(width: pic, height: pic).background(Circle().fill(Theme.line))
                    }
                }
            }
            .padding(.horizontal, 8).padding(.vertical, 4)
            .panel(radius: 23)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(left == 0 ? "All found" : "\(left) still hiding")
        }
        .frame(height: 46)
        .padding(.horizontal, 10)
    }

    private func tap(_ h: Hidden) {
        guard looking == nil, !found.contains(h.spot), !c.busy, !ending else { return }
        looking = h.spot
        hint = nil
        c.effect(.tap)
        let frame = TalkingGames.foundSentence(h.item, article: TalkingGames.article(c.app.pack, h.item))
        c.showPrompt(h.item, frame: frame) { _ in
            let who = c.stepPlayer
            found.append(h.spot)
            finds[who, default: 0] += 1
            looking = nil
            quietSince = Date()
            Task {
                c.effect(.sparkle); Haptics.success()
                if c.finished {
                    withAnimation(.spring()) { ending = true }
                    c.effect(.cheer)
                    await c.pause(3000)
                    c.gameEnded()
                } else if found.count >= hidden.count {
                    // Everything here is found: on to the next place.
                    confetti += 1
                    withAnimation(.spring()) { note = "You found them all!" }
                    c.say("You found them all!")
                    await c.pause(1800)
                    withAnimation { note = nil }
                    round += 1
                    deal()
                    if let s = scene { c.say("Let's explore \(s.name)!") }
                }
            }
        }
    }
}

// MARK: - What's in the box?

/// Box and ribbon colours, a different pair for each box.
private let boxLooks: [(Color, Color)] = [
    (Color(hex: 0xE85D75), Color(hex: 0xFFD23F)),
    (Color(hex: 0x4AA8FF), Color.white),
    (Color(hex: 0x7A5CD6), Color(hex: 0x6CCB5F)),
    (Color(hex: 0xF5821F), Color(hex: 0x4AA8FF)),
    (Color(hex: 0x1F9D6B), Color(hex: 0xFF8FB1)),
]

/// What's in the box?: a present box shakes and rattles. The child guesses what is inside from 2 or 3 pictures by tapping
/// one and saying it ("Is it a cat?"), the grown-up scores as usual, and the box opens. Whatever is inside is a nice
/// surprise: a right guess gets "You guessed it!", any other "Surprise!", never a wrong answer. Players take turns, a box each.
struct WhatsInTheBox: View {
    @ObservedObject var c: GameHost
    @State private var box = 0
    @State private var choices: [PracticeItem] = []
    @State private var inside = 0
    @State private var guess: Int?
    @State private var open = false
    @State private var opened: [Int: Int] = [:]
    @State private var note: String?
    @State private var confetti = 0
    @State private var ending = false
    @State private var tilt: Double = 0
    @State private var dealt = false

    private func deal() {
        choices = TalkingGames.distinctChoices(c.drawForTurn(TalkingGames.boxChoices(c.ageBand)))
        inside = choices.indices.randomElement() ?? 0
        guess = nil
        open = false
        dealt = true
    }

    /// Three shakes in time with the rattle. Calm mode: smaller shakes.
    private func rattle() async {
        c.effect(.rattle)
        let a: Double = c.calm ? 3 : 9
        for k in 0..<3 {
            let s = a * (1 - 0.2 * Double(k))
            for to in [s, -s, 0] {
                withAnimation(.easeInOut(duration: 0.07)) { tilt = to }
                await sleepMs(70)
            }
            await sleepMs(90)
        }
    }

    var body: some View {
        GeometryReader { geo in
            let area = CGSize(width: geo.size.width - 24, height: geo.size.height - topBarSpace - 10)
            let wide = area.width > area.height * 1.15
            let n = CGFloat(max(1, choices.count))
            ZStack {
                WorldBackground(world: c.theme, dim: 0.15)
                if wide {
                    let side = min(area.height * 0.72, area.width * 0.4, 300 * bigScale)
                    let card = min((area.height - 12 * (n - 1)) / n, area.width * 0.26, 150 * bigScale)
                    HStack {
                        Spacer(minLength: 0)
                        present(side)
                        Spacer(minLength: 0)
                        VStack(spacing: 12) { cards(card) }
                        Spacer(minLength: 0)
                    }
                    .padding(EdgeInsets(top: topBarSpace, leading: 12, bottom: 10, trailing: 12))
                } else {
                    let side = min(area.width * 0.62, area.height * 0.46, 300 * bigScale)
                    let card = min((area.width - 12 * (n - 1)) / n, area.height * 0.26, 150 * bigScale)
                    VStack {
                        Spacer(minLength: 0)
                        present(side)
                        Spacer(minLength: 0)
                        HStack(spacing: 12) { cards(card) }
                        Spacer(minLength: 0)
                    }
                    .padding(EdgeInsets(top: topBarSpace, leading: 12, bottom: 10, trailing: 12))
                }
                if let note {
                    VStack {
                        Text(note).font(.brand(22, .black)).foregroundColor(.white).lineLimit(1)
                            .padding(.horizontal, 18).padding(.vertical, 8).background(Capsule().fill(Theme.grape))
                            .transition(.scale.combined(with: .opacity))
                        Spacer()
                    }
                    .padding(.top, topBarSpace)
                }
                ConfettiBurst(key: confetti, calm: c.calm, count: 30)
                if ending { Finale(c: c, art: "game_box", title: resultTitle, rows: c.isGroup ? rows : []) }
            }
        }
        .onAppear { if !dealt { deal() } }
        .task(id: box) {
            await sleepMs(500)
            if !open { await rattle() }
            guard AutoPlay.on(c) else { return }
            await sleepMs(800)
            if guess == nil, c.prompt == nil, !choices.isEmpty { pick(0) }
        }
    }

    private var rows: [ResultRow] { c.players.enumerated().map { i, p in ResultRow(id: i, player: p, count: opened[i] ?? 0) } }
    private var resultTitle: String {
        let total = opened.values.reduce(0, +)
        if c.isGroup { return "Together you opened \(total) boxes!" }
        return total == 1 ? "You opened a box!" : "You opened \(total) boxes!"
    }

    private func present(_ side: CGFloat) -> some View {
        PresentBox(look: boxLooks[box % boxLooks.count], side: side, open: open, inside: choices.indices.contains(inside) ? choices[inside] : nil, calm: c.calm)
            .rotationEffect(.degrees(tilt), anchor: .bottom)
            .contentShape(Rectangle())
            .onTapGesture { if !open && !c.busy { Task { await rattle() } } }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(open ? "The box is open" : "A box with something inside")
            .accessibilityHint(open ? "" : "Tap to shake it")
            .accessibilityAddTraits(.isButton)
    }

    @ViewBuilder private func cards(_ side: CGFloat) -> some View {
        ForEach(Array(choices.enumerated()), id: \.offset) { i, item in
            Button { pick(i) } label: {
                PictureCard(ref: item.image, size: side)
                    .overlay(RoundedRectangle(cornerRadius: side * 0.2, style: .continuous).stroke(Theme.sun, lineWidth: guess == i ? 6 : 0))
            }
            .buttonStyle(SquishStyle())
            .disabled(guess != nil || open || c.busy || ending)
            .accessibilityLabel(item.word).accessibilityHint("Is it this?")
        }
    }

    private func pick(_ i: Int) {
        guard guess == nil, !open, !c.busy, !ending, choices.indices.contains(i) else { return }
        guess = i
        c.effect(.tap)
        let item = choices[i]
        c.showPrompt(item, frame: TalkingGames.guessSentence(item, article: TalkingGames.article(c.app.pack, item))) { _ in
            let who = c.stepPlayer
            opened[who, default: 0] += 1
            Task {
                withAnimation(c.calm ? .easeOut(duration: 0.3) : .spring(response: 0.5, dampingFraction: 0.5)) { open = true }
                c.effect(.pop)
                await c.pause(500)
                let surprise = choices[inside]
                if i == inside {
                    confetti += 1
                    c.effect(.sparkle); Haptics.success()
                    withAnimation(.spring()) { note = "You guessed it!" }
                } else {
                    c.effect(.ding)
                    withAnimation(.spring()) { note = "Surprise!" }
                }
                await c.sayAndWait(TalkingGames.revealLine(surprise, article: TalkingGames.article(c.app.pack, surprise)), atMost: 3000)
                await c.pause(900)
                withAnimation { note = nil }
                if c.finished {
                    withAnimation(.spring()) { ending = true }
                    c.effect(.cheer)
                    await c.pause(3000)
                    c.gameEnded()
                } else {
                    box += 1
                    deal()
                }
            }
        }
    }
}

/// The present: a box with a ribbon and a bow. Opening lifts the lid and what's inside rises out.
private struct PresentBox: View {
    let look: (Color, Color)
    let side: CGFloat
    let open: Bool
    let inside: PracticeItem?
    let calm: Bool
    var body: some View {
        let paper = look.0
        let ribbon = look.1
        ZStack(alignment: .bottom) {
            // What's inside rises out from behind the front of the box.
            if let inside, open {
                PictureCard(ref: inside.image, size: side * 0.62)
                    .offset(y: -side * 0.8)
                    .transition(.offset(y: side * 0.6).combined(with: .opacity))
            }
            Canvas { ctx, size in
                let w = size.width, h = size.height
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.02, y: h * 0.9, width: w * 0.96, height: h * 0.12)), with: .color(.black.opacity(0.12)))
                ctx.fill(Path(roundedRect: CGRect(x: w * 0.04, y: 0, width: w * 0.92, height: h * 0.96), cornerRadius: w * 0.05), with: .color(paper))
                ctx.fill(Path(CGRect(x: w * 0.7, y: 0, width: w * 0.26, height: h * 0.96)), with: .color(.black.opacity(0.08)))
                ctx.fill(Path(CGRect(x: w * 0.42, y: 0, width: w * 0.16, height: h * 0.96)), with: .color(ribbon))
                ctx.fill(Path(CGRect(x: w * 0.04, y: 0, width: w * 0.92, height: h * 0.05)), with: .color(.black.opacity(0.1)))
            }
            .frame(width: side, height: side * 0.78)
            if !open {
                Text("?").font(.brand(side * 0.18, .black)).foregroundColor(paper)
                    .frame(width: side * 0.26, height: side * 0.26)
                    .background(Circle().fill(Color.white).shadow(color: Theme.shadow, radius: 3, y: 2))
                    .offset(y: -side * 0.3)
            }
            // The lid and bow.
            Canvas { ctx, size in
                let w = size.width, h = size.height
                ctx.fill(Path(roundedRect: CGRect(x: 0, y: h * 0.45, width: w, height: h * 0.55), cornerRadius: w * 0.04), with: .color(paper))
                ctx.fill(Path(CGRect(x: 0, y: h * 0.45, width: w, height: h * 0.12)), with: .color(.white.opacity(0.18)))
                ctx.fill(Path(CGRect(x: w * 0.42, y: h * 0.45, width: w * 0.16, height: h * 0.55)), with: .color(ribbon))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.22, y: h * 0.02, width: w * 0.27, height: h * 0.5)), with: .color(ribbon))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.51, y: h * 0.02, width: w * 0.27, height: h * 0.5)), with: .color(ribbon))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.29, y: h * 0.15, width: w * 0.12, height: h * 0.24)), with: .color(paper.opacity(0.35)))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.59, y: h * 0.15, width: w * 0.12, height: h * 0.24)), with: .color(paper.opacity(0.35)))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.43, y: h * 0.31, width: w * 0.14, height: w * 0.14)), with: .color(ribbon))
            }
            .frame(width: side * 1.04, height: side * 0.3)
            .rotationEffect(.degrees(open && !calm ? 22 : 0))
            .offset(x: open && !calm ? side * 0.25 : 0, y: -side * 0.72 - (open ? side * 0.55 : 0))
        }
        .frame(width: side, height: side * 1.25, alignment: .bottom)
    }
}

// MARK: - Describe and find

private enum DescribeStep { case handover, peek, find, found }

private let describeMore = "Not that one. Tell them a bit more!"

/// Describe and find (2 players): the describer peeks at a secret picture while the finder closes their eyes, and tells
/// them about it without saying its name. The finder picks it from 4 pictures; a wrong pick just fades ("Tell them a bit
/// more!") until it is found, never a fail. The describer then says the word ("It's a cat!") and the grown-up scores it as
/// usual. The next player along finds, so two players swap each go. A go belongs to the describer: their words, their
/// turn, so only a child's own goes are scored and logged.
struct DescribeAndFind: View {
    @ObservedObject var c: GameHost
    @State private var round = 0
    @State private var describer = 0
    @State private var choices: [PracticeItem] = []
    @State private var secret = 0
    @State private var step: DescribeStep = .handover
    @State private var tried: Set<Int> = []
    @State private var found: [Int: Int] = [:]
    @State private var note: String?
    @State private var confetti = 0
    @State private var ending = false
    @State private var dealt = false

    private var finder: Int { TalkingGames.finder(describer, players: c.players.count) }
    private var shown: Bool { step == .peek || step == .found }

    private func deal() {
        describer = c.turn
        choices = TalkingGames.distinctChoices(c.drawForTurn(TalkingGames.describeChoices))
        secret = choices.indices.randomElement() ?? 0
        step = .handover
        tried = []
        dealt = true
    }

    var body: some View {
        GeometryReader { geo in
            let area = CGSize(width: max(1, geo.size.width - 24), height: max(1, geo.size.height - topBarSpace - 10))
            let wide = area.width > area.height * 1.15
            ZStack {
                WorldBackground(world: c.theme, dim: 0.15)
                Group {
                    if step == .handover || step == .peek { privateView(area, wide) } else { findView(area, wide) }
                }
                .frame(width: area.width, height: area.height)
                .padding(EdgeInsets(top: topBarSpace, leading: 12, bottom: 10, trailing: 12))
                if let note {
                    VStack {
                        Text(note).font(.brand(20, .black)).foregroundColor(.white).multilineTextAlignment(.center).lineLimit(2)
                            .padding(.horizontal, 18).padding(.vertical, 8)
                            .background(RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Theme.grape))
                            .transition(.scale.combined(with: .opacity))
                        Spacer()
                    }
                    .padding(.top, topBarSpace)
                }
                ConfettiBurst(key: confetti, calm: c.calm, count: 30)
                if ending { Finale(c: c, art: "game_describe", title: resultTitle, rows: rows) }
            }
        }
        .onAppear { if !dealt { deal() } }
        .task(id: note) {
            // "Not that one" shows for a moment, then the finder's question comes back.
            guard note == describeMore else { return }
            await sleepMs(2500)
            if note == describeMore { withAnimation { note = nil } }
        }
        .task(id: round) {
            await c.pause(400)
            c.say("Close your eyes, no peeking!")
            guard AutoPlay.on(c) else { return }
            await sleepMs(900)
            peek()
            await sleepMs(900)
            ready()
            await sleepMs(900)
            pick(secret)
        }
    }

    private var rows: [ResultRow] { c.players.enumerated().map { i, p in ResultRow(id: i, player: p, count: found[i] ?? 0) } }
    private var resultTitle: String {
        let total = found.values.reduce(0, +)
        return total == 1 ? "Together you found a picture!" : "Together you found \(total) pictures!"
    }

    // Only the describer looks: a big card, what to do, and help getting started.
    @ViewBuilder private func privateView(_ area: CGSize, _ wide: Bool) -> some View {
        let compact = area.height < 420
        if wide {
            let side = min(area.height * 0.86, area.width * 0.42, 300 * bigScale)
            HStack {
                Spacer(minLength: 0)
                secretCard(side, tappable: step == .handover)
                Spacer(minLength: 0)
                VStack(spacing: compact ? 8 : 12) { words(compact) }.frame(maxWidth: area.width * 0.5)
                Spacer(minLength: 0)
            }
        } else {
            let side = min(area.width * 0.66, area.height * (step == .peek ? 0.36 : 0.46), 300 * bigScale)
            VStack(spacing: 12) {
                Spacer(minLength: 0)
                secretCard(side, tappable: step == .handover)
                words(compact)
                Spacer(minLength: 0)
            }
        }
    }

    /// Phones held sideways have little height: `compact` uses smaller words so everything fits.
    @ViewBuilder private func words(_ compact: Bool) -> some View {
        DescribeLabel(text: step == .handover ? "\(c.name(describer)), it's your turn to describe!" : "Tell \(c.name(finder)) about it. Don't say its name!", size: compact ? 20 : 24)
        if step == .handover {
            DescribeLabel(text: "\(c.name(finder)), close your eyes!", size: compact ? 18 : 20, back: Theme.grape, ink: .white)
            BigButton("Peek", "sf:eye.fill", height: compact ? 60 : 72, enabled: !c.busy) { peek() }
        } else {
            VStack(spacing: compact ? 6 : 8) {
                ForEach(TalkingGames.clues, id: \.self) { clue in
                    Button { c.say(clue) } label: {
                        Text(clue).font(.brand(compact ? 15 : 18, .black)).foregroundColor(Theme.ink).lineLimit(1)
                            .padding(.horizontal, 16).padding(.vertical, compact ? 5 : 8)
                            .background(Capsule().fill(Color.white).shadow(color: Theme.shadow, radius: 2, y: 1))
                    }
                    .buttonStyle(SquishStyle())
                }
            }
            BigButton("Ready", "sf:checkmark", color: Theme.brand, height: compact ? 60 : 72, enabled: !c.busy) { ready() }
        }
    }

    // The finder looks at the 4 pictures. The face-down card can be peeked at again (eyes closed first).
    @ViewBuilder private func findView(_ area: CGSize, _ wide: Bool) -> some View {
        let n = max(1, choices.count)
        let gap: CGFloat = 12
        let small = min(wide ? area.height * 0.4 : area.width * 0.24, 120 * bigScale)
        let cols = n > 2 ? 2 : n
        let rowCount = (n + 1) / 2
        let grid = wide ? CGSize(width: area.width - small - gap * 3, height: area.height - 56)
            : CGSize(width: area.width, height: area.height - small - 56 - gap * 2)
        let inGrid = min((grid.width - gap * CGFloat(cols - 1)) / CGFloat(cols), (grid.height - gap * CGFloat(rowCount - 1)) / CGFloat(rowCount))
        let inRow = min((grid.width - gap * CGFloat(n - 1)) / CGFloat(n), grid.height)
        let oneRow = wide && inRow >= inGrid
        let card = max(40, min(oneRow ? inRow : inGrid, 200 * bigScale))
        VStack(spacing: 0) {
            DescribeLabel(text: step == .find ? "\(c.name(finder)), which one is it?" : "\(c.name(describer)), say it!", size: 22)
            if wide {
                HStack {
                    Spacer(minLength: 0)
                    secretCard(small, tappable: step == .find)
                    Spacer(minLength: 0)
                    options(card, oneRow: oneRow, gap: gap)
                    Spacer(minLength: 0)
                }
                .frame(maxHeight: .infinity)
            } else {
                VStack {
                    Spacer(minLength: 0)
                    secretCard(small, tappable: step == .find)
                    Spacer(minLength: 0)
                    options(card, oneRow: false, gap: gap)
                    Spacer(minLength: 0)
                }
                .frame(maxHeight: .infinity)
            }
        }
    }

    @ViewBuilder private func options(_ card: CGFloat, oneRow: Bool, gap: CGFloat) -> some View {
        if oneRow {
            HStack(spacing: gap) { ForEach(choices.indices, id: \.self) { i in option(i, card) } }
        } else {
            VStack(spacing: gap) {
                ForEach(0..<((choices.count + 1) / 2), id: \.self) { r in
                    HStack(spacing: gap) {
                        ForEach((r * 2)..<min(r * 2 + 2, choices.count), id: \.self) { i in option(i, card) }
                    }
                }
            }
        }
    }

    private func option(_ i: Int, _ card: CGFloat) -> some View {
        let item = choices[i]
        let faded = tried.contains(i) || (step == .found && i != secret)
        return Button { pick(i) } label: {
            PictureCard(ref: item.image, size: card)
                .overlay(RoundedRectangle(cornerRadius: card * 0.2, style: .continuous).stroke(Theme.sun, lineWidth: step == .found && i == secret ? 6 : 0))
        }
        .buttonStyle(SquishStyle())
        .opacity(faded ? 0.3 : 1)
        .disabled(step != .find || tried.contains(i) || c.busy || ending)
        .accessibilityLabel(item.word).accessibilityHint("Is it this one?")
    }

    /// The secret card: face down with a question mark, turning over to show the picture to the describer.
    private func secretCard(_ side: CGFloat, tappable: Bool) -> some View {
        ZStack {
            SecretBack(side: side).opacity(shown ? 0 : 1)
            if choices.indices.contains(secret) {
                PictureCard(ref: choices[secret].image, size: side)
                    .opacity(shown ? 1 : 0)
                    .rotation3DEffect(.degrees(180), axis: (x: 0, y: 1, z: 0))
            }
        }
        .frame(width: side, height: side)
        .rotation3DEffect(.degrees(shown ? 180 : 0), axis: (x: 0, y: 1, z: 0), perspective: 0.5)
        .animation(c.calm ? .easeOut(duration: 0.2) : .easeInOut(duration: 0.45), value: shown)
        .contentShape(Rectangle())
        .onTapGesture {
            guard tappable else { return }
            if step == .handover { peek() } else { peekAgain() }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(shown && choices.indices.contains(secret) ? choices[secret].word : "The secret picture")
        .accessibilityAddTraits(tappable ? .isButton : [])
    }

    private func peek() {
        guard step == .handover, !c.busy, !ending else { return }
        c.effect(.flip)
        step = .peek
        c.say("Tell them about it, but don't say its name!")
    }

    /// The describer forgot: back to eyes closed, then another peek.
    private func peekAgain() {
        guard step == .find, !c.busy, !ending else { return }
        step = .handover
        c.say("Close your eyes, no peeking!")
    }

    private func ready() {
        guard step == .peek, !c.busy, !ending else { return }
        c.effect(.flip)
        step = .find
        c.say("Which one is it?")
    }

    private func pick(_ i: Int) {
        guard step == .find, !c.busy, !ending, !tried.contains(i), choices.indices.contains(i) else { return }
        if i != secret {
            tried.insert(i)
            c.effect(.tap)
            withAnimation(.spring()) { note = describeMore }
            c.say(describeMore)
            return
        }
        step = .found
        confetti += 1
        c.effect(.sparkle); Haptics.success()
        withAnimation(.spring()) { note = "You found it!" }
        let who = finder
        let item = choices[secret]
        Task {
            await c.sayAndWait("You found it!", atMost: 2000)
            await c.pause(400)
            withAnimation { note = nil }
            c.showPrompt(item, frame: TalkingGames.describeSentence(item, article: TalkingGames.article(c.app.pack, item))) { _ in
                found[who, default: 0] += 1
                Task {
                    await c.pause(700)
                    if c.finished {
                        withAnimation(.spring()) { ending = true }
                        c.effect(.cheer)
                        await c.pause(3000)
                        c.gameEnded()
                    } else {
                        round += 1
                        deal()
                    }
                }
            }
        }
    }
}

/// A line of instructions on a rounded label, readable over the background.
private struct DescribeLabel: View {
    let text: String
    let size: CGFloat
    var back: Color = .white
    var ink: Color = Theme.ink
    var body: some View {
        Text(text).font(.brand(size, .black)).foregroundColor(ink).multilineTextAlignment(.center).lineLimit(2).minimumScaleFactor(0.7)
            .padding(.horizontal, 18).padding(.vertical, 8)
            .background(RoundedRectangle(cornerRadius: 22, style: .continuous).fill(back).shadow(color: Theme.shadow, radius: 2, y: 1))
    }
}

/// The back of the secret card: purple stripes and a question mark.
private struct SecretBack: View {
    let side: CGFloat
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: side * 0.2, style: .continuous)
        ZStack {
            shape.fill(Theme.grape)
            Canvas { ctx, size in
                let gap = size.width / 6
                var x = -size.height
                while x < size.width {
                    var p = Path()
                    p.move(to: CGPoint(x: x, y: 0))
                    p.addLine(to: CGPoint(x: x + size.height, y: size.height))
                    ctx.stroke(p, with: .color(Color(red: 0x8C / 255, green: 0x72 / 255, blue: 0xE0 / 255)), lineWidth: gap * 0.35)
                    x += gap
                }
            }
            .clipShape(shape)
            shape.stroke(Color.white, lineWidth: side * 0.03)
            Text("?").font(.brand(side * 0.5, .black)).foregroundColor(.white)
        }
        .frame(width: side, height: side)
        .shadow(color: Theme.shadow, radius: 6, y: 3)
    }
}
