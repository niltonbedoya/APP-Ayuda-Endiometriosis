# Launch readiness (Phase 10)

These documents prepare the human sign-offs that a launch needs. None of them is a sign-off.

The app is not a medical device and does not diagnose. Clinical data stays on the device (PRIV-1). Only a minimum, de-identified payload reaches the edge (PRIV-2).

> **Changed by the repositioning ([ADR-0009](../architecture/adr-0009-wellness-positioning.md)).** No clinical or MDR sign-off is planned. What remains is GDPR, security, accessibility and the store forms.

## Sign-offs

| Area | Document | Status | Who signs |
|------|----------|--------|-----------|
| Intended purpose (EU MDR) | [mdr-positioning.md](mdr-positioning.md) | Engineering position | Product owner; a consultant opinion is optional |
| Data protection (GDPR art. 9) | [dpia.md](dpia.md), a light DPIA in the sections of the AEPD's Gestiona EIPD | Engineering draft (M6); its action plan lists what is open | Product owner, as controller. Counsel review of the privacy policy is advised |
| Records of processing (GDPR art. 30) | [records-of-processing.md](records-of-processing.md) | Engineering draft (M6) | Product owner, as controller |
| Privacy policy, terms, wellness disclaimer | `edge/src/legal/documents.ts`, served at `/legal/privacidad` and `/legal/terminos`; consent v5 in onboarding | Written (M6); the pages answer 503 until `LEGAL_CONTROLLER_NAME` and `LEGAL_CONTACT_EMAIL` are set on the Worker | Product owner |
| Store forms | [Play data safety](../store/google-play-data-safety.md), [Play health apps declaration](../store/google-play-health-declaration.md), [App Store privacy labels](../store/app-store-privacy-labels.md) | Answers drafted (M6) | Product owner, in each console |
| Security | [security-review.md](security-review.md) | Engineering review done | Independent pentest before public launch |
| Accessibility (WCAG 2.2 AA) | [accessibility-audit.md](accessibility-audit.md) | Engineering audit done | Manual audit with TalkBack and VoiceOver users |
| Clinical content | None: the clinical content was removed in M1–M3, so the review checklist was deleted | — | — |
| Launch | [launch-checklist.md](launch-checklist.md) | Not started | Product owner |

## Order

1. Milestones M1 to M5 remove the clinical features and the disease framing.
2. M6 writes the privacy policy, the terms and the disclaimer, collects consent v5, and does the light DPIA and the store forms (done).
3. M7: the final check and a new signed APK.
4. Then the closed beta.
