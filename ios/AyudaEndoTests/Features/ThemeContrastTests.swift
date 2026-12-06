@testable import AyudaEndo
import XCTest

/// Client improvements S3, mirroring Android `ThemeContrastTest`: the pastel green look keeps WCAG 2.2 AA contrast
/// in both appearances, with the same hexes on both platforms.
final class ThemeContrastTests: XCTestCase {
    private func luminance(_ hex: Int) -> Double {
        let channels = [16, 8, 0].map { Double((hex >> $0) & 0xFF) / 255 }
        let linear = channels.map { $0 <= 0.03928 ? $0 / 12.92 : pow(($0 + 0.055) / 1.055, 2.4) }
        return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
    }

    private func contrast(_ a: Int, _ b: Int) -> Double {
        let (x, y) = (luminance(a), luminance(b))
        return (max(x, y) + 0.05) / (min(x, y) + 0.05)
    }

    func testThePaletteMatchesAndroid() {
        XCTAssertEqual(Palette.meadow, 0xE4F1E7)
        XCTAssertEqual(Palette.fern, 0x2F7356)
        XCTAssertEqual(Palette.nightMeadow, 0x1B2520)
        XCTAssertEqual(Palette.nightMeadowSurface, 0x24302A)
        XCTAssertEqual(Palette.nightMeadowHigh, 0x2F3D36)
        XCTAssertEqual(Palette.nightFern, 0x8FD1B0)
    }

    func testTextAndRingDaysKeepAaContrastInBothAppearances() {
        // (background, surface, text, muted text, primary, ring day, outline)
        let themes = [
            (Palette.meadow, Palette.white, Palette.ink, Palette.inkMuted, Palette.berry, Palette.fern, Palette.outline),
            (Palette.nightMeadow, Palette.nightMeadowSurface, Palette.mist, Palette.nightMuted, Palette.nightBerry,
             Palette.nightFern, Palette.nightOutline),
        ]
        for (background, surface, text, muted, primary, ring, outline) in themes {
            XCTAssertGreaterThanOrEqual(contrast(text, background), 4.5)
            XCTAssertGreaterThanOrEqual(contrast(muted, background), 4.5)
            XCTAssertGreaterThanOrEqual(contrast(text, surface), 4.5)
            XCTAssertGreaterThanOrEqual(contrast(muted, surface), 4.5)
            XCTAssertGreaterThanOrEqual(contrast(primary, background), 4.5)
            XCTAssertGreaterThanOrEqual(contrast(ring, background), 3)
            XCTAssertGreaterThanOrEqual(contrast(outline, background), 3)
        }
    }
}
