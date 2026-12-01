import SpeechCore
import SwiftUI

// Game modules (GAM-01). Adding a game = adding a view here and a case in GamePlayView; the engine, data and reports don't change.
// Every game: asks for the shared prompt, plays a short reaction (GAM-06), and calls c.gameEnded() after its ending.
// Each game is drawn over the child's current world (meadow, ocean or space) using the cut-out pictures in media/images.

/// For store screenshots only: launched with "-smokeAuto 4", a game plays its first few turns by itself so the picture
/// shows a game in progress. Zero (off) in normal use.
enum AutoPlay {
    static let steps = UserDefaults.standard.integer(forKey: "smokeAuto")
    static func on(_ c: GameHost) -> Bool { steps > 0 && c.stepsDone <= steps && !c.finished }
}

private func sleepMs(_ ms: Int) async { try? await Task.sleep(nanoseconds: UInt64(max(ms, 0)) * 1_000_000) }

/// Space under the pause button and star row.
private let topBar: CGFloat = 78
/// Tablets have far more room, so the fixed sizes in the games grow there rather than sitting small in a big sky.
private let big: CGFloat = UIDevice.current.userInterfaceIdiom == .pad ? 1.7 : 1

/// The child's animal friend as a playing piece.
private struct Token: View {
    let c: GameHost
    let size: CGFloat
    var body: some View { AvatarBubble(avatar: c.avatar, size: size, item: c.item) }
}

/// A dice face drawn with dots.
private struct DieView: View {
    let value: Int // 1...6, 0 = blank
    var size: CGFloat = 84
    private static let dots: [[(CGFloat, CGFloat)]] = [
        [], [(0.5, 0.5)], [(0.28, 0.28), (0.72, 0.72)], [(0.28, 0.28), (0.5, 0.5), (0.72, 0.72)],
        [(0.28, 0.28), (0.72, 0.28), (0.28, 0.72), (0.72, 0.72)],
        [(0.28, 0.28), (0.72, 0.28), (0.5, 0.5), (0.28, 0.72), (0.72, 0.72)],
        [(0.28, 0.25), (0.72, 0.25), (0.28, 0.5), (0.72, 0.5), (0.28, 0.75), (0.72, 0.75)],
    ]
    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.22, style: .continuous).fill(Color.white)
                .shadow(color: Theme.shadow, radius: 6, y: 4)
            ForEach(Array(DieView.dots[max(0, min(value, 6))].enumerated()), id: \.offset) { _, d in
                Circle().fill(Theme.coral).frame(width: size * 0.18, height: size * 0.18)
                    .position(x: d.0 * size, y: d.1 * size)
            }
        }
        .frame(width: size, height: size)
        .accessibilityLabel(value > 0 ? "Dice: \(value)" : "Dice")
    }
}

/// The end-of-game cheer shown over the board.
private struct Finale: View {
    let c: GameHost
    let art: String
    var body: some View {
        ZStack {
            ConfettiBurst(key: 1, calm: c.calm, count: 48)
            HStack(spacing: 8) {
                Pip(pose: .cheer, size: 130, calm: c.calm)
                Art(name: art).frame(width: 150, height: 150)
            }
            .padding(20)
            .panel(radius: 36)
        }
        .transition(.scale.combined(with: .opacity))
    }
}

// MARK: - 1. Ladder Climb

/// A ladder drawn from one square to another: two rails and rungs.
private struct LadderShape: Shape {
    let from: CGPoint, to: CGPoint, width: CGFloat
    func path(in rect: CGRect) -> Path {
        var p = Path()
        let dx = to.x - from.x, dy = to.y - from.y
        let len = max(sqrt(dx * dx + dy * dy), 1)
        let nx = -dy / len * width / 2, ny = dx / len * width / 2
        p.move(to: CGPoint(x: from.x + nx, y: from.y + ny)); p.addLine(to: CGPoint(x: to.x + nx, y: to.y + ny))
        p.move(to: CGPoint(x: from.x - nx, y: from.y - ny)); p.addLine(to: CGPoint(x: to.x - nx, y: to.y - ny))
        let rungs = max(Int(len / (width * 0.9)), 2)
        for i in 1..<rungs {
            let t = CGFloat(i) / CGFloat(rungs)
            let cx = from.x + dx * t, cy = from.y + dy * t
            p.move(to: CGPoint(x: cx + nx, y: cy + ny)); p.addLine(to: CGPoint(x: cx - nx, y: cy - ny))
        }
        return p
    }
}

/// A slide: one gentle curve from the top square down to the bottom one.
private struct SlideShape: Shape {
    let from: CGPoint, to: CGPoint
    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.move(to: from)
        p.addQuadCurve(to: to, control: CGPoint(x: from.x + (to.x - from.x) * 0.15, y: to.y - (to.y - from.y) * 0.1))
        return p
    }
}

struct LadderClimb: View {
    @ObservedObject var c: GameHost
    private enum Phase { case word, roll, rolling, hop, moving, done }
    @State private var plan: LadderPlan?
    @State private var surprises: Set<Int> = []
    @State private var pos = 0
    @State private var turn = 0
    @State private var die = 6
    @State private var hopsLeft = 0
    @State private var phase = Phase.word
    @State private var idle = 0
    @State private var pulse = false
    @State private var confetti = 0
    @State private var celebrate = false

