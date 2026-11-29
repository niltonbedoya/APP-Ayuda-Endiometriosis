# Marea

[![Android](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/android.yml/badge.svg)](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/android.yml)
[![Edge](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/edge.yml/badge.svg)](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/edge.yml)
[![iOS](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/ios.yml/badge.svg)](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/ios.yml)

A native Android and iOS wellness assistant that follows the menstrual cycle. It tracks energy, physical discomfort and flow in a few seconds a day, shows the user's own patterns, and adapts real-food menus and movement to the day. Records stay on the phone, encrypted.

> **Not a medical device.** Marea is a lifestyle and wellbeing tool. It does not evaluate symptoms, diagnose or replace a health professional. If something worries you, talk to your health professional; in an emergency, call 112 (Spain and the EU).

> **Repositioning.** Marea is a non-medical wellness app, so that it can be published without clinical sign-offs. Triage, the report scanner, the supplement sheets and the risk profile are gone, and since M5 no copy, prompt or store listing names a condition (WEL-6). Since M6 the privacy policy and the terms are public pages, and onboarding asks for consent v5. See [ADR-0009](./docs/architecture/adr-0009-wellness-positioning.md) and [the milestones](./openspec/changes/wellness-repositioning/tasks.md).

## What it does

| Feature | What the user gets | Status |
|---|---|---|
| Daily check-in | Energy, physical discomfort, bloating and flow in under 30 seconds, one thumb, no typing | Available (Android); "molestia física" and "flujo menstrual" since M5 |
| Traffic-light calendar | Each day "Buen día", "Día moderado" or "Día de descanso", always with an icon and a word, never color alone | Available (Android), since M5 |
| Cycle patterns | Phase, cycle day and the user's own lower-energy days for the next 7–14 days, marked as an estimate during the first cycles | Available (Android); "días de menor energía" since M5 |
| Weekly menu | A 7-day plan of real food per cycle phase, with batch cooking and digestive tags. The user accepts or discards it and swaps any meal with one message. The grocery list is always derived on the device | Available (Android) |
| Movement | Gentle mobility, stretching and breathing on rest days, progressive strength on good days, from a curated catalog with posture cues and a set timer. Works offline | Available (Android); the gentle modality since M4 |
| Exportar mis registros | A PDF and a CSV of the user's own records for the dates they choose, shared only through the system share sheet, with the temporary file deleted afterwards | Available (Android) |
| "Cuándo consultar" | A static page of general guidance, always reachable and offline, with one button that opens the dialer with 112 | Available (Android) |
| Wellness notice | A small, calm note on the menu, movement and calendar screens: Marea is a wellness and habits tool | Available (Android) |
| Consent v5 | Three separate checkboxes in onboarding: the wellness disclaimer, the terms and the privacy policy (with the explicit health-data consent), each with a short summary and a link to its public page. Accept stays disabled until all three are checked; a user who accepted an older version is asked again, and nothing is sent until then | Available (Android), since M6 |
| Privacy policy and terms | Static es-ES pages served by the edge at [`/legal/privacidad`](https://marea.services-nba.com/legal/privacidad) and [`/legal/terminos`](https://marea.services-nba.com/legal/terminos): no scripts, cookies or external assets | Available, since M6; they answer 503 until the controller's name and contact are configured on the Worker |
| Red-flag triage | Clinical feature | Removed (M1) |
| Report scanner | Clinical feature | Removed (M2) |
| Supplement sheets and guide | Clinical feature | Removed (M3) |
| Disease and diagnostic wording | Copy, prompts and LLM output | Removed (M5): the WEL-6 glossary test and the auditor's `CONDITION_TERM` / `DIAGNOSTIC_TERM` rules |
| Pregnancy, breastfeeding and medication questions | Clinical profile data | Removed (M3) |
| iOS app | The same features in SwiftUI | In progress |

Phase-by-phase plan: [`docs/roadmap.md`](./docs/roadmap.md).

## Quick start

Requirements: JDK 21, Android SDK (compileSdk 37), Node 24. iOS builds need macOS with Xcode, [XcodeGen](https://github.com/yonaskolb/XcodeGen) and xcbeautify.

```sh
git clone https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis.git
cd APP-Ayuda-Endiometriosis

./agent.sh doctor   # check the toolchains (Windows: agent.cmd doctor)
./agent.sh test     # shared rules, Android unit tests and edge tests
```

Build and install the Android debug app:

```sh
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:installDebug   # with an emulator or device connected
```

### Signed release build

The release build is signed only when these Gradle properties are set outside the repository, in the `gradle.properties` of your Gradle user home (`~/.gradle`, or `GRADLE_USER_HOME`):

```properties
# PKCS12 keystore, never committed
marea.signing.storeFile=/path/to/marea-release.jks
marea.signing.keyAlias=marea
# A file holding the store and key password
marea.signing.passwordFile=/path/to/store.pass
# Optional: the release edge URL defaults to https://marea.services-nba.com (ADR-0010)
marea.edgeBaseUrlRelease=https://marea.services-nba.com
```

With none of the signing properties set, `assembleRelease` gives an unsigned APK. With only some of them, the build fails. Then run:

```sh
./gradlew :androidApp:assembleRelease   # android/app/build/outputs/apk/release/androidApp-release.apk
```

Keep the keystore and its password backed up: every update must be signed with the same key. A release APK cannot be installed over a debug build, because the signatures differ. Uninstall the debug build first; this erases its data.

Since M5 the application ID is `com.servicesnba.marea` ([ADR-0010](./docs/architecture/adr-0010-application-id-and-domain.md)). A build with the new ID cannot update one with the old `com.ayudaendo.app`: it installs as a separate app with empty data. Export the records first ("Exportar mis registros"), then uninstall the old build.

The app works offline. Only the weekly menu needs the edge gateway. To run the gateway locally, put your keys in a root `.env` file (git-ignored; see [`edge/README.md`](./edge/README.md)):

```dotenv
GEMINI_API_KEY=...
INSTALL_SIGNING_SECRET=...   # at least 32 random characters
```

```sh
./agent.sh dev   # wrangler dev on http://localhost:8787; the Android emulator reaches it at 10.0.2.2:8787
```

## Architecture

```
 android/  Kotlin + Jetpack Compose      ios/  Swift + SwiftUI
     │  on device: check-in, calendar, cycle engine,
     │  encrypted storage (Room + SQLCipher)
     └───────────────┬────────────────────────┘
                     │  shared/: Kotlin Multiplatform safety rules
                     ▼  HTTPS, minimal de-identified summary
          edge/  Cloudflare Worker (TypeScript + Zod)
          sanitize → specialist agent → auditor → response
                     │
      LLM provider port: Gemini (default) · Anthropic · OpenAI · OpenRouter
```

| Folder | What lives there |
|---|---|
| [`android/`](./android) | Native Android app, clean layering `ui` → `domain` → `data` |
| [`ios/`](./ios) | Native iOS app, generated with XcodeGen |
| [`shared/`](./shared) | Kotlin Multiplatform domain shared by both apps (traffic light, cycle engine, grocery list) and the JSON Schemas exported from the edge contracts |
| [`edge/`](./edge) | Gateway that holds the API keys, rate-limits, runs the agent pipeline and validates every model answer |
| [`docs/`](./docs) | ADRs, contracts, safety rules and the design system |
| [`openspec/`](./openspec) | Living specs and change proposals |

Key decisions are recorded as ADRs in [`docs/architecture/`](./docs/architecture), for example the [shared Kotlin domain](./docs/architecture/adr-0001-native-apps-kmp-shared-domain.md), the [LLM provider port](./docs/architecture/adr-0002-llm-provider-port.md) and [edge security](./docs/architecture/adr-0005-edge-gateway-security.md).

## Safety and privacy

These rules outrank every feature. A deterministic test pins each one.

| Rule | In practice |
|---|---|
| Wellness notice | Plans, menus and routines carry a calm note that Marea does not replace a health professional; every edge response carries it too. "Cuándo consultar" is static, offline and never reads the records |
| Safe movement | No heavy or strenuous training on RED days |
| Grocery parity | Every ingredient of the menu is on the grocery list and nothing else is |
| Real food only | No supplement, drug or dose is named or recommended, in any form: AI answers that name one are rejected |
| Audited AI output | Every model answer is checked against its schema and the safety rules. Rejected answers are retried or replaced by a safe fallback, never shown raw |
| Data on the device | Health data is stored only on the phone, encrypted, and is not part of backups |
| No keys in the apps | All model calls go through the edge, which receives only a minimal summary without the user's name or notes |
| Current consent first | Nothing leaves the phone until the current consent (v5) is accepted; both network layers check it before every request |

Details: [`docs/wellness/rules-v2.md`](./docs/wellness/rules-v2.md) and [`docs/contracts/`](./docs/contracts).

## Contributing

- Read [`CLAUDE.md`](./CLAUDE.md) first: it holds the product rules, conventions and workflow for people and AI agents alike ([`AGENTS.md`](./AGENTS.md) points to it).
- Work is spec-driven and test-first: a spec in `openspec/`, a failing test, then the code.
- Branches `feat/…`, `fix/…`, `docs/…` or `chore/…`, [Conventional Commits](https://www.conventionalcommits.org/), small PRs to `main`. CI runs Android, edge and iOS checks per changed path.
- Code, comments and docs are in English. The app's UI copy is in Spanish (es-ES) and lives in string resources.
- Never commit secrets, keystores or real health data. Test fixtures use synthetic data.
