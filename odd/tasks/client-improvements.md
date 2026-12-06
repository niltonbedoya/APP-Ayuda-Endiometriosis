# Client improvements: look, navigation, notes, motivation, exercises, menus, infusions

Objective: apply the client's change request (pastel green look, renamed tabs, day notes, a motivation section, exercise categories with a nicer figure and a photo avatar, richer menus, infusions), adapted to the wellness invariants WEL-1..6 and PRIV-1/2.
Branches: one per phase, `fix/calendar-title-and-tab-names`, `feat/pastel-green-theme`, `feat/day-notes`, `feat/motivation`, `feat/exercise-categories`, `feat/menu-meals`, `feat/infusions`. Delivery strategy: auto-chain, stacked-to-main: one PR per phase, merged after green CI. Test runners: `:shared:jvmTest`, Android unit tests (Robolectric Compose), edge Vitest, iOS XCTest on CI (macOS).

## Specs

User instruction (2026-12-06): "Como siempre, haz todas las fases, no me preguntes nada. [...] Necesitas tomar una decisión, toma la más recomendada."

- **S1. Calendar title.** Client: "Revisar el margen superior (SafeArea) de la pantalla Calendario, ya que el título superior aparece parcialmente cortado bajo la barra de estado del dispositivo."
  - The Calendario title is fully visible below the status bar on both platforms.
- **S2. Tab names.** Client: "Comida → Menús (Renombrada; incluirá el subapartado de Infusiones)", "Movimiento → Ejercicios (Renombrada)".
  - The tabs read "Hoy", "Calendario", "Menús", "Ejercicios". Screen titles follow the tab names.
- **S3. Pastel green look.** Client: "Unificar el fondo de las pantallas principales (Hoy, Calendario, Ejercicios, etc.) a un tono verde claro pastel." "En la pantalla Hoy, los segmentos diarios de la rueda del ciclo deben usar un tono de verde más acentuado para destacar claramente sobre el fondo verde pastel." "En la pantalla Calendario, las casillas de los días del mes deben mantenerse en color blanco sobre el fondo verde pastel."
  - The app background is a light pastel green in light mode (a dark green-tinted surface in dark mode). Cards and calendar day cells are white (surface) on it.
  - The cycle wheel day segments use a deeper green accent. Text keeps WCAG 2.2 AA contrast; traffic-light status still always has an icon and a word.
- **S4. Day notes.** Client: "Al pulsar sobre un segmento de día, debe desplegarse un bocadillo (popover/desplegable) que permita introducir, guardar, editar y visualizar notas rápidas asociadas a ese día concreto." "Al seleccionar un día, abrir un desplegable para añadir, editar y consultar notas vinculadas a esa fecha."
  - Tapping a day of the Hoy wheel or a Calendario day opens a sheet to read, write, edit and delete that date's note. One note per date, at most 500 characters, trimmed; an empty note deletes it.
  - Notes live only on the device in the encrypted database (PRIV-1), are erased with "Borrar mis datos", are never sent to the edge and are not part of any export.
- **S5. Navigation and Motivación.** Client: "Reestructurar la barra de navegación inferior para pasar de 5 a 6 pestañas [...] (Nueva) Motivación Personal". "asegurar un diseño adaptable [...] para evitar el solapamiento o truncamiento de etiquetas en pantallas pequeñas."
  - Decision D1 (below): the bar has five tabs, "Hoy", "Calendario", "Menús", "Ejercicios", "Motivación"; Ajustes opens from a gear button at the top of every main screen.
- **S6. Motivation content.** Client: "Incorporar una colección variada de afirmaciones y frases motivadoras en tono cercano y empoderador." Themes: "Salud y hábitos sanos.", "Inteligencia emocional.", "Motivación para lograr propósitos y emprender acciones.", "Amor propio, autoestima y cuidado personal (animarse a arreglarse y quererse).", "Establecimiento de límites sanos para el autocuidado personal." Reference phrases: "Yo soy capaz de crear la vida que deseo.", "Yo soy capaz de sanarme eligiendo cada día hábitos sanos.", "Yo soy valiente, fuerte y tengo la capacidad de lograr todos mis objetivos." "Decorar el fondo de la zona de frases con estrellitas repartidas alrededor".
  - A static, offline catalog of affirmations in five themed blocks, es-ES string resources, a star-decorated background (decorative for TalkBack/VoiceOver). Decision D3 rewords "sanarme".
