import CoreText
import SpeechCore
import SwiftUI
import UIKit

/// The design system: colour, type, shape and motion shared by every screen.
/// Child screens are bright and tactile; the grown-ups' area uses the same ink and brand green on calm neutral surfaces.
enum Theme {
    // Brand
    static let brand = Color(hex: 0x1F9D6B)        // Pip green
    static let brandDark = Color(hex: 0x157A52)
    static let sun = Color(hex: 0xFFB627)          // main call to action on child screens
    static let sunDark = Color(hex: 0xE08E00)
    static let coral = Color(hex: 0xFF6F59)
    static let sky = Color(hex: 0x3D9BE9)
    static let skyDark = Color(hex: 0x2478C2)
    // Button faces a shade deeper than sky and brand, so white writing on them is at least 4.5:1 (UX-20).
    // Plain sky is 3.0:1 and plain brand 3.5:1 with white. Buttons asked for in sky or brand use these automatically.
    static let skyButton = Color(hex: 0x1778C8)
    static let skyButtonDark = Color(hex: 0x125D9C)
    static let brandButton = Color(hex: 0x1A855B)
    static let brandButtonDark = Color(hex: 0x156847)
    /// Coral deep enough for small writing on white or cream (4.5:1). Plain coral is 2.7:1.
    static let coralText = Color(hex: 0xBA5141)
    /// The face to draw for a button asked for in `color`: the deeper sky or green when white writing goes on it.
    static func buttonFace(_ color: Color) -> Color {
        if color == sky { return skyButton }
        if color == brand { return brandButton }
        return color
    }
    static let grape = Color(hex: 0x7A5CD6)
    // Neutrals
    static let ink = Color(hex: 0x1B2A3A)
    static let inkSoft = Color(hex: 0x4D5D6E)
    static let cream = Color(hex: 0xFFF6E6)
    static let paper = Color(hex: 0xF5F7FA)        // grown-ups' background
    static let line = Color(hex: 0xE3E8EE)
    static let shadow = Color(hex: 0x1B2A3A, alpha: 0.14)
    // Worlds: tint, deep tint and background picture
    static let worldTint = [Color(hex: 0x6CC774), Color(hex: 0x4FB8E0), Color(hex: 0x8B7BE8)]
    static let worldDeep = [Color(hex: 0x3F9A4B), Color(hex: 0x2389B8), Color(hex: 0x5A49C2)]
    static let worldArt = ["bg_meadow", "bg_ocean", "bg_space"]

    static func registerFonts() {
        for name in ["Nunito-SemiBold", "Nunito-ExtraBold", "Nunito-Black", "Andika-Regular", "Andika-Bold"] {
            if let url = Bundle.main.url(forResource: name, withExtension: "ttf") {
                CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
            }
        }
    }
}

extension Font {
    enum BrandWeight { case regular, bold, black
        var name: String { switch self { case .regular: return "Nunito-SemiBold"; case .bold: return "Nunito-ExtraBold"; case .black: return "Nunito-Black" } }
    }
    /// The app's rounded display face at a fixed size (child screens keep fixed sizes so game layouts stay predictable).
    static func brand(_ size: CGFloat, _ weight: BrandWeight = .bold) -> Font { .custom(weight.name, fixedSize: size) }
    /// The same face, growing with the device's text size setting (grown-ups' area).
    static func brandScaled(_ size: CGFloat, _ weight: BrandWeight = .regular) -> Font { .custom(weight.name, size: size) }
    /// Words shown to a child use Andika, whose letter shapes match how children are taught to write.
    static func word(_ size: CGFloat, bold: Bool = true) -> Font { .custom(bold ? "Andika-Bold" : "Andika", fixedSize: size) }
}

/// A chunky, pressable button: a coloured face on a darker base that sinks when pressed.
struct ChunkyButtonStyle: ButtonStyle {
    var color: Color = Theme.sun
    var dark: Color = Theme.sunDark
    var radius: CGFloat = 26
    var depth: CGFloat = 6
    var enabled = true
    func makeBody(configuration: Configuration) -> some View {
        let down = configuration.isPressed && enabled
        configuration.label
            .background(RoundedRectangle(cornerRadius: radius, style: .continuous).fill(enabled ? color : Color(hex: 0xC5CCD5)))
            .offset(y: down ? depth : 0)
            .background(RoundedRectangle(cornerRadius: radius, style: .continuous).fill(enabled ? dark : Color(hex: 0xA3ACB8)).offset(y: depth))
            .padding(.bottom, depth)
            .animation(.spring(response: 0.18, dampingFraction: 0.6), value: down)
            .onChange(of: configuration.isPressed) { if $0 { Haptics.tap() } }
    }
}

/// A card or tile that squashes a little when pressed.
struct SquishStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.94 : 1)
            .animation(.spring(response: 0.22, dampingFraction: 0.55), value: configuration.isPressed)
            .onChange(of: configuration.isPressed) { if $0 { Haptics.tap() } }
    }
}

