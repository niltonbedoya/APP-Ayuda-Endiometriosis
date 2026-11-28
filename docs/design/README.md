# Design direction — "Marea" (proposal v0)

Status: proposal, pending owner approval. Tokens below are the seed for `ui/theme` (Compose) and `DesignSystem` (SwiftUI).

## Who and when

People with endometriosis, often opening the app tired, in pain, or lying down. The primary job is a check-in done with one thumb in under 30 seconds; the second job is "what should I expect this week and what helps today".

## Concept

The cycle as a tide: it rises and falls, it can be read ahead. Calm and warm, never clinical-white, never baby-pink "femtech".

**The one memorable element: the cycle ring.** The home screen is a circular dial with one segment per cycle day, filled with each day's traffic-light result, and a hatched arc for the projected risk window. Everything around it stays quiet.

## Color

| Token | Hex | Role |
|-------|-----|------|
| `ink` | `#2A2238` | Text, icons, dark surfaces (aubergine-ink, not tinted black) |
| `mist` | `#F2EFF4` | App background (cool lilac-grey, avoids the cream default) |
| `berry` | `#8E3B67` | Brand primary: buttons, selection, ring outline |
| `sage` | `#6F9580` | Food and movement accents |
| `status.green` | `#4F8A6B` | Green day — always with icon + "Día tranquilo" |
| `status.yellow` | `#C98A1E` | Yellow day — always with icon + "Día de cuidado" |
| `status.red` | `#B83A4B` | Red day — always with icon + "Día de crisis" |
| `alert` | `#9E1B2F` on `#FFFFFF` | Red-flag emergency screen only |

Status colors never appear as decoration and are never the only signal (icon + label always). The cycle ring is the one place without room for an icon per day, so its segments also encode severity by thickness: crisis days are drawn at the full stroke, care days at 72 %, calm days at 50 % and unlogged days as a 30 % hairline (`ringSegmentWeight`). The ring is announced as one summary sentence, and today's status is always shown next to it as icon + label, which stays the primary source. Calendar cells carry the status icon inside the cell and say the status in their accessibility label. Dark theme derives from `ink` surfaces with `mist` text; contrast checked to WCAG 2.2 AA.

### Derived tokens (Android `ui/theme/Color.kt`, iOS must mirror)

Light: `paper` `#FCFBFD` (cards), `ink.muted` `#5B5168` (secondary text, 6.5:1 on mist), `outline` `#857C92` (3.8:1 on paper), `outline.variant` `#D9D3DF` (decorative dividers), `berry.container` `#F3DCE8` / `on` `#3E0F2A`, `sage.container` `#DCE9E1`. Status glyphs sit on a filled status shape: white on green (4.0:1) and red (5.6:1), `ink` on yellow (5.2:1).

Dark: background `#211B2C`, surface `ink` `#2A2238`, raised surface `#362D46`, text `mist` (13.3:1 on surface), muted `#CBC3D4` (8.9:1), outline `#9A90A8` (5.0:1), primary `#F0A8CB` with `#4A1235` on it (7.8:1), status `#7BC09B` / `#E3B04B` / `#F08A98` (all ≥ 6.3:1 on surface) with dark glyphs. The emergency screen keeps `alert` `#9E1B2F` with white (7.9:1) in both themes on purpose.

### Shapes

Corner radius grows with the element's importance and shrinks with how often it repeats: calendar cells 6 dp, option chips 10 dp, cards 20 dp, hero panels 32 dp, actions are pills. Traffic-light icons differ in silhouette too: green circle with a check, yellow triangle with "!", red cut-corner octagon with "!".

## Fit rules (S7)

Nothing overflows its container and nothing is oversized:

- No fixed heights on anything that holds text; only minimums (48 dp touch targets, 56 dp primary buttons). Text wraps; buttons grow with their label.
- One documented exception to the 48 dp width: calendar day cells. Seven columns across a 320 dp phone leave about 40 dp each, so cells take an equal share of the width and keep a height of at least 48 dp. This still meets WCAG 2.2 SC 2.5.8 Target Size (Minimum), which asks for 24 × 24 CSS px or enough spacing, and the cells sit in a fixed grid with gaps, so no two targets overlap. Tested by `UiFitTest.calendarDayCellsAreTaggedLabelledAndAtLeast48dpTall`.
- Every screen body scrolls; the scaffold insets are applied outside the scroll so content can never hide under the bottom bar.
- Option sets wrap onto new rows (`FlowRow`), never scroll sideways.
- The cycle ring scales with the available width (capped at 320 dp).
- Bottom-navigation labels stay on one line inside their item, shrinking only as much as needed at large font scales (never below 11 dp).
- Every screen has previews at font scale 1.0 and 2.0 and in dark theme, and Robolectric tests at 320 × 568 dp and 200 % font scale assert that primary actions are reachable and inside the screen and that labels are laid out without clipping.
- Dialogs are separate windows, so a density override in the test does not reach them. Dialog fit tests raise the device font scale instead (`RuntimeEnvironment.setFontScale(2f)`), and they check that the text really renders at 200 %. Confirmation bodies scroll (`EraseConfirmDialog`), so long copy never clips.
- Destructive actions always ask first in a dialog. The destructive button is never the default and is colored as an error. "Cancelar" is always present.

