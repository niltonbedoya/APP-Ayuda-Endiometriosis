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

## Store listings

- [ ] Write the listing copy from the intended purpose in the MDR note. Avoid the claims it lists.
- [ ] Fill in the Play data safety form and the App Store privacy labels from the DPIA data inventory, including ML Kit telemetry if it is accepted.
- [ ] Health app policies: Google Play's health apps declaration, and App Store guideline 5.1.3 on health data.
- [ ] Screenshots taken from the fit-tested screens.

## Freemium (RevenueCat), deferred

The repository has no paywall yet. RevenueCat needs store accounts, products and an API key, and none exists. When they do:

- [ ] Decide what is free and what is paid. The red-flag triage and the emergency route are always free.
- [ ] Put the RevenueCat SDK key only in build config; it is a public SDK key, but it is still not hardcoded.
- [ ] Check that no health data is sent to RevenueCat as attributes.
