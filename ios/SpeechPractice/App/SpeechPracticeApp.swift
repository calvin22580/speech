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

    init() { Theme.registerFonts() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(app)
                .environmentObject(store)
                .onAppear { store.start(app) }
                .preferredColorScheme(.light)
                .tint(Theme.brand)
        }
        .onChange(of: scenePhase) { phase in
            if phase == .background {
                app.checkAdultLock(background: true)
                app.voice.stop()
            }
        }
    }
}

struct RootView: View {
    @EnvironmentObject var app: AppState
    private let lockTimer = Timer.publish(every: 15, on: .main, in: .common).autoconnect()

    var body: some View {
        content
            .id(app.screen) // fresh state per screen, like a navigation push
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
        case .adultHome: AdultHomeScreen()
        case .profileDetail(let p): ProfileDetailScreen(profileId: p)
        case .targetEditor(let p, let t): TargetEditorScreen(profileId: p, targetId: t)
        case .progress(let p): ProgressScreen(profileId: p)
        case .bulkAdd: BulkAddScreen()
        case .groupOverview: GroupOverviewScreen()
        case .deviceSettings: DeviceSettingsScreen()
        case .about: AboutScreen()
        case .customWords(let p): CustomWordsScreen(profileId: p)
        }
    }

    /// Every screen works upright or sideways.
    private func applyOrientation(_ child: Bool) {
        // The child area now turns with the device too (testers asked for upright play). The smoke test can pin it sideways.
        let pinned = child && UserDefaults.standard.bool(forKey: "smokeLandscape")
        AppDelegate.orientations = pinned ? .landscape : (UIDevice.current.userInterfaceIdiom == .pad ? .all : .allButUpsideDown)
        guard let scene = UIApplication.shared.connectedScenes.first(where: { $0 is UIWindowScene }) as? UIWindowScene else { return }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: AppDelegate.orientations)) { _ in }
        scene.windows.first?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
    }
}
