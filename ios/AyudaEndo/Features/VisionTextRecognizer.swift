import Foundation
import ImageIO
import UIKit
import Vision

/// On-device OCR with Vision (ADR-0008): `VNRecognizeTextRequest` at the accurate level, in Spanish, with language
/// correction. It runs off the main actor on the image bytes held in memory; nothing is written to disk, logged or
/// sent (PRIV-1, PRIV-2). Each observation's best candidate becomes one line with its confidence.
struct VisionTextRecognizer: TextRecognizer {
    func recognize(_ image: Data) async throws -> [RecognizedTextLine] {
        try await Task.detached(priority: .userInitiated) {
            try Self.lines(in: image)
        }.value
    }

    private static func lines(in data: Data) throws -> [RecognizedTextLine] {
        // UIImage applies the EXIF orientation of a photo, so Vision reads the text upright.
        guard let image = UIImage(data: data), let cgImage = image.cgImage else { throw UnreadableImage() }
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.recognitionLanguages = ["es-ES"]
        request.usesLanguageCorrection = true
        let handler = VNImageRequestHandler(cgImage: cgImage, orientation: orientation(image.imageOrientation), options: [:])
        try handler.perform([request])
        return (request.results ?? []).compactMap { observation in
            guard let candidate = observation.topCandidates(1).first else { return nil }
            return RecognizedTextLine(text: candidate.string, confidence: Double(candidate.confidence))
        }
    }

    private static func orientation(_ orientation: UIImage.Orientation) -> CGImagePropertyOrientation {
        switch orientation {
        case .up: return .up
        case .upMirrored: return .upMirrored
        case .down: return .down
        case .downMirrored: return .downMirrored
        case .left: return .left
        case .leftMirrored: return .leftMirrored
        case .right: return .right
        case .rightMirrored: return .rightMirrored
        @unknown default: return .up
        }
    }

    /// The bytes are not an image the system can decode.
    struct UnreadableImage: Error {}
}
