# Proposal: day notes

Marea gets **day notes**: a quick free-text note the user writes for one calendar date. She opens it from a day of the cycle ring on "Hoy" or from a selected day in "Calendario", and can write, save, edit, read and delete it.

- Source: the client's change request, verbatim, in [`odd/tasks/client-improvements.md`](../../../odd/tasks/client-improvements.md) (`S4`, task T2).
- Requirement changes: [`spec-delta.md`](spec-delta.md).
- Milestones: [`tasks.md`](tasks.md).

## Why

The client asked: "Al pulsar sobre un segmento de día, debe desplegarse un bocadillo (popover/desplegable) que permita introducir, guardar, editar y visualizar notas rápidas asociadas a ese día concreto." and, for the calendar, "Al seleccionar un día, abrir un desplegable para añadir, editar y consultar notas vinculadas a esa fecha."

A segment of the ring is a small target, so "Hoy" also gets a visible "Nota de hoy" button: it is the path for TalkBack and VoiceOver and for anyone who misses a thin segment.

## What changes

| Area | Change | Milestone |
|------|--------|-----------|
| Shared rule | New `shared/.../note/DayNoteRules`: trim, at most 500 characters (Unicode code points), an empty note deletes the day's note | PR-1 |
| Android | Room schema 9 with `day_notes` and `MIGRATION_8_9`, the repository, the note sheet, the ring tap, "Nota de hoy", the calendar day card, erase | PR-1 |
| iOS | Schema v9 with `day_notes` in the encrypted SQLite wrapper, the repository, the same sheet and entry points, erase | PR-1 |
| Legal | The privacy policy, the records of processing and the DPIA describe the new local data | PR-1 |

## What does not change

- Nothing about day notes reaches the edge or any `AgentRequest`, and "Exportar mis registros" (CSV and PDF) does not include them.
- The optional note of a check-in stays as it is; a day note is a separate, free-standing text.
- No data type collected by the edge changes, and the legal version number stays as it is.
