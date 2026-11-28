import Foundation

/// The schema, identical to Android's Room schema version 3 (`android/app/schemas/.../3.json`): same tables,
/// columns, types and primary keys. Room's own bookkeeping table (`room_master_table`) is Android-only.
///
/// Migrations are keyed on `PRAGMA user_version`. Each step runs in its own transaction together with the version
/// bump, so a failed step leaves the previous version intact. iOS never shipped version 1, but replaying Android's
/// history keeps one schema story for both apps; a new install runs every step.
enum DatabaseSchema {
    static let currentVersion = 3

    /// Every table, in creation order. Erase clears all of them.
    static let tables: [String] = ["check_ins", "profile", "consent", "nutrition_plan", "install_token", "medical_report"]

    /// `steps[n - 1]` migrates version `n - 1` to `n`.
    static let steps: [[String]] = [
        // 1. Phase 2: check-ins, profile, consent.
        [
            "CREATE TABLE IF NOT EXISTS `check_ins` (`date` TEXT NOT NULL, `pain_score` INTEGER NOT NULL, "
                + "`pain_onset` TEXT, `energy` INTEGER NOT NULL, `bloating` INTEGER NOT NULL, "
                + "`bleeding_level` TEXT NOT NULL, `symptoms` TEXT NOT NULL, `note` TEXT, "
                + "`traffic_light` TEXT NOT NULL, `safety_status` TEXT NOT NULL, `emergency_reasons` TEXT NOT NULL, "
                + "PRIMARY KEY(`date`))",
            "CREATE TABLE IF NOT EXISTS `profile` (`id` INTEGER NOT NULL, `last_period_start` TEXT NOT NULL, "
                + "`cycle_length` INTEGER NOT NULL, `period_length` INTEGER NOT NULL, `pregnant` INTEGER NOT NULL, "
                + "`breastfeeding` INTEGER NOT NULL, `anticoagulants` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `consent` (`id` INTEGER NOT NULL, `version` INTEGER NOT NULL, "
                + "`accepted_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        ],
        // 2. Phase 5: the accepted weekly menu and the edge install token. Only new tables: every row is kept.
        [
            "CREATE TABLE IF NOT EXISTS `nutrition_plan` (`id` INTEGER NOT NULL, `schema_version` INTEGER NOT NULL, "
                + "`plan_json` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `install_token` (`id` INTEGER NOT NULL, `token` TEXT NOT NULL, PRIMARY KEY(`id`))",
        ],
        // 3. Phase 9 (ADR-0008): saved report scans, the same statement as Android's `MIGRATION_2_3`. Additive only.
        [
            "CREATE TABLE IF NOT EXISTS `medical_report` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, "
                + "`report_date` INTEGER NOT NULL, `recognized_text` TEXT NOT NULL, `created_at` INTEGER NOT NULL, "
                + "PRIMARY KEY(`id`))",
        ],
    ]

    /// Singleton rows (`profile`, `consent`, `nutrition_plan`, `install_token`) use this id, like Android.
    static let singletonId: Int64 = 0

    struct NewerSchemaError: Error, Equatable {
        let version: Int
    }

    /// `PRAGMA user_version` is signed: a negative value was never written by this app, so the file is not trusted.
    struct InvalidSchemaVersionError: Error, Equatable {
        let version: Int
    }

    /// Brings [connection] to `currentVersion`. A database written by a newer app version is refused (never
    /// downgraded); it fails loudly instead of being misread.
    static func migrate(_ connection: SQLiteConnection) throws {
        let found = try connection.userVersion()
        guard found >= 0 else { throw InvalidSchemaVersionError(version: found) }
        guard found <= currentVersion else { throw NewerSchemaError(version: found) }
        for version in found..<currentVersion {
            try connection.transaction {
                for statement in steps[version] {
                    try connection.execute(statement)
                }
                try connection.setUserVersion(version + 1)
            }
        }
    }
}
