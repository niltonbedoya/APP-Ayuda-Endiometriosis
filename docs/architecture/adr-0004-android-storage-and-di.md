# ADR-0004: Android encrypted storage (Room + SQLCipher) and manual dependency injection

> **Update (M1, 2026-11-29, [ADR-0009](adr-0009-wellness-positioning.md)).** A check-in now stores only its traffic light; no triage result is computed or stored. Schema version 4 (`MIGRATION_3_4`, and the same step on iOS) drops `pain_onset`, `symptoms`, `safety_status` and `emergency_reasons`, keeping every row and kept value. The use cases no longer run triage before a call; the day's note is still never sent (PRIV-2).

- Status: accepted (2026-11-28)

## Context

Phase 2 ships the Android MVP fully offline (Phase 5 adds one network use, the edge gateway, described below). Check-ins, the cycle profile and the consent record are health data under GDPR art. 9; PRIV-1 requires them to live only on the device, encrypted at rest. The data layer must stay testable on the JVM (Robolectric) without native SQLCipher, and the project wants the least technical debt possible: no framework whose cost outweighs a small object graph.

## Decision

**Storage**

- Room 2.8 (KSP) with exported schemas in `android/app/schemas/`, so every future migration is tested against the real history.
- Encryption: `net.zetetic:sqlcipher-android` through its `SupportOpenHelperFactory`. `AppDatabase.create(context, name, openHelperFactory)` takes the factory as a parameter: production passes SQLCipher's, JVM tests pass `null` (framework SQLite, in memory).
- Room 3 (`androidx.room3`) is stable but drops `SupportSQLiteOpenHelper` in favour of `SQLiteDriver`; SQLCipher's supported integration is the open-helper factory, so we stay on Room 2.8 until a supported SQLCipher driver exists. Revisit then; the migration is local to `data/db`.
- One row per local date (`check_ins.date` primary key, ISO-8601 text, `@Upsert`). Enums are stored by their stable wire names; sets/lists as sorted comma-separated names.
- The traffic light and triage result are computed by the shared domain at save time and stored with the row, so history never changes when rules evolve (the rules version is already pinned in `SharedInfo`).

**Schema history and migrations (Phase 5)**

- Version 1 (Phase 2): `check_ins`, `profile`, `consent`.
- Version 2 (Phase 5) adds two tables, so Room's `AutoMigration(from = 1, to = 2)` creates them and keeps every existing row:
  - `nutrition_plan`: one row (`id = 0`) with `schema_version` and `plan_json`, the accepted weekly menu as the shared `WeeklyNutritionPlan` JSON (`AgentJson`). `schema_version` (currently 1) names the JSON shape. A row with an unknown version or unreadable JSON reads as "no plan" instead of crashing. Proposals are never stored: only a plan the user accepted (HITL).
  - `install_token`: one row with the anonymous edge install token. It is not health data, but it lives in the encrypted database so erasing everything also forgets the install id.
