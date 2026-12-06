import Foundation
import ImageIO
import UIKit

// The user's own avatar photo (S8), mirroring Android `FileAvatarStore`. It is picked with the system photo picker
// (`PhotosPicker`, no permission), downscaled, and kept only in the app's private Application Support folder with
// complete file protection. It is excluded from backups, never sent anywhere (PRIV-1, PRIV-2) and deleted by
// "Borrar mis datos".

/// Where the avatar photo lives: one downscaled JPEG in a folder of its own.
struct AvatarFile: Sendable {
    /// The longest side of the saved photo, in pixels.
    static let maxSide = 512
    static let fileName = "avatar.jpg"

    let directory: URL

    /// `Application Support/Avatar/`.
    static func applicationSupport() -> AvatarFile {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return AvatarFile(directory: base.appendingPathComponent("Avatar", isDirectory: true))
    }

    var url: URL { directory.appendingPathComponent(Self.fileName, isDirectory: false) }

    /// The saved photo as JPEG data, or `nil` when there is none.
    func load() -> Data? {
        try? Data(contentsOf: url)
    }

    /// Downscales [imageData] and replaces the saved photo. Returns `false`, keeping the previous photo, when the
    /// data is not an image or cannot be written.
    @discardableResult
    func save(_ imageData: Data) -> Bool {
        guard let jpeg = Self.downscaledJPEG(imageData, maxSide: Self.maxSide) else { return false }
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            try jpeg.write(to: url, options: [.atomic, .completeFileProtection])
            try excludeFromBackup()
            return true
        } catch {
            return false
        }
    }

    /// Deletes the photo and its folder; a folder that cannot be removed is reported.
    func delete() throws {
        if FileManager.default.fileExists(atPath: directory.path) {
            try FileManager.default.removeItem(at: directory)
        }
    }

    /// Application Support is backed up by default: the folder and the photo are left out.
    private func excludeFromBackup() throws {
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var folder = directory
        try folder.setResourceValues(values)
        var file = url
        try file.setResourceValues(values)
    }

    /// A JPEG whose longest side is at most [maxSide] (never enlarged), with the orientation applied.
    static func downscaledJPEG(_ data: Data, maxSide: Int) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? Int,
              let height = properties[kCGImagePropertyPixelHeight] as? Int,
              width > 0, height > 0
        else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: min(maxSide, max(width, height)),
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: image).jpegData(compressionQuality: 0.88)
    }
}
