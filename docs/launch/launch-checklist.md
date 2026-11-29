# Launch checklist

Steps that need accounts, people or devices, in order. Nothing here is done yet.

## Before the closed beta

- [ ] MDR expert opinion ([mdr-positioning.md](mdr-positioning.md)).
- [ ] The DPIA action plan done and the DPIA signed, with the records of processing ([dpia.md](dpia.md), [records-of-processing.md](records-of-processing.md)); counsel review of the consent v5 copy and the legal texts advised.
- [ ] `LEGAL_CONTROLLER_NAME` and `LEGAL_CONTACT_EMAIL` set as Worker secrets, and `/legal/privacidad` and `/legal/terminos` answer 200.
- [ ] LLM provider on a paid tier with no training on prompts, and its DPA signed.
- [ ] Production Worker deployed with its secrets (`wrangler secret put`), and the apps built with the production edge URL (HTTPS).
- [ ] Real-device checks:
  - [ ] sharing the PDF to a mail app and to a messaging app, which tests the share timing (ADR-0008);
  - [ ] the consent v5 links open the browser on both platforms;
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
- [ ] Fill in the Play data safety form and the App Store privacy labels from the drafted answers ([`google-play-data-safety.md`](../store/google-play-data-safety.md), [`app-store-privacy-labels.md`](../store/app-store-privacy-labels.md)).
- [ ] Health app policies: Google Play's health apps declaration ([`google-play-health-declaration.md`](../store/google-play-health-declaration.md)), and App Store guideline 5.1.3 on health data.
- [x] Add the iOS privacy manifest (`PrivacyInfo.xcprivacy`, `UserDefaults` reason `CA92.1`) before the first TestFlight upload (M7).
- [ ] Screenshots taken from the fit-tested screens.

## Freemium (RevenueCat), deferred

The repository has no paywall yet. RevenueCat needs store accounts, products and an API key, and none exists. When they do:

- [ ] Decide what is free and what is paid. "Cuándo consultar" and "Borrar todos mis datos" are always free.
- [ ] Put the RevenueCat SDK key only in build config; it is a public SDK key, but it is still not hardcoded.
- [ ] Check that no health data is sent to RevenueCat as attributes.
