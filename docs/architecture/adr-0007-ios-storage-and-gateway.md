# ADR-0007: iOS encrypted storage (SQLCipher.swift) and edge client

- Status: accepted (2026-11-28)

## Context

Phase 8 ports the Android app to SwiftUI with feature parity. PRIV-1 requires health data to live only on the device, encrypted at rest. ADR-0004 fixed the Android side: Room + SQLCipher 4.20, a Keystore-wrapped 32-byte passphrase, and a fail-safe erase. The bootstrap plan named GRDB + SQLCipher for iOS.

GRDB supports SQLCipher only through CocoaPods, or through a fork of GRDB with an edited `Package.swift` (GRDB README, "Encryption"). A fork must be maintained by us. CocoaPods would add a second dependency manager next to XcodeGen and SPM.

## Decision

**Storage**

- Use `sqlcipher/SQLCipher.swift` 4.20.0 through SPM, declared in `ios/project.yml`. It is the same SQLCipher version as Android.
- A thin in-house wrapper sits over the C API: open, key, execute, prepared statements with typed binds, and transactions. GRDB is not used; five small tables do not justify a fork.
- The schema mirrors Android version 2: `check_ins`, `profile`, `consent`, `nutrition_plan`, `install_token`.
  - The column names, the stable enum wire names and the sorted comma-separated sets are the same.
  - `nutrition_plan.plan_json` holds the shared `WeeklyNutritionPlan` JSON.
  - Migrations are keyed on `PRAGMA user_version`.
- The database file lives in Application Support.
  - It carries `FileProtectionType.completeUntilFirstUserAuthentication`.
  - It is marked `isExcludedFromBackup`.

**Passphrase**

- 32 random bytes from `SecRandomCopyBytes`, generated once.
- Stored as a Keychain generic password with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`. It never goes to iCloud Keychain, backups or another device.
- If the database exists but the item is missing, a new passphrase is never created silently: the storage is reported LOCKED.
  - `errSecInteractionNotAllowed` and other transient statuses are TEMPORARY, never a reason to erase.
  - This is the same classification as ADR-0004.

**Erase**

The steps run in the same order as Android, and the erase is fail-safe:

1. Cancel the reminder.
2. Clear the tables, then close the database.
3. Delete the database files and the Keychain item.
4. Clear `UserDefaults`.

**Edge client**

- `URLSession` with an ephemeral configuration, so no cookies or cache.
- Redirects are refused. Bodies are capped at 512 KiB.
- Timeouts match Android: 130 s for planner requests, 40 s for the rest.
- The `/v1/install` → Bearer flow is the same, with one reinstall on 401.
- The same typed failures are used. No server text is shown.
- The base URL comes from the `EDGE_BASE_URL` build setting, through `Info.plist`.

**Out of scope for parity**

- HealthKit cycle import is deferred. Android has no Health Connect import, and the exit criterion is parity. It would also add an entitlement and a new consent topic.

## Consequences

- We own about two hundred lines of SQLite binding code. Wrapper tests in `AyudaEndoTests` run it against a real SQLCipher database on the simulator.
- A future move to GRDB is local to `ios/AyudaEndo/Data`, if GRDB ships SQLCipher over SPM.