    var body: some View {
        ZStack {
            WorldBackground(world: c.theme, dim: 0.15)
            GeometryReader { g in
                if let plan {
                    // Upright, the board takes the full width: the die sits above it and the start square below.
                    let upright = g.size.height > g.size.width * 1.2
                    let side: CGFloat = upright ? 0 : 96 * big
                    let head: CGFloat = upright ? 92 * big : 0
                    let foot: CGFloat = upright ? 64 * big : 0
                    let cols = LadderPlan.columns(plan.squares)
                    let rows = (plan.squares + cols - 1) / cols
                    let cell = min((g.size.width - side - 16) / CGFloat(cols), (g.size.height - topBar - head - foot - 12) / CGFloat(rows))
                    let ox = side + (g.size.width - side - cell * CGFloat(cols)) / 2
                    let oy = topBar + head + (g.size.height - topBar - head - foot - 8 - cell * CGFloat(rows)) / 2
                    let centre: (Int) -> CGPoint = { sq in
                        if sq <= 0 {
                            return upright ? CGPoint(x: ox + cell / 2, y: oy + cell * CGFloat(rows) + foot / 2 + 4)
                                : CGPoint(x: side / 2 + 4, y: oy + cell * (CGFloat(rows) - 0.5))
                        }
                        let i = sq - 1, r = i / cols, k = i % cols
                        let col = r % 2 == 0 ? k : cols - 1 - k // the path winds up the board
                        return CGPoint(x: ox + (CGFloat(col) + 0.5) * cell, y: oy + (CGFloat(rows - 1 - r) + 0.5) * cell)
                    }
                    ZStack(alignment: .topLeading) {
                        RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Theme.worldDeep[c.theme % 3].opacity(0.5))
                            .frame(width: cell * CGFloat(cols) + 10, height: cell * CGFloat(rows) + 10).offset(x: ox - 5, y: oy - 5)
                        ForEach(1...plan.squares, id: \.self) { sq in
                            let pt = centre(sq)
                            ZStack {
                                RoundedRectangle(cornerRadius: cell * 0.22, style: .continuous)
                                    .fill(sq == plan.squares ? Theme.sun : Color.white.opacity(sq % 2 == 0 ? 0.94 : 0.76))
                                if sq == plan.squares { Star(size: cell * 0.62) }
                                else if surprises.contains(sq) {
                                    Image(systemName: "gift.fill").font(.system(size: cell * 0.4, weight: .bold)).foregroundColor(Theme.grape)
                                }
                            }
                            .frame(width: cell - 4, height: cell - 4)
                            .position(pt)
                        }
                        // Slides and ladders join the two squares they link, so the child can see where they lead.
                        ForEach(plan.slides.keys.sorted(), id: \.self) { a in
                            let shape = SlideShape(from: centre(a), to: centre(plan.slides[a] ?? a))
                            shape.stroke(Theme.coral, style: StrokeStyle(lineWidth: cell * 0.3, lineCap: .round))
                            shape.stroke(Color.white.opacity(0.55), style: StrokeStyle(lineWidth: cell * 0.1, lineCap: .round))
                        }
                        ForEach(plan.ladders.keys.sorted(), id: \.self) { a in
                            LadderShape(from: centre(a), to: centre(plan.ladders[a] ?? a), width: cell * 0.34)
                                .stroke(Color(hex: 0x9A5A1E), style: StrokeStyle(lineWidth: cell * 0.085, lineCap: .round))
                        }
                        Token(c: c, size: cell * 0.92)
                            .scaleEffect(celebrate ? 1.35 : (phase == .hop && pulse && !c.calm ? 1.14 : 1))
                            .position(centre(pos))
                            .shadow(color: Theme.shadow, radius: 4, y: 3)
                        // The whole board is the tap target for hopping, so small fingers don't have to hit the counter exactly.
                        Color.clear.contentShape(Rectangle())
                            .frame(width: g.size.width - side, height: g.size.height - topBar - head).offset(x: side, y: topBar + head)
                            .onTapGesture { hop() }
                            .allowsHitTesting(phase == .hop)
                            .accessibilityLabel("Hop").accessibilityHint("Tap to hop to the next square")
                        Button { roll() } label: {
                            DieView(value: phase == .hop ? hopsLeft : die, size: 78 * big)
                                .scaleEffect(phase == .roll && pulse && !c.calm ? 1.12 : 1)
                                .opacity(phase == .roll || phase == .hop || phase == .rolling ? 1 : 0.55)
                        }
                        .buttonStyle(SquishStyle())
                        .disabled(phase != .roll)
                        .accessibilityHint("Tap to roll")
                        .position(x: upright ? g.size.width / 2 : side / 2 + 4, y: topBar + (upright ? 44 : 50) * big)
                    }
                }
            }
            ConfettiBurst(key: confetti, calm: c.calm, count: 22)
            if celebrate { Finale(c: c, art: "game_ladder") }
        }
        .onAppear {
            if plan == nil {
                var rng = Rng()
                let made = LadderPlan.create(c.steps, rng: &rng)
                plan = made
                // A few surprise squares that sparkle when landed on (never on a ladder, a slide or the last square).
                let taken = Set(made.ladders.keys).union(made.ladders.values).union(made.slides.keys).union(made.slides.values)
                let free = (2..<max(made.squares, 3)).filter { !taken.contains($0) }
                surprises = Set(free.shuffled().prefix(max(2, made.squares / 8)))
            }
            withAnimation(.easeInOut(duration: 0.6).repeatForever(autoreverses: true)) { pulse = true }
        }
        .task(id: turn) {
            guard turn < c.steps, plan != nil else { return }
            phase = .word
            await c.pause(400)
            c.showPrompt(label: "I said it!", emoji: "sf:checkmark") { _ in phase = .roll; idle += 1 }
        }
        .task(id: idle) {
            // If nobody taps for a while the game takes the next step itself, so it can never get stuck.
            guard phase == .roll || phase == .hop else { return }
            try? await Task.sleep(nanoseconds: AutoPlay.on(c) ? 500_000_000 : 7_000_000_000)
            if Task.isCancelled { return }
            if phase == .roll { roll() } else if phase == .hop { hop() }
        }
    }

    private func roll() {
        guard phase == .roll, let plan else { return }
        phase = .rolling
        Task {
            if !c.calm { for _ in 0..<6 { die = Int.random(in: 1...6); c.effect(.tap); await sleepMs(80) } }
            die = plan.rolls[turn] // the dice are quietly steered so the game ends at the top on the last word
            hopsLeft = die
            c.effect(.ding); Haptics.thud()
            phase = .hop
            idle += 1
        }
    }

    private func hop() {
        guard phase == .hop, hopsLeft > 0, let plan else { return }
        hopsLeft -= 1
        withAnimation(.spring(response: 0.25, dampingFraction: 0.55)) { pos = min(pos + 1, plan.squares) }
        c.effect(.step); Haptics.tap()
        if hopsLeft > 0 { idle += 1; return }
        phase = .moving
        Task { await land(plan) }
    }

    private func land(_ plan: LadderPlan) async {
        let landed = plan.path[turn]
        if landed != pos {
            await sleepMs(350)
            c.effect(landed > pos ? .climb : .slide)
            withAnimation(.easeInOut(duration: c.calm ? 0.2 : 0.9)) { pos = landed }
            await sleepMs(c.calm ? 200 : 900)
        } else if surprises.contains(pos) {
            confetti += 1
            c.effect(.sparkle); Haptics.success()
            await c.pause(700)
        }
        if turn == c.steps - 1 {
            phase = .done
            withAnimation(.spring()) { celebrate = true }
            c.effect(.cheer); Haptics.success()
            c.say("You made it to the top!")
            await c.pause(2600)
            c.gameEnded()
        } else {
            turn += 1
        }
    }
}

