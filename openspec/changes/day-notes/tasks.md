# Milestones: day notes (TDD)

One PR of about 400 changed lines on `feat/day-notes`. Strict RED → GREEN → REFACTOR: write the failing tests named below and observe RED, implement until they pass, then run the full suites (`:shared:jvmTest`, `:androidApp:testDebugUnitTest`, lint, edge `typecheck` and Vitest; iOS on CI).

Specs: [`spec-delta.md`](spec-delta.md). Feature document: [`odd/tasks/client-improvements.md`](../../../odd/tasks/client-improvements.md) (T2, S4).

## PR-1: Day notes (T2)
- **RED first (shared):** `DayNoteRulesTest`: trim, 500 allowed and 501 refused, an emoji counts once, an empty or blank note deletes.
- **RED first (Android):** the 8 to 9 migration keeps every row and creates `day_notes`; repository save, read, edit, delete and observe; erase removes notes; the ring geometry maps a tap to its day and the middle to nothing; the sheet view model (open, draft, save, delete, too long, failed write); Home ring tap and "Nota de hoy" open the sheet of the right date; Calendario shows and edits the selected day's note; saving an empty note deletes it; `UiFitTest` at 320 dp and 200 %; no edge or export code reads the notes.
- **RED first (iOS):** schema v9 migration and repository (`DayNoteRepositoryTests`), erase (`DeviceDataEraserTests`, `EncryptedDatabaseTests`), `DayNoteRulesTests` against the shared rule, the ring tap mapping, and the new Android keys in `AndroidStringKeys`.
- **Docs and legal:** the privacy policy (`edge/src/legal/documents.ts`), the records of processing and the DPIA describe the new local data; the legal test and the WEL-6 scan stay green.
- **Exit:** `:shared:jvmTest`, Android unit tests, lint, edge Vitest and typecheck green.
