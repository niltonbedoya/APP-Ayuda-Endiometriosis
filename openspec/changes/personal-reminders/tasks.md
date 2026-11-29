# Milestones: personal reminders (TDD)

Each milestone is one PR of about 400 changed lines; larger ones are chained. Every milestone follows strict RED → GREEN → REFACTOR: write the failing tests named below and observe RED, implement until they pass, then run the full suites (`:shared:jvmTest`, `:androidApp:testDebugUnitTest`, lint, edge `typecheck` and Vitest; iOS on CI).

Specs: [`spec-delta.md`](spec-delta.md). Feature document: [`odd/tasks/reminders-and-exercise-images.md`](../../../odd/tasks/reminders-and-exercise-images.md) (T2 to T5).

## PR-1: Shared rules and the language test (T2)
- **RED first (shared):** name trimmed, required, 60 code points; times and days deduplicated, sorted, in range, at least one; every error at once; alert across midnight; `nextAlerts` strictly after, in order, limited to 64; the occurrence key; idempotent mark; undo only on the scheduled day; PDF rows sorted inside the range with a dated cross-day mark; the S5 word matcher; golden vector `reminder_rules.json`.
- **RED first (edge):** `wellness_language` scans strings.xml and Localizable.xcstrings for the RM4 words read from the vector, and runs its language cases.
- **Exit:** `:shared:jvmTest` and edge Vitest green.

## PR-2: Android (T3)
- **RED first:** Room migration from the previous schema with the new reminder and log tables, encrypted; scheduling from `nextAlert` per reminder; reschedule on boot, time zone and clock change; the "Hecho" action writes one entry; delete cancels alerts and keeps entries; "Borrar mis datos" erases both tables; the PDF follows the M2 file rules; the new strings pass WEL-6 and RM4.

## PR-3: iOS (T4)
- **RED first:** GRDB migration with the new tables; at most 64 pending requests from `nextAlerts`; reschedule on launch, time zone and clock change; the "Hecho" action; erase; the PDF; the golden vector `reminder_rules.json` in `GoldenVectorTests`.

## PR-4: Legal and launch docs (T5)
- The privacy policy (`edge/src/legal/`), the records of processing and the DPIA note describe the new local data. The WEL-6 legal-text scan stays green.
