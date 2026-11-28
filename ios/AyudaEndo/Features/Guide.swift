import Foundation
import Observation

// "Guía" (P7, P8-S1): articles and supplement fact sheets bundled with the app, searched on the device. Mirrors
// Android `KnowledgeSearch.kt` and `GuideViewModels.kt`. Nothing is stored, logged or sent: the query lives only in
// the list model's memory (P7-S5).

/// The bundled curated content as text (`shared/contracts/catalog/knowledge/es-ES.json`, the `knowledge/` folder
/// resource of the app target).
protocol KnowledgeTextSource: Sendable {
    func load() async -> String?
}

struct BundledKnowledgeSource: KnowledgeTextSource {
    var bundle: Bundle = .main

    func load() async -> String? {
        guard let url = bundle.url(forResource: "es-ES", withExtension: "json", subdirectory: "knowledge"),
              let data = try? Data(contentsOf: url) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}

/// Decodes the content once, strictly, with the shared rules, and keeps it (and its index) for every guide screen.
@MainActor
final class GuideLibrary {
    private let source: any KnowledgeTextSource
    private var cached: (content: GuideContent, index: GuideIndex)?

    init(source: any KnowledgeTextSource) {
        self.source = source
    }

    /// `nil` when the bundled file is missing or broken (a calm message, never a crash).
    func content() async -> GuideContent? {
        await loaded()?.content
    }

    func search(_ query: String) async -> GuideSearchResult? {
        await loaded()?.index.search(query)
    }

    func sheet(id: String) async -> GuideSheet? {
        await content()?.sheets.first { $0.id == id }
    }

    func article(id: String) async -> GuideArticle? {
        await content()?.articles.first { $0.id == id }
    }

    private func loaded() async -> (content: GuideContent, index: GuideIndex)? {
        if let cached { return cached }
        guard let text = await source.load(), let content = SharedRules.decodeKnowledge(text) else { return nil }
        if let cached { return cached }
        let entry = (content: content, index: GuideIndex(content: content, normalize: SharedRules.normalize))
        cached = entry
        return entry
    }
}

/// What the guide lists for a query: articles and supplement sheets, each ranked on its own.
struct GuideSearchResult: Equatable, Sendable {
    var articles: [GuideArticle]
    var sheets: [GuideSheet]

    var isEmpty: Bool { articles.isEmpty && sheets.isEmpty }
}

/// P7-S5 (ADR-0006), the same rules as Android `KnowledgeIndex`: titles, summaries, every sheet field and every
/// article paragraph are searched; a sheet's title is its compound and its summary its biological target. Every
/// query word must appear (as part of a word), after the shared `TextNormalizer` folded accents and case. Ranking
/// is deterministic: title, then summary, then body, then id. A query with no letters or digits shows everything,
/// in content order. Main-actor bound because the shared normalizer is a Kotlin object.
@MainActor
struct GuideIndex {
    private enum Tier: Int, Comparable {
        case title = 0, summary, body

        static func < (lhs: Tier, rhs: Tier) -> Bool { lhs.rawValue < rhs.rawValue }
    }

    @MainActor
    private struct Entry<Item> {
        let id: String
        let item: Item
        let folded: [(Tier, String)]
        let all: String

        init(id: String, item: Item, title: String, summary: String, body: [String], normalize: @MainActor (String) -> String) {
            self.id = id
            self.item = item
            let fields: [(Tier, String)] = [(.title, title), (.summary, summary)] + body.map { (.body, $0) }
            folded = fields.map { ($0.0, normalize($0.1)) }
            all = folded.map(\.1).joined(separator: " ")
        }

        /// The best field that holds every word, or `.body` when the words are spread over several fields; `nil`
        /// when a word is missing.
        func tier(_ words: [String]) -> Tier? {
            if words.contains(where: { !all.contains($0) }) { return nil }
            return folded.first { field in words.allSatisfy { field.1.contains($0) } }?.0 ?? .body
        }
    }