- **S7. Exercise categories.** Client: "Sesiones de relajación.", "Enseñanza de respiraciones conscientes.", "Meditación.", "Fortalecimiento del suelo pélvico.", "Estiramientos.", "Ejercicios de fuerza." "Incluir en cada sección una nota informativa que recomiende realizar una categoría u otra dependiendo de cómo se sienta la usuaria ese día."
  - Ejercicios shows the six categories with more catalog exercises. Each category carries a note tied to the day's traffic light. On a RED day, strength is not offered (WEL-2).
- **S8. Figure and avatar.** Client: "Sustituir el muñeco simple actual por una ilustración de una muñeca más cuidada/bonita." "Permitir que la usuaria personalice este avatar con su propia foto."
  - The exercise illustrations use a softer, friendlier female figure. Ejercicios shows an avatar: the illustrated figure by default, or a photo the user picks with the system photo picker. The photo stays on the device only, is removed with "Borrar mis datos", and is never sent anywhere.
- **S9. Menus.** Client: "Ampliar y adaptar el catálogo de menús orientándolo específicamente a: Dieta endobelly. Dieta antiinflamatoria. Alimentación enfocada a la endometriosis." "Incorporar recetas que incluyan pescados pequeños y frutos secos apropiados para este tipo de alimentación." "Ofrecer una mayor variedad de menús completos, organizados en desayuno, comida y cena."
  - Decision D2: the menu is framed as real food in an anti-inflammatory style of cooking. Plans cover desayuno, comida and cena, favor small oily fish and nuts, and respect the digestive tolerance tags.
- **S10. Infusions.** Client: "Crear una sección específica dentro de Menús dedicada a infusiones recomendadas para acompañar comidas y cenas." Benefits: "Ayuda a la digestión.", "Efecto antiinflamatorio.", "Limpieza hepática.", "Regulación hormonal." "Incluir fotografías de las respectivas plantas." "Añadir indicaciones detalladas de preparación (modo de empleo, tiempos de reposo, etc.)."
  - Decision D4: a static, offline "Infusiones" section inside Menús, grouped by moment, each with a plant illustration and preparation steps (water, temperature, steeping time). No effect on the body is claimed.

## Decisions

- **D1. Five tabs, Ajustes as a gear.** On iPhone a `TabView` shows at most five tabs; a sixth hides under "Más". Five tabs plus a gear keeps both platforms equal and the labels untruncated.
- **D2. No condition names.** "endobelly" and "endometriosis" are banned by the WEL-6 glossary; "antiinflamatoria" is allowed only as a style of cooking. The menu copy says neither; the recipes still bring small fish and nuts.
- **D3. "sanarme" becomes "cuidarme".** "Yo soy capaz de cuidarme eligiendo cada día hábitos sanos." Healing implies a condition (WEL-6).
- **D4. Infusions without health claims.** "limpieza hepática", "regulación hormonal" and an anti-inflammatory effect are health claims (the glossary bans "fitoterapia" and "antiinflamatorio" as an effect; EU Regulation 1924/2006). Groups become moments and tastes: "Después de comer", "Para la tarde", "Para la noche", "Cálidas y especiadas". Plant images are our own generated illustrations, so there is no licensing question.
- **D5. Accent green distinct from the traffic light.** The wheel accent is a deeper sage, not the GREEN status color, and status keeps its icon and word.

## Tasks

