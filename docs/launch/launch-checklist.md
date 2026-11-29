# Launch checklist

Steps that need accounts, people or devices, in order. Nothing here is done yet.

## Before the closed beta

- [ ] MDR expert opinion ([mdr-positioning.md](mdr-positioning.md)).
- [ ] DPIA signed and the consent text v4 reviewed ([dpia.md](dpia.md)).
- [ ] LLM provider on a paid tier with no training on prompts, and its DPA signed.
- [ ] Production Worker deployed with its secrets (`wrangler secret put`), and the apps built with the production edge URL (HTTPS).
- [ ] Real-device checks:
  - [ ] sharing the PDF to a mail app and to a messaging app, which tests the share timing (ADR-0008);
  - [ ] the camera and photo picker scan on both platforms;
  - [ ] the app-switcher cover;
  - [ ] the date pickers with the largest font and display size.
- [ ] Choose an open-source licence, or mark the repository as all rights reserved.

## Closed beta

- [ ] Android: Play Console internal testing track. iOS: TestFlight.
- [ ] A feedback channel that does not collect health data.
- [ ] A crash reporter only if it is configured to send no health data, and with the DPIA updated. None is included today.

## Application ID and domain (M5, ADR-0010)

- The application ID is `com.servicesnba.marea` on both stores. It is permanent once the first build is uploaded, so check it in the console before that upload.
- The release apps call `https://marea.services-nba.com`. Deploy the Worker (`wrangler deploy`, manual) so the new custom domain exists before a build that uses it ships. Remove a `marea.edgeBaseUrlRelease` override from `~/.gradle/gradle.properties`, or point it at the new host.
- Keep the `endometriosis.services-nba.com` route until no installed build uses it; then remove it from `edge/wrangler.jsonc` and its test.
- On the test phone, export the records ("Exportar mis registros") before uninstalling the old `com.ayudaendo.app` build: the new ID installs as a separate app with empty data.

## Store listings

- [ ] Write the listing copy from the intended purpose in the MDR note. Avoid the claims it lists. Draft: [`docs/store/listing-es.md`](../store/listing-es.md) (M5), checked by the WEL-6 test.
- [ ] Fill in the Play data safety form and the App Store privacy labels from the DPIA data inventory, including ML Kit telemetry if it is accepted.
- [ ] Health app policies: Google Play's health apps declaration, and App Store guideline 5.1.3 on health data.
- [ ] Screenshots taken from the fit-tested screens.

## Freemium (RevenueCat), deferred

The repository has no paywall yet. RevenueCat needs store accounts, products and an API key, and none exists. When they do:

- [ ] Decide what is free and what is paid. The red-flag triage and the emergency route are always free.
- [ ] Put the RevenueCat SDK key only in build config; it is a public SDK key, but it is still not hardcoded.
- [ ] Check that no health data is sent to RevenueCat as attributes.