extension View {
    /// White rounded card with a soft shadow.
    func card(radius: CGFloat = 28, fill: Color = .white) -> some View {
        background(RoundedRectangle(cornerRadius: radius, style: .continuous).fill(fill).shadow(color: Theme.shadow, radius: 10, y: 5))
    }

    /// Frosted panel for controls drawn over an illustrated background.
    func panel(radius: CGFloat = 28) -> some View {
        background(RoundedRectangle(cornerRadius: radius, style: .continuous).fill(Color.white.opacity(0.88)).shadow(color: Theme.shadow, radius: 8, y: 4))
    }
}

/// Full-bleed illustrated background for a world, softened so foreground content stays readable.
struct WorldBackground: View {
    let world: Int
    var dim: Double = 0.0
    var body: some View {
        // Drawn as a background of a clear layer so that filling the safe areas never changes the layout of whatever sits on top.
        Color.clear
            .background(
                GeometryReader { geo in
                    ZStack {
                        Theme.worldTint[world % 3]
                        if let img = Media.shared.image(named: Theme.worldArt[world % 3]) {
                            Image(uiImage: img).resizable().scaledToFill().frame(width: geo.size.width, height: geo.size.height).clipped()
                        }
                        if dim > 0 { (world % 3 == 2 ? Color.black : Color.white).opacity(dim) }
                    }
                }
                .ignoresSafeArea()
            )
            .accessibilityHidden(true)
    }
}

/// Pip the parrot, the app's guide. Bobs gently unless calm mode is on.
struct Pip: View {
    enum Pose: String { case wave = "pip_wave", cheer = "pip_cheer", listen = "pip_listen" }
    var pose: Pose = .wave
    var size: CGFloat = 120
    var calm = false
    @State private var up = false
    var body: some View {
        Art(name: pose.rawValue)
            .frame(width: size, height: size)
            .offset(y: calm ? 0 : (up ? -size * 0.04 : size * 0.02))
            .rotationEffect(.degrees(calm ? 0 : (up ? 2 : -2)))
            .onAppear {
                guard !calm else { return }
                withAnimation(.easeInOut(duration: 1.1).repeatForever(autoreverses: true)) { up = true }
            }
            .accessibilityHidden(true)
    }
}

/// A burst of coloured confetti pieces; `key` restarts it. Draws nothing in calm mode.
struct ConfettiBurst: View {
    let key: Int
    var calm = false
    var count = 36
    @State private var t: CGFloat = 0
    private let colors = [Theme.sun, Theme.coral, Theme.sky, Theme.brand, Theme.grape, Color(hex: 0xFF8FB1)]
    var body: some View {
        GeometryReader { geo in
            ZStack {
                if !calm && key > 0 {
                    ForEach(0..<count, id: \.self) { i in
                        let a = Double(i) / Double(count) * 2 * .pi + Double(key)
                        let r = (0.25 + 0.75 * Double((i * 37 + key * 11) % 100) / 100) * Double(min(geo.size.width, geo.size.height)) * 0.6
                        RoundedRectangle(cornerRadius: 2)
                            .fill(colors[i % colors.count])
                            .frame(width: 9, height: 14)
                            .rotationEffect(.degrees(Double(i * 47) + Double(t) * 360))
                            .offset(x: CGFloat(cos(a) * r) * t, y: CGFloat(sin(a) * r) * t + 140 * t * t)
                            .opacity(Double(1 - t * t))
                    }
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .allowsHitTesting(false)
        .onAppear(perform: run)
        .onChange(of: key) { _ in run() }
        .accessibilityHidden(true)
    }
    private func run() {
        guard key > 0, !calm else { return }
        t = 0
        withAnimation(.easeOut(duration: 1.3)) { t = 1 }
    }
}

/// A five-point star (rewards, progress dots).
struct StarShape: Shape {
    func path(in rect: CGRect) -> Path {
        var p = Path()
        let c = CGPoint(x: rect.midX, y: rect.midY), R = min(rect.width, rect.height) / 2, r = R * 0.48
        for i in 0..<10 {
            let a = -CGFloat.pi / 2 + CGFloat(i) * .pi / 5
            let pt = CGPoint(x: c.x + cos(a) * (i % 2 == 0 ? R : r), y: c.y + sin(a) * (i % 2 == 0 ? R : r))
            if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
        }
        p.closeSubpath()
        return p
    }
}

struct Star: View {
    var size: CGFloat = 28
    var filled = true
    var body: some View {
        StarShape()
            .fill(filled ? Theme.sun : Theme.line)
            .overlay(StarShape().stroke(filled ? Theme.sunDark : Color(hex: 0xC5CCD5), style: StrokeStyle(lineWidth: size * 0.08, lineJoin: .round)))
            .frame(width: size, height: size)
    }
}
