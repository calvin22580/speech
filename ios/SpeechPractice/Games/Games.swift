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

func sleepMs(_ ms: Int) async { try? await Task.sleep(nanoseconds: UInt64(max(ms, 0)) * 1_000_000) }

/// Space under the pause button and star row.
private let topBar: CGFloat = 78
/// Tablets have far more room, so the fixed sizes in the games grow there rather than sitting small in a big sky.
private let big: CGFloat = UIDevice.current.userInterfaceIdiom == .pad ? 1.7 : 1

/// The child's animal friend as a playing piece.
struct Token: View {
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

/// Any player's playing piece: a child's animal friend, or a grown-up joining in.
struct PlayerToken: View {
    let player: Player
    let size: CGFloat
    var body: some View {
        if let a = player.avatar { AvatarBubble(avatar: a, size: size, item: player.item) } else {
            Image(systemName: "person.fill").font(.system(size: size * 0.5, weight: .bold)).foregroundColor(.white)
                .frame(width: size, height: size).background(Circle().fill(Theme.inkSoft))
                .overlay(Circle().stroke(Color.white, lineWidth: max(2, size * 0.07)))
                .accessibilityLabel(player.name)
        }
    }
}

/// One player's line in the end-of-game results.
struct ResultRow: Identifiable {
    let id: Int
    let player: Player
    let count: Int
    var bonus = 0
}

/// The end-of-game cheer shown over the board, with the results when the game has some (who won, how many each player found).
struct Finale: View {
    let c: GameHost
    let art: String
    var title: String?
    var rows: [ResultRow] = []
    /// What the numbers count: "star" or the name of a picture.
    var icon = "star"
    var body: some View {
        let compact = title != nil || !rows.isEmpty
        ZStack {
            ConfettiBurst(key: 1, calm: c.calm, count: 48)
            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    Pip(pose: .cheer, size: compact ? 84 : 130, calm: c.calm)
                    Art(name: art).frame(width: compact ? 92 : 150, height: compact ? 92 : 150)
                }
                if let title {
                    Text(title).font(.brand(21, .black)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                        .lineLimit(2).minimumScaleFactor(0.6)
                }
                ForEach(rows) { r in
                    HStack(spacing: 8) {
                        PlayerToken(player: r.player, size: 30)
                        Text(r.player.name).font(.brand(17, .bold)).foregroundColor(Theme.ink).lineLimit(1).minimumScaleFactor(0.6)
                        Spacer(minLength: 8)
                        if icon == "star" { Star(size: 22) } else { Art(name: icon).frame(width: 26, height: 26) }
                        Text("\(r.count)").font(.brand(20, .black)).foregroundColor(Theme.ink)
                        if r.bonus > 0 { Text("+\(r.bonus)").font(.brand(17, .black)).foregroundColor(Theme.grape) }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("\(r.player.name): \(r.count)" + (r.bonus > 0 ? ", bonus \(r.bonus)" : ""))
                }
            }
            .padding(compact ? 16 : 20)
            .frame(maxWidth: compact ? 330 : nil)
            .panel(radius: 36)
            .padding(.horizontal, 10)
        }
        .transition(.scale.combined(with: .opacity))
    }
}

/// A short message that pops up over a game (a present, a bonus).
struct GameNote: View {
    let text: String
    var body: some View {
        Text(text).font(.brand(22, .black)).foregroundColor(.white).multilineTextAlignment(.center)
            .padding(.horizontal, 18).padding(.vertical, 10)
            .background(Capsule().fill(Theme.grape).shadow(color: Theme.shadow, radius: 6, y: 3))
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
    /// One plan for each player, all on the same board.
    @State private var plans: [LadderPlan] = []
    @State private var pos: [Int] = []
    @State private var winner = 0
    @State private var turn = 0
    @State private var die = 6
    @State private var hopsLeft = 0
    @State private var phase = Phase.word
    @State private var idle = 0
    @State private var pulse = false
    @State private var confetti = 0
    @State private var celebrate = false
    @State private var note: String?

    private var count: Int { max(c.players.count, 1) }
    /// Whose counter moves on this turn, and which of their rolls it is.
    private var who: Int { turn % count }
    private var rollIndex: Int { turn / count }
    private func place(_ i: Int) -> Int { i < pos.count ? pos[i] : 0 }

    var body: some View {
        ZStack {
            WorldBackground(world: c.theme, dim: 0.15)
            GeometryReader { g in
                if let plan = plans.first {
                    // Upright, the board takes the full width: the die sits above it and the start square below.
                    let upright = g.size.height > g.size.width * 1.2
                    // With the grown-up's buttons at the side there is less room, so the die strip slims down and the board grows.
                    let tight = !upright && g.size.width < 430
                    let dieSize: CGFloat = (tight ? 62 : 78) * big
                    let side: CGFloat = upright ? 0 : dieSize + 16
                    let head: CGFloat = upright ? 92 * big : 0
                    let foot: CGFloat = upright ? 64 * big : 0
                    let cols = LadderPlan.columns(plan.squares)
                    let rows = (plan.squares + cols - 1) / cols
                    let cell = min((g.size.width - side - 12) / CGFloat(cols), (g.size.height - topBar - head - foot - 12) / CGFloat(rows))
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
                    let diePoint = CGPoint(x: upright ? g.size.width / 2 : side / 2 + 4, y: topBar + (upright ? 44 * big : dieSize / 2 + 8))
                    ZStack(alignment: .topLeading) {
                        RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Theme.worldDeep[c.theme % 3].opacity(0.5))
                            .frame(width: cell * CGFloat(cols) + 10, height: cell * CGFloat(rows) + 10).offset(x: ox - 5, y: oy - 5)
                        squares(plan, cell: cell, centre: centre)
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
                        counters(cell: cell, centre: centre)
                        if phase == .hop { nextSquare(plan, cell: cell, centre: centre) }
                        Button { roll() } label: {
                            DieView(value: phase == .hop ? hopsLeft : die, size: dieSize)
                                .scaleEffect(phase == .roll && pulse && !c.calm ? 1.12 : 1)
                                .opacity(phase == .roll || phase == .hop || phase == .rolling ? 1 : 0.55)
                        }
                        .buttonStyle(SquishStyle())
                        .disabled(phase != .roll)
                        .accessibilityHint("Tap to roll")
                        .position(diePoint)
                        if phase == .roll {
                            // An arrow points at the dice when it is time to roll.
                            Image(systemName: upright ? "arrow.left" : "arrow.up").font(.system(size: 30 * big, weight: .black))
                                .foregroundColor(Theme.sun).shadow(color: .black.opacity(0.35), radius: 3, y: 2)
                                .offset(x: upright ? (pulse ? 0 : 12) : 0, y: upright ? 0 : (pulse ? 0 : 12))
                                .position(x: diePoint.x + (upright ? dieSize / 2 + 30 * big : 0), y: diePoint.y + (upright ? 0 : dieSize / 2 + 26 * big))
                                .accessibilityHidden(true)
                        }
                    }
                }
            }
            ConfettiBurst(key: confetti, calm: c.calm, count: 22)
            if let note { GameNote(text: note) }
            if celebrate {
                Finale(c: c, art: "game_ladder", title: c.isGroup ? "\(c.name(winner)) got to the star first!" : nil)
            }
        }
        .onAppear {
            if plans.isEmpty {
                var rng = Rng()
                // Everyone gets the same number of rolls where they can. One player, picked at random, is steered to the star.
                let turns = (0..<count).map { i in (c.steps - i + count - 1) / count }
                let able = (0..<count).filter { turns[$0] > 0 }
                winner = able.randomElement() ?? 0
                plans = LadderPlan.createShared(turns: turns, winner: winner, rng: &rng)
                pos = Array(repeating: 0, count: count)
            }
            withAnimation(.easeInOut(duration: 0.6).repeatForever(autoreverses: true)) { pulse = true }
        }
        .task(id: turn) {
            guard turn < c.steps, !plans.isEmpty else { return }
            phase = .word
            await c.pause(400)
            c.showPrompt(label: "I said it!", emoji: "sf:checkmark") { _ in phase = .roll; idle += 1 }
        }
        .task(id: idle) {
            // If nobody taps for a while the game takes the next step itself, so it can never get stuck.
            guard phase == .roll || phase == .hop else { return }
            try? await Task.sleep(nanoseconds: AutoPlay.on(c) ? 500_000_000 : 9_000_000_000)
            if Task.isCancelled { return }
            if phase == .roll { roll() } else if phase == .hop { hop() }
        }
    }

