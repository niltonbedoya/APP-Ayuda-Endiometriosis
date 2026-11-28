# Launch readiness (Phase 10)

These documents prepare the human sign-offs that a launch needs. None of them is a sign-off.

The app is not a medical device and does not diagnose. Clinical data stays on the device (PRIV-1). Only a minimum, de-identified payload reaches the edge (PRIV-2).

> **Changed by the repositioning ([ADR-0009](../architecture/adr-0009-wellness-positioning.md)).** No clinical or MDR sign-off is planned. What remains is GDPR, security, accessibility and the store forms.

## Sign-offs

| Area | Document | Status | Who signs |
|------|----------|--------|-----------|
| Intended purpose (EU MDR) | [mdr-positioning.md](mdr-positioning.md) | Engineering position | Product owner; a consultant opinion is optional |
| Data protection (GDPR art. 9) | [dpia.md](dpia.md) | Redone in M6 with the AEPD's Gestiona EIPD | Product owner, as controller. Counsel review of the privacy policy is advised |
| Privacy policy, terms, wellness disclaimer | Written in M6 | Not started | Product owner |
| Security | [security-review.md](security-review.md) | Engineering review done | Independent pentest before public launch |
| Accessibility (WCAG 2.2 AA) | [accessibility-audit.md](accessibility-audit.md) | Engineering audit done | Manual audit with TalkBack and VoiceOver users |
| Clinical content | [clinical-review-checklist.md](clinical-review-checklist.md) | Superseded: the content is removed in M1–M3 | — |
| Launch | [launch-checklist.md](launch-checklist.md) | Not started | Product owner |

## Order

1. Milestones M1 to M5 remove the clinical features and the disease framing.
2. M6 writes the privacy policy, the terms and the disclaimer, collects consent v5, and does the light DPIA and the store forms.
3. Then the closed beta.
