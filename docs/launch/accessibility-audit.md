# Accessibility and UI fit audit (WCAG 2.2 AA)

An engineering audit of both apps, done in Phase 10, against WCAG 2.2 AA and the project rule S7: menus and boxes stay inside their containers and nothing is oversized.

## How fit is pinned

- **Android:** `UiFitTest`, `DialogFitTest`, `ReportsFitTest` and `GuideFitTest` render each screen at 320x568 dp and font scale 2.0. They assert that content stays inside the window and that the controls can be reached.
- **iOS:** text uses `fixedSize(vertical:)` and wraps. `FlowLayout` wraps an oversize child to the row width. Screens scroll. `lineLimit(1)` appears only with `minimumScaleFactor` (the calendar day number and the ring number).

## Fixed in Phase 10

| Platform | Finding | Fix |
|----------|---------|-----|
| Android | The Material 3 date picker dialog has a fixed 360 dp width, so it was cut on narrow windows and at large fonts. It is used in onboarding and in the reports. | Narrow or large-font windows get a text-entry picker in a scrollable dialog, pinned by a fit test. |
| Android | The emergency bullet sat above its text line at large fonts. | It is aligned to the first text line. |
| iOS | The app also built for iPad, where the portrait-only layout stretched. | iPhone only. |
| iOS | The checkbox rows used the "selected" trait, so VoiceOver did not read them as toggles. | They read as toggles with their state. |
| iOS | A restricted camera (parental controls or device management) was offered as usable. | It is handled like a refused one. |
| Both | A report title could hold line breaks and any length. | One line of at most 120 characters, the same shared rule on both apps. |

## Checked and clean

- **Touch targets:** ≥ 48 dp / 44 pt everywhere. Calendar cells are about 38 dp wide at 320 dp, a documented exception; their height is 48 dp.
- **Traffic light:** never colour alone. It always uses shape, glyph and word, including the report counts.
- **Icon-only controls:** all are labelled. Decorative icons are hidden from screen readers.
- **Dialogs and sheets:** they scroll.
- **Menus:** the project has no dropdown menus, and the bottom bar labels autosize down to a floor that is pinned by a test.
- **Copy:** all copy comes from string resources (es-ES), checked for parity between the platforms.

## Open items

- [ ] A manual pass with TalkBack and VoiceOver users, and with Switch Access / Switch Control.
- [ ] Measure contrast on real devices in light and dark mode.
- [ ] A check-in timing study: under 30 s, one thumb, with people in pain.
