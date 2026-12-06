import SwiftUI
import UIKit

/// "Marea" tokens (docs/design/README.md), the same hexes as Android's `MareaPalette`. Every color is a dynamic
/// `UIColor`, so light and dark follow the system appearance like Android's two schemes.
enum Palette {
    static let ink = 0x2A2238
    static let mist = 0xF2EFF4
    static let berry = 0x8E3B67
    static let sage = 0x6F9580
    static let statusGreen = 0x4F8A6B
    static let statusYellow = 0xC98A1E
    static let statusRed = 0xB83A4B
    static let alert = 0x9E1B2F
    static let white = 0xFFFFFF

    // Pastel green look (client improvements S3), the same hexes as Android `MareaPalette`.
    static let meadow = 0xE4F1E7
    static let fern = 0x2F7356
    static let nightMeadow = 0x1B2520
    static let nightMeadowSurface = 0x24302A
    static let nightMeadowHigh = 0x2F3D36
    static let nightFern = 0x8FD1B0

    static let paper = 0xFCFBFD
    static let inkMuted = 0x5B5168
    static let outline = 0x857C92
    static let outlineVariant = 0xD9D3DF
    static let berryContainer = 0xF3DCE8
    static let onBerryContainer = 0x3E0F2A
    static let sageContainer = 0xDCE9E1

    static let nightBackground = 0x211B2C
    static let nightSurfaceHigh = 0x362D46
    static let nightMuted = 0xCBC3D4
    static let nightOutline = 0x9A90A8
    static let nightOutlineVariant = 0x4A4058
    static let nightBerry = 0xF0A8CB
    static let nightOnBerry = 0x4A1235
    static let nightBerryContainer = 0x6E2A4F
    static let nightOnBerryContainer = 0xFFD9E9
    static let nightSage = 0xA9CDB8
    static let nightSageContainer = 0x2F4A3B
    static let nightStatusGreen = 0x7BC09B
    static let nightStatusYellow = 0xE3B04B
    static let nightStatusRed = 0xF08A98
}

extension Color {
    /// A color that resolves to [light] or [dark] with the current appearance.
    static func marea(light: Int, dark: Int) -> Color {
        Color(uiColor: UIColor { traits in
            UIColor(hex: traits.userInterfaceStyle == .dark ? dark : light)
        })
    }

    // Material-like roles, mirroring Android's `LightColors` / `DarkColors`.
    static let mPrimary = marea(light: Palette.berry, dark: Palette.nightBerry)
    static let mOnPrimary = marea(light: Palette.white, dark: Palette.nightOnBerry)
    static let mPrimaryContainer = marea(light: Palette.berryContainer, dark: Palette.nightBerryContainer)
    static let mOnPrimaryContainer = marea(light: Palette.onBerryContainer, dark: Palette.nightOnBerryContainer)
    static let mSecondaryContainer = marea(light: Palette.sageContainer, dark: Palette.nightSageContainer)
    static let mOnSecondaryContainer = marea(light: Palette.ink, dark: Palette.mist)
    static let mBackground = marea(light: Palette.meadow, dark: Palette.nightMeadow)
    static let mOnBackground = marea(light: Palette.ink, dark: Palette.mist)
    static let mSurface = marea(light: Palette.white, dark: Palette.nightMeadowSurface)
    static let mSurfaceHigh = marea(light: Palette.white, dark: Palette.nightMeadowHigh)
    static let mOnSurface = marea(light: Palette.ink, dark: Palette.mist)
    static let mOnSurfaceVariant = marea(light: Palette.inkMuted, dark: Palette.nightMuted)
    static let mOutline = marea(light: Palette.outline, dark: Palette.nightOutline)
    static let mOutlineVariant = marea(light: Palette.outlineVariant, dark: Palette.nightOutlineVariant)
    static let mError = marea(light: Palette.alert, dark: Palette.nightStatusRed)

    // Traffic light (never shown alone: always icon shape + glyph + word).
    static let statusGreen = marea(light: Palette.statusGreen, dark: Palette.nightStatusGreen)
    static let onStatusGreen = marea(light: Palette.white, dark: Palette.nightBackground)
    static let statusYellow = marea(light: Palette.statusYellow, dark: Palette.nightStatusYellow)
    static let onStatusYellow = marea(light: Palette.ink, dark: Palette.nightBackground)
    static let statusRed = marea(light: Palette.statusRed, dark: Palette.nightStatusRed)
    static let onStatusRed = marea(light: Palette.white, dark: Palette.nightBackground)

    /// The cycle ring day segments: a deeper green than the pastel background (S3).
    static let ringDay = marea(light: Palette.fern, dark: Palette.nightFern)

    /// The destructive-action pair (erase), the same in both themes on purpose.
    static let alert = Color(uiColor: UIColor(hex: Palette.alert))
    static let onAlert = Color.white
}

extension UIColor {
    convenience init(hex: Int) {
        self.init(
            red: CGFloat((hex >> 16) & 0xFF) / 255,
            green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255,
            alpha: 1
        )
    }
}

/// Spacing scale (docs/design/README.md): 4 / 8 / 12 / 16 / 24 / 32 pt.
enum Spacing {
    static let xs: CGFloat = 4
    static let sm: CGFloat = 8
    static let md: CGFloat = 12
    static let lg: CGFloat = 16
    static let xl: CGFloat = 24
    static let xxl: CGFloat = 32
}

/// Touch targets (P8-S7): never below 44 pt; primary actions are taller, as on Android (56 dp).
enum Targets {
    static let minimum: CGFloat = 44
    static let primary: CGFloat = 56
}

enum Shapes {
    static let card: CGFloat = 16
    static let control: CGFloat = 12
}
