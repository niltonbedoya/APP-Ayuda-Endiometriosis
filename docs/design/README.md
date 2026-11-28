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

Status colors never appear as decoration and are never the only signal (icon + label always). Dark theme derives from `ink` surfaces with `mist` text; contrast checked to WCAG 2.2 AA.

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

Left-aligned text, generous spacing, primary action always in the thumb zone. Check-in is a stack of four large controls (pain 0–10, energy 1–5, bloating, bleeding), no typing.

## Voice

Plain, validating, specific. "¿Cómo está tu dolor ahora?" not "Introduzca nivel de dolor". No guilt, no "deberías". Errors explain what happened and what to do next.

## Motion

One moment: the ring fills when a check-in is saved. Everything else is response-to-touch only. Respect reduce-motion.