    @ViewBuilder private func squares(_ plan: LadderPlan, cell: CGFloat, centre: @escaping (Int) -> CGPoint) -> some View {
        ForEach(1...max(plan.squares, 1), id: \.self) { sq in
            ZStack {
                RoundedRectangle(cornerRadius: cell * 0.22, style: .continuous)
                    .fill(sq == plan.squares ? Theme.sun : Color.white.opacity(sq % 2 == 0 ? 0.94 : 0.76))
                if sq == plan.squares { Star(size: cell * 0.62) }
                else if plan.presents[sq] != nil {
                    Image(systemName: "gift.fill").font(.system(size: cell * 0.42, weight: .bold)).foregroundColor(Theme.grape)
                }
            }
            .frame(width: cell - 4, height: cell - 4)
            .position(centre(sq))
        }
    }

    /// Everyone's counter. The player whose turn it is sits on top and a little bigger.
    @ViewBuilder private func counters(cell: CGFloat, centre: @escaping (Int) -> CGPoint) -> some View {
        let size = cell * (count > 1 ? 0.74 : 0.92)
        ForEach(0..<count, id: \.self) { i in
            let mine = i == who
            let spread = count > 1 ? (CGFloat(i) - CGFloat(count - 1) / 2) * cell * 0.2 : 0
            let pt = centre(place(i))
            Group {
                if count > 1 { PlayerToken(player: c.players[i], size: size) } else { Token(c: c, size: size) }
            }
            .scaleEffect(celebrate && i == winner ? 1.35 : (mine && phase == .hop && pulse && !c.calm ? 1.14 : 1))
            .shadow(color: Theme.shadow, radius: 4, y: 3)
            .position(x: pt.x + spread, y: pt.y - (mine && count > 1 ? cell * 0.08 : 0))
            .zIndex(mine ? 2 : 1)
            .allowsHitTesting(false)
        }
    }

    /// The square to hop to next lights up, and that is the one to tap.
    private func nextSquare(_ plan: LadderPlan, cell: CGFloat, centre: (Int) -> CGPoint) -> some View {
        let next = min(place(who) + 1, plan.squares)
        return Button { hop() } label: {
            ZStack {
                RoundedRectangle(cornerRadius: cell * 0.22, style: .continuous).fill(Theme.sun.opacity(pulse && !c.calm ? 0.6 : 0.3))
                RoundedRectangle(cornerRadius: cell * 0.22, style: .continuous).stroke(Theme.sunDark, lineWidth: 4)
                Image(systemName: "hand.tap.fill").font(.system(size: cell * 0.4, weight: .bold)).foregroundColor(Theme.ink.opacity(0.75))
            }
            .frame(width: cell - 2, height: cell - 2)
            .frame(width: max(cell, 58), height: max(cell, 58))
            .contentShape(Rectangle())
        }
        .buttonStyle(SquishStyle())
        .position(centre(next))
        .zIndex(3)
        .accessibilityLabel("Next square").accessibilityHint("Tap to hop")
    }

    private func roll() {
        guard phase == .roll, who < plans.count else { return }
        let rolls = plans[who].rolls
        phase = .rolling
        Task {
            if !c.calm { for _ in 0..<6 { die = Int.random(in: 1...6); c.effect(.tap); await sleepMs(80) } }
            die = rolls.isEmpty ? 1 : rolls[min(rollIndex, rolls.count - 1)] // the dice are quietly steered so one player ends on the star
            hopsLeft = die
            c.effect(.ding); Haptics.thud()
            phase = .hop
            idle += 1
        }
    }

    private func hop() {
        guard phase == .hop, hopsLeft > 0, who < plans.count, who < pos.count else { return }
        let plan = plans[who]
        hopsLeft -= 1
        withAnimation(.spring(response: 0.25, dampingFraction: 0.55)) { pos[who] = min(pos[who] + 1, plan.squares) }
        c.effect(.step); Haptics.tap()
        if hopsLeft > 0 { idle += 1; return }
        phase = .moving
        Task { await land(plan, who) }
    }