## Type

One family: **Atkinson Hyperlegible Next** (SIL OFL), chosen because it was designed for legibility under low vision, which also helps someone reading through pain or fatigue. Scale: 13 / 15 / 17 (body) / 22 / 28 / 40. Weights 400, 600, 700. Respect Dynamic Type and Android font scaling up to 200 %.

## Layout

```
┌──────────────────────────┐
│ Día 23 del ciclo         │
│ Fase lútea: antes de la  │  ← current phase, plain words
│ regla                    │
│        ╭──────╮          │
│      ╱  cycle  ╲         │  ← cycle ring (signature)
│      ╲  ring   ╱         │
│        ╰──────╯          │
│ Previsto para hoy:       │  ← or "Registrado hoy" after a check-in
│ ▲ Día de cuidado         │
│ Días con más riesgo:     │
│ dentro de 4 a 8 días     │
│ [ Registrar cómo estoy ] │  ← single primary action
│ Hoy · … · Ajustes        │  ← bottom navigation
└──────────────────────────┘
```

The bottom navigation only lists destinations that exist: **Hoy · Calendario · Comida · Movimiento · Ajustes** since Phase 6. Five items do not fit a 320 dp screen with Material 3 `NavigationBar` spacing (about 57.6 dp per item, while "Movimiento" needs 59 dp at the 11 dp label floor), so the app uses its own `BottomBar`: same surface, insets, 80 dp height and selectable group, without the 8 dp gaps (64 dp per item).

## Comida (Phase 5)

A weekly anti-inflammatory menu, always framed as ideas, never as medical advice.

- **Proposal first (HITL).** "Crear mi menú de 7 días" (optional "Cocinar por lotes") asks the edge planner for one plan with a projected phase per day: day 1 is today, days 2–7 come from the on-device cycle projection. The answer is shown as "Propuesta de menú". It becomes the active menu only after "Usar este menú"; "Descartar" drops it. A new proposal never replaces the active menu until it is chosen.
- **Meals.** Each meal shows its name, ingredients and five digestive-tolerance chips, always icon + label: gluten, lácteos/caseína, legumbres/lectinas ("Con …" with a dot, "Sin …" with a check) and histamina / FODMAP levels ("baja/media/alta", a check only for low). They inform; they never block a meal. Seasonality notes follow the days.
- **Grocery list.** Derived on the device from the enabled days of the active menu (SAF-4), grouped by aisle, with checkboxes that persist. The server's list is never shown.
- **Replacing a meal.** Tap a meal (1), "Cambiar este plato" (2), type one message such as "sin lácteos" (the field takes focus by itself), "Enviar" (3). The answer comes back as a proposal showing only the changed day, with the new meal marked "Plato nuevo" (star icon + label, thicker outline), plus "Usar este menú" or "Mantener mi menú actual". If the edge falls back, the copy is "No hemos podido cambiar el plato ahora. Tu menú sigue igual."
- **Waiting and failures.** No spinner: a calm line says what is happening ("Puede tardar hasta dos minutos"). Offline, timeout and unavailable each get their own plain sentence and "Reintentar". No server or model text is ever shown.
- **Safety.** On-device triage runs on today's check-in, its note and the message before anything is sent; a red flag, or the edge's emergency redirect, opens the same emergency screen as the check-in.
- **Disclaimers (SAF-5).** When the local profile has pregnancy, breastfeeding or anticoagulants set, a card above the proposal or the active menu shows one plain sentence per flag (text, never color alone). It comes from the shared triage rule on the device, so it shows offline and before anything is sent.
- **Privacy copy.** The generate card says what leaves the phone: today's check-in values, the cycle phases and whether pregnancy, breastfeeding or anticoagulants were set (plus the menu and the message when replacing a meal), never the name, notes or history; our server keeps nothing and passes the summary to an external AI service (currently Google Gemini) to prepare the menu, and the menu itself is stored only on the phone. The consent screen (version 2, whose explicit consent covers this sending) and Ajustes > Privacidad say the same, and the storage-recovery screen says no copy of the records exists on the server; everything else works offline. Anyone who accepted consent version 1 is asked again on the next launch.
- **Fit.** The meal dialog body scrolls; chips wrap in a `FlowRow`; grocery rows and meals are at least 48 dp tall. Tested at 320 dp and 200 % text by `UiFitTest` (intro, proposal with disclaimers, active menu, grocery list, notices) and `DialogFitTest` (meal dialog and message field).

