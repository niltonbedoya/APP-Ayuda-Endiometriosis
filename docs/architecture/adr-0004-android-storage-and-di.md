# ADR-0004: Android encrypted storage (Room + SQLCipher) and manual dependency injection

- Status: accepted (2026-11-28)

## Context

Phase 2 ships the Android MVP fully offline. Check-ins, the cycle profile and the consent record are health data under GDPR art. 9; PRIV-1 requires them to live only on the device, encrypted at rest. The data layer must stay testable on the JVM (Robolectric) without native SQLCipher, and the project wants the least technical debt possible: no framework whose cost outweighs a small object graph.

## Decision

**Storage**

- Room 2.8 (KSP) with exported schemas in `android/app/schemas/`, so every future migration is tested against the real history.
- Encryption: `net.zetetic:sqlcipher-android` through its `SupportOpenHelperFactory`. `AppDatabase.create(context, name, openHelperFactory)` takes the factory as a parameter: production passes SQLCipher's, JVM tests pass `null` (framework SQLite, in memory).
- Room 3 (`androidx.room3`) is stable but drops `SupportSQLiteOpenHelper` in favour of `SQLiteDriver`; SQLCipher's supported integration is the open-helper factory, so we stay on Room 2.8 until a supported SQLCipher driver exists. Revisit then; the migration is local to `data/db`.
- One row per local date (`check_ins.date` primary key, ISO-8601 text, `@Upsert`). Enums are stored by their stable wire names; sets/lists as sorted comma-separated names.
- The traffic light and triage result are computed by the shared domain at save time and stored with the row, so history never changes when rules evolve (the rules version is already pinned in `SharedInfo`).

**Passphrase**

- 32 random bytes from `SecureRandom`, generated once by `PassphraseManager`.
- Stored only wrapped with an AES-256-GCM key in the Android Keystore (`KeystoreKeyWrapper`, format `iv(12) || ciphertext+tag`), in `noBackupFilesDir/db_passphrase.bin`. Backups and device transfer are already disabled (`allowBackup=false`, `data_extraction_rules.xml`).
- If the file exists but cannot be unwrapped, `PassphraseUnavailableException` is thrown; a new passphrase is never created silently, because that would orphan the encrypted database.
- `KeyWrapper` is an interface so the manager's logic is unit-tested with a fake.

**Erase ("Borrar todos mis datos")**

`DeviceDataEraser` cancels reminders, clears all tables (so no row survives a failed file deletion), closes and deletes the database, deletes the passphrase file and the Keystore key, and clears preferences. The activity then rebuilds the object graph and restarts at the consent gate. The database is opened on demand; when the storage is locked (see Consequences), the eraser skips the table clearing, because those rows are unreadable ciphertext, and deletes everything else.

**Preferences**

DataStore (`marea_settings`) holds only the reminder toggle: nothing clinical lives outside the encrypted database.

**Dependency injection**

- Manual DI: `AppContainer` (interface) built once by `MareaApplication` as `DefaultAppContainer`. The database and SQLCipher's native library load lazily on first use, never at application start.
- ViewModels are created with `viewModel { … }` initializers from the container. Tests implement `AppContainer` directly (`TestAppContainer`: real Room repositories on an in-memory database, fakes for WorkManager, DataStore and the eraser).
- Hilt was rejected: a dozen bindings do not justify an annotation processor, generated components and slower builds; the container makes the graph explicit and is trivial to replace in tests.

## Consequences

- JVM tests cover DAOs, repositories, erase and the passphrase logic without a device; only `KeystoreKeyWrapper` and the real SQLCipher open need an instrumented test (not in CI yet).
- If the OS ever invalidates the Keystore key, the database becomes unreadable by design. This is handled, not a crash: `PassphraseUnavailableException` extends the domain's `StorageLockedException`, `ObserveAppGateUseCase` resolves the repositories inside its flow and maps that failure to `AppGate.STORAGE_LOCKED`, and the app shows a calm recovery screen ("No podemos abrir tus datos") with one action, "Empezar de nuevo". That action runs the same `DeviceDataEraser`, which skips clearing tables it cannot open, deletes the database files, the passphrase and the key, and then restarts the app at the consent gate. Nothing is sent anywhere. Other storage errors are not reported as locked; they still fail loudly.
- Adding a dependency means adding one property to `AppContainer` and its test double.
