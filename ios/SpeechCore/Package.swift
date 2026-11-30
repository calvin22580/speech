// swift-tools-version:5.9
// Shared, UI-free logic for the iPhone/iPad app: models, content pack, practice engine, session rules,
// statistics and exports. It mirrors android/core (Kotlin) so both apps behave the same way.
import PackageDescription

let package = Package(
    name: "SpeechCore",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [.library(name: "SpeechCore", targets: ["SpeechCore"])],
    targets: [
        .target(name: "SpeechCore"),
        .testTarget(name: "SpeechCoreTests", dependencies: ["SpeechCore"]),
    ]
)