| ID | Specs | Unit | Route | Status | Commit |
|----|-------|------|-------|--------|--------|
| T0 | S1, S2 | Calendar title pinned above the scroll, tab renames | inline | done | RED `theCalendarTitleStaysPinnedBelowTheStatusBarWhileTheMonthScrolls` (title top -461 dp after scrolling), GREEN |
| T1 | S3 | Pastel green theme, white cells, wheel accent | inline | done | `ThemeContrastTest` (Android), `ThemeContrastTests` (iOS), written with the change; emulator screenshots of Hoy and Calendario |
| T2 | S4 | Day notes: storage v9, sheet on Hoy and Calendario, erase | delegated (context backstop) | done | RED: `DayNoteRulesTest` (unresolved), migration 8→9 (index helper), ring tap one day off; emulator: save, show in Calendario, edit |
| T3 | S5, S6 | Five tabs, gear to Ajustes, Motivación screen | delegated (parallel worktree, writer reason: parallel units) | done | RED by compilation (`MotivationCopy`, `NavTags.MOTIVATION`, `onOpenSettings` absent); `MotivationFlowTest`, `UiFitTest` GREEN; PR feat/motivation |
| T4 | S7, S8 | Exercise categories, catalog, figure, avatar | delegated (parallel worktree, writer reason: parallel units) | done | RED: `MovementRulesTest` (gentle categories NOT_TODAY on YELLOW/GREEN); independent verifier for item 1 found the in-memory avatar kept after erase, fixed; PR #36 |
| T5 | S9 | Menu meals and ingredients (edge planner, fallback) | delegated (parallel worktree, writer reason: parallel units) | done | RED: auditor `endobelly` cases; contract/structure tests written with the code |
| T6 | S10 | Infusions catalog and screen | delegated (parallel worktree) | done | RED: `InfusionCatalogTest` unresolved, `InfusionsFlowTest` back step |

## Log

- **L1 (2026-12-06).** Client spec pasted by the user, with "revisalos y creame un plan pro fases para ello". Plan: seven phases, four reworded points (D1-D4).
- **L2 (2026-12-06).** User: "Como siempre, haz todas las fases, no me preguntes nada. Cuando termines una fase, haz un commit, un push, revisa que los CI están bien y si están bien el CI, pasa a la siguiente fase y así. Al terminar, me haces un resumen de todo lo que has hecho. Lo fusionas con main y creas la aplicación en el Google Drive, como siempre."
- **L3 (2026-12-06).** T0: reproduced on an emulator (API 37). The title is not covered at rest; it is cut when the month scrolls, because the title scrolled with the body and the body is clipped at the status bar edge. Fix: the Calendario title is pinned above the scroll area on both platforms.
- **L3b (2026-12-06).** T2: Room v9 / iOS schema v9 add `day_notes` (date PK, text, updated_at); shared `DayNoteRules` (trim, 500, empty deletes); sheet from a ring segment tap, a "Nota de hoy" button, and the Calendario day card. Erased with the rest of the data, never sent or exported. Risk: item 1 (a new stored table and a migration).
- **L4 (2026-12-06).** T1: `meadow` #E4F1E7 background, white surfaces and calendar cells (a logged day tints the white), `fern` #2F7356 ring day segments (4.9:1 on meadow); dark mode uses green-tinted surfaces. The design doc also drops the old "crisis" status labels.
- **L5 (2026-12-06).** T5: optional `slot` (BREAKFAST, LUNCH, DINNER) on `Meal` across Zod, JSON Schema, Kotlin and Swift; the auditor requires three slotted meals per enabled day; prompts ask for variety, small oily fish about three times a week and nuts and seeds. A rule rejecting repeated meal names was dropped: batch cooking repeats a meal on purpose. There is no deterministic fallback plan in the codebase (a rejected plan returns no result), so none was added.
- **L6 (2026-12-06).** T6: `shared/contracts/catalog/infusions.json` (12 everyday infusions, four moment groups), our own plant line drawings (`tools/illustrations/generate-infusions.mjs`), an Infusiones card in Menús opening a screen with preparation steps. Strings are scanned for health-claim words on both platforms and in edge.
- **L7 (2026-12-06).** T4: six categories over a 26-exercise catalog (8 new gentle ones), a note per category tied to the traffic light, strength blocked on RED by `MovementRules.canStart`, the view model and the auditor (WEL-2). Redrawn figure. Optional avatar photo from the system picker, 512 px JPEG in app-private storage (iOS: complete protection), excluded from backup, deleted by "Quitar foto" and erase-all; erase goes through the store so the photo in memory clears too. Risk: item 1.
- **L8 (2026-12-06).** T3: five tabs (Hoy, Calendario, Menús, Ejercicios, Motivación); Ajustes is a pushed screen from a gear on each main screen (D1). Motivación: five themes of six affirmations over a decorative star field, hidden from screen readers. The third theme keeps the client wording "Motivación y acción"; "sanarme" reads "cuidarme" (D3).