    private let content: GuideContent
    private let normalize: @MainActor (String) -> String
    private let articles: [Entry<GuideArticle>]
    private let sheets: [Entry<GuideSheet>]

    init(content: GuideContent, normalize: @escaping @MainActor (String) -> String) {
        self.content = content
        self.normalize = normalize
        articles = content.articles.map {
            Entry(id: $0.id, item: $0, title: $0.title, summary: $0.summary, body: $0.paragraphs, normalize: normalize)
        }
        sheets = content.sheets.map {
            Entry(
                id: $0.id,
                item: $0,
                title: $0.compound,
                summary: $0.biologicalTarget,
                body: [$0.bioavailability] + $0.warnings + [$0.mandatoryDisclaimer],
                normalize: normalize
            )
        }
    }

    func search(_ query: String) -> GuideSearchResult {
        let words = normalize(query).split(separator: " ").map(String.init).filter { !$0.isEmpty }
        if words.isEmpty { return GuideSearchResult(articles: content.articles, sheets: content.sheets) }
        return GuideSearchResult(articles: Self.rank(articles, words), sheets: Self.rank(sheets, words))
    }

    private static func rank<Item>(_ entries: [Entry<Item>], _ words: [String]) -> [Item] {
        entries
            .compactMap { entry in entry.tier(words).map { (tier: $0, id: entry.id, item: entry.item) } }
            .sorted { lhs, rhs in
                if lhs.tier != rhs.tier { return lhs.tier < rhs.tier }
                // Kotlin compares ids by UTF-16 code units; the content ids are ASCII, where both orders agree.
                return Array(lhs.id.utf16).lexicographicallyPrecedes(Array(rhs.id.utf16))
            }
            .map(\.item)
    }
}

/// SAF-5 on a sheet: the profile disclaimers this compound flags as a specific concern, in the profile's order.
func sheetProfileNotes(for sheet: GuideSheet, profileDisclaimers: [DisclaimerValue]) -> [DisclaimerValue] {
    profileDisclaimers.filter { $0 != .generalNotMedicalAdvice && sheet.disclaimerFlags.contains($0) }
}

// MARK: - Screen models

/// The guide list. The query lives only here, never in saved state, storage, logs or a request.
@MainActor
@Observable
final class GuideModel {
    /// Echoed straight to the search field; the screen restarts [search] with `.task(id: query)`.
    var query = ""

    private(set) var loading = true
    private(set) var result: GuideSearchResult?
    private(set) var failed = false

    @ObservationIgnored private let library: GuideLibrary

    init(library: GuideLibrary) {
        self.library = library
    }

    func search() async {
        let current = query
        let found = await library.search(current)
        guard !Task.isCancelled, current == query else { return }
        loading = false
        result = found
        failed = found == nil
    }
}

@MainActor
@Observable
final class GuideSheetModel {
    private(set) var loading = true
    private(set) var sheet: GuideSheet?
    private(set) var profileNotes: [DisclaimerValue] = []

    @ObservationIgnored private let library: GuideLibrary
    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let id: String

    init(library: GuideLibrary, profiles: any ProfileRepository, id: String) {
        self.library = library
        self.profiles = profiles
        self.id = id
    }

    func observe() async {
        let found = await library.sheet(id: id)
        sheet = found
        loading = false
        guard let found else { return }
        do {
            for try await profile in profiles.observe() {
                profileNotes = sheetProfileNotes(for: found, profileDisclaimers: SharedRules.profileDisclaimers(profile?.risk))
            }
        } catch {
            // A failed profile read counts as an empty profile, the same rule as every other screen.
            if !Task.isCancelled { profileNotes = [] }
        }
    }
}

@MainActor
@Observable
final class GuideArticleModel {
    private(set) var loading = true
    private(set) var article: GuideArticle?

    @ObservationIgnored private let library: GuideLibrary
    @ObservationIgnored private let id: String

    init(library: GuideLibrary, id: String) {
        self.library = library
        self.id = id
    }

    func load() async {
        article = await library.article(id: id)
        loading = false
    }
}
