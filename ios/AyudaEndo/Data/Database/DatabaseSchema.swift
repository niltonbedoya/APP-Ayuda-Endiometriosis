import Foundation

/// The schema, identical to Android's Room schema version 7 (`android/app/schemas/.../7.json`) plus the personal
/// reminder tables of version 8 (`reminders`, `reminder_log`) and the day notes of version 9 (`day_notes`), which
/// Android's versions 8 and 9 mirror: same tables, columns, types and primary keys. Room's own bookkeeping table (`room_master_table`) is Android-only.
///
/// Migrations are keyed on `PRAGMA user_version`. Each step runs in its own transaction together with the version
/// bump, so a failed step leaves the previous version intact. iOS never shipped version 1, but replaying Android's
/// history keeps one schema story for both apps; a new install runs every step.
enum DatabaseSchema {
    static let currentVersion = 9

    /// Every table, in creation order. Erase clears all of them.
    static let tables: [String] = ["check_ins", "profile", "consent", "nutrition_plan", "install_token", "reminders", "reminder_log", "day_notes"]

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
        // 4. M1 (WEL-1): `check_ins` without the removed triage columns (`pain_onset`, `symptoms`, `safety_status`,
        // `emergency_reasons`), the same statements as Android's `MIGRATION_3_4`. The table is rebuilt in this step's
        // transaction and every row is copied with its kept values unchanged, its stored traffic light included.
        [
            "CREATE TABLE IF NOT EXISTS `check_ins_new` (`date` TEXT NOT NULL, `pain_score` INTEGER NOT NULL, "
                + "`energy` INTEGER NOT NULL, `bloating` INTEGER NOT NULL, `bleeding_level` TEXT NOT NULL, `note` TEXT, "
                + "`traffic_light` TEXT NOT NULL, PRIMARY KEY(`date`))",
            "INSERT INTO `check_ins_new` (`date`, `pain_score`, `energy`, `bloating`, `bleeding_level`, `note`, `traffic_light`) "
                + "SELECT `date`, `pain_score`, `energy`, `bloating`, `bleeding_level`, `note`, `traffic_light` FROM `check_ins`",
            "DROP TABLE `check_ins`",
            "ALTER TABLE `check_ins_new` RENAME TO `check_ins`",
        ],
        // 5. M2 (ADR-0009): no `medical_report` (the report scanner is gone), the same statement as Android's
        // `MIGRATION_4_5`. Every saved scan goes with the table; no other table is touched.
        [
            "DROP TABLE IF EXISTS `medical_report`",
        ],
        // 6. M3 (WEL-4): `profile` without the retired `pregnant`, `breastfeeding` and `anticoagulants` columns, the
        // same statements as Android's `MIGRATION_5_6`. No such data is collected any more, so none stays on the
        // device. The table is rebuilt in this step's transaction and the singleton row keeps its cycle data.
        [
            "CREATE TABLE IF NOT EXISTS `profile_new` (`id` INTEGER NOT NULL, `last_period_start` TEXT NOT NULL, "
                + "`cycle_length` INTEGER NOT NULL, `period_length` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "INSERT INTO `profile_new` (`id`, `last_period_start`, `cycle_length`, `period_length`) "
                + "SELECT `id`, `last_period_start`, `cycle_length`, `period_length` FROM `profile`",
            "DROP TABLE `profile`",
            "ALTER TABLE `profile_new` RENAME TO `profile`",
        ],
        // 7. M4 (ADR-0009): `check_ins` with the wellness names, `pain_score` → `discomfort` and `bleeding_level` →
        // `flow_level`, the same statements as Android's `MIGRATION_6_7`. The table is rebuilt in this step's transaction
        // and every row is copied with every value unchanged (the flow values keep their names), its traffic light included.
        [
            "CREATE TABLE IF NOT EXISTS `check_ins_new` (`date` TEXT NOT NULL, `discomfort` INTEGER NOT NULL, "
                + "`energy` INTEGER NOT NULL, `bloating` INTEGER NOT NULL, `flow_level` TEXT NOT NULL, `note` TEXT, "
                + "`traffic_light` TEXT NOT NULL, PRIMARY KEY(`date`))",
            "INSERT INTO `check_ins_new` (`date`, `discomfort`, `energy`, `bloating`, `flow_level`, `note`, `traffic_light`) "
                + "SELECT `date`, `pain_score`, `energy`, `bloating`, `bleeding_level`, `note`, `traffic_light` FROM `check_ins`",
            "DROP TABLE `check_ins`",
            "ALTER TABLE `check_ins_new` RENAME TO `check_ins`",
        ],
        // 8. Personal reminders (S2, S3): the reminders and the log "Hecho" writes. Only new tables: every row is kept.
        // Times and days are comma-separated ascending integers (minutes of the day, ISO weekdays), the alert is the
        // `AlertOffset` entry name, and `position` keeps the list in creation order. A log entry keeps its own name
        // snapshot and has no foreign key, so deleting a reminder keeps its entries; its occurrence key is the primary
        // key, so an occurrence has at most one entry.
        [
            "CREATE TABLE IF NOT EXISTS `reminders` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `times` TEXT NOT NULL, "
                + "`days` TEXT NOT NULL, `alert_offset` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `reminder_log` (`occurrence_key` TEXT NOT NULL, `reminder_id` TEXT NOT NULL, "
                + "`name` TEXT NOT NULL, `scheduled_day` INTEGER NOT NULL, `scheduled_minute` INTEGER NOT NULL, "
                + "`marked_day` INTEGER NOT NULL, `marked_minute` INTEGER NOT NULL, PRIMARY KEY(`occurrence_key`))",
            "CREATE INDEX IF NOT EXISTS `index_reminder_log_scheduled_day` ON `reminder_log` (`scheduled_day`)",
        ],
        // 9. Day notes (S4): one free-text note per local date, the same statement as Android's `MIGRATION_8_9`. Only
        // a new table: every row is kept. `date` is the ISO local date (like `check_ins`), `updated_at` the epoch
        // milliseconds of the last save.
        [
            "CREATE TABLE IF NOT EXISTS `day_notes` (`date` TEXT NOT NULL, `text` TEXT NOT NULL, "
                + "`updated_at` INTEGER NOT NULL, PRIMARY KEY(`date`))",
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
