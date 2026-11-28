@testable import AyudaEndo
import XCTest

/// P7-S5 on iOS: the same cases as Android `KnowledgeSearchTest`, through the shared `TextNormalizer`.
@MainActor
final class GuideSearchTests: XCTestCase {
    nonisolated private static let source = GuideSource(title: "A source", publisher: "A publisher", year: 2024, url: nil)

    nonisolated private static func sheet(
        _ id: String,
        _ compound: String,
        target: String = "Actúa sobre la inflamación.",
        notes: String = "Se absorbe mejor con comida.",
        warnings: [String] = ["Consulta con tu equipo médico."],
        flags: [DisclaimerValue] = []
    ) -> GuideSheet {
        GuideSheet(
            id: id,
            compound: compound,
            biologicalTarget: target,
            evidence: .preliminary,
            bioavailability: notes,
            warnings: warnings,
            mandatoryDisclaimer: "Información general.",
            disclaimerFlags: flags,
            sources: [source],
            draft: true
        )
    }

    nonisolated private static func article(_ id: String, _ title: String, summary: String = "Un resumen.", paragraphs: [String] = ["Un párrafo."]) -> GuideArticle {
        GuideArticle(id: id, title: title, summary: summary, paragraphs: paragraphs, sources: [source], draft: true)
    }

    private let turmeric = GuideSearchTests.sheet("turmeric", "Cúrcuma (curcumina)")
    private let magnesium = GuideSearchTests.sheet("magnesium", "Magnesio", warnings: ["Puede dar molestias digestivas si hay problemas de riñón."])
    private let sleep = GuideSearchTests.article("sleep", "El sueño y el dolor")
    private let diary = GuideSearchTests.article("diary", "Diario de dolor", paragraphs: ["Anota también cómo has dormido y tu sueño."])

    private func index(_ sheets: [GuideSheet]? = nil, _ articles: [GuideArticle]? = nil) -> GuideIndex {
        GuideIndex(content: GuideContent(articles: articles ?? [sleep, diary], sheets: sheets ?? [turmeric, magnesium]), normalize: SharedRules.normalize)
    }

    func testAccentsAndCaseAreFoldedThroughTheSharedNormalizer() {
        XCTAssertEqual(index().search("curcuma").sheets.map(\.id), ["turmeric"])
        XCTAssertEqual(index().search("CÚRCUMA").sheets.map(\.id), ["turmeric"])
        XCTAssertEqual(index().search("SUENO").articles.map(\.id), ["sleep", "diary"])
    }

    func testSheetFieldsAndArticleParagraphsAreSearched() {
        XCTAssertEqual(index().search("riñon").sheets.map(\.id), ["magnesium"])
        XCTAssertEqual(index().search("dormido").articles.map(\.id), ["diary"])
    }

    func testTitleMatchesComeFirstThenSummaryThenBodyThenId() {
        let byTitle = Self.article("zeta", "Dolor y descanso")
        let bySummary = Self.article("alpha", "Otra cosa", summary: "Habla de descanso.")
        let byBody = Self.article("aaa", "Tercera", paragraphs: ["El descanso importa."])
        let alsoByTitle = Self.article("beta", "Descanso activo")
        let ranked = index([turmeric], [byBody, bySummary, byTitle, alsoByTitle]).search("descanso")
        XCTAssertEqual(ranked.articles.map(\.id), ["beta", "zeta", "alpha", "aaa"])
    }

    func testEveryWordOfTheQueryMustMatch() {
        XCTAssertEqual(index().search("dolor diario").articles.map(\.id), ["diary"])
        XCTAssertTrue(index().search("dolor curcuma").articles.isEmpty)
    }

    func testAnEmptyQueryShowsEverythingInContentOrder() {
        for query in ["", "   ", "¿?"] {
            let all = index().search(query)
            XCTAssertEqual(all.sheets.map(\.id), ["turmeric", "magnesium"], query)
            XCTAssertEqual(all.articles.map(\.id), ["sleep", "diary"], query)
        }
    }

    func testNoMatchGivesAnEmptyResult() {
        let none = index().search("xilofono")
        XCTAssertTrue(none.isEmpty)
        XCTAssertTrue(none.articles.isEmpty && none.sheets.isEmpty)
    }

    func testProfileNotesAreTheProfileDisclaimersTheSheetFlags() {
        let flagged = Self.sheet("nac", "NAC", flags: [.pregnancy, .anticoagulants])
        let profile: [DisclaimerValue] = [.anticoagulants, .breastfeeding, .pregnancy]
        XCTAssertEqual(sheetProfileNotes(for: flagged, profileDisclaimers: profile), [.anticoagulants, .pregnancy])
        XCTAssertTrue(sheetProfileNotes(for: flagged, profileDisclaimers: []).isEmpty)
        XCTAssertTrue(sheetProfileNotes(for: magnesium, profileDisclaimers: profile).isEmpty)
        XCTAssertTrue(sheetProfileNotes(for: flagged, profileDisclaimers: [.generalNotMedicalAdvice]).isEmpty)
    }

    func testMissingOrBrokenContentIsUnavailableNotACrash() async {
        let missing = GuideModel(library: GuideLibrary(source: MemoryKnowledge(text: nil)))
        await missing.search()
        XCTAssertFalse(missing.loading)
        XCTAssertTrue(missing.failed)

        let broken = GuideModel(library: GuideLibrary(source: MemoryKnowledge(text: "{not json")))
        await broken.search()
        XCTAssertTrue(broken.failed)
    }

    func testTheBundledContentDecodesAndSearches() async throws {
        // The app target bundles `knowledge/es-ES.json` (project.yml); the hosted test reads it from the app bundle.
        let library = GuideLibrary(source: BundledKnowledgeSource())
        let loaded = await library.content()
        let content = try XCTUnwrap(loaded, "bundled knowledge/es-ES.json is missing or does not decode")
        XCTAssertFalse(content.articles.isEmpty && content.sheets.isEmpty)
        let searched = await library.search("")
        let all = try XCTUnwrap(searched)
        XCTAssertEqual(all.articles.map(\.id), content.articles.map(\.id))
    }
}