// MARK: - 2. Balloon Pop

/// A balloon drawn in any colour, with a shine and a string.
private struct BalloonView: View {
    let color: Color
    var body: some View {
        GeometryReader { g in
            let w = g.size.width, h = g.size.height
            ZStack {
                Path { p in p.move(to: CGPoint(x: w * 0.5, y: h * 0.78)); p.addQuadCurve(to: CGPoint(x: w * 0.5, y: h), control: CGPoint(x: w * 0.62, y: h * 0.9)) }
                    .stroke(Color.white.opacity(0.9), lineWidth: 2)
                Path { p in
                    p.move(to: CGPoint(x: w * 0.5, y: h * 0.72)); p.addLine(to: CGPoint(x: w * 0.42, y: h * 0.8)); p.addLine(to: CGPoint(x: w * 0.58, y: h * 0.8)); p.closeSubpath()
                }
                .fill(color)
                Ellipse().fill(RadialGradient(colors: [color.opacity(0.75), color], center: UnitPoint(x: 0.35, y: 0.3), startRadius: 2, endRadius: w * 0.6))
                    .frame(width: w * 0.86, height: h * 0.74).position(x: w * 0.5, y: h * 0.37)
                Ellipse().fill(Color.white.opacity(0.55)).frame(width: w * 0.16, height: h * 0.2)
                    .rotationEffect(.degrees(28)).position(x: w * 0.33, y: h * 0.22)
            }
        }
    }
}

struct BalloonPop: View {
    @ObservedObject var c: GameHost
    private struct Balloon: Identifiable { let id: Int; let color: Color; let phase: Double }
    private let colors = [Theme.coral, Theme.sky, Theme.brand, Theme.sun, Theme.grape, Color(hex: 0xFF8FB1)]
    @State private var wave: [Balloon] = []
    @State private var gone: Set<Int> = []
    @State private var popped = 0
    @State private var confetti = 0
    @State private var ending = false

    private var waveSize: Int { min(15, c.steps) }

    private func makeWave(_ n: Int, base: Int) -> [Balloon] {
        (0..<n).map { Balloon(id: base + $0, color: colors[$0 % colors.count], phase: Double.random(in: 0...6)) }
    }

