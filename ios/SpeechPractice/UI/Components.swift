import SpeechCore
import SwiftUI
import UIKit

/// Colour names used across the screens; values come from the design system in Theme.swift.
enum Palette {
    static let bg = Theme.paper
    static let ink = Theme.ink // contrast > 12:1 on bg (UX-20)
    static let muted = Theme.inkSoft
    static let primary = Theme.brand
    static let accent = Theme.sun
    static let card = Color.white
    static let correct = Color(hex: 0x1E7B34)
    static let help = Color(hex: 0x9A5B00)
    static let notYet = Color(hex: 0x6B4FA0) // purple, not red: nothing in the app says "wrong"
    static let worlds = Theme.worldTint
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255, opacity: alpha)
    }

    init(hexString: String) {
        let v = UInt32(hexString.trimmingCharacters(in: CharacterSet(charactersIn: "#")), radix: 16) ?? 0xCCCCCC
        self.init(hex: v)
    }
}

extension Font {
    /// A system font that grows with the device's text size setting (Dynamic Type). Used in the grown-ups' area;
    /// the child area keeps fixed sizes so game layouts stay predictable.
    static func scaled(_ size: CGFloat, weight: Font.Weight = .regular, design: Font.Design = .default) -> Font {
        let w: BrandWeight = (weight == .bold || weight == .heavy || weight == .black) ? .bold : ((weight == .semibold || weight == .medium) ? .bold : .regular)
        return .custom(w.name, size: size)
    }
}

/// Child-sized button: at least 64 × 64 (UX-02), with a picture or symbol so no reading is needed.
/// `emoji` may be an SF Symbol name ("sf:play.fill"), an illustration ("img:..."), or plain text.
struct BigButton: View {
    let label: String
    let emoji: String
    var color: Color = Theme.sun
    var height: CGFloat = 72
    var enabled = true
    var fill = false
    /// Space either side of the label; smaller in narrow places such as the word panel.
    var pad: CGFloat = 28
    let action: () -> Void

    init(_ label: String, _ emoji: String, color: Color = Theme.sun, height: CGFloat = 72, enabled: Bool = true, fill: Bool = false, pad: CGFloat = 28,
         action: @escaping () -> Void) {
        self.label = label; self.emoji = emoji; self.color = color; self.height = height; self.enabled = enabled; self.fill = fill; self.pad = pad
        self.action = action
    }

    private var dark: Color {
        if color == Theme.sun { return Theme.sunDark }
        if color == Theme.sky { return Theme.skyButtonDark }
        if color == Theme.brand || color == Palette.correct { return Theme.brandButtonDark }
        return color.opacity(0.75)
    }
    private var face: Color { Theme.buttonFace(color == Palette.correct ? Theme.brand : color) }
    private var text: Color { color == Theme.sun ? Theme.ink : .white }

    var body: some View {
        Button(action: action) {
            HStack(spacing: pad < 20 ? 6 : 12) {
                ButtonIcon(ref: emoji, size: height * (pad < 20 ? 0.36 : 0.44), color: text)
                Text(label).font(.brand(height * 0.36, .black)).foregroundColor(text).lineLimit(1).minimumScaleFactor(0.5)
            }
            .padding(.horizontal, pad)
            .frame(minWidth: 64, maxWidth: fill ? .infinity : nil, minHeight: height)
        }
        .buttonStyle(ChunkyButtonStyle(color: face, dark: dark, radius: height * 0.36, enabled: enabled))
        .disabled(!enabled)
        .accessibilityLabel(label)
    }
}

/// The picture on a button: an SF Symbol ("sf:name"), an illustration, or text.
struct ButtonIcon: View {
    let ref: String
    let size: CGFloat
    var color: Color = .white
    var body: some View {
        if ref.hasPrefix("sf:") {
            Image(systemName: String(ref.dropFirst(3))).font(.system(size: size, weight: .heavy)).foregroundColor(color)
        } else if !ref.isEmpty {
            Picture(ref, size: size * 1.2)
        }
    }
}

/// Round icon button for the child area (back, help, hear again).
struct RoundButton: View {
    let symbol: String
    let label: String
    var color: Color = .white
    var tint: Color = Theme.ink
    var size: CGFloat = 64
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: size * 0.4, weight: .heavy)).foregroundColor(tint)
                .frame(width: size, height: size)
                .background(Circle().fill(Theme.buttonFace(color)).shadow(color: Theme.shadow, radius: 5, y: 3))
        }
        .buttonStyle(SquishStyle())
        .accessibilityLabel(label)
    }
}

