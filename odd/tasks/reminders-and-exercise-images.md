# Exercise illustrations and personal reminders

Objective: show a simple posture illustration for every catalog exercise, and add personal reminders (name, times, days, alert) with a local log of what was marked done and a PDF export of that log.
Branches: `feat/exercise-illustrations`, `feat/reminders-shared`, then `feat/reminders-android`, `feat/reminders-ios`. Delivery strategy: auto-chain, one PR per unit (about 400 changed lines, generated assets excluded). Test runners: `./gradlew :shared:jvmTest :androidApp:testDebugUnitTest`, edge Vitest, iOS on macOS CI (`gh workflow run ios.yml --ref <branch>`).

## Specs

- **S1. Exercise illustrations.** User: "que le añadas una imagen a los ejercicios más o menos de cómo hay que hacerlo. Es decir, el momento que elijas hacer un ejercicio, que le muestre una imagen sencilla de cómo debe posicionarse y todo esto en la parte de los ejercicios."
  - Every exercise of `shared/contracts/catalog/exercises.json` has one simple, calm line illustration of its key position. Android: a VectorDrawable. iOS: a vector asset. Both come from one source.
  - The illustration shows on the exercise card in "Movimiento" and on the set timer card, the moment the user starts the exercise.
  - It never replaces the posture cues: the text stays. For TalkBack and VoiceOver the image is decorative, because the name and cues already say everything.
  - A test fails when a catalog id has no illustration, on each platform.
  - There is no text inside the images. They use the theme colors and read well in light and dark mode.
- **S2. Reminder settings.** User: "en la parte de los recordatorios en configuración, que primero permitas poner la cantidad de medicamentos que ella quiera recordar, a qué horas debe tomar y a qué horas quiere que salga la alarma y qué días. Entonces créame una pestaña de configuración para los recordatorios donde pueda ponerle nombre a cada uno".
  - Settings gets a "Recordatorios" screen: a list of any number of reminders, plus add, edit and delete.
  - Each reminder has a name the user types, one or more times of day, the days of the week, and when the alert fires. The alert is at the time itself or 5, 10, 15, 30 or 60 minutes before it.
  - The name is required, at most 60 characters, trimmed. A reminder needs at least one time and one day.
  - The existing daily check-in reminder stays as it is.
- **S3. Notify and record on approval.** User: "que le vaya recordando el sistema para que registre también cuando se toma"; clarification: "nosotros lo tomamos como un recordatorio del que guardamos registro cuando lo haga, pero el nombre al recordatorio lo pondrá el usuario como quiera … no es muy diferente de una alarma, solo que nosotros guardamos registro de ella cuando el usuario lo apruebe".
  - At each alert time the system shows a notification with the reminder's name and its time, and a "Hecho" action.
  - The app also lists today's occurrences with a "Hecho" button.
  - A log entry is written only when the user taps "Hecho". It stores the reminder name at that moment, the scheduled date and time, and the time it was marked. A wrong tap can be undone the same day.
  - Notifications survive a reboot and a time zone or clock change. Deleting a reminder cancels its alerts and keeps its past log entries.
- **S4. PDF export.** User: "y luego lo pueda pasar a un PDF y pasárselo a un médico si fuera necesario".
  - A "Exportar recordatorios" action produces a plain-table PDF, "Mis recordatorios", for a chosen range (the last 90 days by default). The columns are date, scheduled time, name, and marked time.
  - There is no summary, percentage, adherence figure or interpretation.
  - It follows the records-export file rules of M2: one temporary folder, the system share sheet only, deleted before each export, when sharing ends (iOS), when the screen opens, at app start and on erase.
- **S5. Language.** User: "no pongas medicación, pon recordatorio y ya esta".
  - No user-facing string, notification channel, store text or doc uses "medicación", "medicamento", "pastilla", "dosis" or any drug term. The feature is "Recordatorios" and "Recordatorio".
  - The WEL-6 and WEL-4 language tests scan the new strings. A test also pins that none of those words appears in strings.xml or Localizable.xcstrings.
  - The name the user types is user content: it is shown only on the device and is never checked or rewritten.
- **S6. Privacy.**
  - Reminders and their log live only on the device, in the encrypted database (PRIV-1), and are erased with "Borrar mis datos".
  - They are never sent to the edge or included in any `AgentRequest`. They are not part of the "Exportar mis registros" CSV or PDF.
  - The privacy policy and the records-of-processing describe the new local data. No data type collected by the edge changes.

## Tasks