    var body: some View {
        ZStack {
            WorldBackground(world: c.theme)
            VStack(spacing: 0) {
                ZStack {
                    TimelineView(.animation(minimumInterval: 1 / 30, paused: c.calm)) { tl in
                        let t = tl.date.timeIntervalSinceReferenceDate
                        let rows = stride(from: 0, to: wave.count, by: 5).map { Array(wave[$0..<min($0 + 5, wave.count)]) }
                        VStack(spacing: 4) {
                            ForEach(rows.indices, id: \.self) { ri in
                                HStack {
                                    ForEach(rows[ri]) { b in
                                        let dy = c.calm ? 0 : sin(t * 1.05 + b.phase) * 7
                                        ZStack {
                                            if !gone.contains(b.id) {
                                                Button { pop(b) } label: { BalloonView(color: b.color).frame(width: 64 * big, height: 84 * big).contentShape(Rectangle()) }
                                                    .buttonStyle(SquishStyle()).disabled(c.busy || ending)
                                                    .accessibilityLabel("Balloon").accessibilityHint("Tap to pop it")
                                                    .transition(.scale(scale: 1.5).combined(with: .opacity))
                                            }
                                        }
                                        .frame(width: 68 * big, height: 86 * big).offset(y: dy).frame(maxWidth: .infinity)
                                    }
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                    ConfettiBurst(key: confetti, calm: c.calm, count: 24)
                    if ending { Finale(c: c, art: "game_balloon") }
                }
                .frame(maxHeight: .infinity)
            }
            .padding(.top, topBar)
        }
        .onAppear { if wave.isEmpty { wave = makeWave(waveSize, base: 0) } }
        .task(id: popped + wave.count) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1000)
            if let b = wave.first(where: { !gone.contains($0.id) }), c.prompt == nil { pop(b) }
        }
    }

    private func pop(_ b: Balloon) {
        c.effect(.tap)
        c.showPrompt(label: "Pop!", emoji: "sf:hand.tap.fill") { _ in
            withAnimation(.easeOut(duration: 0.18)) { _ = gone.insert(b.id) }
            c.effect(.pop); Haptics.thud()
            confetti += 1
            popped += 1
            Task {
                if popped >= c.steps {
                    withAnimation(.spring()) { ending = true }
                    c.effect(.cheer); Haptics.success(); await c.pause(2600); c.gameEnded()
                } else if gone.count == wave.count {
                    await c.pause(600)
                    gone = []
                    wave = makeWave(min(waveSize, c.steps - popped), base: 1000 * popped)
                }
            }
        }
    }
}

// MARK: - 3. Feed the Monster

struct FeedTheMonster: View {
    @ObservedObject var c: GameHost
    @State private var fed = 0
    /// The cards on the table. The child chooses which one the monster eats next.
    @State private var hand: [PracticeItem] = []
    @State private var skips: [String: Int] = [:]
    @State private var picked: PracticeItem?
    @State private var flying: String?
    @State private var munch = false
    @State private var dancing = false
    @State private var fly: CGFloat = 0
    @State private var wiggle = false
    @State private var hearts = 0
    @State private var deal = 0

    private var handSize: Int { c.ageBand == .older ? 3 : 2 }

    var body: some View {
        GeometryReader { geo in
            let grow = 0.8 + 0.35 * CGFloat(fed) / CGFloat(max(c.steps, 1))
            let base = min(geo.size.height * 0.6, geo.size.width * 0.42, 250 * big)
            let mouth = CGPoint(x: geo.size.width * 0.26, y: geo.size.height - base * 0.55)
            let cardSide = min((geo.size.height - topBar - 30) / CGFloat(max(hand.count, 2)) - 10, geo.size.width * 0.3, 132 * big)
            let tableX = geo.size.width * 0.74
            ZStack {
                WorldBackground(world: c.theme, dim: 0.1)
                // The monster sits on the left and grows a little with every word.
                Art(name: "sp_monster")
                    .frame(width: base, height: base)
                    .scaleEffect(x: grow * (munch ? 1.08 : 1), y: grow * (munch ? 0.9 : 1), anchor: .bottom)
                    .rotationEffect(.degrees(dancing && !c.calm ? (wiggle ? 7 : -7) : 0), anchor: .bottom)
                    .position(x: geo.size.width * 0.26, y: geo.size.height - base * 0.5 - 20)
                    .accessibilityLabel("Monster")
                ConfettiBurst(key: hearts, calm: c.calm, count: 14)
                    .frame(width: 200, height: 200).position(x: geo.size.width * 0.26, y: geo.size.height * 0.4)
                if !dancing {
                    VStack(spacing: 10) {
                        ForEach(hand, id: \.identity) { item in
                            let chosen = picked?.identity == item.identity
                            Button { pick(item) } label: {
                                PictureCard(ref: item.image, size: cardSide)
                                    .overlay(RoundedRectangle(cornerRadius: cardSide * 0.2, style: .continuous).stroke(Theme.sun, lineWidth: chosen ? 6 : 0))
                            }
                            .buttonStyle(SquishStyle())
                            .disabled(c.busy || picked != nil)
                            .opacity(picked != nil && !chosen ? 0.45 : (flying == item.image && chosen ? 0 : 1))
                            .accessibilityLabel(item.word).accessibilityHint("Tap to choose this one for the monster")
                            .transition(.scale.combined(with: .opacity))
                        }
                    }
                    .position(x: tableX, y: topBar + (geo.size.height - topBar) / 2)
                }
                if let flying {
                    PictureCard(ref: flying, size: cardSide)
                        .scaleEffect(1 - 0.75 * fly)
                        .position(x: tableX + (mouth.x - tableX) * fly, y: geo.size.height * 0.5 + (mouth.y - geo.size.height * 0.5) * fly)
                }
                if dancing { Finale(c: c, art: "game_monster").position(x: geo.size.width * 0.68, y: geo.size.height * 0.52) }
            }
        }
        .task(id: deal) {
            guard fed < c.steps, !c.finished else { return }
            await sleepMs(c.calm ? 0 : 250)
            // A card passed over twice comes back on its own, so every word gets its turn.
            if !c.isGroup, let due = hand.first(where: { (skips[$0.identity] ?? 0) >= 2 }) {
                withAnimation(.spring()) { hand = [due] }
                return
            }
            // When taking turns, each player gets fresh cards from their own sounds.
            var next = c.isGroup ? [] : hand
            var tries = 0
            while next.count < handSize && tries < 8 {
                tries += 1
                guard let item = c.drawForTurn(1).first else { break }
                if !next.contains(where: { $0.identity == item.identity }) { next.append(item) }
            }
            withAnimation(.spring(response: 0.5, dampingFraction: 0.75)) { hand = next }
            if AutoPlay.on(c) { await sleepMs(1200); if let f = hand.first { pick(f) } }
        }
    }

    private func pick(_ item: PracticeItem) {
        guard picked == nil else { return }
        picked = item
        c.effect(.tap)
        c.showPrompt(item, label: "Feed!", emoji: "sf:fork.knife") { _ in
            Task {
                flying = item.image
                fly = 0
                c.effect(.whoosh)
                withAnimation(.easeIn(duration: c.calm ? 0.1 : 0.5)) { fly = 1 }
                await sleepMs(c.calm ? 100 : 500)
                flying = nil
                for other in hand where other.identity != item.identity { skips[other.identity, default: 0] += 1 }
                skips[item.identity] = nil
                hand.removeAll { $0.identity == item.identity }
                picked = nil
                c.effect(.munch); Haptics.thud()
                withAnimation(.spring(response: 0.2, dampingFraction: 0.4)) { munch = true }
                hearts += 1
                await c.pause(600)
                withAnimation(.spring()) { munch = false }
                fed += 1
                if fed >= c.steps || c.finished {
                    withAnimation(.spring()) { dancing = true }
                    withAnimation(.easeInOut(duration: 0.3).repeatForever(autoreverses: true)) { wiggle = true }
                    c.effect(.cheer); Haptics.success(); c.say("Yum yum!"); await c.pause(2600); c.gameEnded()
                } else {
                    deal += 1
                }
            }
        }
    }
}

// MARK: - 4. Treasure Dig

struct TreasureDig: View {
    @ObservedObject var c: GameHost
    @State private var beach = 0
    @State private var found: [Int: String] = [:]
    @State private var digging: Int?
    @State private var bag = 0
    @State private var chest = false
    private let treasures = ["sp_coin", "sp_shell", "sp_gem"]

    var body: some View {
        let beaches = DigLayout.beaches(c.steps)
        let b = min(beach, beaches.count - 1)
        let (rows, cols) = (beaches[b].rows, beaches[b].cols)
        let before = beaches.prefix(b).reduce(0) { $0 + $1.rows * $1.cols }
        let moundsHere = min(c.steps - before, rows * cols)
        GeometryReader { geo in
        // Upright, the chest sits in a strip under the beach.
        let upright = geo.size.height > geo.size.width
        let arrange = upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 12))
        let chestRow = upright ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(spacing: 6))
        ZStack {
            WorldBackground(world: c.theme, dim: 0.15)
            arrange {
                VStack(spacing: 4) {
                    ForEach(0..<rows, id: \.self) { r in
                        HStack(spacing: 4) {
                            ForEach(0..<cols, id: \.self) { k in
                                let idx = r * cols + k
                                let key = b * 100 + idx
                                if idx < moundsHere {
                                    Button { dig(key, moundsHere: moundsHere) } label: {
                                        ZStack {
                                            if let t = found[key] {
                                                Art(name: "sp_hole")
                                                Art(name: t).padding(14).transition(.scale.combined(with: .opacity))
                                            } else {
                                                Art(name: "sp_mound").scaleEffect(digging == key ? 0.86 : 1)
                                            }
                                        }
                                        .frame(maxWidth: 96 * big, maxHeight: 96 * big)
                                        .contentShape(Rectangle())
                                    }
                                    .buttonStyle(SquishStyle())
                                    .disabled(c.busy || found[key] != nil || digging != nil || chest)
                                    .accessibilityLabel(found[key] != nil ? "Treasure found" : "Sand hill, row \(r + 1), column \(k + 1)")
                                    .accessibilityHint("Tap to dig")
                                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                                } else {
                                    Color.clear.frame(maxWidth: .infinity, maxHeight: .infinity)
                                }
                            }
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                chestRow {
                    Art(name: chest ? "sp_chest_open" : "sp_chest").frame(width: upright ? 72 : 110, height: upright ? 72 : 110)
                    // The chest fills as a picture, not a number (GAM-04).
                    HStack(spacing: -10) {
                        ForEach(0..<min(bag * 5 / max(c.steps, 1), 5), id: \.self) { _ in Art(name: "sp_coin").frame(width: 30, height: 30) }
                    }
                    .frame(height: 32)
                }
                .padding(10).frame(width: upright ? 220 : 140).panel()
            }
            .padding(EdgeInsets(top: topBar, leading: 12, bottom: 10, trailing: 12))
            if chest { Finale(c: c, art: "sp_chest_open") }
        }
        .frame(width: geo.size.width, height: geo.size.height)
        .task(id: bag) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1000)
            if let idx = (0..<moundsHere).first(where: { found[b * 100 + $0] == nil }), digging == nil { dig(b * 100 + idx, moundsHere: moundsHere) }
        }
        }
    }

