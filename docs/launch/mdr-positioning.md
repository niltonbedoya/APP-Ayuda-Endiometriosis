# EU MDR positioning note

> **Draft for an expert opinion.** This note describes what the app does so that a regulatory expert can decide whether it is a medical device under Regulation (EU) 2017/745. It is not that opinion.

## Intended purpose (proposed wording)

> A self-tracking and wellbeing companion for people living with endometriosis. It helps the user record symptoms, see patterns across the cycle, prepare for the days that have tended to be harder, and bring an organised summary to their own healthcare professional. It does not diagnose, treat, monitor a disease for clinical decisions, or replace medical care.

## Features that need the expert's view

| Feature | What it does | Why it matters for MDR |
|---------|--------------|------------------------|
| Red-flag triage (SAF-1, SAF-2) | Deterministic rules on the device. When the user reports, for example, 10/10 sudden pain, heavy abnormal bleeding, fainting or fever, the app stops and tells them to call emergency services or go to the ER. | Software that gives information used to take decisions with diagnostic or therapeutic purposes can be class IIa or higher under rule 11. The proposed position is that this is a safety net that always routes to emergency care, never a diagnosis. The expert must confirm this. |
| Risk windows (predictive engine) | Projects, from the user's own history, the days that have tended to bring flares, 7–14 days ahead. | The claim must stay "your own pattern", never "you will have a flare" or a disease prediction. |
| Traffic light | Classifies each day as asymptomatic, moderate or crisis from the user's own check-in. | A wording issue: these are self-reported states, not clinical severity. |
| Menus and training | Anti-inflammatory menus and adapted exercise, generated through an LLM and checked by the auditor. | Lifestyle and wellbeing content. The copy must avoid treatment claims. |
| Supplement sheets | Informational only, with no doses (SAF-6) and mandatory disclaimers (SAF-5). | Must not become a recommendation to take something. |
| Report scan and PDF | Stores the user's own report text and makes a summary for their doctor. Values are never interpreted. | A data store and display of the user's own data, with no interpretation. |

## Claims to avoid in the app, store listings and marketing

- "Diagnoses", "detects endometriosis", "predicts your flare", "treatment", "clinically proven" (no study exists yet).
- Any dose or "you should take".

## Open items

- [ ] An expert opinion on the qualification (MDCG 2019-11) and, if it is a device, its class.
- [ ] Align the store listing and onboarding copy with the intended purpose above.
- [ ] If the app qualifies as a device: plan the technical file, a QMS (ISO 13485), risk management (ISO 14971) and software life cycle (IEC 62304) before launch, or reduce the scope.
