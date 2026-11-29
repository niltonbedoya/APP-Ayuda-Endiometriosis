# Spec delta: personal reminders

New product requirements. The user's words are quoted verbatim from [`odd/tasks/reminders-and-exercise-images.md`](../../../odd/tasks/reminders-and-exercise-images.md); the shared rules and their golden vector `shared/contracts/vectors/reminder_rules.json` pin the deterministic parts.

## Product requirements

| # | Requirement | Milestone |
|---|-------------|-----------|
| RM1 | **Reminder settings.** User: "en la parte de los recordatorios en configuración, que primero permitas poner la cantidad de medicamentos que ella quiera recordar, a qué horas debe tomar y a qué horas quiere que salga la alarma y qué días. Entonces créame una pestaña de configuración para los recordatorios donde pueda ponerle nombre a cada uno". Settings gets a "Recordatorios" screen: a list of any number of reminders, plus add, edit and delete. Each reminder has a name the user types, one or more times of day, the days of the week, and when the alert fires: at the time itself or 5, 10, 15, 30 or 60 minutes before it. The name is required, at most 60 characters, trimmed. A reminder needs at least one time and one day. The existing daily check-in reminder stays as it is | PR-1, PR-2, PR-3 |
| RM2 | **Notify and record on approval.** User: "que le vaya recordando el sistema para que registre también cuando se toma"; "nosotros lo tomamos como un recordatorio del que guardamos registro cuando lo haga, pero el nombre al recordatorio lo pondrá el usuario como quiera … no es muy diferente de una alarma, solo que nosotros guardamos registro de ella cuando el usuario lo apruebe". At each alert time the system shows a notification with the reminder's name and its time, and a "Hecho" action. The app also lists today's occurrences with a "Hecho" button. A log entry is written only when the user taps "Hecho"; it stores the reminder name at that moment, the scheduled date and time, and the time it was marked. A wrong tap can be undone the same day. Notifications survive a reboot and a time zone or clock change. Deleting a reminder cancels its alerts and keeps its past log entries | PR-1, PR-2, PR-3 |
| RM3 | **PDF export.** User: "y luego lo pueda pasar a un PDF y pasárselo a un médico si fuera necesario". A "Exportar recordatorios" action produces a plain-table PDF, "Mis recordatorios", for a chosen range (the last 90 days by default). The columns are date, scheduled time, name, and marked time. There is no summary, percentage, adherence figure or interpretation. It follows the records-export file rules of M2: one temporary folder, the system share sheet only, deleted before each export, when sharing ends (iOS), when the screen opens, at app start and on erase | PR-1, PR-2, PR-3 |
| RM4 | **Language.** User: "no pongas medicación, pon recordatorio y ya esta". No user-facing string, notification channel, store text or doc uses "medicación", "medicamento", "pastilla", "dosis" or any drug term. The feature is "Recordatorios" and "Recordatorio". The WEL-6 and WEL-4 language tests scan the new strings, and a test pins that none of those words appears in strings.xml or Localizable.xcstrings. The name the user types is user content: it is shown only on the device and is never checked or rewritten | PR-1 |
| RM5 | **Privacy.** Reminders and their log live only on the device, in the encrypted database (PRIV-1), and are erased with "Borrar mis datos". They are never sent to the edge or included in any `AgentRequest`, and they are not part of the "Exportar mis registros" CSV or PDF. The privacy policy and the records of processing describe the new local data. No data type collected by the edge changes | PR-2, PR-3, PR-4 |

## Deterministic rules (shared, `com.ayudaendo.shared.reminder`)

All moments are **local wall-clock time**: a day is an epoch day (1970-01-01 = 0), a time is a minute of the day (0..1439), and a weekday is ISO (1 = Monday .. 7 = Sunday). Each app turns a moment into an instant with the device's current time zone and reschedules after a reboot, a time zone change or a clock change. No instant or zone is stored.

| Rule | Behaviour |
|------|-----------|
| Name | Trimmed. Required (`NAME_REQUIRED`). At most 60 Unicode code points (`NAME_TOO_LONG`), so an emoji counts once on both apps. Never matched against any word list |
| Times | At least one (`NO_TIMES`), each in 0..1439 (`TIME_OUT_OF_RANGE`), saved deduplicated and ascending |
| Days | At least one (`NO_DAYS`), each in 1..7 (`DAY_OUT_OF_RANGE`), saved deduplicated and ascending |
| Errors | All found are reported at once, in the order above |
| Alert | `AlertOffset`: `AT_TIME`, `MIN_5`, `MIN_10`, `MIN_15`, `MIN_30`, `MIN_60`. The alert moment is the scheduled minute minus the offset; when that crosses midnight it falls on the previous day (00:20 with `MIN_60` alerts at 23:20 the day before) |
| Next alerts | `nextAlerts(reminders, fromDay, fromMinute, limit)`: alert moments strictly after the given minute, by alert moment, then scheduled moment, then reminder id. iOS schedules the next 64 (`IOS_PENDING_LIMIT`); Android schedules the next alert of each reminder and the following one when it fires |
| Occurrence key | `<reminderId>:<epochDay>:<minuteOfDay>`, shared by an occurrence and its log entry; the stored log keeps it unique |
| Log entry | Reminder id, name at that moment, scheduled day and minute, marked local day and minute. Marking an occurrence that has an entry keeps the first one. Undo is allowed only on the scheduled day |
| PDF rows | Entries scheduled inside the range (default: the last 90 days, today included, as "Exportar mis registros"), by scheduled date, then time, then name, then reminder id; one row per occurrence. Columns `date`, `scheduled_time`, `name`, `marked_time`: ISO date, `HH:mm`, the name as marked, and `HH:mm` prefixed with its ISO date when marked on another day. No aggregate |
| Words (RM4) | `ReminderLanguage.FORBIDDEN_TERMS`: medicación, medicamento, pastilla, dosis, fármaco, comprimido, cápsula. Whole words, case and accents folded, Spanish inflections, the same rules as the WEL-6 glossary matcher. The edge test `wellness_language` reads the list from `reminder_rules.json` and scans strings.xml and Localizable.xcstrings |

## Invariants

No invariant changes. WEL-4 and WEL-6 apply to every new string; PRIV-1 applies to the new tables.