    private func dig(_ key: Int, moundsHere: Int) {
        withAnimation(.spring(response: 0.2, dampingFraction: 0.5)) { digging = key }
        c.effect(.tap)
        Task {
            await c.pause(400)
            c.showPrompt(label: "Dig!", emoji: "sf:hand.tap.fill") { _ in
                withAnimation(.spring(response: 0.35, dampingFraction: 0.6)) { found[key] = treasures.randomElement()! }
                digging = nil
                bag += 1
                c.effect(.coin); Haptics.thud()
                Task {
                    if bag >= c.steps {
                        withAnimation(.spring()) { chest = true }
                        c.effect(.cheer); Haptics.success(); c.say("You found the treasure!"); await c.pause(2600); c.gameEnded()
                    } else if found.keys.filter({ $0 / 100 == beach }).count >= moundsHere {
                        await c.pause(700); beach += 1
                    }
                }
            }
        }
    }
}

// MARK: - 5. Rocket Builder

/// The rocket is drawn from ten parts so the child can choose the colour of each one as they build it.
enum RocketPart {
    static let count = RocketRules.partsPerRocket
    static let palette: [Color] = [Theme.coral, Theme.sky, Theme.sun, Theme.brand, Theme.grape, Color(hex: 0xFF8FB1), Color(hex: 0xF5821F), Color(hex: 0x21B8B0)]

