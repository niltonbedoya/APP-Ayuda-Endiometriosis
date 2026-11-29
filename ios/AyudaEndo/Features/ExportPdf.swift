@preconcurrency import Shared
import Foundation
import UIKit

/// The "Mis registros" PDF (R4), drawn on the device with `UIGraphicsPDFRenderer` on A4 pages, mirroring Android
/// `ExportContent` and `ExportPdfWriter`: the title, the range with the wellness sentence, and a plain table with one
/// row per stored day. Every word comes from string resources; a traffic light is its label, never a colour. It lists
/// the records as they were saved: no summary, average or trend. Main-actor bound: UIKit text drawing is used from
/// the UI only. The renderer runs its drawing closure outside that isolation, so the layout constants and text
/// styles it reads are `nonisolated`.
@MainActor
enum ExportPdf {
    /// A4 in PostScript points.
    nonisolated static let pageSize = CGSize(width: 595.2, height: 841.8)

    nonisolated private static let margin: CGFloat = 48
    nonisolated private static let cellGap: CGFloat = 6
    nonisolated private static let rowGap: CGFloat = 4
    /// Column widths as parts of the content width: date, the three numbers, flow, traffic light, note.
    nonisolated private static let columnWeights: [CGFloat] = [1.3, 1, 0.9, 1, 1.3, 1.3, 2.6]

    /// The document's words, in reading order.
    struct Content: Equatable {
        let title: String
        /// The range and the wellness sentence: "Del … al …. Registro personal de bienestar, tal como lo anotaste, sin interpretación."
        let intro: String
        let header: [String]
        let rows: [[String]]
    }

    /// The column labels, in the order of the shared CSV columns.
    static let columns: [L10nKey] = [
        .export_column_date,
        .export_column_discomfort,
        .export_column_energy,
        .export_column_bloating,
        .export_column_flow,
        .export_column_light,
        .export_column_note,
    ]

    static func content(from: LocalDate, to: LocalDate, rows: [ExportDay]) -> Content {
        let range = L10n.format(.export_pdf_range, L10n.longDate(from), L10n.longDate(to))
        return Content(
            title: L10n.string(.export_pdf_title),
            intro: "\(range) \(L10n.string(.export_pdf_disclaimer))",
            header: columns.map { L10n.string($0) },
            rows: rows.map { day in
                [
                    mediumDate(LocalDate(epochDay: Int(day.epochDay))),
                    String(day.checkIn.discomfort),
                    String(day.checkIn.energy),
                    String(day.checkIn.bloating),
                    FlowLevelValue(rawValue: day.checkIn.flowLevel.name).map(Labels.flow) ?? "",
                    TrafficLightValue(rawValue: day.trafficLight.name).map(Labels.status) ?? "",
                    day.note ?? "",
                ]
            }
        )
    }

    static func render(from: LocalDate, to: LocalDate, rows: [ExportDay]) -> Data {
        render(content(from: from, to: to, rows: rows), columnWeights: columnWeights)
    }