struct AdultsButton: View {
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Label("Grown-ups", systemImage: "lock.fill").font(.brand(15, .bold)).lineLimit(1).fixedSize().padding(.horizontal, 16).frame(minHeight: 44)
                .background(Capsule().fill(Color.white.opacity(0.92)).shadow(color: Theme.shadow, radius: 4, y: 2))
        }
        .buttonStyle(.plain)
        .foregroundColor(Theme.inkSoft)
    }
}

/// A child's animal friend in a coloured ring, wearing the item they chose (the item is stored as its emoji).
struct AvatarBubble: View {
    let avatar: Avatar
    let size: CGFloat
    var item: String?
    var body: some View {
        let ring = Color(hexString: avatar.color)
        ZStack(alignment: .top) {
            Circle().fill(Color.white)
            Picture(avatar.emoji, size: size * 0.9).clipShape(Circle())
            Circle().stroke(ring, lineWidth: size * 0.07)
        }
        .frame(width: size, height: size)
        .overlay {
            // Worn, not balanced on top: glasses over the eyes, hats on the head, the bow by one ear.
            if let item {
                let spot = AvatarFit.spot(avatarId: avatar.id, item: item)
                let pic = size * 0.9, edge = size * 0.05
                WearableItem(emoji: item, size: pic * spot.width)
                    .rotationEffect(.degrees(spot.tilt))
                    .position(x: edge + pic * spot.x, y: edge + pic * spot.y)
            }
        }
        .shadow(color: Theme.shadow, radius: size * 0.06, y: size * 0.03)
        .accessibilityLabel(avatar.name)
    }
}

/// A hat, bow or crown: drawn from its cut-out picture when there is one.
struct WearableItem: View {
    @EnvironmentObject var app: AppState
    let emoji: String
    let size: CGFloat
    var body: some View {
        if let id = app.pack.avatarItems.first(where: { $0.emoji == emoji })?.id, Media.shared.image(named: "item_" + id) != nil {
            Art(name: "item_" + id).frame(width: size, height: size)
        } else {
            Text(emoji).font(.system(size: size * 0.7))
        }
    }
}

/// RWD-04: the daily goal as a rainbow that fills in; no numbers for the child.
struct RainbowGoal: View {
    let progress: Double
    private let colors = [Color(hex: 0xE53935), Color(hex: 0xFB8C00), Color(hex: 0xFDD835), Color(hex: 0x43A047), Color(hex: 0x1E88E5), Color(hex: 0x8E24AA)]
    var body: some View {
        Canvas { ctx, size in
            let p = min(max(progress, 0), 1)
            let band = size.width / 22
            for (i, c) in colors.enumerated() {
                let r = size.width / 2 - band * (CGFloat(i) + 0.5)
                guard r > 0 else { continue }
                let center = CGPoint(x: size.width / 2, y: size.height)
                var bg = Path()
                bg.addArc(center: center, radius: r, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
                ctx.stroke(bg, with: .color(c.opacity(0.18)), style: StrokeStyle(lineWidth: band * 0.9, lineCap: .round))
                if p > 0 {
                    var fg = Path()
                    fg.addArc(center: center, radius: r, startAngle: .degrees(180), endAngle: .degrees(180 + 180 * p), clockwise: false)
                    ctx.stroke(fg, with: .color(c), style: StrokeStyle(lineWidth: band * 0.9, lineCap: .round))
                }
            }
        }
        .aspectRatio(2, contentMode: .fit)
        .accessibilityLabel(progress >= 1 ? "Rainbow full" : "Rainbow filling up")
    }
}

/// Gentle idle bounce for things to tap; off in calm mode (UX-08).
struct Bounce: ViewModifier {
    let calm: Bool
    @State private var up = false
    func body(content: Content) -> some View {
        content
            .scaleEffect(calm ? 1 : (up ? 1.06 : 1))
            .onAppear {
                guard !calm else { return }
                withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) { up = true }
            }
    }
}

extension View {
    func bounce(_ calm: Bool) -> some View { modifier(Bounce(calm: calm)) }
}

// MARK: - Adult gate (ADL-02, ADL-05)

struct AdultGateView: View {
    @EnvironmentObject var app: AppState
    var forPinRecovery = false
    let onDismiss: () -> Void
    let onPass: () -> Void

    @State private var q: AdultGate.Question?
    @State private var input = ""
    @State private var stage = 0 // 0 question, 1 PIN, 2 recovery code
    @State private var error: String?
    /// "Forgot PIN?" asks the question first, then the recovery code.
    @State private var recovering = false