    /// Part `i` in a box `r` (built from the bottom up: engine, fins, body, window, stripe, nose, star).
    static func path(_ i: Int, in r: CGRect) -> Path {
        func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: r.minX + x * r.width, y: r.minY + y * r.height) }
        func box(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> CGRect {
            CGRect(x: r.minX + x0 * r.width, y: r.minY + y0 * r.height, width: (x1 - x0) * r.width, height: (y1 - y0) * r.height)
        }
        var p = Path()
        switch i {
        case 0: // engine
            p.move(to: pt(0.34, 0.84)); p.addLine(to: pt(0.66, 0.84)); p.addLine(to: pt(0.6, 0.93)); p.addLine(to: pt(0.4, 0.93)); p.closeSubpath()
        case 1: // left fin
            p.move(to: pt(0.29, 0.6)); p.addQuadCurve(to: pt(0.05, 0.9), control: pt(0.08, 0.66)); p.addLine(to: pt(0.29, 0.83)); p.closeSubpath()
        case 2: // right fin
            p.move(to: pt(0.71, 0.6)); p.addQuadCurve(to: pt(0.95, 0.9), control: pt(0.92, 0.66)); p.addLine(to: pt(0.71, 0.83)); p.closeSubpath()
        case 3: p.addRect(box(0.28, 0.64, 0.72, 0.84)) // lower body
        case 4: p.addRect(box(0.28, 0.44, 0.72, 0.64)) // middle body
        case 5: // window
            let d = 0.26 * r.width
            p.addEllipse(in: CGRect(x: r.midX - d / 2, y: r.minY + 0.54 * r.height - d / 2, width: d, height: d))
        case 6: p.addRect(box(0.28, 0.24, 0.72, 0.44)) // upper body
        case 7: p.addRect(box(0.28, 0.3, 0.72, 0.36)) // stripe
        case 8: // nose cone
            p.move(to: pt(0.28, 0.24)); p.addQuadCurve(to: pt(0.5, 0.03), control: pt(0.3, 0.1))
            p.addQuadCurve(to: pt(0.72, 0.24), control: pt(0.7, 0.1)); p.closeSubpath()
        default: // star on top
            let d = 0.24 * r.width
            p = StarShape().path(in: CGRect(x: r.midX - d / 2, y: r.minY, width: d, height: d))
        }
        return p
    }
}

