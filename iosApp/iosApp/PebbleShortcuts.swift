import AppIntents
import ComposeApp
import Foundation
import UIKit

/// Opens the app straight into the recorder. Assign this to the Action Button
/// (Settings → Action Button → Shortcut → Jot → Capture Thought).
@available(iOS 16.0, *)
struct CaptureThoughtIntent: AppIntent {
    static var title: LocalizedStringResource = "Capture Thought"
    static var description = IntentDescription(
        "Opens Jot and starts recording. Speak, then tap to finish; Jot files it as a note, reminder, timer or answer."
    )
    static var openAppWhenRun: Bool = true

    @MainActor
    func perform() async throws -> some IntentResult {
        if let url = URL(string: "jot://capture") {
            _ = IOSDelegate.shared.handleOpenUrl(url: url)
        }
        return .result()
    }
}

@available(iOS 16.0, *)
struct JotShortcutsProvider: AppShortcutsProvider {
    @AppShortcutsBuilder
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: CaptureThoughtIntent(),
            phrases: [
                "Capture a thought in \(.applicationName)",
                "Jot something down in \(.applicationName)",
            ],
            shortTitle: "Capture Thought",
            systemImageName: "mic.fill"
        )
    }
}