    private func land(_ plan: LadderPlan, _ w: Int) async {
        let landed = plan.path.isEmpty ? pos[w] : plan.path[min(rollIndex, plan.path.count - 1)]
        if landed != pos[w] {
            await sleepMs(350)
            if plan.presents[pos[w]] != nil {
                // A present: a few squares on, or now and then a square or two back.
                let d = landed - pos[w]
                confetti += 1
                c.effect(.sparkle); Haptics.success()
                c.say("A present!")
                withAnimation(.spring()) { note = d > 0 ? "A present! Jump on \(d)!" : "A present! Hop back \(-d)." }
                await c.pause(1100)
            } else {
                c.effect(landed > pos[w] ? .climb : .slide)
            }
            withAnimation(.easeInOut(duration: c.calm ? 0.2 : 0.9)) { pos[w] = landed }
            await sleepMs(c.calm ? 200 : 900)
            withAnimation { note = nil }
        }
        if turn >= c.steps - 1 {
            phase = .done
            withAnimation(.spring()) { celebrate = true }
            c.effect(.cheer); Haptics.success()
            c.say(c.isGroup ? "First to the star!" : "You made it to the top!")
            await c.pause(c.isGroup ? 4200 : 2600)
            c.gameEnded()
        } else {
            if landed >= plan.squares {
                // Someone is on the star while the others still have a roll to take.
                confetti += 1
                c.effect(.cheer); Haptics.success()
                await c.pause(700)
            }
            turn += 1
        }
    }
}

// MARK: - 2. Balloon Pop

/// A balloon drawn in any colour, with a shine and a string. A golden one carries a star.
private struct BalloonView: View {
    let color: Color
    var gold = false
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
                if gold { Star(size: w * 0.36).position(x: w * 0.52, y: h * 0.4) }
            }
        }
    }
}

/// Balloons float up the screen and sway, so the child has to catch one. Each pop drops a prize into the tray, and a golden
/// balloon now and then sets off a shower of stars.
struct BalloonPop: View {
    @ObservedObject var c: GameHost
    private struct Balloon: Identifiable {
        let id: Int; let color: Color; let lane: Double; let speed: Double; let phase: Double; let scale: CGFloat; let gold: Bool
        /// Where it started (a share of the way up) and when.
        let start: Double; let born: Double
    }
    private let colors = [Theme.coral, Theme.sky, Theme.brand, Theme.grape, Color(hex: 0xFF8FB1), Color(hex: 0x21B8B0)]
    private let prizeArt = ["sp_gem", "sp_coin", "sp_shell", "star"]
    @State private var live: [Balloon] = []
    @State private var made = 0
    @State private var popped = 0
    @State private var prizes: [String] = []
    @State private var confetti = 0
    @State private var shower = 0
    @State private var ending = false
    @State private var held: Int?
    /// The balloons hold still while a word is up; the time spent waiting is taken off the clock.
    @State private var pausedAt: Date?
    @State private var lost: TimeInterval = 0

    private func clock(_ d: Date) -> Double { (pausedAt ?? d).timeIntervalSinceReferenceDate - lost }

    private func make(fresh: Bool) -> Balloon {
        let n = made
        made += 1
        let gold = n % 5 == 4
        return Balloon(id: n, color: gold ? Theme.sun : colors[n % colors.count], lane: (Double(n % 5) + 0.5) / 5 + Double.random(in: -0.05...0.05),
                       speed: Double.random(in: 24...40), phase: Double.random(in: 0...6), scale: [0.85, 1, 1.15].randomElement() ?? 1, gold: gold,
                       start: fresh && !c.calm ? 0 : Double.random(in: 0.2...0.8), born: clock(Date()))
    }