/// The rocket so far: chosen parts in their colours, the rest as a faint outline to show what is still to come.
struct RocketView: View {
    let colors: [Int: Color]
    var preview: (part: Int, color: Color)?
    var body: some View {
        GeometryReader { g in
            let r = CGRect(origin: .zero, size: g.size)
            // Draw order keeps the window and stripe on top of the body.
            ForEach([1, 2, 0, 3, 4, 6, 8, 7, 5, 9], id: \.self) { i in
                let path = RocketPart.path(i, in: r)
                if let col = preview?.part == i ? preview?.color : colors[i] {
                    path.fill(col)
                    path.stroke(Color.black.opacity(0.18), lineWidth: 1.5)
                    if i == 5 { RocketPart.path(5, in: r).scale(0.62).fill(Color.white.opacity(0.75)) }
                } else {
                    path.fill(Color.white.opacity(0.16))
                    path.stroke(Color.white.opacity(0.45), style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                }
            }
        }
    }
}

struct RocketBuilder: View {
    @ObservedObject var c: GameHost
    @State private var colors: [Int: Color] = [:]
    @State private var options: [Color] = []
    @State private var countdown: String?
    @State private var lift: CGFloat = 0
    @State private var turn = 0
    @State private var sparkle = 0
    @State private var choosing = 0

    private var built: Int { colors.count }

    var body: some View {
        GeometryReader { geo in
            let h = min(geo.size.height - topBar - 24, 320 * big)
            let w = h * 0.56
            let rocketX = geo.size.width * (options.isEmpty ? 0.5 : 0.34)
            ZStack {
                WorldBackground(world: 2)
                // Launch pad
                Ellipse().fill(Color.white.opacity(0.25)).frame(width: w * 1.5, height: 24)
                    .position(x: rocketX, y: geo.size.height - 14)
                ZStack {
                    if lift > 0 {
                        Ellipse().fill(LinearGradient(colors: [Theme.sun, Theme.coral], startPoint: .top, endPoint: .bottom))
                            .frame(width: w * 0.3, height: h * 0.22).offset(y: h * 0.52)
                    }
                    RocketView(colors: colors)
                    ConfettiBurst(key: sparkle, calm: c.calm, count: 12)
                }
                .frame(width: w, height: h)
                .position(x: rocketX, y: geo.size.height - h * 0.5 - 16 - (geo.size.height + h) * lift)
                .animation(c.calm ? nil : .spring(response: 0.4, dampingFraction: 0.8), value: options.isEmpty)
                if !options.isEmpty {
                    // The child's turn: two big choices for the next part. If they wait, one is picked for them.
                    VStack(spacing: 12) {
                        ForEach(Array(options.enumerated()), id: \.offset) { _, col in
                            Button { choose(col) } label: {
                                RocketView(colors: colors, preview: (built, col))
                                    .frame(width: 62 * big, height: 110 * big)
                                    .padding(.horizontal, 26).padding(.vertical, 8)
                                    .background(RoundedRectangle(cornerRadius: 26, style: .continuous).fill(Color(hex: 0x1B2A3A, alpha: 0.55)))
                                    .overlay(RoundedRectangle(cornerRadius: 26, style: .continuous).stroke(col, lineWidth: 5))
                            }
                            .buttonStyle(SquishStyle())
                            .accessibilityLabel("Rocket part").accessibilityHint("Tap to add this one")
                        }
                    }
                    .position(x: geo.size.width * 0.74, y: topBar + (geo.size.height - topBar) / 2)
                    .transition(.scale.combined(with: .opacity))
                }
                if let countdown {
                    Text(countdown).font(.brand(countdown.count > 1 ? 56 : 110, .black)).foregroundColor(Theme.sun)
                        .shadow(color: .black.opacity(0.4), radius: 6, y: 3)
                        .position(x: geo.size.width * 0.5, y: geo.size.height * 0.45)
                }
            }
        }
        .task(id: turn) {
            guard turn < c.steps else { return }
            c.showPrompt(label: "I said it!", emoji: "sf:checkmark") { _ in
                let pick = RocketPart.palette.shuffled()
                withAnimation(.spring(response: 0.4, dampingFraction: 0.7)) { options = Array(pick.prefix(2)) }
                choosing += 1
            }
        }
        .task(id: choosing) {
            guard !options.isEmpty else { return }
            try? await Task.sleep(nanoseconds: AutoPlay.on(c) ? 800_000_000 : 5_000_000_000)
            if Task.isCancelled { return }
            if let first = options.first { choose(first) }
        }
    }

    private func choose(_ col: Color) {
        guard !options.isEmpty else { return }
        withAnimation(.spring(response: 0.3, dampingFraction: 0.6)) { colors[built] = col; options = [] }
        sparkle += 1
        c.effect(.sparkle); Haptics.thud()
        Task { await afterPart() }
    }

    private func afterPart() async {
        let lastStep = turn == c.steps - 1
        if built == RocketPart.count || lastStep {
            await c.pause(500)
            for (n, line) in [("3", "Three."), ("2", "Two."), ("1", "One.")] { countdown = n; c.say(line); c.effect(.ding); await c.pause(800) }
            countdown = "Blast off!"
            c.say("Blast off!")
            c.effect(.whoosh); Haptics.success()
            withAnimation(.easeIn(duration: c.calm ? 0.2 : 1.6)) { lift = 1 }
            await sleepMs(c.calm ? 200 : 1600)
            c.effect(.cheer)
            countdown = nil
            // A finished rocket is parked on the child's map.
            if built == RocketPart.count {
                c.app.parkRocket(c.profile.id, (0..<RocketPart.count).map { i in colors[i].flatMap { RocketPart.palette.firstIndex(of: $0) } ?? 0 })
            }
            if lastStep { c.gameEnded(); return }
            colors = [:]
            lift = 0
        }
        turn += 1
    }
}

// MARK: - 6. Pairs

struct PairsGame: View {
    @ObservedObject var c: GameHost
    private struct PairCard: Identifiable { let id: Int; let item: PracticeItem }
    @State private var deal = 0
    @State private var cards: [PairCard] = []
    @State private var up: Set<Int> = []
    @State private var matched: Set<Int> = []
    @State private var first: PairCard?
    @State private var pile = 0
    @State private var revealAll = false
    @State private var confetti = 0