| ID | Specs | Unit | Route | Status | Commit |
|----|-------|------|-------|--------|--------|
| T1 | S1 | Exercise illustrations, Android and iOS, from one SVG source | delegated (parallel unit, writer A) | done | `449378c`, `e52183a` (PR #26) |
| T2 | S2, S3, S4, S5 | Shared KMP `reminder` rules: validation, occurrence and alert times, log row and PDF column rules, plus a golden vector | delegated (writer B) | done | `d39ab33`, `051b258` |
| T3 | S2, S3, S4, S5, S6 | Android: encrypted tables and migration, scheduling, notification action, settings screens, today list, PDF, erase | delegated (parallel unit, writer C) | done | `8d5bef0` data, `b096e0d` scheduling, `0087b9f` iOS column names, `24de687` UI, `b608e1c` PDF and erase |
| T4 | S2, S3, S4, S5, S6 | iOS: GRDB tables and migration, UNUserNotificationCenter scheduling (64 pending limit), action, screens, PDF, erase | delegated (parallel unit, writer D) | done | `f9f4063`, `7a2e13f`, `ecd0d31`, `9872e1c` (`feat/reminders-ios`) |
| T5 | S6 | Legal text in `edge/src/legal/`, records of processing, DPIA note, launch checklist | inline | pending | |

Route evidence:
- T1 and T2 run in parallel: disjoint surfaces, each several files.
- T3 and T4 run in parallel after T2 merges. Their surfaces are disjoint (android/ and ios/).

## Log

- L1 (2026-11-29, user, verbatim): "Bueno, necesito que hagas una cosa, que le añadas una imagen a los ejercicios más o menos de cómo hay que hacerlo. Es decir, el momento que elijas hacer un ejercicio, que le muestre una imagen sencilla de cómo debe posicionarse y todo esto en la parte de los ejercicios. Y necesito que en la parte de los recordatorios en configuración, que primero permitas poner la cantidad de medicamentos que ella quiera recordar, a qué horas debe tomar y a qué horas quiere que salga la alarma y qué días. Entonces créame una pestaña de configuración para los recordatorios donde pueda ponerle nombre a cada uno y que le vaya recordando el sistema para que registre también cuando se toma la medicación y luego lo pueda pasar a un PDF y pasárselo a un médico si fuera necesario."
- L2 (2026-11-29, user, verbatim answer to the WEL-4 question): "La medicación no es algo de la app, nosotros lo tomamos como un recordatorio del que guardamos registro cuando lo haga, pero el nombre al recordatorio lo pondrá ell usuario como quiera, no pongas medicación, pon recordatorio y ya esta, no es muy diferente de una alarma, solo que nosotros guardamos registro de ella cuando el usuario lo apruebe"
- L3 (2026-11-29): decision. Generic personal reminders, which keep WEL-4, WEL-6 and the store position unchanged. The alert is an offset before the time, so "a qué horas debe tomar" is the time and "a qué horas quiere que salga la alarma" is the alert.
- L4 (2026-11-29): T2 done on `feat/reminders-shared` (`f3f7165` docs, `d39ab33` shared rules, `051b258` edge scan). Covers S2 (validation), S3 (occurrences, alerts across midnight, `nextAlerts` for the 64-pending iOS limit, idempotent mark, same-day undo), S4 (PDF rows and columns, 90-day default) and S5 (word list in `reminder_rules.json`, scanned by the edge `wellness_language` test). Decisions: name length counts Unicode code points; log moments are local day + minute, no instant; `nextAlerts` is strictly after the given minute. RED: unresolved `reminder` references in the new commonTest files; vector and edge scan proved by mutation. GREEN: `./gradlew :shared:jvmTest` 319 tests, 0 failures; edge `npm run typecheck` clean, `npx vitest run` 878 passed. Spec: `openspec/changes/personal-reminders/`.
- L5 (2026-11-29): T3 done on `feat/reminders-android` (`8d5bef0`, `b096e0d`, `0087b9f`, `24de687`, `b608e1c`). Covers S2 (editor with the shared validation, 60 code points with a counter, times through a dialog that falls back to one HH:MM field below 360 dp or at 1.3x font, L M X J V S D toggles read in full by TalkBack, six alerts), S3 (Room version 8 `reminders` and `reminder_log` with the iOS column names, one AlarmManager alarm per reminder, exact when allowed and otherwise inexact with a settings note, rescheduled on boot, time, time zone, package replaced and exact-permission changes, "Recordatorios" channel, "Hecho" action through a goAsync receiver, today list with Hecho and Deshacer), S4 ("Mis recordatorios" PDF with the shared rows, the export temp folder, FileProvider and share sheet, never in "Exportar mis registros"), S5 (the reminders strings mirror the iOS catalog key for key, plus two Android-only keys `reminders_exact_off` and `reminders_exact_open`) and S6 (encrypted database only; erase clears both tables and cancels every alarm). RED: unresolved references for storage, alarms, view models, exporter and the eraser parameter; failing column and order tests before the iOS column mirror. GREEN: `./gradlew :shared:jvmTest :androidApp:testDebugUnitTest :androidApp:lintDebug :androidApp:assembleDebug` passed (shared 319, Android 345 tests, 0 failures; lint has no errors); edge `npx vitest run tests/invariants` 313 passed. Not checked on a real device: exact-alarm timing, Doze, OEM battery limits and the system share sheet.
- L6 (2026-11-29): T4 done on `feat/reminders-ios`. Commits: `f9f4063` data (schema v8: `reminders` and `reminder_log` in the SQLCipher database, the log keyed by `occurrence_key` with a name snapshot, kept when a reminder is deleted), `7a2e13f` scheduling (non-repeating `UNCalendarNotificationTrigger` requests prefixed `reminder.`, at most 64 pending with one slot kept for the check-in reminder, refilled on active, save, delete, delivery, action, time-zone and significant time change; the "Hecho" action marks in the background; erase cancels every reminder notification), `ecd0d31` UI (Settings > Recordatorios, Hoy with Hecho and Deshacer, list, editor), `9872e1c` PDF "Mis recordatorios" (the records export renderer and its temporary folder, 90-day default). Covers S2-S6 on iOS. RED: the new test classes did not compile before their types existed. GREEN: iOS CI run 46251726790 succeeded (185 tests, 3 keychain tests skipped, 0 failures; `testReminderRulesVectors` passed); edge `npx vitest run tests/invariants` 313 passed. Not verified: behaviour on a real device.
- L7 (2026-11-29): T1 merged in PR #26 after a fix of a lost Swift interpolation backslash (`e52183a`). An independent verifier read both reminder branches and ran the Android migration, reminder, eraser and export tests in a fresh clone (98 tests, 0 failures): no blockers. Advisories kept as follow-ups: the Android process clock keeps its start zone (already true at main), and on Android an in-app Hecho or a delete does not dismiss a notification already shown (iOS does). Android CI first failed on `aTappedNotificationOpensTheRemindersScreen` (it checked "Hoy" before it loaded); fixed in `ac073fd`. PR #27 (Android) merged.