    var body: some View {
        ZStack {
            WorldBackground(world: c.theme)
            GeometryReader { g in
                TimelineView(.animation(minimumInterval: 1 / 30, paused: c.calm || pausedAt != nil)) { tl in
                    let t = clock(tl.date)
                    ZStack {
                        ForEach(live) { b in
                            let bh = min(96 * big * b.scale, (g.size.height - topBar) * 0.42)
                            let bw = bh * 0.76
                            let d = Double(g.size.height - topBar + bh)
                            let prog = (max(t - b.born, 0) * b.speed + b.start * d).truncatingRemainder(dividingBy: max(d, 1))
                            let sway = c.calm ? 0 : sin(t * 0.9 + b.phase) * 16
                            let x = min(max(CGFloat(b.lane) * g.size.width + CGFloat(sway), bw / 2), g.size.width - bw / 2)
                            Button { pop(b) } label: { BalloonView(color: b.color, gold: b.gold).frame(width: bw, height: bh).contentShape(Rectangle()) }
                                .buttonStyle(SquishStyle()).disabled(c.busy || ending)
                                .scaleEffect(held == b.id ? 1.2 : 1)
                                .accessibilityLabel(b.gold ? "Golden balloon" : "Balloon").accessibilityHint("Tap to catch it")
                                .position(x: x, y: g.size.height + bh / 2 - CGFloat(prog))
                        }
                    }
                }
                // The prize tray: something drops in with every pop.
                HStack(spacing: -8) {
                    ForEach(Array(prizes.suffix(10).enumerated()), id: \.offset) { _, p in
                        if p == "star" { Star(size: 24) } else { Art(name: p).frame(width: 26, height: 26) }
                    }
                }
                .padding(.horizontal, 14).frame(minWidth: 60, minHeight: 40)
                .panel(radius: 20)
                .position(x: g.size.width / 2, y: g.size.height - 30)
                .opacity(prizes.isEmpty ? 0 : 1)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
            ConfettiBurst(key: confetti, calm: c.calm, count: 24)
            ConfettiBurst(key: shower, calm: c.calm, count: 60)
            if ending { Finale(c: c, art: "game_balloon") }
        }
        .onAppear { if live.isEmpty { live = (0..<min(7, c.steps)).map { _ in make(fresh: false) } } }
        .task(id: popped + live.count) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1000)
            if let b = live.first, c.prompt == nil { pop(b) }
        }
    }

    private func pop(_ b: Balloon) {
        guard held == nil else { return }
        held = b.id
        pausedAt = Date()
        c.effect(.tap)
        c.showPrompt(label: "Pop!", emoji: "sf:hand.tap.fill") { _ in
            withAnimation(.easeOut(duration: 0.18)) { live.removeAll { $0.id == b.id } }
            if let p = pausedAt { lost += Date().timeIntervalSince(p) }
            pausedAt = nil
            held = nil
            c.effect(.pop); Haptics.thud()
            confetti += 1
            popped += 1
            withAnimation(.spring()) {
                if b.gold { prizes += ["star", "star", "star"] } else { prizes.append(prizeArt.randomElement() ?? "star") }
            }
            if b.gold { shower += 1; c.effect(.sparkle); c.say("Wow!") }
            Task {
                if popped >= c.steps || c.finished {
                    withAnimation(.spring()) { ending = true }
                    c.effect(.cheer); Haptics.success(); await c.pause(2600); c.gameEnded()
                } else if made < c.steps {
                    live.append(make(fresh: true))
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
    /// True while the monster's mouth is shut on a bite.
    @State private var chew = false
    @State private var crumbs = 0
    @State private var tickled = false

    private var handSize: Int { c.ageBand == .older ? 3 : 2 }

    var body: some View {
        GeometryReader { geo in
            let grow = 0.8 + 0.35 * CGFloat(fed) / CGFloat(max(c.steps, 1))
            let base = min(geo.size.height * 0.6, geo.size.width * 0.42, 250 * big)
            // The mouth is just above the middle of the monster's picture, and moves up as the monster grows.
            let mouth = CGPoint(x: geo.size.width * 0.26, y: geo.size.height - 20 - base * grow * 0.47)
            // Waiting for its food, the monster leans towards the card the child chose.
            let hungry = picked != nil && !dancing
            let cardSide = min((geo.size.height - topBar - 30) / CGFloat(max(hand.count, 2)) - 10, geo.size.width * 0.3, 132 * big)
            let tableX = geo.size.width * 0.74
            ZStack {
                WorldBackground(world: c.theme, dim: 0.1)
                // The monster sits on the left and grows a little with every word.
                Art(name: "sp_monster")
                    .frame(width: base, height: base)
                    .scaleEffect(x: grow * (munch ? 1.08 : 1), y: grow * (munch ? 0.9 : 1), anchor: .bottom)
                    .rotationEffect(.degrees(dancing && !c.calm ? (wiggle ? 7 : -7) : (tickled ? -8 : (hungry ? 6 : 0))), anchor: .bottom)
                    .position(x: geo.size.width * 0.26, y: geo.size.height - base * 0.5 - 20)
                    .animation(.spring(response: 0.3, dampingFraction: 0.45), value: tickled)
                    .animation(.spring(response: 0.4, dampingFraction: 0.6), value: hungry)
                    .onTapGesture { tickle() }
                    .accessibilityLabel("Monster").accessibilityHint("Tap to tickle")
                if chew {
                    // Mouth shut: a patch of fur over the open mouth, with a smile line, so the monster is seen to chew.
                    ZStack {
                        Ellipse().fill(Color(hex: 0x8FB862)).frame(width: base * grow * 0.4, height: base * grow * 0.25)
                        Capsule().fill(Color(hex: 0x4E7A3A)).frame(width: base * grow * 0.24, height: max(4, base * grow * 0.025))
                    }
                    .position(mouth)
                    .allowsHitTesting(false)
                }
                ConfettiBurst(key: crumbs, calm: c.calm, count: 7)
                    .frame(width: 110, height: 110).position(x: mouth.x, y: mouth.y + base * 0.05).allowsHitTesting(false)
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
                    // The food shrinks right down as it reaches the mouth, so it goes in.
                    PictureCard(ref: flying, size: cardSide)
                        .scaleEffect(1 - 0.86 * fly)
                        .rotationEffect(.degrees(-40 * Double(fly)))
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

    /// Tapping the monster tickles it: it wobbles and giggles.
    private func tickle() {
        guard !tickled, !dancing, !c.busy else { return }
        c.effect(.pop); Haptics.thud()
        tickled = true
        hearts += 1
        Task { await sleepMs(350); tickled = false }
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
                withAnimation(.easeIn(duration: c.calm ? 0.1 : 0.6)) { fly = 1 }
                await sleepMs(c.calm ? 100 : 600)
                flying = nil
                for other in hand where other.identity != item.identity { skips[other.identity, default: 0] += 1 }
                skips[item.identity] = nil
                hand.removeAll { $0.identity == item.identity }
                picked = nil
                c.effect(.munch)
                // Chomp, chomp, chomp: the mouth shuts and opens three times and crumbs fly out.
                for _ in 0..<(c.calm ? 1 : 3) {
                    Haptics.thud()
                    crumbs += 1
                    withAnimation(.easeOut(duration: 0.1)) { chew = true; munch = true }
                    await sleepMs(170)
                    withAnimation(.easeOut(duration: 0.1)) { chew = false; munch = false }
                    await sleepMs(150)
                }
                hearts += 1
                await c.pause(350)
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
    /// Diamonds found and lines of three made, for each player.
    @State private var gems: [Int: Int] = [:]
    @State private var lines: [Int: Int] = [:]
    @State private var note: String?
    @State private var sparkle = 0
    /// Points for three diamonds in a line.
    private let lineBonus = 3

    /// How rich this beach is: between three and six diamonds in every ten finds, different each game, so scores vary.
    @State private var gemOdds = Int.random(in: 3...6)

    private func treasure() -> String {
        let r = Int.random(in: 0..<10)
        return r < gemOdds ? "sp_gem" : (r < gemOdds + 2 ? "sp_coin" : "sp_shell")
    }

    /// How many new lines of three diamonds (across, down or slanting) the diamond at `idx` has just finished.
    private func newLines(_ idx: Int, rows: Int, cols: Int, beach b: Int) -> Int {
        func gem(_ r: Int, _ k: Int) -> Bool { r >= 0 && r < rows && k >= 0 && k < cols && found[b * 100 + r * cols + k] == "sp_gem" }
        let r = idx / cols, k = idx % cols
        var n = 0
        for (dr, dk) in [(0, 1), (1, 0), (1, 1), (1, -1)] {
            for s in -2...0 where (0..<3).allSatisfy({ gem(r + (s + $0) * dr, k + (s + $0) * dk) }) { n += 1 }
        }
        return n
    }

    private var rows: [ResultRow] {
        c.players.enumerated().map { i, p in ResultRow(id: i, player: p, count: gems[i] ?? 0, bonus: (lines[i] ?? 0) * lineBonus) }
    }

    private var resultTitle: String {
        if !c.isGroup {
            let n = rows.first?.count ?? 0
            return n == 1 ? "You found 1 diamond!" : "You found \(n) diamonds!"
        }
        let best = rows.map { $0.count + $0.bonus }.max() ?? 0
        let top = rows.filter { $0.count + $0.bonus == best }
        return top.count == 1 ? "\(top[0].player.name) found the most!" : "It's a draw!"
    }

    var body: some View {
        let beaches = DigLayout.beaches(c.steps)
        let b = min(beach, beaches.count - 1)
        let (rows, cols) = (beaches[b].rows, beaches[b].cols)
        let before = beaches.prefix(b).reduce(0) { $0 + $1.rows * $1.cols }
        let moundsHere = min(c.steps - before, rows * cols)
        GeometryReader { geo in
        // Upright, the chest sits in a strip under the beach.
        let upright = geo.size.height > geo.size.width
        let stack = upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 12))
        let chestRow = upright ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(spacing: 6))
        ZStack {
            WorldBackground(world: c.theme, dim: 0.15)
            stack {
                VStack(spacing: 4) {
                    ForEach(0..<rows, id: \.self) { r in
                        HStack(spacing: 4) {
                            ForEach(0..<cols, id: \.self) { k in
                                let idx = r * cols + k
                                let key = b * 100 + idx
                                if idx < moundsHere {
                                    Button { dig(key, idx: idx, rows: rows, cols: cols, moundsHere: moundsHere) } label: {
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
                    Art(name: chest ? "sp_chest_open" : "sp_chest").frame(width: upright ? 64 : 92, height: upright ? 64 : 92)
                    // Diamonds found so far, for each player.
                    VStack(alignment: .leading, spacing: 4) {
                        ForEach(Array(c.players.enumerated()), id: \.offset) { i, p in
                            HStack(spacing: 5) {
                                if c.isGroup { PlayerToken(player: p, size: 24) }
                                Art(name: "sp_gem").frame(width: 24, height: 24)
                                Text("\(gems[i] ?? 0)").font(.brand(18, .black)).foregroundColor(Theme.ink)
                                if (lines[i] ?? 0) > 0 { Text("+\((lines[i] ?? 0) * lineBonus)").font(.brand(15, .black)).foregroundColor(Theme.grape) }
                            }
                            .accessibilityElement(children: .ignore).accessibilityLabel("\(p.name): \(gems[i] ?? 0) diamonds")
                        }
                    }
                }
                .padding(10).frame(width: upright ? 230 : 136).panel()
            }
            .padding(EdgeInsets(top: topBar, leading: 12, bottom: 10, trailing: 12))
            ConfettiBurst(key: sparkle, calm: c.calm, count: 26)
            if let note { GameNote(text: note) }
            if chest { Finale(c: c, art: "sp_chest_open", title: resultTitle, rows: self.rows, icon: "sp_gem") }
        }
        .frame(width: geo.size.width, height: geo.size.height)
        .task(id: bag) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1000)
            if let idx = (0..<moundsHere).first(where: { found[b * 100 + $0] == nil }), digging == nil {
                dig(b * 100 + idx, idx: idx, rows: rows, cols: cols, moundsHere: moundsHere)
            }
        }
        }
    }

    private func dig(_ key: Int, idx: Int, rows: Int, cols: Int, moundsHere: Int) {
        withAnimation(.spring(response: 0.2, dampingFraction: 0.5)) { digging = key }
        c.effect(.tap)
        Task {
            await c.pause(400)
            c.showPrompt(label: "Dig!", emoji: "sf:hand.tap.fill") { _ in
                let t = treasure()
                let who = c.stepPlayer
                withAnimation(.spring(response: 0.35, dampingFraction: 0.6)) { found[key] = t }
                digging = nil
                bag += 1
                c.effect(.coin); Haptics.thud()
                var bonus = 0
                if t == "sp_gem" {
                    gems[who, default: 0] += 1
                    bonus = newLines(idx, rows: rows, cols: cols, beach: key / 100)
                    if bonus > 0 { lines[who, default: 0] += bonus }
                }
                Task {
                    if bonus > 0 {
                        sparkle += 1
                        c.effect(.sparkle); Haptics.success()
                        c.say("Three in a line!")
                        withAnimation(.spring()) { note = "Three diamonds in a line! Bonus!" }
                        await c.pause(1400)
                        withAnimation { note = nil }
                    }
                    if bag >= c.steps || c.finished {
                        withAnimation(.spring()) { chest = true }
                        c.effect(.cheer); Haptics.success(); c.say("You found the treasure!"); await c.pause(4200); c.gameEnded()
                    } else if found.keys.filter({ $0 / 100 == beach }).count >= moundsHere {
                        await c.pause(700); beach += 1
                    }
                }
            }
        }
    }
}

// MARK: - 5. Rocket Builder

/// The rocket is drawn from ten parts so the child can choose the colour of each one as they build it. Each new rocket in a
/// game has a different shape (style 0, 1 or 2).
enum RocketPart {
    static let count = RocketRules.partsPerRocket
    static let palette: [Color] = [Theme.coral, Theme.sky, Theme.sun, Theme.brand, Theme.grape, Color(hex: 0xFF8FB1), Color(hex: 0xF5821F), Color(hex: 0x21B8B0)]

    /// Part `i` in a box `r` (built from the bottom up: engine, fins, body, window, stripe, nose, star).
    static func path(_ i: Int, in r: CGRect, style: Int = 0) -> Path {
        let st = ((style % 3) + 3) % 3
        // Half the width of the body: classic, slim or chunky.
        let bw: CGFloat = [0.22, 0.17, 0.26][st]
        let l = 0.5 - bw, rt = 0.5 + bw
        func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: r.minX + x * r.width, y: r.minY + y * r.height) }
        func box(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> CGRect {
            CGRect(x: r.minX + x0 * r.width, y: r.minY + y0 * r.height, width: (x1 - x0) * r.width, height: (y1 - y0) * r.height)
        }
        /// A fin on the left (`m` = 1) or mirrored to the right (`m` = -1).
        func fin(_ m: CGFloat) -> Path {
            func f(_ x: CGFloat, _ y: CGFloat) -> CGPoint { pt(0.5 + m * (x - 0.5), y) }
            var p = Path()
            switch st {
            case 1: // swept back
                p.move(to: f(l, 0.5)); p.addLine(to: f(0.1, 0.93)); p.addLine(to: f(l, 0.8))
            case 2: // square and sturdy
                p.move(to: f(l, 0.62)); p.addLine(to: f(0.04, 0.7)); p.addLine(to: f(0.04, 0.9)); p.addLine(to: f(l, 0.84))
            default:
                p.move(to: f(l + 0.01, 0.6)); p.addQuadCurve(to: f(0.05, 0.9), control: f(0.08, 0.66)); p.addLine(to: f(l + 0.01, 0.83))
            }
            p.closeSubpath()
            return p
        }
        var p = Path()
        switch i {
        case 0: // engine
            p.move(to: pt(l + 0.06, 0.84)); p.addLine(to: pt(rt - 0.06, 0.84)); p.addLine(to: pt(rt - 0.12, 0.93)); p.addLine(to: pt(l + 0.12, 0.93)); p.closeSubpath()
        case 1: p = fin(1)
        case 2: p = fin(-1)
        case 3: p.addRect(box(l, 0.64, rt, 0.84)) // lower body
        case 4: p.addRect(box(l, 0.44, rt, 0.64)) // middle body
        case 5: // window
            let d = [0.26, 0.2, 0.3][st] * r.width
            p.addEllipse(in: CGRect(x: r.midX - d / 2, y: r.minY + 0.54 * r.height - d / 2, width: d, height: d))
        case 6: p.addRect(box(l, 0.24, rt, 0.44)) // upper body
        case 7: p.addRect(box(l, 0.3, rt, 0.36)) // stripe
        case 8: // nose cone: rounded, pointed or a dome
            p.move(to: pt(l, 0.24))
            switch st {
            case 1: p.addLine(to: pt(0.5, 0.02)); p.addLine(to: pt(rt, 0.24))
            case 2: p.addQuadCurve(to: pt(0.5, 0.09), control: pt(l, 0.09)); p.addQuadCurve(to: pt(rt, 0.24), control: pt(rt, 0.09))
            default: p.addQuadCurve(to: pt(0.5, 0.03), control: pt(l + 0.02, 0.1)); p.addQuadCurve(to: pt(rt, 0.24), control: pt(rt - 0.02, 0.1))
            }
            p.closeSubpath()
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
    var style = 0
    var body: some View {
        GeometryReader { g in
            let r = CGRect(origin: .zero, size: g.size)
            // Draw order keeps the window and stripe on top of the body.
            ForEach([1, 2, 0, 3, 4, 6, 8, 7, 5, 9], id: \.self) { i in
                let path = RocketPart.path(i, in: r, style: style)
                if let col = preview?.part == i ? preview?.color : colors[i] {
                    path.fill(col)
                    path.stroke(Color.black.opacity(0.18), lineWidth: 1.5)
                    if i == 5 { RocketPart.path(5, in: r, style: style).scale(0.62).fill(Color.white.opacity(0.75)) }
                } else {
                    path.fill(Color.white.opacity(0.16))
                    path.stroke(Color.white.opacity(0.45), style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                }
            }
        }
    }
}

/// The places a rocket flies to, one after another.
enum Planet {
    static let all: [(name: String, color: Color, ring: Bool)] = [
        ("the Moon", Color(hex: 0xD9DEE8), false), ("the red planet", Color(hex: 0xE2603F), false),
        ("the ringed planet", Color(hex: 0xF2C14E), true), ("the ice planet", Color(hex: 0x7FD3F7), false),
        ("the green planet", Color(hex: 0x6CCB5F), false),
    ]
    static func at(_ i: Int) -> (name: String, color: Color, ring: Bool) { all[((i % all.count) + all.count) % all.count] }
}

struct PlanetView: View {
    let index: Int
    var body: some View {
        let p = Planet.at(index)
        GeometryReader { g in
            let d = min(g.size.width, g.size.height) * (p.ring ? 0.72 : 0.96)
            ZStack {
                Circle().fill(RadialGradient(colors: [p.color.opacity(0.75), p.color], center: UnitPoint(x: 0.32, y: 0.28), startRadius: 1, endRadius: d * 0.7))
                    .frame(width: d, height: d)
                // Craters and patches
                Circle().fill(Color.black.opacity(0.12)).frame(width: d * 0.24, height: d * 0.24).offset(x: -d * 0.16, y: d * 0.1)
                Circle().fill(Color.black.opacity(0.1)).frame(width: d * 0.15, height: d * 0.15).offset(x: d * 0.2, y: -d * 0.14)
                Circle().fill(Color.black.opacity(0.1)).frame(width: d * 0.1, height: d * 0.1).offset(x: d * 0.12, y: d * 0.24)
                if p.ring {
                    Ellipse().stroke(Color.white.opacity(0.85), lineWidth: d * 0.07).frame(width: d * 1.36, height: d * 0.34).rotationEffect(.degrees(-16))
                }
            }
            .frame(width: g.size.width, height: g.size.height)
        }
        .accessibilityLabel(p.name)
    }
}

/// Build a rocket and fly it to a planet. Land, and the next rocket (a new shape each time) is built there to fly on to the next one.
struct RocketBuilder: View {
    @ObservedObject var c: GameHost
    @State private var colors: [Int: Color] = [:]
    @State private var options: [Color] = []
    @State private var countdown: String?
    @State private var lift: CGFloat = 0
    @State private var turn = 0
    @State private var sparkle = 0
    @State private var choosing = 0
    /// Which rocket of this game is being built: it sets the shape, where it stands and where it is going.
    @State private var rocket = 0
    @State private var landed: Int?
    @State private var orbit = false

    private var built: Int { colors.count }

    var body: some View {
        GeometryReader { geo in
            let h = min(geo.size.height - topBar - 24, 320 * big)
            let w = h * 0.56
            let rocketX = geo.size.width * (options.isEmpty ? 0.5 : 0.34)
            let goal = Planet.at(rocket)
            ZStack {
                WorldBackground(world: 2)
                // Where the rocket is heading, up in the sky.
                VStack(spacing: 2) {
                    PlanetView(index: rocket).frame(width: 64 * big, height: 64 * big)
                    Text("Fly to\n\(goal.name)").font(.brand(13 * big, .bold)).foregroundColor(.white).multilineTextAlignment(.center)
                        .shadow(color: .black.opacity(0.5), radius: 2, y: 1)
                }
                .position(x: min(geo.size.width * 0.13, 70 * big) + 8, y: topBar + 54 * big)
                .accessibilityElement(children: .ignore).accessibilityLabel("Flying to \(goal.name)")
                // The ground: a launch pad at home, then the planet the last rocket landed on.
                if rocket == 0 {
                    Ellipse().fill(Color.white.opacity(0.25)).frame(width: w * 1.5, height: 24).position(x: rocketX, y: geo.size.height - 14)
                } else {
                    Ellipse().fill(Planet.at(rocket - 1).color).frame(width: geo.size.width * 1.5, height: 110)
                        .position(x: geo.size.width / 2, y: geo.size.height + 22)
                }
                ZStack {
                    if lift > 0 {
                        Ellipse().fill(LinearGradient(colors: [Theme.sun, Theme.coral], startPoint: .top, endPoint: .bottom))
                            .frame(width: w * 0.3, height: h * 0.22).offset(y: h * 0.52)
                    }
                    RocketView(colors: colors, style: rocket)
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
                                RocketView(colors: colors, preview: (built, col), style: rocket)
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
                if let landed { arrival(landed, last: c.finished || turn >= c.steps - 1) }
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

    /// The rocket has landed: the planet, where it is, and what happens next.
    private func arrival(_ planet: Int, last: Bool) -> some View {
        VStack(spacing: 8) {
            if last && !c.calm {
                // At the end of the game the finished rocket flies round and round its new planet.
                ZStack {
                    PlanetView(index: planet).frame(width: 120, height: 120)
                    RocketView(colors: colors, style: rocket).frame(width: 30, height: 52)
                        .rotationEffect(.degrees(90)).offset(y: -86)
                        .rotationEffect(.degrees(orbit ? 360 : 0))
                        .animation(.linear(duration: 3.2).repeatForever(autoreverses: false), value: orbit)
                }
                .frame(width: 232, height: 232)
                .onAppear { orbit = true }
            } else {
                ZStack(alignment: .top) {
                    PlanetView(index: planet).frame(width: 130, height: 130)
                    RocketView(colors: colors, style: rocket).frame(width: 34, height: 60).offset(y: -22)
                }
                .padding(.top, 22)
            }
            Text("You landed on \(Planet.at(planet).name)!").font(.brand(22, .black)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
            if !last {
                Text("Now build a new rocket to fly to \(Planet.at(planet + 1).name).").font(.brand(17, .bold)).foregroundColor(Theme.inkSoft)
                    .multilineTextAlignment(.center)
            }
        }
        .padding(18).frame(maxWidth: 330)
        .panel(radius: 32)
        .padding(.horizontal, 10)
        .transition(.scale.combined(with: .opacity))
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
            // Touch down on the planet, and say what comes next.
            withAnimation(.spring()) { landed = rocket }
            // The whole line is heard before anything else happens.
            await c.sayAndWait(lastStep ? "You landed on a new planet!" : "You landed! Now build a new rocket to fly even further.")
            await c.pause(lastStep ? 4200 : 900)
            if lastStep { c.gameEnded(); return }
            withAnimation { landed = nil }
            colors = [:]
            lift = 0
            rocket += 1
        }
        turn += 1
    }
}

// MARK: - 6. Pairs

/// Pairs starts by asking how many cards to play with: easy (8), medium (16) or hard (20).
struct PairsGame: View {
    @ObservedObject var c: GameHost
    @State private var pairs: Int?
    static let levels: [(name: String, pairs: Int, color: Color, dark: Color)] = [
        ("Easy", 4, Theme.brandButton, Theme.brandButtonDark), ("Medium", 8, Theme.sun, Theme.sunDark), ("Hard", 10, Theme.coral, Color(hex: 0xD94F3B)),
    ]

    var body: some View {
        if let pairs { PairsBoard(c: c, pairs: pairs) } else {
            ZStack {
                WorldBackground(world: c.theme, dim: 0.2)
                VStack(spacing: 10) {
                    Text("How many cards?").font(.brand(24, .black)).foregroundColor(Theme.ink)
                    ForEach(PairsGame.levels, id: \.name) { level in
                        Button { c.effect(.tap); withAnimation { pairs = level.pairs } } label: {
                            HStack {
                                Text(level.name).font(.brand(22, .black))
                                Spacer()
                                Text("\(level.pairs * 2) cards").font(.brand(17, .bold))
                            }
                            // White only on the green; dark writing on yellow and coral keeps it readable (UX-20).
                            .foregroundColor(level.name == "Easy" ? Color.white : Theme.ink)
                            .padding(.horizontal, 22).frame(maxWidth: .infinity, minHeight: 64)
                        }
                        .buttonStyle(ChunkyButtonStyle(color: level.color, dark: level.dark, radius: 22, depth: 5))
                    }
                }
                .padding(20).frame(maxWidth: 320).panel(radius: 32).padding(.top, topBar * 0.5)
            }
            .onAppear {
                if AutoPlay.on(c) { pairs = 8 } else { c.say("How many cards? Choose easy, medium or hard.") }
            }
        }
    }
}

/// Each player turns over two cards, then the turn passes on. The game runs until every pair has been found.
struct PairsBoard: View {
    @ObservedObject var c: GameHost
    let pairs: Int
    private struct PairCard: Identifiable { let id: Int; let item: PracticeItem }
    @State private var cards: [PairCard] = []
    @State private var up: Set<Int> = []
    @State private var matched: Set<Int> = []
    @State private var first: PairCard?
    /// Pairs found by each player.
    @State private var piles: [Int: Int] = [:]
    @State private var revealAll = false
    @State private var confetti = 0

    private func dealCards() {
        var deck: [PracticeItem] = []
        if c.listening != nil {
            // Listening: a pair is two cards with the same sound, such as two different pictures that both start with "k".
            var bySound: [String: [PracticeItem]] = [:]
            for it in c.drawBoard(pairs * 8) where it.isSoundCard || !(bySound[it.soundId] ?? []).contains(where: { $0.identity == it.identity }) {
                bySound[it.soundId, default: []].append(it)
            }
            var found = true
            while deck.count < pairs * 2 && found {
                found = false
                for sound in bySound.keys.sorted() where deck.count < pairs * 2 && (bySound[sound]?.count ?? 0) >= 2 {
                    deck += bySound[sound]!.prefix(2)
                    bySound[sound]!.removeFirst(2)
                    found = true
                }
            }
        }
        if deck.isEmpty {
            let items = c.drawBoard(pairs)
            deck = items + items
        }
        cards = deck.enumerated().map { PairCard(id: $0.offset, item: $0.element) }.shuffled()
        up = []; matched = []; first = nil
        c.goal = 999 // the game runs until the board is empty: the star row shows the count of words said
    }

    /// The number of columns that gives the biggest cards in this space.
    private func layout(_ size: CGSize, upright: Bool, panel: Bool) -> (cols: Int, side: CGFloat) {
        var best = (cols: 4, side: CGFloat(0))
        for cols in 3...7 {
            let rows = max(1, (cards.count + cols - 1) / cols)
            let w = size.width - (panel && !upright ? 150 : 0) - 24 - CGFloat(cols - 1) * 8
            let h = size.height - topBar - 16 - CGFloat(rows - 1) * 8 - (panel && upright ? 104 : 0)
            let side = min(w / CGFloat(cols), h / CGFloat(rows), 150 * big)
            if side > best.side { best = (cols, side) }
        }
        return best
    }

    private var rows: [ResultRow] { c.players.enumerated().map { i, p in ResultRow(id: i, player: p, count: piles[i] ?? 0) } }
    private var resultTitle: String? {
        guard c.isGroup else { return nil }
        let best = rows.map(\.count).max() ?? 0
        let top = rows.filter { $0.count == best }
        return top.count == 1 ? "\(top[0].player.name) found the most pairs!" : "It's a draw!"
    }

    var body: some View {
        GeometryReader { geo in
            // Upright, the cards use the full width and the star pile sits in a strip underneath.
            let upright = geo.size.height > geo.size.width
            let roomy = layout(geo.size, upright: upright, panel: true)
            // With lots of cards on a small screen the pile makes way, so the cards stay big enough to tap.
            let showPile = roomy.side >= 64
            let fit = showPile ? roomy : layout(geo.size, upright: upright, panel: false)
            let side = max(44, fit.side)
            let arrange = upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 12))
            ZStack {
                WorldBackground(world: c.theme, dim: 0.2)
                arrange {
                    LazyVGrid(columns: Array(repeating: GridItem(.fixed(side), spacing: 8), count: fit.cols), spacing: 8) {
                        ForEach(cards) { card in cardView(card, side: side) }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    if showPile { pile(upright: upright) }
                }
                .padding(EdgeInsets(top: topBar, leading: 12, bottom: 8, trailing: 12))
                ConfettiBurst(key: confetti, calm: c.calm, count: 20)
                if revealAll { Finale(c: c, art: "game_pairs", title: resultTitle, rows: c.isGroup ? rows : []) }
            }
        }
        .onAppear { if cards.isEmpty { dealCards() } }
        .task(id: c.stepsDone + cards.count * 100) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1400)
            if let card = cards.first(where: { !up.contains($0.id) && !matched.contains($0.id) }), c.prompt == nil { flip(card) }
        }
    }

    private func cardView(_ card: PairCard, side: CGFloat) -> some View {
        let faceUp = up.contains(card.id) || matched.contains(card.id) || revealAll
        return Button { flip(card) } label: {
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

    /// Pairs found so far, as stars: one row for each player.
    private func pile(upright: Bool) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(c.players.enumerated()), id: \.offset) { i, p in
                HStack(spacing: 4) {
                    if c.isGroup { PlayerToken(player: p, size: 30) } else { Token(c: c, size: upright ? 48 : 56) }
                    LazyVGrid(columns: Array(repeating: GridItem(.fixed(16), spacing: 2), count: upright ? 8 : (c.isGroup ? 4 : 3)), spacing: 2) {
                        ForEach(0..<min(piles[i] ?? 0, 12), id: \.self) { _ in Star(size: 15) }
                    }
                }
                .accessibilityElement(children: .ignore).accessibilityLabel("\(p.name): \(piles[i] ?? 0) pairs")
            }
        }
        .padding(10).frame(width: upright ? 260 : 126).panel()
    }

    private func flip(_ card: PairCard) {
        up.insert(card.id)
        c.effect(.flip)
        c.showPrompt(card.item, label: "I said it!", emoji: "sf:checkmark") { _ in
            let who = c.stepPlayer
            Task {
                if let f = first {
                    first = nil
                    if c.listening != nil ? f.item.soundId == card.item.soundId : f.item.identity == card.item.identity {
                        await c.pause(400); matched.insert(f.id); matched.insert(card.id); confetti += 1
                        piles[who, default: 0] += 1
                        c.effect(.match); Haptics.success()
                    } else {
                        await c.pause(900) // both flip back gently
                        c.effect(.flip)
                    }
                    up.remove(f.id); up.remove(card.id)
                } else {
                    first = card
                }
                if matched.count == cards.count && !cards.isEmpty {
                    // The board is empty: that is the end of the game.
                    c.finishNow()
                    withAnimation(.spring()) { revealAll = true }
                    c.effect(.cheer); Haptics.success(); await c.pause(c.isGroup ? 4200 : 2600); c.gameEnded()
                }
            }
        }
    }
}