    var body: some View {
        NavigationStack {
            Form {
                switch stage {
                case 0:
                    Section {
                        Text(q?.text ?? "").font(.title3.weight(.semibold))
                        TextField("Answer", text: $input).keyboardType(.numberPad)
                    } footer: { Text("This keeps the grown-up area for grown-ups.") }
                case 1:
                    Section {
                        SecureField("PIN", text: $input).keyboardType(.numberPad)
                        Button("Forgot PIN?") { recovering = true; stage = 0; input = ""; error = nil; q = app.gate.newQuestion() }
                    } header: { Text("Enter your adult PIN") }
                default:
                    Section {
                        TextField("XXXX-XXXX", text: $input).textInputAutocapitalization(.characters).autocorrectionDisabled()
                    } header: { Text("Recovery code") } footer: { Text("Resetting the PIN never deletes any data.") }
                }
                if let error { Text(error).foregroundColor(Palette.notYet) }
            }
            .navigationTitle("Grown-ups only")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: onDismiss) }
                ToolbarItem(placement: .confirmationAction) { Button("Continue", action: submit).disabled(input.isEmpty) }
            }
        }
        .onAppear {
            q = app.gate.newQuestion()
            // Once a PIN is set it is the only thing asked; the question is kept for first use and for "Forgot PIN?".
            if app.hasPin && !forPinRecovery { stage = 1 }
        }
    }

    private func submit() {
        switch stage {
        case 0:
            guard let q else { return }
            if app.gate.check(q, input) {
                input = ""; error = nil
                if forPinRecovery || recovering { stage = 2 } else { app.unlockAdult(); onPass() }
            } else {
                input = ""
                let wait = app.gate.secondsLocked
                error = wait > 0 ? "Please wait \(wait) seconds." : "That's not right. Here's a new question."
                self.q = app.gate.newQuestion()
            }
        case 1:
            // The PIN shares the three-tries-then-wait rule with the question.
            let right = app.checkPin(input)
            if app.gate.attempt(right) { app.unlockAdult(); onPass() } else {
                input = ""
                let wait = app.gate.secondsLocked
                error = wait > 0 ? "Please wait \(wait) seconds." : "That PIN doesn't match."
            }
        default:
            if app.checkRecovery(input) { app.clearPin(); app.unlockAdult(); onPass() } else { error = "That code doesn't match." }
        }
    }
}

/// Runs an action straight away if the adult area is unlocked, otherwise after the gate.
final class Gated: ObservableObject {
    @Published var pending: (() -> Void)?
    func run(_ app: AppState, _ action: @escaping () -> Void) {
        if app.adultUnlocked { app.adultInput(); action() } else {
            // A child who taps a grown-up button hears what to do instead of meeting a silent keypad.
            app.voice.speak(S.askGrownUp)
            pending = action
        }
    }
}

struct GateSheet: ViewModifier {
    @ObservedObject var gated: Gated
    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(get: { gated.pending != nil }, set: { if !$0 { gated.pending = nil } })) {
            AdultGateView(onDismiss: { gated.pending = nil }, onPass: {
                let a = gated.pending
                gated.pending = nil
                DispatchQueue.main.async { a?() }
            })
        }
    }
}

extension View {
    func gateSheet(_ gated: Gated) -> some View { modifier(GateSheet(gated: gated)) }
}

// MARK: - Adult area building blocks

struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(tr(text)).font(.scaled(20, weight: .bold)).foregroundColor(Palette.ink).padding(.top, 18).padding(.bottom, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct HelpText: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        Text(tr(text)).font(.scaled(14)).foregroundColor(Palette.muted).frame(maxWidth: .infinity, alignment: .leading).padding(.bottom, 4)
    }
}

struct Chip: View {
    let label: String
    let selected: Bool
    let action: () -> Void
    init(_ label: String, _ selected: Bool, action: @escaping () -> Void) { self.label = label; self.selected = selected; self.action = action }
    var body: some View {
        Button(action: action) {
            Text(tr(label)).font(.scaled(16, weight: selected ? .semibold : .regular))
                .padding(.horizontal, 14).frame(minHeight: 40)
                .foregroundColor(selected ? .white : Palette.ink)
                .background(Capsule().fill(selected ? Palette.primary : Color.white))
                .overlay(Capsule().stroke(selected ? Color.clear : Theme.line, lineWidth: 1.5))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

/// Wrapping row of views (chips, sound cards).
struct Flow: Layout {
    var spacing: CGFloat = 8
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 600
        var x: CGFloat = 0, y: CGFloat = 0, rowH: CGFloat = 0, maxX: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x > 0 && x + s.width > width { x = 0; y += rowH + spacing; rowH = 0 }
            x += s.width + spacing
            maxX = max(maxX, x)
            rowH = max(rowH, s.height)
        }
        return CGSize(width: proposal.width ?? maxX, height: y + rowH)
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX, y = bounds.minY, rowH: CGFloat = 0
        for v in subviews {
            let s = v.sizeThatFits(.unspecified)
            if x > bounds.minX && x + s.width > bounds.maxX { x = bounds.minX; y += rowH + spacing; rowH = 0 }
            v.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(s))
            x += s.width + spacing
            rowH = max(rowH, s.height)
        }
    }
}

