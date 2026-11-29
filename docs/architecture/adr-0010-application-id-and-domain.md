# ADR-0010: Application ID and edge domain

- **Status:** Accepted (2026-11-29, M5 of the wellness repositioning).
- **Context:** [ADR-0009](adr-0009-wellness-positioning.md) and WEL-6 in [`spec-delta.md`](../../openspec/changes/wellness-repositioning/spec-delta.md): no store listing or public domain names a disease.

## Decision

| What | Before | After |
|------|--------|-------|
| Android `applicationId` | `com.ayudaendo.app` | `com.servicesnba.marea` |
| iOS `PRODUCT_BUNDLE_IDENTIFIER` (`ios/project.yml`) | `com.ayudaendo.app` (prefix `com.ayudaendo`) | `com.servicesnba.marea` (prefix `com.servicesnba`) |
| Edge custom domain (`edge/wrangler.jsonc`) | `endometriosis.services-nba.com` | `marea.services-nba.com` (the old host was kept as a second route until its retirement on 2026-11-29) |
| Release edge URL default | none (Android), empty (iOS) | `https://marea.services-nba.com` on both |

What follows the ID:
- The Android FileProvider authority is `${applicationId}.fileprovider` in the manifest and `packageName.fileprovider` in `ExportFiles`, so it becomes `com.servicesnba.marea.fileprovider` with no code change.
- The iOS Keychain service of the database passphrase becomes `com.servicesnba.marea.database`.
- The iOS `UserDefaults` domain is `Bundle.main.bundleIdentifier`, so it follows the bundle ID.
- The edge does not bind install tokens, attestation or CORS to a package, a bundle or a host. The install token signs only an install id and an issue time, and any request with an `Origin` header is refused. Nothing on the edge changes.

What stays: the Kotlin `namespace` and packages (`com.ayudaendo.app`, `com.ayudaendo.shared`) and the Swift module and target (`AyudaEndo`). They are internal and never shown in a store.

The tests pin the decision: `PlatformConfigTest` (Android ID and FileProvider authority), `AppIdentityTests` (iOS bundle ID and Keychain service) and `edge/tests/config/wrangler_routes.test.ts` (only the new route, workers.dev off).

## Why

- **The ID is permanent.** Google Play never lets an application ID change after the first upload, and the App Store ties the bundle ID to the app record. It has to be right before the first store upload, which has not happened yet.
- **"endo" hints at the condition.** The ID appears in the public Play Store URL, and the old domain names the disease outright. Both would contradict WEL-6.
- **The old domain stays for a while.** Installed test builds still call `endometriosis.services-nba.com`. Removing it now would leave them on the calm "not available" state.

## Consequences

- **The test phone loses its local data on reinstall.** A build with the new ID is a different app: it cannot update the old one, and the old app's encrypted database and keys stay behind with it. Before uninstalling the old build, export the records with "Exportar mis registros" (PDF or CSV). There is no import, so the export is a copy for the user, not a restore.
- The release builds reach the new host by default. A `marea.edgeBaseUrlRelease` property in the user's own `~/.gradle/gradle.properties` still overrides the Android default; point it at `https://marea.services-nba.com` or remove it.
- The old route was retired on 2026-11-29, once no installed build used it. Deploying the new route is a separate, manual step (`wrangler deploy`): Wrangler creates the DNS record and certificate, because the zone is in the same Cloudflare account.
- **The Keychain service rename needs no migration.** Keychain items belong to the app's bundle, and a build with the new bundle ID is a new app: it never sees the old app's items. No iOS build was ever shipped to users, so no device holds a key under the old service for this bundle.
