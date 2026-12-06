# Light DPIA: Marea (consent v5)

> **Engineering draft (M6), not a sign-off.** It follows the sections of the AEPD's free tool [Gestiona EIPD](https://gestiona.aepd.es/): the description of the processing, necessity and proportionality, risk management, and the action plan. The controller can copy it into the tool, review it and sign it. It is not legal advice. It replaces the clinical-era draft: the scanner, the risk profile, the supplement sheets and triage were removed in M1–M3, so their data and risks are gone too.

- **Controller:** the person or entity set as `LEGAL_CONTROLLER_NAME` on the edge and shown on the public privacy policy. This document does not name them.
- **Version:** consent v5; legal texts v5, effective 2026-11-29 (`edge/src/legal/documents.ts`).
- **Related:** the [records of processing](records-of-processing.md) (art. 30), the public [privacy policy](https://marea.services-nba.com/legal/privacidad) and [terms](https://marea.services-nba.com/legal/terminos), and the store forms in [`docs/store/`](../store/).

## Why a DPIA

Cycle data, physical discomfort, bloating and menstrual flow are data concerning health (GDPR art. 4(15) and art. 9), even in a wellness app. The app processes them for every user, and it uses an external AI model to prepare menus and movement plans. That meets two criteria of the EDPB and AEPD lists: special category data and innovative technology. So a DPIA is strongly advised before publishing. The outcome below is a low or medium residual risk, which is acceptable once the action plan's items are done.

## 1. Description of the processing

### Purpose

A wellness and habits app. The user logs how her day is, sees her own patterns across the cycle, and gets real-food menus and gentle movement sessions adapted to the day. It has no medical or diagnostic purpose and does not evaluate what the user logs ([`mdr-positioning.md`](mdr-positioning.md)).

### Data subjects

Adult users: the terms and the privacy policy say 18+. There is no account, no sign-up and no contact data.

### Data inventory

| Data | Where it lives | Leaves the device? | Why |
|------|----------------|--------------------|-----|
| Daily check-ins: discomfort 0–10, energy 1–5, bloating 0–3, menstrual flow, the traffic light, an optional note | Encrypted database: Room + SQLCipher on Android, GRDB + SQLCipher on iOS. The key is wrapped by the Android Keystore or kept in the iOS Keychain, on this device only | Only today's four values, inside a menu or movement request, after consent. The note never leaves | Calendar, patterns, plans |
| Cycle profile: last period start, cycle length, period length | Encrypted database | **Never.** Only the derived phases leave: the current one, and the 7 projected days for a weekly menu | The on-device cycle engine |
| Active weekly menu with its grocery list and its ticks | Encrypted database | Yes, in a "change a dish" request | Replacing one meal |
| Free-text message to change a dish | Not stored | Yes, sanitized, in that request | Conversational replacement |
| Consent record: version and date | Encrypted database | Never | Proof of consent (art. 7(1)) |
| Install token: a random install id plus its issue time, HMAC-signed, valid 30 days | Encrypted database | Yes, as a bearer token | Rate limiting and abuse control |
| Daily reminder time | App preferences (DataStore / UserDefaults). Not encrypted; not health data | Never | Local notification |
| Personal reminders ("Recordatorios"): a name the user types, times, days, alert offset, and a log of when each was marked "Hecho" | Encrypted database. The name may reveal health information, so it is treated as health data | **Never.** Only in the "Mis recordatorios" PDF the user shares through the system share sheet | Local notifications and the user's own log (art. 15) |
| Day notes ("notas del día"): one free-text note of at most 500 characters per calendar date, written by the user, with the time it was last saved | Encrypted database. Free text can reveal health information, so it is treated as health data | **Never.** Not part of any request to the edge and not part of "Exportar mis registros" (PDF or CSV). Erased with "Borrar mis datos" | The user's own quick notes about a day |
| Avatar photo ("Ejercicios", optional): one image the user picks with the system photo picker, downscaled to at most 512 px | A JPEG in app-private storage (Android `filesDir`; iOS Application Support with complete file protection), not in the encrypted database. Excluded from backups and device transfer (Android data-extraction rules; iOS `isExcludedFromBackup`). It is not health data | **Never.** No request to the edge, no export, no analytics. "Quitar foto" deletes it; so does "Borrar mis datos" | Personalizes the figure on the exercises screen |
| IP address | Not stored by the app | Seen by Cloudflare on each request | Transport; per-IP rate-limit key |
| Exported PDF or CSV ("Exportar mis registros", Android) | A temporary cache file. It is deleted on the next export, when the export screen opens again, at app start, and on erase. It is not deleted right after sharing, because the receiving app may read it later | Only when the user shares it through the system share sheet | The user's own copy (art. 15 and art. 20) |

Not collected: name, email, phone, account, contacts, location, advertising id, photos or documents. The optional avatar photo is chosen on the device and never leaves it, so nothing about it is collected. The edge request schema (`AgentRequestSchema` in `edge/src/core/contracts/agent-request.ts`) is strict at every level, so any other key is rejected before it reaches a model.

### Life cycle of the data sent to the edge

1. The user asks for a weekly menu, changes a dish, or personalizes the movement session.
2. The app re-reads the consent. Without v5 nothing is sent: the feature use cases and both `HttpAgentGateway`s check it.
3. The app sends an HTTPS request to the Cloudflare Worker at `marea.services-nba.com`. It holds `type`, `checkin` (the four values) and `current_phase`, plus, by type, `projected_phases` and `batch_cooking`, or `current_plan`, `replace_target` and `message`.
4. The Worker validates and sanitizes the request, builds a prompt, and calls the configured LLM provider: Gemini by default, or Anthropic, OpenAI or OpenRouter by config. The prompt carries no identifier.
5. The `auditor` checks the answer (schema, WEL-2 to WEL-6). The app receives the plan or a safe fallback. Nothing is written to a database on the edge.

### Processors and recipients

| Who | Role | What it receives | Retention |
|-----|------|------------------|-----------|
| Cloudflare, Inc. (Workers, Workers Rate Limiting, Workers Logs) | Processor | The request, the IP address, the install token | No user store. Rate-limit counters per install id and per IP over 60 s windows, which expire on their own. Workers Logs (`observability.enabled`) keep our structured events and Cloudflare's invocation metadata for the plan's retention period. The events are `install_issued`; `agent_pipeline` with the request type, outcome, attempts, notice code, provider and model; and `unhandled_error` with the route. No request body is logged |
| Google (Gemini API), the default LLM | Processor on a paid tier. On the free tier, Google may use prompts and answers to improve its products | The prompt built from the request, without identifiers | Per the provider's terms |
| Anthropic, OpenAI, OpenRouter | Alternatives, only when configured | The same prompt | Per each provider's terms |

International transfers: Cloudflare and the LLM providers may process data outside the EEA, under the EU-US Data Privacy Framework or standard contractual clauses.

## 2. Necessity and proportionality

- **Legal basis:** explicit consent, art. 9(2)(a) with art. 6(1)(a).
  - Consent v5 asks for three separate, explicit checkboxes: the wellness disclaimer, the terms and the privacy policy. The privacy checkbox carries the health-data consent wording.
  - Accept stays disabled until all three are checked. The version and date are stored.
  - A stored v4 or older consent is asked again at launch.
- **Data minimization:**
  - The on-device cycle engine computes the phases, so cycle dates never leave the phone.
  - The note never leaves.
  - With no check-in today, a neutral one is sent.
  - The edge schema rejects unknown keys and blank or oversized messages.
- **Storage limitation:** the edge stores no user data. On the device, data lives until "Borrar todos mis datos" or uninstall.
- **Transparency:**
  - in-app summaries next to each checkbox;
  - the full texts at public URLs;
  - the wellness notice on every plan screen;
  - the privacy line on the menu and movement screens.
- **Rights:**
  - Access and portability: "Exportar mis registros" (PDF and CSV; Android only for now).
  - Erasure and withdrawal: "Borrar todos mis datos" clears the database, the keys and the temporary files at once.
  - Any other right: by email to `LEGAL_CONTACT_EMAIL`. Complaints go to the AEPD.
  - The controller cannot read the on-device data, so it cannot answer an access request with more than the app already shows.
- **No profiling and no automated decisions with legal effect (art. 22):** a menu or a movement plan is a suggestion the user accepts or discards.
- **No ads, no analytics, no tracking.** Neither app includes an analytics, crash-reporting or advertising SDK; the only iOS package is SQLCipher.

## 3. Risk management

Scale: likelihood × impact, each low, medium or high. "Inherent" is before the measures; "residual" is after them.

| # | Risk to the user | Inherent | Measures | Residual |
|---|------------------|----------|----------|----------|
| R1 | A lost or stolen phone exposes the records | High | SQLCipher with a device-only key (Keystore / Keychain); no backups (`allowBackup=false` and data extraction rules exclude everything; iOS `isExcludedFromBackup`); app-switcher protection (Android turns off the recents screenshot from API 33; iOS shows a neutral cover) | Low. Android below API 33 still shows a snapshot |
| R2 | Re-identification at the edge or the LLM provider | Medium | No identifiers in the prompt; the install id is random and only a rate-limit key; a strict request schema; request bodies are never logged | Medium. An IP plus health values in one request is personal data at Cloudflare, so its DPA matters |
| R3 | The LLM provider reuses the prompts (free tier) | High | Nothing identifying in the prompt; the privacy policy says so plainly | Medium until a paid tier that does not reuse prompts is in use (action A2) |
| R4 | Prompt injection through the dish message | Medium | Sanitizing, data-block escaping, Zod contracts, the `auditor` (WEL-5), and a fallback instead of raw output | Low |
| R5 | An AI answer gives unsuitable advice | Medium | WEL-2 (only gentle work on RED days), WEL-4 (no supplements or drugs), WEL-6 (no condition or diagnostic language), menu consensus, a safe fallback, the wellness notice and "Cuándo consultar" | Low |
| R6 | The user believes the app evaluates what she logs | Medium | The wellness disclaimer is accepted explicitly; the notice is on every plan screen; "Cuándo consultar" is static and never reads records | Low |
| R7 | The consent is not valid (not explicit, informed or specific) | Medium | Three separate checkboxes, in-app summaries plus the full texts, a versioned record, a new ask on a material change, and withdrawal by erasing | Low. Counsel review is advised (A1) |
| R8 | A shared export stays in another app | Medium | The temporary file is deleted on the next export, when the screen opens, at app start and on erase; it is shared only through the system sheet, when the user decides | Low. The receiving app's copy is outside the app's control |
| R9 | A request is sent without the current consent | Medium | The gate blocks the app; every use case and both network layers re-read the consent, and a failed read counts as no consent (tests: `HttpAgentGatewayTest`, `HttpAgentGatewayTests`, `ConsentUpdateFlowTest`) | Low |
| R10 | Logs keep more than needed | Low | Events carry codes only: no body, no user text, no key | Low. Retention follows the Cloudflare plan (A3) |

## 4. Action plan before publishing

- [ ] A1. Counsel reviews the privacy policy, the terms and the consent v5 copy (advised, not required).
- [ ] A2. Move the LLM provider to a paid tier whose terms exclude using prompts to improve its products, sign its DPA, and update the privacy policy paragraph about the free tier. Until then, the policy says so plainly.
- [ ] A3. Confirm Cloudflare's DPA, the data location, and the Workers Logs retention and access for the account's plan. Record who can read the logs.
- [ ] A4. Set `LEGAL_CONTROLLER_NAME` and `LEGAL_CONTACT_EMAIL` as Worker secrets and deploy, so `/legal/*` stops answering 503.
- [ ] A5. Copy this assessment into Gestiona EIPD, keep its exported report with the records of processing, and sign it with the date.
- [ ] A6. Review this DPIA when the data inventory, the provider or the purpose changes. A material change also bumps the consent version.