- The grocery list stored inside the plan is always rebuilt on the device from the enabled days (SAF-4), on accept, on every tick and on every read; a list received from the edge is discarded.
- `AppDatabaseMigrationTest` builds each old version from its exported schema JSON (create statements and setup queries, like Room's `MigrationTestHelper`), fills it with rows of that era and opens it with the current `AppDatabase`, which validates the migrated schema. The test reads the schemas from `android/app/schemas/` through the `room.schemaDir` system property set in Gradle; it does not need `room-testing` or test assets. Every future version adds its own case.

**Passphrase**

- 32 random bytes from `SecureRandom`, generated once by `PassphraseManager`.
- Stored only wrapped with an AES-256-GCM key in the Android Keystore (`KeystoreKeyWrapper`, format `iv(12) || ciphertext+tag`), in `noBackupFilesDir/db_passphrase.bin`. Backups and device transfer are already disabled (`allowBackup=false`, `data_extraction_rules.xml`).
- If the file exists but cannot be unwrapped, a new passphrase is never created silently, because that would orphan the encrypted database. The failure is classified.
  - Permanent failures become `PassphraseUnavailableException`, a domain `StorageLockedException`. These are: the key is missing (`WrappingKeyMissingException`), `KeyPermanentlyInvalidatedException`, `UnrecoverableKeyException`, or the blob does not authenticate (`AEADBadTagException` and the rest of the `BadPaddingException` family).
  - Anything else (a busy Keystore, an I/O error, an unauthenticated user) becomes `StorageTemporarilyUnavailableException`. It is never a reason to erase.
- `wipe()` deletes the Keystore key even when the passphrase file cannot be deleted, which leaves the surviving blob unreadable, and then throws. It never reports success while the file survives.
- `KeyWrapper` is an interface so the manager's logic is unit-tested with a fake.

**Erase ("Borrar todos mis datos")**

`DeviceDataEraser` runs these steps in order:

1. Cancels reminders.
2. Clears all tables, then closes the database (`AppDatabase.clearAndClose`), so no row survives a failed file deletion.
3. Deletes the database files, the passphrase file and the Keystore key.
4. Clears preferences.

It is fail-safe: every step runs even if an earlier one failed. Clearing is best effort, because a database that cannot be opened or cleared (locked, corrupt, `SQLiteException`) holds only ciphertext that becomes unreadable once its key is gone. Only a failed removal is reported: the first failure is thrown after all steps ran. Cancellation still propagates. After a complete erase, the activity rebuilds the object graph and restarts at the consent gate. Both "Borrar todos mis datos" and "Empezar de nuevo" share one `EraseRunner` (one erase at a time, a visible failure that can be retried) and the same confirmation dialog.

The new tables need no extra erase step: `clearAllTables()` covers every table, and the erase test now also stores a menu and an install token and checks that neither survives.

**Edge gateway client (Phase 5)**

- `AgentGateway` is a domain port; `HttpAgentGateway` in `data/network` implements it on the platform `HttpURLConnection` (no new dependency). The base URL comes from `BuildConfig.EDGE_BASE_URL`, set in Gradle from one property per build type: `marea.edgeBaseUrl` for debug (default: the local `wrangler dev` server, `http://10.0.2.2:8787`) and `marea.edgeBaseUrlRelease` for release (no default, `https` only). Without a URL nothing is sent and the screen shows the calm "not available" state.
- The manifest now requests `INTERNET`, only for this gateway. The network security config allows cleartext only in debug and only to `10.0.2.2`, `localhost` and `127.0.0.1`.
- `/v1/install` is called once; the token is stored in the encrypted `install_token` table and sent as `Authorization: Bearer`. A 401 clears it and installs again, once.
- Planner requests (`NUTRITION_PLAN`, `NUTRITION_REPLACE`) wait 130 s for the 120 s edge deadline; others 40 s. Bodies are capped at 512 KiB.
- Every failure is typed (`GatewayFailure`: offline, timeout, rejected, unavailable, malformed) and nothing from the server is shown as text. A response whose `request_type` differs from the request, or that breaks the shared contract rules on decode, is malformed.
- Before any call the use cases run the shared triage on device (SAF-1, SAF-2) on today's check-in, its note and the user's message; the note itself is never sent (PRIV-2). `NutritionUseCasesTest.theCheckInNoteIsNeverInAnySerializedRequestBody` checks the exact bytes the HTTP client sends.
- The consent text changed materially, so `ConsentPolicy.CURRENT_VERSION` is now 2: it says that only a request for a menu or a dish change sends a minimal, unnamed summary (today's check-in values, cycle phases, risk flags), never notes, names or history, that nothing is stored on the server, and that everything else works offline. A stored acceptance of version 1 routes back to the consent screen on the next launch.

**Preferences**

DataStore (`marea_settings`) holds only the reminder toggle: nothing clinical lives outside the encrypted database.

**Dependency injection**

- Manual DI: `AppContainer` (interface) built once by `MareaApplication` as `DefaultAppContainer`. The database and SQLCipher's native library load lazily on first use, never at application start.
- ViewModels are created with `viewModel { … }` initializers from the container. Tests implement `AppContainer` directly (`TestAppContainer`: real Room repositories on an in-memory database, fakes for WorkManager, DataStore and the eraser).
- Hilt was rejected: a dozen bindings do not justify an annotation processor, generated components and slower builds; the container makes the graph explicit and is trivial to replace in tests.

## Consequences

- JVM tests cover DAOs, repositories, erase and the passphrase logic without a device; only `KeystoreKeyWrapper` and the real SQLCipher open need an instrumented test (not in CI yet).
- If the OS ever invalidates the Keystore key, the database becomes unreadable by design. This is handled, not a crash:
  - `ObserveAppGateUseCase` resolves the repositories inside its flow. It maps `StorageLockedException` to `AppGate.STORAGE_LOCKED` and `StorageTemporarilyUnavailableException` to `AppGate.STORAGE_UNAVAILABLE`.
  - Both states show a calm recovery screen with "Reintentar" and "Empezar de nuevo".
  - The copy is honest about which case it is. "No podemos abrir tus datos" leads with starting over; "Ahora mismo no podemos abrir tus datos" leads with retrying.
  - "Reintentar" collects the gate again, which reopens the storage.
  - "Empezar de nuevo" always asks for confirmation in a dialog before it runs `DeviceDataEraser`, so a passing Keystore hiccup can never cost data in one tap.
  - Nothing is sent anywhere.
  - Other storage errors are reported as neither state; they still fail loudly.
- `KeystoreKeyWrapper` (it throws `WrappingKeyMissingException`) and the classification of real Keystore exceptions on a device still need an instrumented test. JVM tests cover the classification with the same exception types.
- Adding a dependency means adding one property to `AppContainer` and its test double.