Home reads the on-device cycle engine (`docs/architecture/cycle-engine-v1.md`) through `ObserveCycleForecastUseCase`, fed with the profile and the last 180 days of check-ins:

- **Cycle day and ring.** The day comes from the engine's current cycle start, which moves when a check-in records the start of a new period. The ring has one segment per day of the estimated cycle length; when the cycle runs longer than that, it grows to today so today always has a segment.
- **Today's status.** After a check-in, the recorded traffic light ("Registrado hoy"). Without one, the engine's projection, labelled "Previsto para hoy" in text and in the TalkBack label, always icon + label.
- **Risk window.** The highest-risk run in the next 14 days, counted from today ("Días con más riesgo: dentro de 4 a 8 días"), followed by "Es una estimación a partir de tus registros, no un diagnóstico."
- **Low confidence.** Below a confidence of 0.5 (for example, before three regular cycles are recorded) a calm note reads "Estimación inicial: mejorará a medida que registres más días."
- **Longer cycle.** An overdue cycle gets neutral copy with a next step (mark the bleeding in the check-in), never an alarm.

Left-aligned text, generous spacing, primary action always in the thumb zone. Check-in is a stack of four large controls (pain 0–10, energy 1–5, bloating, bleeding), no typing.

## Movimiento (Phase 6)

A session for today, built from a curated catalog, never a training plan.

- The modality comes from today's traffic light: RED is restorative (breathing, pelvic floor release, decompression, myofascial work); YELLOW and GREEN allow gentle progressive strength. Without a check-in today the session is restorative, with a calm prompt to register how you are.
- The default session works offline and without AI consent. "Personalizar" is offered only with today's check-in and the current consent; the answer is checked on the device and, if it does not pass, today's default session stays.
- Each exercise shows its name, the dose (time or repetitions), the sets and two or three posture cues, all from string resources. The model never writes copy the user reads.
- The set timer shows "Serie n de N", the seconds left and the phase as a word (work or rest), announced to TalkBack at each change. Repetition sets end with "Serie hecha".
- Every screen says to stop if the pain increases, and that Marea is not a medical device. Pregnancy, breastfeeding and anticoagulant notes appear when the profile has them.
- There are no videos yet; no button points to one.

## Guía (Phase 7)

Short articles and supplement fact sheets, always information, never a recommendation or a dose.

- **Where.** "Guía" is a destination, not a sixth tab: five is the bottom bar maximum at 320 dp (S7). Home reaches it through a quiet text entry below the single primary action "Registrar cómo estoy"; Ajustes has a "Guía" card with "Abrir la guía". Every guide screen has a back button and no bottom bar.
- **Content.** Everything comes from `shared/contracts/catalog/knowledge/es-ES.json`, bundled into the app at build time (no copy in `android/`). Only the chrome copy lives in string resources. Nothing is generated by a model.
- **List.** A search field, a line saying the search is neither stored nor sent, then "Artículos" and "Suplementos". Each item is one card (at least 48 dp): the title, the article summary or the evidence level, and the editorial label.
- **Search.** On the device, in memory, with accent and case folding by the shared text normalizer, so "curcuma" finds "Cúrcuma" and "SUENO" finds "El sueño y el dolor". Every word must appear. Title matches first, then summary, then body, then id. An empty query shows everything; no match shows a calm sentence with an example word.
- **Editorial label.** Every item still in DRAFT shows "Pendiente de revisión clínica" in a bordered label, in the list and on the detail, and TalkBack reads it.
- **Sheet detail.** Compound, the evidence level as a word ("Evidencia moderada", "Evidencia preliminar"), what is known, how it is absorbed, the precautions as a list, the mandatory disclaimer and the sources.
- **Profile notes (SAF-5).** When the profile has pregnancy, breastfeeding or anticoagulants and the sheet flags that topic, an "Importante para ti" card with a heavier outline comes first, one plain sentence per topic. It uses the same on-device profile rule as Comida and Movimiento.
- **No doses (SAF-6).** The screens show curated text only and never compose an amount, a frequency or a schedule. A test checks every sheet detail for dose words.
- **Sources.** Title, publisher and year; the URL is plain text and opens nothing. The urgent-care article links to nothing either: the emergency flow stays where it is.
- **Not a medical device.** Every guide screen ends with "Marea no es un dispositivo médico".
- **Fit.** Tested at 320 dp and 200 % text by `GuideFitTest` (list, no results, the longest sheet with every profile note, the longest article).

## Voice

Plain, validating, specific. "¿Cómo está tu dolor ahora?" not "Introduzca nivel de dolor". No guilt, no "deberías". Errors explain what happened and what to do next.

## Motion

One moment: the ring fills when a check-in is saved. Everything else is response-to-touch only. Respect reduce-motion. (Phase 2 ships without the fill animation; the ring updates in place.)
