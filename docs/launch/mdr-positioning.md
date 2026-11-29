# Intended purpose and EU MDR position

> **Engineering position, not legal advice.** It records why Marea is meant to stay outside Regulation (EU) 2017/745 after the repositioning ([ADR-0009](../architecture/adr-0009-wellness-positioning.md)). Milestones M1–M5 have removed the clinical features and the disease copy listed below.

## Intended purpose

> A wellbeing companion that follows the menstrual cycle. It helps the user record their energy, physical discomfort and flow, see their own patterns, and plan real-food menus and movement for the days ahead. It does not evaluate symptoms, diagnose, predict or monitor any disease, or replace a health professional.

## Why this is outside the MDR

MDR art. 2(1) covers software whose intended purpose is the diagnosis, prevention, monitoring, prediction, prognosis, treatment or alleviation of disease. The repositioned app has none of these purposes.

| Former feature | Why it mattered | After the change |
|----------------|-----------------|------------------|
| Red-flag triage | It evaluated symptoms and routed to emergency care | Removed (M1). A static "Cuándo consultar" page that never reads the user's records |
| Risk windows for flares | Prediction of a disease state | The user's own lower-energy days (M4). No disease is named (WEL-6) |
| Supplement sheets with pregnancy and anticoagulant cross-checks | Pharmacological advice | Removed (M3). Real food and recipes only |
| Report scan and gynecologist PDF | Handling medical documents | Scan removed. The PDF becomes an export of the user's own records (M2) |

## Claims to avoid in the app, store listings and marketing

Applied by the WEL-6 test from M5:
- any disease name;
- "diagnoses", "detects", "predicts your flare", "treatment", "therapeutic", "clinically proven";
- any supplement, drug or dose;
- "anti-inflammatory" as an effect on the body. It may be used only as a style of cooking.

## Open items

- [ ] Review the store listing and onboarding copy against the intended purpose (M5–M6). M5 wrote the draft listing in [`docs/store/listing-es.md`](../store/listing-es.md) and the WEL-6 test checks it; the onboarding consent text changes again in M6.
- [ ] Optional: a short written opinion from a regulatory consultant once M5 lands. It is not required by the law for a non-device; it is useful if a store reviewer asks.