struct StepperRow: View {
    let label: String
    let value: Int
    let range: ClosedRange<Int>
    let step: Int
    var help: String?
    let onChange: (Int) -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Stepper(value: Binding(get: { value }, set: { onChange(min(max($0, range.lowerBound), range.upperBound)) }), in: range, step: step) {
                HStack { Text(tr(label)); Spacer(); Text("\(value)").font(.scaled(18, weight: .bold)).monospacedDigit() }
            }
            if let help { HelpText(help) }
        }
        .padding(.vertical, 4)
    }
}

struct SwitchRow: View {
    let label: String
    let isOn: Bool
    var help: String?
    let onChange: (Bool) -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Toggle(tr(label), isOn: Binding(get: { isOn }, set: onChange))
            if let help { HelpText(help) }
        }
        .padding(.vertical, 4)
    }
}

struct AdultScaffold<Content: View, Actions: View>: View {
    let title: String
    let onBack: (() -> Void)?
    @ViewBuilder let actions: () -> Actions
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                if let onBack {
                    Button(action: onBack) { Label(tr("Back"), systemImage: "chevron.left").font(.scaled(17, weight: .semibold)) }.frame(minHeight: 48).tint(Theme.brand)
                }
                Text(tr(title)).font(.scaled(22, weight: .bold)).foregroundColor(Palette.ink).lineLimit(1).padding(.leading, 8)
                Spacer()
                actions()
            }
            .padding(.horizontal, 12).padding(.vertical, 8)
            .background(Color.white.shadow(color: Theme.shadow.opacity(0.5), radius: 3, y: 1).ignoresSafeArea(edges: .top))
            ScrollView {
                VStack(alignment: .leading, spacing: 4) { content() }
                    .padding(.horizontal, 16).padding(.bottom, 40).frame(maxWidth: 820, alignment: .leading)
                    .frame(maxWidth: .infinity)
            }
        }
        .background(Palette.bg.ignoresSafeArea())
        .modifier(AdultDirection())
    }
}

extension AdultScaffold where Actions == EmptyView {
    init(title: String, onBack: (() -> Void)?, @ViewBuilder content: @escaping () -> Content) {
        self.init(title: title, onBack: onBack, actions: { EmptyView() }, content: content)
    }
}

struct CardBox<Content: View>: View {
    var onTap: (() -> Void)?
    @ViewBuilder let content: () -> Content
    var body: some View {
        let box = VStack(alignment: .leading, spacing: 4) { content() }
            .padding(14).frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Palette.card).shadow(color: Theme.shadow.opacity(0.6), radius: 6, y: 2))
            .padding(.vertical, 5)
        if let onTap { Button(action: onTap) { box }.buttonStyle(.plain) } else { box }
    }
}

/// Typed confirmation for destructive actions (PRF-07, SET-12).
struct ConfirmTypedView: View {
    let title: String
    let message: String
    let word: String
    let onCancel: () -> Void
    let onConfirm: () -> Void
    @State private var typed = ""
    var body: some View {
        NavigationStack {
            Form {
                Section { Text(tr(message)) }
                Section {
                    TextField(trf("Type {word} to confirm", ("word", word)), text: $typed).autocorrectionDisabled().textInputAutocapitalization(.never)
                }
                Section {
                    Button(tr("Delete"), role: .destructive, action: onConfirm)
                        .disabled(typed.trimmingCharacters(in: .whitespaces).lowercased() != word.lowercased())
                }
            }
            .navigationTitle(tr(title)).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) } }
        }
        .modifier(AdultDirection())
    }
}

/// Gives its content the whole space and tells it whether that space is upright (taller than wide), so a screen can
/// put its panels side by side when the device is sideways and stack them when it is held upright.
struct Upright<Content: View>: View {
    @ViewBuilder let content: (Bool) -> Content
    var body: some View {
        GeometryReader { g in
            content(g.size.height > g.size.width).frame(width: g.size.width, height: g.size.height)
        }
    }
}
