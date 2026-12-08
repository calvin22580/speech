import SpeechCore
import SwiftUI
import UIKit

final class AppDelegate: NSObject, UIApplicationDelegate {
    static var orientations: UIInterfaceOrientationMask = .allButUpsideDown

    func application(_ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        AppDelegate.orientations
    }
}

@main
struct SpeechPracticeApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var delegate
    @StateObject private var app = AppState()
    @StateObject private var store = Store()
    @Environment(\.scenePhase) private var scenePhase

    init() {
        Theme.registerFonts()
        KeyboardLowering.shared.start()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .environmentObject(store)
                .onAppear {
                    store.start(app)
                    Reminder.reschedule(app)
                }
                .preferredColorScheme(.light)
                .tint(Theme.brand)
        }
        .onChange(of: scenePhase) { phase in
            if phase == .background {
                app.checkAdultLock(background: true)
                app.voice.stop()
                // Today's practice reminder is left out once the practice has happened (Update Brief 4, 2.11).
                Reminder.reschedule(app)
            }
        }
    }
}

struct RootView: View {
    @EnvironmentObject var app: AppState
    private let lockTimer = Timer.publish(every: 15, on: .main, in: .common).autoconnect()

    var body: some View {
        content
            // Calm mode's softer colours on that child's screens (Update Brief 4, 2.9).
            .saturation(app.softColours(app.screen) ? CalmMode.saturation : 1)
            .id(app.screen) // fresh state per screen, like a navigation push
            // Picking another language for the grown-ups' screens redraws the screen in it (Update Brief 4, 3.4).
            .id(app.adultLanguage)
            .simultaneousGesture(TapGesture().onEnded { app.adultInput() })
            .onReceive(lockTimer) { _ in app.checkAdultLock() }
            .statusBarHidden(app.screen.child) // the clock is unreadable over the dark worlds, and a child does not need it
            .onAppear { applyOrientation(app.screen.child) }
            .onChange(of: app.screen.child) { applyOrientation($0) }
    }

    @ViewBuilder private var content: some View {
        switch app.screen {
        case .welcome: WelcomeScreen()
        case .whoIsPlaying: WhoIsPlayingScreen()
        case .hub(let p): HubScreen(profileId: p)
        case .play(let p, let g, let scored): GameScreen(profileId: p, gameId: g, scored: scored)
        case .reward(let p, let r): RewardScreen(profileId: p, result: r)
        case .stickers(let p): StickerBookScreen(profileId: p)
        case .garden(let p): GardenScreen(profileId: p)
        case .adultHome: AdultHomeScreen()
        case .profileDetail(let p): ProfileDetailScreen(profileId: p)
        case .targetEditor(let p, let t): TargetEditorScreen(profileId: p, targetId: t)
        case .progress(let p): ProgressScreen(profileId: p)
        case .bulkAdd: BulkAddScreen()
        case .groupOverview: GroupOverviewScreen()
        case .impactReport: ImpactReportScreen()
        case .profileExport(let p): ProfileExportScreen(profileId: p)
        case .profileImport: ProfileImportScreen()
        case .deviceSettings: DeviceSettingsScreen()
        case .about: AboutScreen()
        case .customWords(let p): CustomWordsScreen(profileId: p)
        case .checkWords(let p, let t): NewWordsCheckScreen(profileId: p, targetId: t)
        case .setupCodeCreate: SetupCodeCreateScreen()
        case .setupCodeShow: SetupCodeShowScreen()
        case .setupCodeScan(let p): SetupCodeScanScreen(profileId: p)
        case .coachingCards: CoachingCardsScreen()
        case .sessionPlanner: SessionPlannerScreen()
        case .away(let p): AwayScreen(profileId: p)
        case .weeklySummary(let p, let day): WeeklySummaryScreen(profileId: p, toDay: day)
        case .certificates(let p): CertificatesScreen(profileId: p)
        case .certificate(let p, let c): CertificateScreen(profileId: p, certId: c)
        case .usage(let w): UsageScreen(weekStart: w)
        case .feedback: FeedbackScreen()
        case .gettingStarted(let p, let answer): GettingStartedScreen(profileId: p, initialAnswer: answer)
        }
    }

    /// Every screen works upright or sideways.
    private func applyOrientation(_ child: Bool) {
        // Every screen turns with the device (testers asked for upright play). The smoke test can pin any screen sideways.
        let pinned = UserDefaults.standard.bool(forKey: "smokeLandscape")
        AppDelegate.orientations = pinned ? .landscape : (UIDevice.current.userInterfaceIdiom == .pad ? .all : .allButUpsideDown)
        guard let scene = UIApplication.shared.connectedScenes.first(where: { $0 is UIWindowScene }) as? UIWindowScene else { return }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: AppDelegate.orientations)) { _ in }
        scene.windows.first?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
    }
}

/// A way to put the keyboard away, everywhere in the app: a "Done" button sits just above it, and a tap anywhere outside a
/// text box lowers it too.
final class KeyboardLowering: NSObject, UIGestureRecognizerDelegate {
    static let shared = KeyboardLowering()
    private var button: UIButton?
    private weak var tapped: UIWindow?

    func start() {
        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(shown(_:)), name: UIResponder.keyboardWillShowNotification, object: nil)
        nc.addObserver(self, selector: #selector(hidden), name: UIResponder.keyboardWillHideNotification, object: nil)
    }

    private var window: UIWindow? {
        let all = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
        return all.first(where: \.isKeyWindow) ?? all.first
    }

    @objc private func shown(_ note: Notification) {
        guard let w = window, let end = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue else { return }
        if tapped !== w {
            let tap = UITapGestureRecognizer(target: self, action: #selector(lower))
            tap.cancelsTouchesInView = false
            tap.delegate = self
            w.addGestureRecognizer(tap)
            tapped = w
        }
        let frame = w.convert(end, from: nil)
        // Nothing to lower when a hardware keyboard is in use and only a thin bar shows.
        guard frame.minY < w.bounds.height - 60 else { button?.removeFromSuperview(); return }
        let b = button ?? makeButton()
        button = b
        b.frame = CGRect(x: w.bounds.width - 118 - max(w.safeAreaInsets.right, 10), y: frame.minY - 50, width: 118, height: 42)
        w.addSubview(b)
        w.bringSubviewToFront(b)
    }

    @objc private func hidden() { button?.removeFromSuperview() }

    @objc private func lower() { window?.endEditing(true) }

    private func makeButton() -> UIButton {
        var config = UIButton.Configuration.filled()
        config.title = "Done"
        config.image = UIImage(systemName: "keyboard.chevron.compact.down")
        config.imagePadding = 6
        config.cornerStyle = .capsule
        config.baseBackgroundColor = UIColor(Theme.brand)
        config.baseForegroundColor = .white
        let b = UIButton(configuration: config)
        b.addTarget(self, action: #selector(lower), for: .touchUpInside)
        b.accessibilityLabel = "Hide the keyboard"
        return b
    }

    /// Taps on a text box (or on the Done button itself) are left alone.
    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        var v = touch.view
        while let view = v {
            if view is UITextField || view is UITextView || view is UIControl { return false }
            v = view.superview
        }
        return true
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
}
