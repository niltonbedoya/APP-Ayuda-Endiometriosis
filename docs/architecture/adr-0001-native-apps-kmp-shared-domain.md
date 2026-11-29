# ADR-0001: Native apps with a Kotlin Multiplatform shared domain

> **Update (M1, 2026-11-29, [ADR-0009](adr-0009-wellness-positioning.md)).** Red-flag triage is removed from the shared domain. The decision stands for the rules that remain: the traffic light, the grocery list, the workout gate and the cycle engine.

- Status: accepted (2026-11-28)

## Context

The owner asked for fully native apps (Kotlin/Compose on Android, Swift/SwiftUI on iOS). The safety rules (red-flag triage, traffic-light classification, grocery parity, workout gating, cycle engine) must behave identically on both platforms and offline (SAF-2). Writing them twice doubles the surface where a safety bug can hide.

## Decision

- `shared/` is a Kotlin Multiplatform module with `jvm` (consumed by the Android app) and `iosArm64` / `iosSimulatorArm64` targets (consumed by iOS as the `Shared` framework through `embedAndSignAppleFrameworkForXcode`).
- Only deterministic domain logic and contract models live in `shared/`. UI stays fully native per platform.
- Golden test vectors in `shared/contracts/vectors/*.json` are the cross-language truth: Kotlin (jvm + iOS simulator), and the edge TypeScript suite run the same vectors.
- The iOS project is generated with XcodeGen from `ios/project.yml`; `.xcodeproj` is never committed.
- Toolchain: Gradle 9.9, AGP 9.5 (built-in Kotlin), Kotlin 2.4, compileSdk 37.2, minSdk 26, iOS 17.

## Consequences

- One implementation of every safety rule; iOS gets it for free.
- iOS targets compile only on macOS: local development on Windows covers `jvm`; CI (`macos-latest`) covers iOS.
- Swift sees Kotlin types through Objective-C headers; `SharedBridge.swift` isolates those naming quirks.
