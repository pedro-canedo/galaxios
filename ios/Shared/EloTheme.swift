import SwiftUI
import UIKit

/// Elo's colors, for light and dark. On the iPhone the action is a deep violet that keeps white
/// text readable; on black, links and selected tabs use the lighter lilac of the watch.
enum Elo {
    /// Links, symbols and the selected tab.
    static let tint = adaptive(light: 0x5B40C3, dark: 0xBAAAFF)
    /// Filled buttons, with white text in both looks.
    static let action = Color(hex: 0x5B40C3)
    /// A reply from the other device: connected, saved, sent.
    static let confirm = adaptive(light: 0x006954, dark: 0x6CEACA)
    /// Risk and ending, always with a symbol or a verb.
    static let attention = adaptive(light: 0xB93A35, dark: 0xFF918D)
    static let brand = Color(hex: 0x21183E)

    private static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { $0.userInterfaceStyle == .dark ? UIColor(hex: dark) : UIColor(hex: light) })
    }
}

extension Color {
    init(hex: UInt32) { self.init(UIColor(hex: hex)) }
}

extension UIColor {
    convenience init(hex: UInt32) {
        self.init(
            red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255, alpha: 1
        )
    }
}

/// The main thing to do on a screen: a violet capsule as wide as the card.
struct EloProminentButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(Elo.action.opacity(isEnabled ? 1 : 0.4), in: Capsule())
            .opacity(configuration.isPressed ? 0.8 : 1)
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
            .animation(.easeOut(duration: 0.1), value: configuration.isPressed)
    }
}

extension ButtonStyle where Self == EloProminentButtonStyle {
    static var eloProminent: EloProminentButtonStyle { .init() }
}
