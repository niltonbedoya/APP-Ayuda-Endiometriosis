# ADR-0006: Curated knowledge content and on-device search

> **Superseded by [ADR-0009](adr-0009-wellness-positioning.md).** Removed in M3 (2026-11-29): the supplement sheets, the articles, `KnowledgeContent`, `SupplementFactSheet`, `catalog/knowledge/` and the guide screens on both apps are gone. WEL-4 replaces SAF-5 and SAF-6. The rest of this record is history.

> **Update (M1, 2026-11-29, [ADR-0009](adr-0009-wellness-positioning.md)).** The urgent-care article still lists the red flags of the retired rules-v1 §2.1, but nothing evaluates them since triage is gone. It is removed with the other articles in M3.

- Status: accepted (2026-11-28)
- Related: ADR-0001 (KMP shared domain), ADR-0005 (edge gateway and auditor), the retired `rules-v1` §2.4 (replaced by `docs/wellness/rules-v2.md` in M4), SAF-5, SAF-6, SAF-7 (now WEL-5)

## Context

Phase 7 adds supplement fact sheets and short articles for people living with endometriosis. This is health information read by people in pain, often in a hurry. A wrong dose, an overstated claim or a missing interaction warning does real harm, and the app is not a medical device. The roadmap also asked for local search ("SQLite FTS5 + compact embeddings < 25 MB").

The edge already has a `SUPPLEMENT_INFO` request type, a `SupplementFactSheet` contract and an auditor that rejects dose language (SAF-6) and missing disclaimers (SAF-5). No specialist is registered for it, so it answers 422 `unsupported_request_type`.

## Decision

### Curated content only, no generated sheets

- Every sheet and article lives in `shared/contracts/catalog/knowledge/<locale>.json` (the `KnowledgeContent` contract, `edge/src/core/contracts/knowledge-content.ts`, exported to `shared/contracts/schemas/KnowledgeContent.schema.json`). It is the single source of truth: the apps bundle it and work offline.
- A sheet is exactly a `SupplementFactSheet`, plus an `id`, the SAF-5 topics with a specific concern for that compound (`disclaimer_flags`: `PREGNANCY`, `BREASTFEEDING`, `ANTICOAGULANTS`), `sources` and a `review` record. An article has `id`, `title`, `summary`, `paragraphs`, `tags`, `sources` and `review`.
- No model writes a fact sheet. `SUPPLEMENT_INFO` stays unsupported on the edge (422), pinned by `edge/tests/agents/orchestrator.test.ts`.
- Content is es-ES, one file per locale, so it is i18n-ready.

### Safety gate in CI

`edge/tests/contracts/knowledge_content.test.ts` runs on every change:

- The file parses strictly against `KnowledgeContent`.
- Every string in the file goes through the auditor's own SAF-6 check (`doseLanguageViolations`). A planted dose such as "500 mg al día" is proven to fail it.
- Every sheet goes through `auditArtifact('SUPPLEMENT_FACT_SHEET', …)` and must be `APPROVED` with the disclaimers its flags require. A curated sheet is shown to every profile, so it must also pass with all four disclaimers required.
- Ids are unique, no evidence level is `HIGH`, every item cites at least one source, and the urgent-care article names every red flag of rules-v1 §2.1, as `evaluateTriage` reads it.

The Kotlin mirror (`shared/.../knowledge/KnowledgeContent.kt`) decodes the same file strictly, and a jvmTest checks it against the exported JSON Schema and repeats the structural rules.

### Editorial review workflow

- Every item carries `review.status`: `DRAFT`, or `REVIEWED` with `reviewed_by` and an ISO `reviewed_on`. A `DRAFT` carries neither.
- The apps show `DRAFT` items with a visible "pending clinical review" label.
- Nothing is clinically reviewed until Phase 10, so everything ships as `DRAFT`. A reviewer changes the status in the file; the CI gate runs again on that change.
- Evidence levels are conservative. `MODERATE` only where consistent clinical trials exist for menstrual or pelvic pain (omega-3 and ginger for primary dysmenorrhea); everything else is `PRELIMINARY`. Sources carry a URL only when it was checked to resolve.

### On-device search

- Search is on-device full-text over the curated content, with accent and case folding, so "curcuma" finds "Cúrcuma".
- Compact embeddings are deferred. The corpus is under 50 short documents, and keyword search covers it. An on-device embedding model would add megabytes to the app and a second ranking path to test and explain.
- Revisit this above roughly 200 documents.
- Search queries are never stored or sent anywhere.

## Consequences

- Fact sheets cannot answer free questions. The content team adds a sheet by editing the JSON, and CI blocks any dose language or missing disclaimer before it ships.
- Adding a locale means adding `<locale>.json`. The gate runs per file.
- The `KnowledgeContent` contract is shared by three sides. Changing it means updating Zod, the exported schema, the Kotlin mirror and their tests in one change.
- Unique ids and unique flags are refinements that JSON Schema cannot express; the Zod schema and the Kotlin `init` blocks enforce them.
