@testable import AyudaEndo
import UIKit
import XCTest

/// A PNG of [width] x [height] pixels, to stand in for a picked photo.
enum AvatarTestImage {
    static func data(width: Int, height: Int) -> Data {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format)
        return renderer.pngData { context in
            UIColor.systemPink.setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        }
    }
}

/// S8 (Android `FileAvatarStoreTest`): the avatar photo is downscaled, kept only in its private folder with complete
/// file protection, left out of backups, and removable.
final class AvatarTests: XCTestCase {
    private var directory: URL!

    override func setUp() {
        super.setUp()
        directory = FileManager.default.temporaryDirectory.appendingPathComponent("avatar-test-" + UUID().uuidString, isDirectory: true)
    }

    override func tearDown() {
        try? FileManager.default.removeItem(at: directory)
        super.tearDown()
    }

    private var file: AvatarFile { AvatarFile(directory: directory) }

    func testThereIsNoPhotoAtFirst() {
        XCTAssertNil(file.load())
    }

    func testASavedPhotoIsDownscaledTo512PixelsAndReadBackAcrossInstances() throws {
        XCTAssertTrue(file.save(AvatarTestImage.data(width: 2000, height: 1000)))

        let data = try XCTUnwrap(file.load())
        let image = try XCTUnwrap(UIImage(data: data))
        XCTAssertEqual(max(image.size.width, image.size.height) * image.scale, 512)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: directory.path), [AvatarFile.fileName], "only the photo is stored")
        XCTAssertEqual(AvatarFile(directory: directory).load(), data)
    }

    func testASmallPhotoIsNotEnlarged() throws {
        XCTAssertTrue(file.save(AvatarTestImage.data(width: 200, height: 100)))

        let image = try XCTUnwrap(UIImage(data: try XCTUnwrap(file.load())))
        XCTAssertEqual(image.size.width * image.scale, 200)
    }

    func testThePhotoAndItsFolderAreExcludedFromBackup() throws {
        XCTAssertTrue(file.save(AvatarTestImage.data(width: 100, height: 100)))

        XCTAssertEqual(try file.url.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
        XCTAssertEqual(try directory.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
    }

    func testDeleteRemovesThePhotoAndItsFolder() throws {
        XCTAssertTrue(file.save(AvatarTestImage.data(width: 100, height: 100)))

        try file.delete()

        XCTAssertNil(file.load())
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.path))
        XCTAssertNoThrow(try file.delete(), "deleting an absent photo is not a failure")
    }

    func testDataThatIsNotAnImageKeepsThePreviousPhoto() throws {
        XCTAssertTrue(file.save(AvatarTestImage.data(width: 100, height: 100)))
        let before = file.load()

        XCTAssertFalse(file.save(Data([1, 2, 3])))

        XCTAssertNotNil(before)
        XCTAssertEqual(file.load(), before)
    }
}
