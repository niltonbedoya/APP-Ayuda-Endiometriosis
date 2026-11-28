# Security review (engineering)

An engineering review of both apps and the edge, done in Phase 10. It is not a penetration test; an independent one is still needed before a public launch.

## Fixed in Phase 10

| Area | Finding | Fix |
|------|---------|-----|
| Edge, OWASP LLM01 | The client-supplied `current_plan` text in a menu replacement reached the planner prompt without the sanitizing that `message` gets. | Every string in `current_plan` is sanitized before it reaches a prompt. |
| Edge, authentication | Install tokens never expired. The only revocation was rotating the signing secret. | Tokens carry an issue time and expire after 30 days. The apps re-install on a 401. |
| Edge, logs | Each emergency outcome was logged per request, next to that request's metadata. | The pipeline event of an emergency carries no outcome or notice. Its shape still differs from other events, so Workers Logs retention and access must stay short and restricted (see the DPIA). |
| Apps, PRIV-1 | The app-switcher snapshot showed health data. | Android disables the recents screenshot on API 33+. iOS shows a neutral cover while the scene is not active. |

## Checked and clean

### Android

- No backup: `allowBackup="false"`, and the data extraction rules exclude everything.
- Only the launcher activity is exported. The `FileProvider` is not exported and shares two cache folders only.
- Release builds allow HTTPS only, with system CAs. Debug builds allow cleartext to the emulator host and localhost only.
- The HTTP client turns caches off, refuses redirects and caps response size.
- There is no logging in the app code.

### iOS

- Release App Transport Security has no exceptions.
- Keychain items are `AfterFirstUnlockThisDeviceOnly`.
- The database uses `completeUntilFirstUserAuthentication` and is excluded from backup. The PDF uses complete file protection.
- The URL session is ephemeral and refuses redirects.

### Edge

- Install tokens are HMAC-signed and checked in constant time.
- Rate limits apply per install and per IP before the body is read, and `/v1/*` fails closed when a binding or secret is missing.
- The body size is capped regardless of `Content-Length`, UTF-8 is strict, and Zod errors echo only paths and codes.
- Every cross-origin request and preflight is refused. Responses carry `no-store` and `nosniff`.
- Provider keys travel in headers, never in URLs. Telemetry carries codes only.

### Secrets

- Only `.env.example` and a secret-free `wrangler.jsonc` are committed (ADR-0003). Keys live in the root `.env` locally and in Worker secrets.

## Open items

- [ ] An independent penetration test of the edge and both apps.
- [ ] Rotate any key that was ever pasted outside a secret store.
- [ ] Turn on GitHub secret scanning and Dependabot alerts.
- [ ] Optional: branch protection on `main`.
- [ ] Android below API 33 still shows a recents snapshot. Decide whether `FLAG_SECURE` is worth blocking user screenshots there.
