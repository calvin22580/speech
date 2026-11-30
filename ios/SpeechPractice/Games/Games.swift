import SpeechCore
import SwiftUI

// Game modules (GAM-01). Adding a game = adding a view here and a case in GamePlayView; the engine, data and reports don't change.
// Every game: asks for the shared prompt, plays a short reaction (GAM-06), and calls c.gameEnded() after its ending.
// Each game is drawn over the child's current world (meadow, ocean or space) using the cut-out pictures in media/images.

private func sleepMs(_ ms: Int) async { try? await Task.sleep(nanoseconds: UInt64(max(ms, 0)) * 1_000_000) }

/// Space under the pause button and star row.
private let topBar: CGFloat = 78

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

struct LadderClimb: View {
    @ObservedObject var c: GameHost
    @State private var plan: LadderPlan?
    @State private var pos = 0
    @State private var turn = 0
    @State private var die = 0
    @State private var celebrate = false

    var body: some View {
        ZStack {
            WorldBackground(world: c.theme, dim: 0.15)
            HStack(spacing: 12) {
                if let plan {
                    let cols = 10
                    let rows = (plan.squares + cols - 1) / cols
                    VStack(spacing: 4) {
                        ForEach((0..<rows).reversed(), id: \.self) { r in
                            HStack(spacing: 4) {
                                ForEach(0..<cols, id: \.self) { k0 in
                                    let k = r % 2 == 0 ? k0 : cols - 1 - k0 // winding path
                                    let sq = r * cols + k + 1
                                    GeometryReader { g in
                                        let s = min(g.size.width, g.size.height)
                                        ZStack {
                                            if sq <= plan.squares {
                                                RoundedRectangle(cornerRadius: s * 0.22, style: .continuous)
                                                    .fill(sq == plan.squares ? Theme.sun : Color.white.opacity((sq + r) % 2 == 0 ? 0.92 : 0.72))
                                                if sq == plan.squares { Star(size: s * 0.6) }
                                                else if plan.ladders[sq] != nil { Art(name: "sp_ladder").padding(s * 0.08) }
                                                else if plan.slides[sq] != nil { Art(name: "sp_slide").padding(s * 0.08) }
                                                if sq == pos { Token(c: c, size: s * 0.9).scaleEffect(celebrate ? 1.3 : 1).zIndex(2) }
                                            }
                                        }
                                        .frame(width: g.size.width, height: g.size.height)
                                    }
                                }
                            }
                        }
                    }
                    .padding(8)
                    .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Theme.worldDeep[c.theme % 3].opacity(0.55)))
                }
                VStack(spacing: 14) {
                    if pos == 0 { Token(c: c, size: 64) }
                    DieView(value: die)
                }
                .frame(width: 120)
            }
            .padding(EdgeInsets(top: topBar, leading: 12, bottom: 10, trailing: 12))
            if celebrate { Finale(c: c, art: "game_ladder") }
        }
        .onAppear { if plan == nil { var rng = Rng(); plan = LadderPlan.create(c.steps, rng: &rng) } }
        .task(id: turn) {
            guard turn < c.steps, plan != nil else { return }
            await c.pause(400)
            c.showPrompt(label: "Roll!", emoji: "sf:dice.fill") { _ in Task { await move() } }
        }
    }

    private func move() async {
        guard let plan else { return }
        let roll = plan.rolls[turn]
        if !c.calm { for _ in 0..<6 { die = Int.random(in: 1...6); await sleepMs(80) } }
        die = roll
        c.effect(.tap)
        let target = pos + roll
        while pos < target { pos += 1; c.effect(.step); await sleepMs(c.calm ? 40 : 170) }
        let landed = plan.path[turn]
        if landed != pos {
            await sleepMs(250)
            c.effect(landed > pos ? .climb : .slide)
            withAnimation(.spring(response: 0.5, dampingFraction: 0.7)) { pos = landed }
        }
        if turn == c.steps - 1 {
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
    @State private var strip: [String] = []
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
                                                Button { pop(b) } label: { BalloonView(color: b.color).frame(width: 64, height: 84).contentShape(Rectangle()) }
                                                    .buttonStyle(SquishStyle()).disabled(c.busy || ending)
                                                    .accessibilityLabel("Balloon").accessibilityHint("Tap to pop it")
                                                    .transition(.scale(scale: 1.5).combined(with: .opacity))
                                            }
                                        }
                                        .frame(width: 68, height: 86).offset(y: dy).frame(maxWidth: .infinity)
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
                // What has been popped so far, as pictures (no numbers).
                HStack(spacing: 6) {
                    ForEach(Array(strip.suffix(12).enumerated()), id: \.offset) { _, s in PictureCard(ref: s, size: 46) }
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 12).frame(height: 60).frame(maxWidth: .infinity)
                .background(Color.white.opacity(0.55))
            }
            .padding(.top, topBar)
        }
        .onAppear { if wave.isEmpty { wave = makeWave(waveSize, base: 0) } }
    }

    private func pop(_ b: Balloon) {
        c.effect(.tap)
        c.showPrompt(label: "Pop!", emoji: "sf:hand.tap.fill") { item in
            withAnimation(.easeOut(duration: 0.18)) { _ = gone.insert(b.id) }
            c.effect(.pop); Haptics.thud()
            strip.append(item.image)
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
    @State private var card: String?
    @State private var munch = false
    @State private var dancing = false
    @State private var arrive: CGFloat = 1
    @State private var fly: CGFloat = 0
    @State private var wiggle = false
    @State private var hearts = 0

    var body: some View {
        GeometryReader { geo in
            let grow = 0.8 + 0.35 * CGFloat(fed) / CGFloat(max(c.steps, 1))
            let base = min(geo.size.height * 0.62, 260)
            ZStack {
                WorldBackground(world: c.theme, dim: 0.1)
                // The monster sits on the left and grows a little with every word.
                Art(name: "sp_monster")
                    .frame(width: base, height: base)
                    .scaleEffect(x: grow * (munch ? 1.08 : 1), y: grow * (munch ? 0.9 : 1), anchor: .bottom)
                    .rotationEffect(.degrees(dancing && !c.calm ? (wiggle ? 7 : -7) : 0), anchor: .bottom)
                    .position(x: geo.size.width * 0.27, y: geo.size.height - base * 0.5 - 24)
                    .accessibilityLabel("Monster")
                ConfettiBurst(key: hearts, calm: c.calm, count: 14)
                    .frame(width: 200, height: 200).position(x: geo.size.width * 0.27, y: geo.size.height * 0.4)
                if let card {
                    let startX = geo.size.width * 0.72 + geo.size.width * 0.4 * arrive
                    let endX = geo.size.width * 0.27
                    let y0 = geo.size.height * 0.56, y1 = geo.size.height - base * 0.55
                    Group {
                        if card.isEmpty {
                            RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Theme.grape)
                                .overlay(Star(size: 54)).frame(width: 120, height: 120).shadow(color: Theme.shadow, radius: 6, y: 4)
                        } else {
                            PictureCard(ref: card, size: 120)
                        }
                    }
                    .scaleEffect(1 - 0.75 * fly)
                    .position(x: startX + (endX - startX) * fly, y: y0 + (y1 - y0) * fly)
                }
                if dancing { Finale(c: c, art: "game_monster").position(x: geo.size.width * 0.68, y: geo.size.height * 0.52) }
            }
        }
        .task(id: fed) {
            guard fed < c.steps else { return }
            fly = 0
            card = ""
            arrive = 1
            if c.calm { arrive = 0 } else { withAnimation(.spring(response: 0.6, dampingFraction: 0.75)) { arrive = 0 } }
            await sleepMs(c.calm ? 0 : 700)
            c.showPrompt(label: "Feed!", emoji: "sf:fork.knife") { item in
                Task {
                    card = item.image
                    c.effect(.whoosh)
                    withAnimation(.easeIn(duration: c.calm ? 0.1 : 0.5)) { fly = 1 }
                    await sleepMs(c.calm ? 100 : 500)
                    card = nil
                    c.effect(.munch); Haptics.thud()
                    withAnimation(.spring(response: 0.2, dampingFraction: 0.4)) { munch = true }
                    hearts += 1
                    await c.pause(600)
                    withAnimation(.spring()) { munch = false }
                    if fed + 1 >= c.steps {
                        withAnimation(.spring()) { dancing = true }
                        withAnimation(.easeInOut(duration: 0.3).repeatForever(autoreverses: true)) { wiggle = true }
                        c.effect(.cheer); Haptics.success(); c.say("Yum yum!"); await c.pause(2600); c.gameEnded()
                    } else {
                        fed += 1
                    }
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
        ZStack {
            WorldBackground(world: c.theme, dim: 0.15)
            HStack(spacing: 12) {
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
                                        .frame(maxWidth: 96, maxHeight: 96)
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
                VStack(spacing: 6) {
                    Art(name: chest ? "sp_chest_open" : "sp_chest").frame(width: 110, height: 110)
                    // The chest fills as a picture, not a number (GAM-04).
                    HStack(spacing: -10) {
                        ForEach(0..<min(bag * 5 / max(c.steps, 1), 5), id: \.self) { _ in Art(name: "sp_coin").frame(width: 30, height: 30) }
                    }
                    .frame(height: 32)
                }
                .padding(10).frame(width: 140).panel()
            }
            .padding(EdgeInsets(top: topBar, leading: 12, bottom: 10, trailing: 12))
            if chest { Finale(c: c, art: "sp_chest_open") }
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

struct RocketBuilder: View {
    @ObservedObject var c: GameHost
    @State private var built = 0
    @State private var countdown: String?
    @State private var lift: CGFloat = 0
    @State private var turn = 0
    @State private var sparkle = 0

    var body: some View {
        GeometryReader { geo in
            let h = min(geo.size.height - topBar - 20, 330)
            let parts = CGFloat(RocketRules.partsPerRocket)
            ZStack {
                WorldBackground(world: 2)
                // Launch pad
                Ellipse().fill(Color.white.opacity(0.25)).frame(width: h * 0.9, height: 26)
                    .position(x: geo.size.width * 0.5, y: geo.size.height - 16)
                // The rocket appears from the bottom up, one slice for every word; the faint outline shows the goal.
                ZStack {
                    Art(name: "sp_rocket").opacity(0.22)
                    Art(name: "sp_rocket")
                        .mask(alignment: .bottom) { Rectangle().frame(height: h * CGFloat(built) / parts) }
                    ConfettiBurst(key: sparkle, calm: c.calm, count: 12)
                }
                .frame(width: h, height: h)
                .position(x: geo.size.width * 0.5, y: geo.size.height - h * 0.5 - 18 - (geo.size.height + h) * lift)
                // Build meter: one light per part.
                VStack(spacing: 5) {
                    ForEach((0..<RocketRules.partsPerRocket).reversed(), id: \.self) { i in
                        Capsule().fill(i < built ? Theme.sun : Color.white.opacity(0.3)).frame(width: 34, height: 12)
                    }
                }
                .padding(10).background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color.black.opacity(0.3)))
                .position(x: geo.size.width - 50, y: geo.size.height * 0.56)
                .accessibilityHidden(true)
                Token(c: c, size: 76).position(x: 64, y: geo.size.height - 60)
                if let countdown {
                    Text(countdown).font(.brand(countdown.count > 1 ? 64 : 110, .black)).foregroundColor(Theme.sun)
                        .shadow(color: .black.opacity(0.4), radius: 6, y: 3)
                        .position(x: geo.size.width * 0.5, y: geo.size.height * 0.45)
                }
            }
        }
        .task(id: turn) {
            guard turn < c.steps else { return }
            c.showPrompt(label: "Build!", emoji: "sf:wrench.and.screwdriver.fill") { _ in Task { await add() } }
        }
    }

    private func add() async {
        withAnimation(.spring(response: 0.3, dampingFraction: 0.6)) { built += 1 }
        sparkle += 1
        c.effect(.sparkle); Haptics.thud()
        let lastStep = turn == c.steps - 1
        if built == RocketRules.partsPerRocket || lastStep {
            await c.pause(500)
            for (n, line) in [("3", "Three."), ("2", "Two."), ("1", "One.")] { countdown = n; c.say(line); c.effect(.ding); await c.pause(800) }
            countdown = "Blast off!"
            c.say("Blast off!")
            c.effect(.whoosh); Haptics.success()
            withAnimation(.easeIn(duration: c.calm ? 0.2 : 1.6)) { lift = 1 }
            await sleepMs(c.calm ? 200 : 1600)
            c.effect(.cheer)
            countdown = nil
            if lastStep { c.gameEnded(); return }
            built = 0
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
            let cols = cards.count <= 8 ? 4 : 6
            let rows = max(1, (cards.count + cols - 1) / cols)
            let availW = geo.size.width - 150 - 24 - CGFloat(cols - 1) * 10
            let availH = geo.size.height - topBar - 16 - CGFloat(rows - 1) * 10
            let side = max(56, min(availW / CGFloat(cols), availH / CGFloat(rows), 150))
            ZStack {
                WorldBackground(world: c.theme, dim: 0.2)
                HStack(spacing: 12) {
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
                    VStack(spacing: 8) {
                        Token(c: c, size: 70)
                        // Matched pairs stack up as stars, not a number.
                        LazyVGrid(columns: Array(repeating: GridItem(.fixed(24), spacing: 4), count: 3), spacing: 4) {
                            ForEach(0..<min(pile, 12), id: \.self) { _ in Star(size: 22) }
                        }
                    }
                    .padding(10).frame(width: 126).panel()
                }
                .padding(EdgeInsets(top: topBar, leading: 12, bottom: 8, trailing: 12))
                ConfettiBurst(key: confetti, calm: c.calm, count: 20)
                if revealAll { Finale(c: c, art: "game_pairs") }
            }
        }
        .onAppear { if cards.isEmpty { dealCards() } }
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
