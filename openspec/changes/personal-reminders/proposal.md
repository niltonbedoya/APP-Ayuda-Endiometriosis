# Proposal: personal reminders with a local log

Marea gets **personal reminders**: the user names each one, picks its times, its days and when the alert fires, and taps "Hecho" when she does it. The app keeps a local log of those taps and can export it as a plain-table PDF, "Mis recordatorios", to share if she wants to.

- Source: the owner's request and clarification, verbatim, in [`odd/tasks/reminders-and-exercise-images.md`](../../../odd/tasks/reminders-and-exercise-images.md) (`L1`, `L2`).
- Requirement changes: [`spec-delta.md`](spec-delta.md).
- Milestones: [`tasks.md`](tasks.md).

## Why

The owner asked for reminders she can name and a record of when she acts on them, to show it to a doctor if she ever needs to. She then set the scope herself:

> "no pongas medicación, pon recordatorio y ya esta, no es muy diferente de una alarma, solo que nosotros guardamos registro de ella cuando el usuario lo apruebe"

So the feature is a **generic reminder**, like an alarm with a log. It does not know what the reminder is for. That keeps the wellness position of [ADR-0009](../../../docs/architecture/adr-0009-wellness-positioning.md) and the invariants WEL-4 and WEL-6 unchanged: the app never names a drug or a dose, and the name the user types is her own content, shown only on her device.

## What changes

| Area | Change | Milestone |
|------|--------|-----------|
| Shared rules | New `shared/.../reminder` package: name, times, days and alert validation; occurrences and alert moments across midnight; the next alerts in order (64 pending on iOS); the log and its undo rule; the PDF rows and columns; the S5 word list. Golden vector `reminder_rules.json` | PR-1 |
| Language test | The edge WEL-6 test also scans strings.xml and Localizable.xcstrings for the S5 words | PR-1 |
| Android | Encrypted tables and migration, alarm scheduling that survives reboot and time changes, the notification "Hecho" action, the "Recordatorios" settings screens, the day list, the PDF and erase | PR-2 |
| iOS | GRDB tables and migration, `UNUserNotificationCenter` scheduling within 64 pending requests, the action, the screens, the PDF and erase | PR-3 |
| Legal | The privacy policy and the records of processing describe the new local data | PR-4 |

## What does not change

- The daily check-in reminder stays as it is.
- Nothing about reminders reaches the edge or any `AgentRequest`, and "Exportar mis registros" does not include them.
- No data type collected by the edge changes.
