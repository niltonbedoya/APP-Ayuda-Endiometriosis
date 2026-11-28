import Foundation
import UIKit

/// The gynecologist PDF (P9-S5, ADR-0008), drawn on the device with `UIGraphicsPDFRenderer` on A4 pages from the
/// shared summary. Every sentence comes from string resources (`ReportText`). It states that it is a
/// self-tracking summary and not a diagnosis, lists the saved reports by title and date only (never their text),
/// and gives the traffic-light counts in words. Main-actor bound: UIKit text drawing is used from the UI only. The
/// renderer runs its drawing closure outside that isolation, so the layout constants and text styles it reads are
/// `nonisolated`.
@MainActor
enum ReportPdf {
    /// A4 in PostScript points.
    nonisolated static let pageSize = CGSize(width: 595.2, height: 841.8)

    nonisolated private static let margin: CGFloat = 48

    enum Style {
        case title, heading, body, note
    }

    struct Line: Equatable {
        let style: Style
        let text: String
    }

    /// The document as styled lines, in reading order.
    static func lines(summary: ReportSummaryView, reports: [MedicalReport], createdOn: LocalDate) -> [Line] {
        var lines: [Line] = [
            Line(style: .title, text: L10n.string(.report_pdf_title)),
            Line(style: .body, text: ReportText.period(summary)),
            Line(style: .note, text: L10n.string(.report_pdf_disclaimer)),
            Line(style: .heading, text: L10n.string(.report_section_adherence)),
            Line(style: .body, text: ReportText.adherence(summary)),
            Line(style: .heading, text: L10n.string(.report_section_days)),
        ]
        lines += ReportText.lights.map { Line(style: .body, text: ReportText.lightCount($0, summary.count($0))) }
        lines += [
            Line(style: .heading, text: L10n.string(.report_section_cycles)),
            Line(style: .body, text: ReportText.periodStarts(summary)),
            Line(style: .body, text: ReportText.cycleLengths(summary)),
            Line(style: .heading, text: L10n.string(.report_section_pain)),
        ]
        lines += summary.painWeeks.map { Line(style: .body, text: ReportText.painWeek($0)) }
        lines.append(Line(style: .heading, text: L10n.string(.report_section_emergency)))
        if summary.emergencyDays.isEmpty {
            lines.append(Line(style: .body, text: L10n.string(.report_emergency_none)))
        } else {
            lines += summary.emergencyDays.map { Line(style: .body, text: L10n.longDate($0)) }
        }
        lines.append(Line(style: .heading, text: L10n.string(.report_section_saved)))
        if reports.isEmpty {
            lines.append(Line(style: .body, text: L10n.string(.report_saved_none)))
        } else {
            lines += reports.map { Line(style: .body, text: ReportText.savedEntry($0)) }
        }
        lines.append(Line(style: .note, text: ReportText.generated(createdOn)))
        return lines
    }

    static func render(summary: ReportSummaryView, reports: [MedicalReport], createdOn: LocalDate) -> Data {
        let format = UIGraphicsPDFRendererFormat()
        format.documentInfo = [
            kCGPDFContextTitle as String: L10n.string(.report_pdf_title),
            kCGPDFContextCreator as String: L10n.string(.app_name),
        ]
        let bounds = CGRect(origin: .zero, size: pageSize)
        let renderer = UIGraphicsPDFRenderer(bounds: bounds, format: format)
        let content = lines(summary: summary, reports: reports, createdOn: createdOn)
        return renderer.pdfData { context in
            var page = 0
            var y: CGFloat = 0
            let width = pageSize.width - 2 * margin
            let footerTop = pageSize.height - margin

            func newPage() {
                context.beginPage()
                page += 1
                y = margin
                let footer = NSAttributedString(string: L10n.format(.report_pdf_page, page), attributes: attributes(.note))
                footer.draw(at: CGPoint(x: margin, y: footerTop + 8))
            }

            newPage()
            for line in content {
                let text = NSAttributedString(string: line.text, attributes: attributes(line.style))
                let height = ceil(text.boundingRect(
                    with: CGSize(width: width, height: .greatestFiniteMagnitude),
                    options: [.usesLineFragmentOrigin, .usesFontLeading],
                    context: nil
                ).height)
                let before = spacingBefore(line.style)
                if y > margin, y + before + height > footerTop {
                    newPage()
                } else if y > margin {
                    y += before
                }
                text.draw(
                    with: CGRect(x: margin, y: y, width: width, height: height),
                    options: [.usesLineFragmentOrigin, .usesFontLeading],
                    context: nil
                )
                y += height
            }
        }
    }

    nonisolated private static func spacingBefore(_ style: Style) -> CGFloat {
        switch style {
        case .title: return 0
        case .heading: return 18
        case .body: return 6
        case .note: return 10
        }
    }

    nonisolated private static func attributes(_ style: Style) -> [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.lineBreakMode = .byWordWrapping
        paragraph.lineSpacing = 2
        let font: UIFont
        let color: UIColor
        switch style {
        case .title:
            font = .systemFont(ofSize: 20, weight: .semibold)
            color = .black
        case .heading:
            font = .systemFont(ofSize: 14, weight: .semibold)
            color = .black
        case .body:
            font = .systemFont(ofSize: 11)
            color = .black
        case .note:
            font = .italicSystemFont(ofSize: 10)
            color = .darkGray
        }
        return [.font: font, .foregroundColor: color, .paragraphStyle: paragraph]
    }
}
