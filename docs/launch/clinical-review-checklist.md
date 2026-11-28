# Clinical review checklist

> **Superseded (ADR-0009).** The clinical content this checklist covers (supplement sheets, articles, red-flag copy) is removed in M1–M3. No clinical review is planned. This file is deleted in M3.

Everything clinical ships as `DRAFT`, and the apps show a visible "pending clinical review" label (P7-S2). A qualified reviewer moves an item to `REVIEWED`; the item then needs `reviewed_by` and `reviewed_on`, and the CI dose and disclaimer gates run again on that change.

## Reviewers needed

- A gynecologist with endometriosis experience: red flags, cycle content, report summary.
- A dietitian: anti-inflammatory menus, tolerance tags, supplement sheets.
- A pelvic floor physiotherapist: restorative and strength training, the RED-day limits.

## What to review

| Item | Where | Reviewer | Check |
|------|-------|----------|-------|
| Red-flag rules and their thresholds | `docs/safety/rules-v1.md`, `shared/.../triage/` | Gynecologist | Each sign and threshold, and the emergency copy and its single action |
| Traffic-light classification | `shared/.../triage/TrafficLightClassifier` | Gynecologist | The cut-offs for crisis, moderate and asymptomatic |
| Supplement and phytochemical sheets (8) | `shared/contracts/catalog/knowledge/es-ES.json` | Dietitian + gynecologist | Informational only, no doses (SAF-6), pregnancy, breastfeeding and anticoagulant disclaimers (SAF-5), sources |
| Articles (6) | `shared/contracts/catalog/knowledge/es-ES.json` | By topic | Accuracy, tone, sources |
| Exercise catalog and RED-day rules | `shared/.../workout/` | Physiotherapist | No heavy strength work, no abdominal hyperpressure, no strenuous training on RED (SAF-3) |
| Planner and trainer prompts | `edge/src/agents/` | Dietitian + physiotherapist | What the LLM is asked to do, and what the auditor rejects |
| Gynecologist PDF | Both apps | Gynecologist | Useful in a visit; the "not a diagnosis" wording |
| Disclaimers and onboarding copy | String resources | All, with counsel | Not a medical device; nothing alarming without a next step |

## How to record a review

1. Change `review.status` to `REVIEWED`, with `reviewed_by` and `reviewed_on` (YYYY-MM-DD), in `shared/contracts/catalog/knowledge/es-ES.json`.
2. Open a PR. The dose and disclaimer gates run in CI.
3. Note anything changed in the PR description.