    /// Draws [content] as the plain A4 table: title, intro, then the header and one row per entry, the header repeated
    /// on every page. [columnWeights] are the column widths as parts of the content width ("Mis recordatorios" uses it
    /// with its own four columns).
    static func render(_ content: Content, columnWeights: [CGFloat]) -> Data {
        let format = UIGraphicsPDFRendererFormat()
        format.documentInfo = [
            kCGPDFContextTitle as String: content.title,
            kCGPDFContextCreator as String: L10n.string(.app_name),
        ]
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: pageSize), format: format)
        return renderer.pdfData { context in
            var page = 0
            var y: CGFloat = 0
            let width = pageSize.width - 2 * margin
            let footerTop = pageSize.height - margin
            let widths = columnWidths(columnWeights, count: content.header.count, total: width)

            func newPage() {
                context.beginPage()
                page += 1
                y = margin
                let footer = NSAttributedString(string: L10n.format(.export_pdf_page, page), attributes: attributes(.note))
                footer.draw(at: CGPoint(x: margin, y: footerTop + 8))
            }

            func drawBlock(_ text: String, _ style: Style, spacing: CGFloat) {
                let string = NSAttributedString(string: text, attributes: attributes(style))
                let height = measure(string, width: width)
                if y > margin, y + spacing + height > footerTop {
                    newPage()
                } else if y > margin {
                    y += spacing
                }
                string.draw(with: CGRect(x: margin, y: y, width: width, height: height), options: drawing, context: nil)
                y += height
            }

            func drawRow(_ cells: [String], _ style: Style) -> CGFloat {
                let strings = cells.map { NSAttributedString(string: $0, attributes: attributes(style)) }
                let height = zip(strings, widths).map { measure($0, width: $1) }.max() ?? 0
                var x = margin
                for (string, cellWidth) in zip(strings, widths) {
                    string.draw(with: CGRect(x: x, y: y, width: cellWidth, height: height), options: drawing, context: nil)
                    x += cellWidth + cellGap
                }
                return height
            }

            func rowHeight(_ cells: [String], _ style: Style) -> CGFloat {
                zip(cells, widths).map { measure(NSAttributedString(string: $0, attributes: attributes(style)), width: $1) }.max() ?? 0
            }

            newPage()
            drawBlock(content.title, .title, spacing: 0)
            drawBlock(content.intro, .body, spacing: 6)
            y += 16
            let headerHeight = rowHeight(content.header, .cellHeader)
            // The header never ends a page alone: it moves to the next page with the first row under it.
            let firstRow = content.rows.first.map { rowHeight($0, .cell) } ?? 0
            if y + headerHeight + rowGap + firstRow > footerTop { newPage() }
            y += drawRow(content.header, .cellHeader) + rowGap
            for row in content.rows {
                let height = rowHeight(row, .cell)
                if y + height > footerTop {
                    newPage()
                    // A row that reaches a new page gets the header above it again.
                    y += drawRow(content.header, .cellHeader) + rowGap
                }
                y += drawRow(row, .cell) + rowGap
            }
        }
    }

    /// "28 nov 2026", in the copy's locale.
    private static func mediumDate(_ day: LocalDate) -> String {
        let formatter = DateFormatter()
        formatter.locale = L10n.locale
        formatter.calendar = L10n.calendar
        formatter.timeZone = L10n.calendar.timeZone
        formatter.dateStyle = .medium
        formatter.timeStyle = .none
        return formatter.string(from: L10n.date(day))
    }

    nonisolated private static let drawing: NSStringDrawingOptions = [.usesLineFragmentOrigin, .usesFontLeading]

    nonisolated private static func measure(_ string: NSAttributedString, width: CGFloat) -> CGFloat {
        ceil(string.boundingRect(with: CGSize(width: width, height: .greatestFiniteMagnitude), options: drawing, context: nil).height)
    }

    nonisolated private static func columnWidths(_ columnWeights: [CGFloat], count: Int, total: CGFloat) -> [CGFloat] {
        let weights = count == columnWeights.count ? columnWeights : Array(repeating: 1, count: count)
        let available = total - cellGap * CGFloat(max(count - 1, 0))
        let sum = weights.reduce(0, +)
        return weights.map { available * $0 / sum }
    }

    enum Style {
        case title, body, note, cellHeader, cell
    }

    nonisolated private static func attributes(_ style: Style) -> [NSAttributedString.Key: Any] {
        let paragraph = NSMutableParagraphStyle()
        paragraph.lineBreakMode = .byWordWrapping
        paragraph.lineSpacing = 2
        let font: UIFont
        var color: UIColor = .black
        switch style {
        case .title: font = .systemFont(ofSize: 20, weight: .semibold)
        case .body: font = .systemFont(ofSize: 11)
        case .note:
            font = .italicSystemFont(ofSize: 10)
            color = .darkGray
        case .cellHeader: font = .systemFont(ofSize: 8.5, weight: .semibold)
        case .cell: font = .systemFont(ofSize: 8.5)
        }
        return [.font: font, .foregroundColor: color, .paragraphStyle: paragraph]
    }
}
