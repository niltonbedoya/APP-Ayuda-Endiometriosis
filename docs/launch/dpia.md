# DPIA draft: health data under GDPR art. 9

> **To be redone in M6 (ADR-0009).** The repositioning removes the scanner, the risk profile and the red-flag events from the data inventory. M6 replaces this draft with a light DPIA made with the AEPD's Gestiona EIPD tool.

> **Draft.** This is the engineering input to a Data Protection Impact Assessment (art. 35). It is not legal advice and is not approved. A DPO or privacy counsel must review and sign it before launch.

## Why a DPIA is needed

The app processes data concerning health: pain, bleeding, symptoms, cycle, pregnancy and breastfeeding, anticoagulant use, and medical report text. These are special category data (art. 9). Processing them systematically for each user is likely to be high risk (art. 35(1)), so a DPIA is needed before launch.

- **Legal basis proposed:** explicit consent (art. 9(2)(a)), collected in the app, versioned, and recorded with its version and date.
- **Open:** the consent copy (v4) needs counsel's review.

## Data inventory

| Data | Where it lives | Leaves the device? | Purpose |
|------|----------------|--------------------|---------|
| Daily check-ins: pain VAS, energy, bloating, bleeding, symptoms | Encrypted database (Android Room + SQLCipher, iOS SQLCipher; key in Keystore / Keychain, this device only) | Only the current check-in, inside a nutrition or plan request, after consent | Traffic light, prediction, plans |
| Cycle dates and phase | Encrypted database | Only the current and projected phase, in a request | Prediction, plans |
| Profile: pregnancy, breastfeeding, anticoagulants, food tolerances | Encrypted database | Only the flags, in a request, so the edge attaches the mandatory disclaimers (SAF-5) | Safety disclaimers, menu filters |
| Free-text message (menu replacement) | Not stored | Yes, sanitized, in a request | Conversational replacement |
| Current menu plan | Encrypted database | Yes, in a replacement request | Replacement |
| Medical report text (OCR) and title | Encrypted database | **Never** (ADR-0008) | The user's own archive |
| Report photo | Memory only, during recognition | **Never** | OCR |
| Gynecologist PDF | Temporary cache file, deleted after sharing, on the next open and on erase | Only when the user shares it through the system share sheet | The user's own report |
| Red-flag (emergency) events | Encrypted database | **Never**; triage is on the device (SAF-2) | Safety, report |
| Install token | App storage | Yes, as a bearer token | Rate limiting, abuse control |

No account, name, email, phone or advertising identifier is collected.

## Recipients and processors

### The edge gateway (Cloudflare Workers, controller's own service)

- **What it receives:** the de-identified request above, with an install token and the IP address seen by Cloudflare.
- **Storage:** health data is not stored. Rate limiting keeps per-install and per-IP counters.
- **Logs:** logs carry codes only. From Phase 10, emergency outcomes are not logged per request.
- **To confirm:**
  - Cloudflare's DPA and its data location;
  - the Workers Logs retention and sampling.

### The LLM provider: Google Gemini API by default, with Anthropic, OpenAI and OpenRouter as alternatives

- **What it receives:** the prompt, built from the de-identified request.
- **To confirm:**
  - Use a paid tier whose terms exclude training on prompts, and sign the provider's DPA. Free tiers of some providers may use content to improve their products, which is not acceptable for health data.
  - Check where data is processed and the international transfer basis (adequacy decision, EU-US Data Privacy Framework, or SCCs).
  - If the provider is switched by config, the same checks apply to the new one before the switch.

### Google ML Kit (Android text recognition, bundled model)

- **What leaves the device:** recognition runs on the device; images and text do not leave it.
- **Telemetry:** ML Kit is documented to send API usage and performance metrics to Google.
- **Decision needed:** either accept the metrics and disclose them in the privacy notice, or find a supported way to turn them off. Apple Vision on iOS sends nothing.

## Risks and measures

| Risk | Measure | Residual |
|------|---------|----------|
| A lost or stolen device exposes health data | SQLCipher encryption, a device-only key, no backup (`allowBackup=false`, data extraction rules exclude all; iOS excluded from backup), file protection | Low |
| The app-switcher snapshot shows health data | Android disables the recents screenshot (API 33+); iOS shows a neutral cover while inactive (Phase 10) | Low; Android below API 33 still shows a snapshot |
| Re-identification at the edge or provider | No identifiers in the payload; install token, not an account; IP seen only by Cloudflare | Medium: an IP address plus health data in one request is personal data, so the processor terms matter |
| Prompt injection through user text | Sanitizing, data-block escaping, a Zod contract, the auditor gate (SAF-7); from Phase 10 the client plan is sanitized too | Low |
| An LLM output gives unsafe advice | The auditor gate, deterministic safety invariants (SAF-1..7), and a safe fallback | Low |
| Data kept longer than needed | Everything is on the device; the user can erase all data in Settings, which clears the database, keys and cached files | Low |
| Leftover shared PDF | Deleted after sharing, on the next open and on erase | Low; a receiving app may keep its own copy, which the privacy notice should say |

## Data subject rights

- **Access, portability:** the data is on the user's device. The gynecologist PDF is a summary, but not a full export. **Open:** decide whether a machine-readable export (art. 20) is needed.
- **Erasure:** "Borrar todos mis datos" in Settings. The edge keeps no health data, so there is nothing to erase there.
- **Withdrawing consent:** the app stops sending requests once consent is withdrawn or out of date (re-checked before every request since Phase 8).

## Open items before sign-off

- [ ] Counsel reviews the consent text v4 and the privacy notice.
- [ ] Confirm the processor DPAs (Cloudflare, the chosen LLM provider) and the transfer basis.
- [ ] Decide on ML Kit telemetry and disclose it if accepted.
- [ ] Confirm the Workers Logs retention and who can read the logs: an emergency run logs no outcome, but its event shape differs from other runs.
- [ ] Decide on a machine-readable data export.
- [ ] Record the DPO or counsel sign-off with its date.
