# Marea — APP Ayuda Endometriosis

[![Android](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/android.yml/badge.svg)](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/android.yml)
[![Edge](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/edge.yml/badge.svg)](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/edge.yml)
[![iOS](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/ios.yml/badge.svg)](https://github.com/niltonbedoya/APP-Ayuda-Endiometriosis/actions/workflows/ios.yml)

A native Android and iOS assistant for people living with endometriosis. It pairs the menstrual cycle with the user's own symptom history to anticipate flares and pain peaks. It then adapts nutrition, movement and information to the days ahead. Health data stays on the phone, encrypted.

> **Not a medical device.** Marea does not diagnose or prescribe. When a check-in shows a red flag (sudden severe pain, heavy bleeding, fainting, fever), the app stops and points to emergency care. In an emergency, call your local emergency number (112 in Spain and the EU).

## What it does

| Feature | What the user gets | Status |
|---|---|---|
| Daily check-in | Pain, energy, bloating and bleeding in under 30 seconds, one thumb, no typing | Available (Android) |
| Red-flag triage | Deterministic, on-device and offline. A red flag always wins over everything else | Available (Android, edge) |
| Traffic-light calendar | Each day RED / YELLOW / GREEN, always with an icon and a word, never color alone | Available (Android) |
| Cycle forecast | Phase, cycle day and risk windows for the next 7–14 days, from the user's own records | Available (Android) |
| Weekly menu | 7-day anti-inflammatory plan per projected phase. The user accepts it or discards it, and replaces any meal with one message. The grocery list is always derived on the device | Available (Android) |
| Movement | Restorative work on RED days, progressive strength on GREEN/YELLOW days, from a curated catalog with posture cues and a set timer. Works offline; the optional AI personalization only picks catalog exercises and is checked on the device | Available (Android) |
| Supplements | Curated fact sheets with the evidence level in words, warnings and sources, never doses, plus short articles. Bundled with the app, searched on the device, nothing sent; every item is marked pending clinical review | Available (Android) |
| iOS app | Same features in SwiftUI, sharing the safety rules | Planned |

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
marea.edgeBaseUrlRelease=https://your-edge.example.com
```

With none of the signing properties set, `assembleRelease` gives an unsigned APK. With only some of them, the build fails. Then run:

```sh
./gradlew :androidApp:assembleRelease   # android/app/build/outputs/apk/release/androidApp-release.apk
```

Keep the keystore and its password backed up: every update must be signed with the same key. A release APK cannot be installed over a debug build, because the signatures differ. Uninstall the debug build first; this erases its data.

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
     │  on device: check-in, calendar, triage, cycle engine,
     │  encrypted storage (Room + SQLCipher)
     └───────────────┬────────────────────────┘
                     │  shared/: Kotlin Multiplatform safety rules
                     ▼  HTTPS, minimal de-identified summary
          edge/  Cloudflare Worker (TypeScript + Zod)
          triage → specialist agent → auditor → response
                     │
      LLM provider port: Gemini (default) · Anthropic · OpenAI · OpenRouter
```

| Folder | What lives there |
|---|---|
| [`android/`](./android) | Native Android app, clean layering `ui` → `domain` → `data` |
| [`ios/`](./ios) | Native iOS app, generated with XcodeGen |
| [`shared/`](./shared) | Kotlin Multiplatform domain shared by both apps (triage, traffic light, cycle engine, grocery list) and the JSON Schemas exported from the edge contracts |
| [`edge/`](./edge) | Gateway that holds the API keys, rate-limits, runs the agent pipeline and validates every model answer |
| [`docs/`](./docs) | ADRs, contracts, safety rules and the design system |
| [`openspec/`](./openspec) | Living specs and change proposals |

Key decisions are recorded as ADRs in [`docs/architecture/`](./docs/architecture), for example the [shared Kotlin domain](./docs/architecture/adr-0001-native-apps-kmp-shared-domain.md), the [LLM provider port](./docs/architecture/adr-0002-llm-provider-port.md) and [edge security](./docs/architecture/adr-0005-edge-gateway-security.md).

## Safety and privacy

These rules outrank every feature. A deterministic test pins each one.

| Rule | In practice |
|---|---|
| Triage first | Every input goes through red-flag triage before anything else. An emergency stops the pipeline |
| Offline safety | Red-flag detection runs on the device and never depends on a model |
| Safe movement | No heavy or strenuous training on RED days |
| Grocery parity | Every ingredient of the menu is on the grocery list and nothing else is |
| Disclaimers | Pregnancy, breastfeeding and anticoagulant notes are always shown when they apply |
| No dosing | Informational language only, never drug or supplement doses |
| Audited AI output | Every model answer is checked against its schema and the safety rules. Rejected answers are retried or replaced by a safe fallback, never shown raw |
| Data on the device | Health data is stored only on the phone, encrypted, and is not part of backups |
| No keys in the apps | All model calls go through the edge, which receives only a minimal summary without the user's name or notes |

Details: [`docs/safety/rules-v1.md`](./docs/safety/rules-v1.md) and [`docs/contracts/`](./docs/contracts).

## Contributing

- Read [`CLAUDE.md`](./CLAUDE.md) first: it holds the product rules, conventions and workflow for people and AI agents alike ([`AGENTS.md`](./AGENTS.md) points to it).
- Work is spec-driven and test-first: a spec in `openspec/`, a failing test, then the code.
- Branches `feat/…`, `fix/…`, `docs/…` or `chore/…`, [Conventional Commits](https://www.conventionalcommits.org/), small PRs to `main`. CI runs Android, edge and iOS checks per changed path.
- Code, comments and docs are in English. The app's UI copy is in Spanish (es-ES) and lives in string resources.
- Never commit secrets, keystores or real health data. Test fixtures use synthetic data.
