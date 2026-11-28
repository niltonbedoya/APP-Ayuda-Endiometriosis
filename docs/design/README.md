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
│ Hoy · día 23 del ciclo   │
│        ╭──────╮          │
│      ╱  cycle  ╲         │  ← cycle ring (signature)
│      ╲  ring   ╱         │
│        ╰──────╯          │
│ Próximos días: riesgo    │
│ medio del 26 al 29       │
│ [ Registrar cómo estoy ] │  ← single primary action
│ Comida · Movimiento · Info│  ← bottom navigation
└──────────────────────────┘
```

The bottom navigation only lists destinations that exist. Phase 2 ships **Hoy · Calendario · Ajustes**; the risk-window line arrives with the predictive engine (Phase 3), and Comida / Movimiento with their phases.

Left-aligned text, generous spacing, primary action always in the thumb zone. Check-in is a stack of four large controls (pain 0–10, energy 1–5, bloating, bleeding), no typing.

## Voice

Plain, validating, specific. "¿Cómo está tu dolor ahora?" not "Introduzca nivel de dolor". No guilt, no "deberías". Errors explain what happened and what to do next.

## Motion

One moment: the ring fills when a check-in is saved. Everything else is response-to-touch only. Respect reduce-motion. (Phase 2 ships without the fill animation; the ring updates in place.)
