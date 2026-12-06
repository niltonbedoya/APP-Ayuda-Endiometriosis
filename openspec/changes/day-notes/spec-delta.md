# Spec delta: day notes

New product requirements. The client's words are quoted verbatim from [`odd/tasks/client-improvements.md`](../../../odd/tasks/client-improvements.md) (`S4`); the shared rule `DayNoteRules` pins the deterministic parts.

## Product requirements

| # | Requirement | Milestone |
|---|-------------|-----------|
| DN1 | **Ring entry.** "Al pulsar sobre un segmento de día, debe desplegarse un bocadillo (popover/desplegable) que permita introducir, guardar, editar y visualizar notas rápidas asociadas a ese día concreto." Tapping a segment of the cycle ring opens a bottom sheet for the date of that cycle day. The tap maps to the day exactly as the ring draws it: segment 1 starts at the top and days run clockwise. A tap in the middle or outside the ring opens nothing. Future days of the cycle may get a note too. | PR-1 |
| DN2 | **Accessible entry.** A visible "Nota de hoy" button (at least 48 dp / 44 pt, fits at 320 dp and 200 % font scale) under the ring opens today's note. It is the TalkBack and VoiceOver path. | PR-1 |
| DN3 | **Calendar entry.** "Al seleccionar un día, abrir un desplegable para añadir, editar y consultar notas vinculadas a esa fecha." A selected day's detail card shows that date's note, if any, and an "Añadir nota" or "Editar nota" button that opens the same sheet. | PR-1 |
| DN4 | **The sheet.** Title: the long date. A multi-line text field with a counter (`x/500`), "Guardar", "Borrar nota" (only when the day has a note) and a way to close. Saving or deleting closes it; a note over the limit shows a calm message and cannot be saved; closing discards the draft. | PR-1 |
| DN5 | **One note per date.** A date holds at most one note. The text is trimmed, at most 500 characters counted in Unicode code points, and saving an empty note deletes it (`DayNoteRules.decide`). | PR-1 |
| DN6 | **Privacy.** Day notes live only on the device, in the encrypted database (PRIV-1), and are erased with "Borrar mis datos". They are never sent to the edge, never part of an `AgentRequest` and not part of the "Exportar mis registros" CSV or PDF. The privacy policy, the records of processing and the DPIA say so. | PR-1 |
| DN7 | **Language.** Copy is calm es-ES from string resources and follows the WEL-6 glossary: no disease or diagnostic words. The note text is the user's own content and is never matched against a word list. | PR-1 |

## Deterministic rules (shared, `com.ayudaendo.shared.note`)

| Rule | Behaviour |
|------|-----------|
| Trim | The note is saved without leading or trailing whitespace. |
| Length | `DayNoteRules.length` counts Unicode code points (an emoji counts once, like Swift `unicodeScalars.count`). The limit is `MAX_LENGTH` = 500. |
| Decision | `decide(raw)`: empty after trimming = `DELETE`; over the limit = `TOO_LONG` (nothing is stored); otherwise `SAVE` with the trimmed text. |

## Storage

| Platform | Table `day_notes` |
|----------|-------------------|
| Android (Room schema 9, `MIGRATION_8_9`) | `date` TEXT primary key (ISO local date), `text` TEXT, `updated_at` INTEGER (epoch milliseconds) |
| iOS (schema v9) | the same three columns |

The migration is additive: no existing table or row is touched.
