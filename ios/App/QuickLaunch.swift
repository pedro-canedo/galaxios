import SwiftUI
import UIKit

/// Long-press Elo's icon: the watch actions used most, straight from the Home Screen.
enum QuickLaunch {
    static let find = "find", heart = "heart", camera = "camera"
    /// Chosen when Elo wasn't running: done once it's up.
    @MainActor static var pending: String?

    @MainActor static func install() {
        UIApplication.shared.shortcutItems = [
            UIApplicationShortcutItem(
                type: find, localizedTitle: String(localized: "Find My Watch"), localizedSubtitle: nil,
                icon: UIApplicationShortcutIcon(systemImageName: "applewatch.radiowaves.left.and.right")
            ),
            UIApplicationShortcutItem(
                type: heart, localizedTitle: String(localized: "Measure Heart Rate"), localizedSubtitle: nil,
                icon: UIApplicationShortcutIcon(systemImageName: "heart.fill")
            ),
            UIApplicationShortcutItem(
                type: camera, localizedTitle: String(localized: "Camera for Watch"), localizedSubtitle: nil,
                icon: UIApplicationShortcutIcon(systemImageName: "camera.fill")
            ),
        ]
    }

    @MainActor static func perform(_ type: String) {
        let companion = Companion.shared
        switch type {
        case find: companion.findWatchSoon()
        case heart: companion.quickStart(.heart)
        case camera: companion.showsCamera = true
        default: break
        }
    }

    /// What was chosen before Elo was running.
    @MainActor static func performPending() {
        guard let type = pending else { return }
        pending = nil
        perform(type)
    }
}

final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication, configurationForConnecting session: UISceneSession, options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let item = options.shortcutItem { MainActor.assumeIsolated { QuickLaunch.pending = item.type } }
        let configuration = UISceneConfiguration(name: nil, sessionRole: session.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }
}

final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(
        _ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        MainActor.assumeIsolated { QuickLaunch.perform(shortcutItem.type) }
        completionHandler(true)
    }
}
