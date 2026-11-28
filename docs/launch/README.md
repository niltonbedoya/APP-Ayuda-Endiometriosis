# Launch readiness (Phase 10)

These documents prepare the human sign-offs that a launch needs. None of them is a sign-off.

The app is not a medical device and does not diagnose. Clinical data stays on the device (PRIV-1). Only a minimum, de-identified payload reaches the edge (PRIV-2).

## Sign-offs

| Area | Document | Status | Who signs |
|------|----------|--------|-----------|
| Data protection (GDPR art. 9) | [dpia.md](dpia.md) | Draft | DPO or privacy counsel |
| Regulatory (EU MDR) | [mdr-positioning.md](mdr-positioning.md) | Draft for the expert opinion | Regulatory expert |
| Security | [security-review.md](security-review.md) | Engineering review done | Independent pentest before public launch |
| Accessibility (WCAG 2.2 AA) | [accessibility-audit.md](accessibility-audit.md) | Engineering audit done | Manual audit with TalkBack and VoiceOver users |
| Clinical content | [clinical-review-checklist.md](clinical-review-checklist.md) | Everything ships as `DRAFT` | Gynecologist, dietitian, pelvic floor physiotherapist |
| Launch | [launch-checklist.md](launch-checklist.md) | Not started | Product owner |

## Order

1. The MDR opinion comes first. If it says the predictive engine or triage is a medical device, the copy, the scope or the plan changes before anything else.
2. Then the DPIA and the consent text (v4) with counsel.
3. Then the clinical review, which moves content from `DRAFT` to `REVIEWED`.
4. Then the closed beta.
