import SpeechCore
import SwiftUI

/// Grown-ups' screen text in the language picked in Settings (Update Brief 4, 3.4). English when there is no translation.
/// Children's screens never call this: target words, phrases and the bird's voice stay in English.
func tr(_ english: String) -> String { AdultText.t(english) }

/// Grown-ups' screen text with values in it: trf("Ideas for {name}", ("name", profile.nickname)).
func trf(_ template: String, _ values: (String, Any?)...) -> String { AdultText.f(template, values) }

/// Mirrors the grown-ups' screens for Arabic and Urdu. With English picked, the layout follows the device as before.
struct AdultDirection: ViewModifier {
    @Environment(\.layoutDirection) private var device
    func body(content: Content) -> some View {
        let l = AdultText.language
        content.environment(\.layoutDirection, l.code == AdultText.english.code ? device : (l.rtl ? .rightToLeft : .leftToRight))
    }
}
