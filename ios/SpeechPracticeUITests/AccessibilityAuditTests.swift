import XCTest

/// Apple's accessibility audit (the same checks as Xcode's Accessibility Inspector) on every main screen, opened the
/// same way as the smoke test: debug builds accept "-smoke <screen>", which jumps straight to a screen with a demo child.
/// Run by tools/a11y_ios.sh in CI, which passes the screen list in A11Y_SCREENS and puts the report in the build summary.
///
/// Issues never fail the test, because a few are deliberate (for example the grown-ups' small buttons on a child's
/// screen). They are collected into one report, grouped so the same issue on many screens is one line.
final class AccessibilityAuditTests: XCTestCase {

    /// Larger text (Dynamic Type) is left out on purpose: the children's screens use fixed sizes, so it would flag
    /// nearly every label. Everything else Apple checks is in.
    static let checks: XCUIAccessibilityAuditType = [.contrast, .elementDetection, .hitRegion, .sufficientElementDescription, .textClipped, .trait]

    static let names: [(XCUIAccessibilityAuditType, String)] = [
        (.contrast, "Low contrast"),
        (.elementDetection, "Hidden from VoiceOver"),
        (.hitRegion, "Too small to tap"),
        (.sufficientElementDescription, "No name, or a name that doesn't say what it is"),
        (.textClipped, "Text cut off"),
        (.trait, "Wrong kind of element for VoiceOver"),
    ]

    @MainActor
    func testEveryScreen() throws {
        continueAfterFailure = true
        let env = ProcessInfo.processInfo.environment
        let screens = (env["A11Y_SCREENS"] ?? "who hub game-ladder listen adult settings").split(separator: " ").map(String.init)
        let app = XCUIApplication()
        var found: [String: Set<String>] = [:]   // one line of the report -> the screens it was seen on
        var notAudited: [String] = []
        for screen in screens {
            app.launchArguments = ["-smoke", screen]
            app.launch()
            Thread.sleep(forTimeInterval: 3)   // the smoke screen opens a moment after launch
            guard app.state == .runningForeground else {
                notAudited.append("\(screen): the app stopped")
                continue
            }
            do {
                try app.performAccessibilityAudit(for: Self.checks) { issue in
                    found[Self.describe(issue), default: []].insert(screen)
                    return true   // note it, don't fail the test
                }
            } catch {
                notAudited.append("\(screen): \(error.localizedDescription)")
            }
        }
        app.terminate()

        let report = Self.report(found, screens: screens.count, notAudited: notAudited)
        print("=====A11Y-BEGIN\n\(report)\n=====A11Y-END")
        if let path = env["A11Y_REPORT"] { try? report.write(toFile: path, atomically: true, encoding: .utf8) }
        let attachment = XCTAttachment(string: report)
        attachment.name = "a11y-report.md"
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    @MainActor
    static func describe(_ issue: XCUIAccessibilityAuditIssue) -> String {
        let kind = names.first { issue.auditType.contains($0.0) }?.1 ?? "Other"
        var what = ""
        // Only read the element if it is still there: reading a missing element would fail the test.
        if let element = issue.element, element.exists {
            let name = element.label.isEmpty ? element.identifier : element.label
            what = name.isEmpty ? " (an unnamed \(element.elementType.name))" : " on '\(name.prefix(50))'"
        }
        return "\(kind)\t\(issue.compactDescription)\(what)"
    }

    static func report(_ found: [String: Set<String>], screens: Int, notAudited: [String]) -> String {
        var lines = ["# iPhone accessibility audit (\(screens) screens)", ""]
        let byKind = Dictionary(grouping: found.keys) { String($0.prefix { $0 != "\t" }) }
        for (_, kind) in names + [(XCUIAccessibilityAuditType(), "Other")] {
            let items = (byKind[kind] ?? []).sorted { a, b in
                found[a]!.count != found[b]!.count ? found[a]!.count > found[b]!.count : a < b
            }
            if items.isEmpty && kind == "Other" { continue }
            lines += ["## \(kind): \(items.count)", ""]
            for item in items {
                let on = found[item]!.sorted()
                let shown = on.prefix(6).joined(separator: ", ") + (on.count > 6 ? " and \(on.count - 6) more" : "")
                lines.append("- \(item.split(separator: "\t", maxSplits: 1).last ?? ""): \(shown)")
            }
            lines.append("")
        }
        if !notAudited.isEmpty {
            lines += ["## Screens not audited: \(notAudited.count)", ""] + notAudited.map { "- \($0)" }
        }
        return lines.joined(separator: "\n")
    }
}

private extension XCUIElement.ElementType {
    var name: String {
        switch self {
        case .button: return "button"
        case .image: return "picture"
        case .staticText: return "text"
        case .other: return "element"
        default: return "element (type \(rawValue))"
        }
    }
}
