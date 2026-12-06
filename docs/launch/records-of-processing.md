# Records of processing activities (GDPR art. 30)

> **Engineering draft (M6).** The controller keeps and signs this record. It mirrors the [light DPIA](dpia.md) and the public [privacy policy](https://marea.services-nba.com/legal/privacidad) (`edge/src/legal/documents.ts`). If any of the three changes, update the other two in the same change. Art. 30(5) exempts some small organizations, but not when they process special category data, so Marea keeps this record.

## Controller

| Field | Value |
|-------|-------|
| Name | The value of the Worker secret `LEGAL_CONTROLLER_NAME`, as published on `/legal/privacidad` |
| Contact | The value of the Worker secret `LEGAL_CONTACT_EMAIL` |
| Representative in the EU (art. 27) | Not needed if the controller is established in the EU. Confirm |
| Data protection officer | None appointed. Art. 37 does not seem to require one: health data is not processed on a large scale by the controller, which cannot read it. Confirm with counsel |

The names are not written in the repository on purpose. They come only from the Worker configuration.

## Activity 1: the wellness assistant (menus and movement plans)

| Art. 30(1) field | Entry |
|------------------|-------|
| (b) Purposes | Prepare a weekly menu, change one dish, and personalize a gentle movement session, adapted to the user's day and cycle phase. Protect the service against abuse (rate limits) |
| Legal basis | Explicit consent, art. 9(2)(a) and art. 6(1)(a): consent v5, three checkboxes, stored on the device with its version and date. The privacy policy names consent for the whole activity, abuse protection included. Counsel may prefer legitimate interest (art. 6(1)(f)) for the install id and the IP address; if so, add it to the privacy policy in the same change |
| (c) Data subjects | Adult app users (18+) |
| (c) Categories of data | Data concerning health, sent per request: discomfort 0–10, energy 1–5, bloating 0–3, menstrual flow level, the current cycle phase and up to 7 projected phases. Content the user writes: the message to change a dish, and the active menu with its grocery list. Technical: the install token (random id plus issue time, HMAC-signed) and the IP address |
| Not processed | Name, email, phone, account, location, contacts, photos, documents, advertising id. The cycle dates, the note, the history, the personal reminders with their log, the day notes (free text the user writes for a date) and the optional avatar photo (picked with the system photo picker, kept in app-private storage, excluded from backups, deleted by "Quitar foto" and by "Borrar todos mis datos") never leave the device |
| (d) Recipients | Processors: Cloudflare, Inc. (Workers hosting, rate limiting, logs) and the configured LLM provider. Google (Gemini API) is the default; Anthropic, OpenAI or OpenRouter are used only when configured. No other recipient. Nothing is sold or used for advertising |
| (e) International transfers | The United States and other countries where the processors operate: the EU-US Data Privacy Framework where the processor is certified, otherwise standard contractual clauses. Confirm per processor (DPIA action A3) |
| (f) Retention | The edge keeps no user database. Rate-limit counters last 60 s windows. The install token is valid 30 days and is stored only on the device. Workers Logs keep code-only events for a few days, per the Cloudflare plan (the privacy policy says "unos pocos días"; confirm it, DPIA action A3). The LLM provider keeps prompts per its terms (on Gemini's free tier, Google may use them to improve its products; DPIA action A2). On the device, data stays until "Borrar todos mis datos" or uninstall |
| (g) Security measures (art. 32) | See below |

## Activity 2: requests and questions by email

| Art. 30(1) field | Entry |
|------------------|-------|
| (b) Purposes | Answer data subject requests (arts. 15–22) and questions sent to `LEGAL_CONTACT_EMAIL` |
| Legal basis | Legal obligation, art. 6(1)(c), for rights requests. Legitimate interest, art. 6(1)(f), for other questions |
| (c) Data subjects | People who write to the contact address |
| (c) Categories of data | The email address, the message, and whatever the person chooses to include. Do not ask for health data: the controller cannot read the on-device records, so it never needs them |
| (d) Recipients | The email provider the controller uses (to be named here by the controller) |
| (e) International transfers | Depends on that email provider. Fill in |
| (f) Retention | As long as needed to answer, plus the period to prove the answer was given (suggested: 3 years, the limit for the AEPD to act on minor infringements). Confirm with counsel |
| (g) Security measures | Two-factor authentication on the mailbox, and access limited to the controller |

## Security measures (art. 32), activity 1

- **On the device:**
  - The database is encrypted with SQLCipher. The key is wrapped by the Android Keystore or kept in the iOS Keychain, on this device only.
  - No backups: `allowBackup=false` and data extraction rules on Android, `isExcludedFromBackup` on iOS.
  - The app-switcher snapshot is hidden (Android API 33+, iOS).
  - "Borrar todos mis datos" erases the database, the keys and the temporary files at once.
- **In transit:**
  - HTTPS to `marea.services-nba.com` in release builds.
  - Signed install tokens, and rate limits per install id (30 per 60 s) and per IP (300 per 60 s).
- **At the edge:**
  - Strict Zod schemas reject unknown keys and oversized input.
  - The free text is sanitized and its prompt is escaped.
  - The `auditor` gate checks every model answer.
  - Security headers, no CORS, and no logging of request bodies (ADR-0005).
- **Organization:**
  - Secrets live only in Worker secrets or the local `.env`, never in the apps or the repository.
  - Access to the Cloudflare account and to the provider keys is limited to the controller.

## Review

Review this record with the DPIA (DPIA action A6) whenever a field above changes: a new data item, a new processor, a provider switch, or a new purpose.
