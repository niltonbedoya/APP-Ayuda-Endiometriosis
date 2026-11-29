# Proposal: reposition Marea as a wellness and cycle-tracking app

Marea moves from "an assistant for people living with endometriosis" to **a cycle-aware wellness assistant: energy, anti-inflammatory nutrition and mindful movement**. The goal is to publish on Google Play and the App Store in Spain and the EU without the app qualifying as a medical device, and so without clinical sign-offs.

- Source: [`directive.md`](directive.md), the owner's directive, verbatim.
- Decision record: [ADR-0009](../../../docs/architecture/adr-0009-wellness-positioning.md).
- Requirement changes: [`spec-delta.md`](spec-delta.md).
- Milestones: [`tasks.md`](tasks.md).

## Why

EU MDR art. 2(1) defines a medical device by its **intended purpose**: diagnosis, prevention, monitoring, **prediction, prognosis**, treatment or alleviation of disease. Three current features carry that purpose:

- **Red-flag triage.** It evaluates symptoms and routes to emergency care.
- **Pain and flare forecasts** for a named disease.
- **Supplement sheets**, cross-checked against pregnancy, breastfeeding and anticoagulants.

Removing them, and the disease framing, keeps Marea in the lifestyle and wellbeing category.

## What changes

| Area | Change | Milestone |
|------|--------|-----------|
| Triage and emergency screen | Removed in `shared`, Android, iOS and the edge. Replaced by a permanent wellness notice and a static "Cuándo consultar" page | M1 |
| Report scanner (OCR) and gynecologist PDF | Scanner, ML Kit and camera permission removed. The PDF becomes "Exportar mis registros" | M2 |
| Supplements, phytochemicals, risk profile | Catalog, `SUPPLEMENT_INFO`, `RiskProfile` and the pregnancy / breastfeeding / anticoagulant flags removed. Nutrition comes only from real food and recipes | M3 |
| Contracts | `BiologicalState` → `WellnessState`, `WorkoutPrescription` → `WorkoutPlan`, wellness-neutral check-in fields | M4 |
| Copy, prompts, auditor, domain | Glossary applied, no disease names, the auditor blocks disease, diagnosis, supplement and drug language, new edge subdomain | M5 |
| Legal | Privacy policy, terms and wellness disclaimer, consent v5, a light DPIA, store declarations | M6 |

## Where this change deviates from the directive

Each point below was checked against the law or the code.

1. **Renaming is not enough.** Under MDR art. 2(1), "prediction" of a disease state qualifies whatever the app is called. So the copy and the contract must not promise to anticipate symptoms. `projected_low_energy_window` describes the user's own energy pattern, never "flares" or "pain peaks".
2. **GDPR still applies in full.** Cycle, discomfort and flow records are data concerning health (GDPR art. 4(15) and art. 9), even in a wellness app. Publishing needs more than the two public documents of directive §5:
   - explicit consent, which the app already collects;
   - the records of processing;
   - a DPIA, strongly advised; the AEPD's free tool "Gestiona EIPD" is enough.

   No clinician is needed. Counsel is advised for the privacy policy but not required.
3. **There is no `mcp-ocr-medical` server.** The feature that matches it is the on-device report scanner (ADR-0008), which uses ML Kit on Android and Vision on iOS. It is what M2 removes. Removing it also closes the open ML Kit telemetry question in the DPIA.
4. **The edge orchestrator has no Engram memory, and it must not get one.** Engram is the development memory for coding agents. The edge stores nothing about the user (PRIV-1), and the change keeps it that way.
5. **The `analizador` is not an edge agent.** `BiologicalState` is computed on the device by the shared `CycleEngine`. `WellnessState` stays on the device too.
6. **`confidence_score` is not diagnostic.** It measures how settled the cycle estimate is, and drives "Estimación inicial: mejorará a medida que registres más días". It is kept, renamed `estimate_confidence`, so that the app stays honest during the first cycles.
7. **Removing triage removes a safety net.** Without it, a user who logs sudden 10/10 pain just gets the normal day. The app therefore keeps a **static "Cuándo consultar" page**: general information with 112, always reachable from the home screen and settings. It never reads or evaluates what the user logged, so it is not triage.
8. **The discomfort scale stays 0–10.** Changing to 1–5 would lossily migrate existing records and has no regulatory effect. Only the name and the copy change: "molestia física", not "dolor EVA".

## Out of scope

- **Renaming the GitHub repository and the local folder** (`APP-Ayuda-Endiometriosis`). It is internal and not shown in the stores. It is the owner's decision, and best done after M6 because it breaks existing clones and links.

## Open decisions

- **The application ID `com.ayudaendo.app`.** It appears in the public Play Store URL, and "endo" hints at the disease. Google Play never lets an ID change after the first upload, so this has to be decided in M5, before any store upload. Changing it now costs one reinstall on the test phone, which loses its data unless it is exported first. Decided in M5: `com.servicesnba.marea` ([ADR-0010](../../../docs/architecture/adr-0010-application-id-and-domain.md)).
- **The new edge subdomain.** `endometriosis.services-nba.com` is public and names the disease. Its replacement is named in M5. The old domain is retired only once every installed app points to the new one. Decided in M5: `marea.services-nba.com` (ADR-0010).
- **New wellness articles to replace the removed knowledge content.** That is a separate content task after M3.