    private func dealCards() {
        let items = c.drawBoard(PairsRules.pairsFor(c.ageBand))
        cards = (items + items).enumerated().map { PairCard(id: deal * 100 + $0.offset, item: $0.element) }.shuffled()
        up = []; matched = []; first = nil
    }

    var body: some View {
        GeometryReader { geo in
            // Upright, the cards use the full width and the star pile sits in a strip underneath.
            let upright = geo.size.height > geo.size.width
            let cols = cards.count <= 8 || upright ? 4 : 6
            let rows = max(1, (cards.count + cols - 1) / cols)
            let availW = geo.size.width - (upright ? 0 : 150) - 24 - CGFloat(cols - 1) * 10
            let availH = geo.size.height - topBar - 16 - CGFloat(rows - 1) * 10 - (upright ? 104 : 0)
            let arrange = upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 12))
            let pileRow = upright ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(spacing: 8))
            let side = max(56, min(availW / CGFloat(cols), availH / CGFloat(rows), 150 * big))
            ZStack {
                WorldBackground(world: c.theme, dim: 0.2)
                arrange {
                    LazyVGrid(columns: Array(repeating: GridItem(.fixed(side), spacing: 10), count: cols), spacing: 10) {
                        ForEach(cards) { card in
                            let faceUp = up.contains(card.id) || matched.contains(card.id) || revealAll
                            Button { flip(card) } label: {
                                ZStack {
                                    if faceUp {
                                        PictureCard(ref: card.item.image, size: side).opacity(matched.contains(card.id) && !revealAll ? 0.45 : 1)
                                    } else {
                                        RoundedRectangle(cornerRadius: side * 0.2, style: .continuous).fill(Theme.worldDeep[c.theme % 3])
                                            .overlay(RoundedRectangle(cornerRadius: side * 0.2, style: .continuous).stroke(Color.white, lineWidth: 4).padding(5))
                                            .overlay(Star(size: side * 0.4))
                                            .shadow(color: Theme.shadow, radius: 4, y: 3)
                                    }
                                }
                                .frame(width: side, height: side)
                                .rotation3DEffect(.degrees(faceUp ? 0 : 180), axis: (x: 0, y: 1, z: 0))
                                .animation(c.calm ? nil : .spring(response: 0.35, dampingFraction: 0.75), value: faceUp)
                            }
                            .buttonStyle(SquishStyle())
                            .disabled(faceUp || c.busy || c.finished || up.count >= 2)
                            .accessibilityLabel(matched.contains(card.id) ? "Matched: \(card.item.word)" : (faceUp ? card.item.word : "Face-down card"))
                            .accessibilityHint("Tap to turn over")
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    pileRow {
                        Token(c: c, size: upright ? 56 : 70)
                        // Matched pairs stack up as stars, not a number.
                        LazyVGrid(columns: Array(repeating: GridItem(.fixed(24), spacing: 4), count: upright ? 6 : 3), spacing: 4) {
                            ForEach(0..<min(pile, 12), id: \.self) { _ in Star(size: 22) }
                        }
                    }
                    .padding(10).frame(width: upright ? 260 : 126).panel()
                }
                .padding(EdgeInsets(top: topBar, leading: 12, bottom: 8, trailing: 12))
                ConfettiBurst(key: confetti, calm: c.calm, count: 20)
                if revealAll { Finale(c: c, art: "game_pairs") }
            }
        }
        .onAppear { if cards.isEmpty { dealCards() } }
        .task(id: c.stepsDone + cards.count * 100) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1400)
            if let card = cards.first(where: { !up.contains($0.id) && !matched.contains($0.id) }), c.prompt == nil { flip(card) }
        }
    }

    private func flip(_ card: PairCard) {
        up.insert(card.id)
        c.effect(.flip)
        c.showPrompt(card.item, label: "I said it!", emoji: "sf:checkmark") { _ in
            Task {
                if let f = first {
                    first = nil
                    if f.item.identity == card.item.identity {
                        await c.pause(400); matched.insert(f.id); matched.insert(card.id); pile += 1; confetti += 1
                        c.effect(.match); Haptics.success()
                    } else {
                        await c.pause(900) // both flip back gently
                        c.effect(.flip)
                    }
                    up.remove(f.id); up.remove(card.id)
                } else {
                    first = card
                }
                if c.finished {
                    withAnimation(.spring()) { revealAll = true }
                    c.effect(.cheer); Haptics.success(); await c.pause(2600); c.gameEnded()
                } else if matched.count == cards.count {
                    await c.pause(600); deal += 1; dealCards() // a cleared board deals a new one
                }
            }
        }
    }
}
