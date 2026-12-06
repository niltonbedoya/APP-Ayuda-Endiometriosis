@testable import AyudaEndo
import Security
import XCTest

/// P8-S4: schema, migrations and repositories on a real SQLCipher database, with an in-memory Keychain.
final class EncryptedDatabaseTests: XCTestCase {
    private var directory: TemporaryDirectory!

    override func setUpWithError() throws {
        directory = try TemporaryDirectory()
    }

    override func tearDown() {
        directory.remove()
    }

    // MARK: Schema and migrations

    func testAnEmptyDatabaseMigratesToTheAndroidVersion3Schema() async throws {
        let storage = TestStorage(directory: directory)
        let schema: [String: [String]] = try await storage.database.read { connection in
            var tables: [String: [String]] = [:]
            for table in DatabaseSchema.tables {
                tables[table] = try connection.query("SELECT name FROM pragma_table_info(?) ORDER BY cid", [.text(table)]) {
                    $0.text(0) ?? ""
                }
            }
            return tables
        }
        XCTAssertEqual(schema, [
            "check_ins": ["date", "discomfort", "energy", "bloating", "flow_level", "note", "traffic_light"],
            "profile": ["id", "last_period_start", "cycle_length", "period_length"],
            "consent": ["id", "version", "accepted_at_epoch_ms"],
            "nutrition_plan": ["id", "schema_version", "plan_json"],
            "install_token": ["id", "token"],
            "reminders": ["id", "name", "times", "days", "alert_offset", "position"],
            "reminder_log": ["occurrence_key", "reminder_id", "name", "scheduled_day", "scheduled_minute", "marked_day", "marked_minute"],
            "day_notes": ["date", "text", "updated_at"],
        ])
        let version: Int = try await storage.database.read { try $0.userVersion() }
        XCTAssertEqual(version, DatabaseSchema.currentVersion)
        XCTAssertEqual(DatabaseSchema.currentVersion, 9)
        XCTAssertFalse(DatabaseSchema.tables.contains("medical_report"), "erase never names the dropped table")
    }

    /// The `medical_report` table's entry in `sqlite_master`: 0 once step 5 dropped it.
    private static let medicalReportTable = "SELECT count(*) FROM sqlite_master WHERE type = 'table' AND name = 'medical_report'"

    func testAVersion1DatabaseKeepsItsRowsWhenMigrated() throws {
        // Build Android's version 1 by hand (step 1 only), then open it with the current schema.
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 9, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps[0] { try connection.execute(statement) }
            try connection.setUserVersion(1)
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 4, 1234)")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        try DatabaseSchema.migrate(connection)
        XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
        XCTAssertEqual(try connection.scalar("SELECT accepted_at_epoch_ms FROM consent"), .integer(1234))
        XCTAssertEqual(try connection.scalar("SELECT count(*) FROM nutrition_plan"), .integer(0))
        XCTAssertEqual(try connection.scalar(Self.medicalReportTable), .integer(0), "step 5 drops the table step 3 made")
    }

    func testAVersion2DatabaseKeepsEveryRowWhenMigrated() throws {
        // Android's version 2 (steps 1 and 2), with a row in each table, then steps 3 to 5.
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 7, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps[0] + DatabaseSchema.steps[1] { try connection.execute(statement) }
            try connection.setUserVersion(2)
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 4, 1234)")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v2')")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        defer { connection.close() }
        try DatabaseSchema.migrate(connection)
        XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
        XCTAssertEqual(try connection.scalar("SELECT accepted_at_epoch_ms FROM consent"), .integer(1234))
        XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v2"))
        XCTAssertEqual(try connection.scalar(Self.medicalReportTable), .integer(0))
    }

    /// M1 (WEL-1): Android's version 3 with two stored check-ins, then step 4 drops the removed triage columns.
    /// Every row survives with the same kept values, and so does every other table.
    func testAVersion3DatabaseDropsTheTriageColumnsAndKeepsEveryValue() throws {
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 5, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps[0] + DatabaseSchema.steps[1] + DatabaseSchema.steps[2] {
                try connection.execute(statement)
            }
            try connection.setUserVersion(3)
            try connection.run(
                "INSERT INTO check_ins VALUES ('2026-11-27', 10, 'SUDDEN', 2, 1, 'VERY_HEAVY', 'FEVER,SYNCOPE', 'nota sintética', "
                    + "'RED', 'EMERGENCY_REDIRECT', 'ABNORMAL_HEAVY_BLEEDING,FEVER,SUDDEN_SEVERE_PAIN,SYNCOPE')"
            )
            // A stored light is kept as stored, even when the classifier would now say otherwise.
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-28', 2, NULL, 4, 0, 'NONE', '', NULL, 'YELLOW', 'SAFE', '')")
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 4, 1234)")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v3')")
            try connection.run("INSERT INTO medical_report VALUES ('r-1', 'Ecografía', 20785, 'Texto sintético', 1234)")
            connection.close()
        }
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            defer { connection.close() }
            try DatabaseSchema.migrate(connection)
            XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
            let columns = try connection.query("SELECT name, type, `notnull`, pk FROM pragma_table_info('check_ins') ORDER BY cid") { row -> String in
                "\(row.text(0) ?? "") \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
            }
            // The same columns, types and primary key as Android's Room `CheckInEntity` (schema 4.json, renamed in 7.json).
            XCTAssertEqual(columns, [
                "date TEXT 1 1", "discomfort INTEGER 1 0", "energy INTEGER 1 0", "bloating INTEGER 1 0",
                "flow_level TEXT 1 0", "note TEXT 0 0", "traffic_light TEXT 1 0",
            ])
            XCTAssertEqual(try connection.scalar("SELECT accepted_at_epoch_ms FROM consent"), .integer(1234))
            XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v3"))
            XCTAssertEqual(try connection.scalar(Self.medicalReportTable), .integer(0), "step 5 drops the saved scans")
            let rows = try connection.query("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date") { row -> String in
                "\(row.text(0) ?? "") \(row.int(1)) \(row.int(2)) \(row.int(3)) \(row.text(4) ?? "") \(row.text(5) ?? "NULL") \(row.text(6) ?? "")"
            }
            XCTAssertEqual(rows, ["2026-11-27 10 2 1 VERY_HEAVY nota sintética RED", "2026-11-28 2 4 0 NONE NULL YELLOW"])
        }
    }

    /// M2 (ADR-0009): Android's version 4 with a row in every table, then step 5 drops `medical_report` and every
    /// saved scan in it. Every other table keeps every row and value.
    func testAVersion4DatabaseDropsTheMedicalReportTableAndKeepsEveryOtherValue() throws {
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 3, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps.prefix(4).flatMap({ $0 }) {
                try connection.execute(statement)
            }
            try connection.setUserVersion(4)
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-27', 10, 2, 1, 'VERY_HEAVY', 'nota sintética', 'RED')")
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-28', 2, 4, 0, 'NONE', NULL, 'YELLOW')")
            try connection.run("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 0, 1, 1)")
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 4, 1234)")
            try connection.run("INSERT INTO nutrition_plan VALUES (0, 1, '{\"plan\":\"sintético\"}')")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v4')")
            try connection.run("INSERT INTO medical_report VALUES ('r-1', 'Ecografía', 20785, 'Texto sintético', 1234)")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        defer { connection.close() }
        try DatabaseSchema.migrate(connection)

        XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
        XCTAssertEqual(try connection.scalar(Self.medicalReportTable), .integer(0), "the scanned reports table is gone")
        let rows = try connection.query("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date") { row -> String in
            "\(row.text(0) ?? "") \(row.int(1)) \(row.int(2)) \(row.int(3)) \(row.text(4) ?? "") \(row.text(5) ?? "NULL") \(row.text(6) ?? "")"
        }
        XCTAssertEqual(rows, ["2026-11-27 10 2 1 VERY_HEAVY nota sintética RED", "2026-11-28 2 4 0 NONE NULL YELLOW"])
        let profile = try connection.query("SELECT id, last_period_start, cycle_length, period_length FROM profile") { row -> String in
            "\(row.int(0)) \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
        }
        XCTAssertEqual(profile, ["0 2026-11-06 29 6"])
        XCTAssertEqual(try connection.scalar("SELECT accepted_at_epoch_ms FROM consent"), .integer(1234))
        XCTAssertEqual(try connection.scalar("SELECT version FROM consent"), .integer(4))
        XCTAssertEqual(try connection.scalar("SELECT plan_json FROM nutrition_plan"), .text("{\"plan\":\"sintético\"}"))
        XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v4"))
    }

    /// M3 (WEL-4): Android's version 5 with a row in every table, then step 6 drops the retired pregnancy,
    /// breastfeeding and anticoagulant columns from `profile`. The cycle data and every other table keep every value.
    func testAVersion5DatabaseDropsTheRiskProfileColumnsAndKeepsEveryOtherValue() throws {
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 2, count: 32)
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps.prefix(5).flatMap({ $0 }) {
                try connection.execute(statement)
            }
            try connection.setUserVersion(5)
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-27', 10, 2, 1, 'VERY_HEAVY', 'nota sintética', 'RED')")
            try connection.run("INSERT INTO check_ins VALUES ('2026-11-28', 2, 4, 0, 'NONE', NULL, 'YELLOW')")
            try connection.run("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6, 1, 1, 1)")
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 4, 1234)")
            try connection.run("INSERT INTO nutrition_plan VALUES (0, 1, '{\"plan\":\"sintético\"}')")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v5')")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        defer { connection.close() }
        try DatabaseSchema.migrate(connection)

        XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
        let columns = try connection.query("SELECT name, type, `notnull`, pk FROM pragma_table_info('profile') ORDER BY cid") { row -> String in
            "\(row.text(0) ?? "") \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
        }
        // The same columns, types and primary key as Android's Room `ProfileEntity` (schema 6.json).
        XCTAssertEqual(columns, [
            "id INTEGER 1 1", "last_period_start TEXT 1 0", "cycle_length INTEGER 1 0", "period_length INTEGER 1 0",
        ])
        let profile = try connection.query("SELECT * FROM profile") { row -> String in
            "\(row.int(0)) \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
        }
        XCTAssertEqual(profile, ["0 2026-11-06 29 6"])
        let rows = try connection.query("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date") { row -> String in
            "\(row.text(0) ?? "") \(row.int(1)) \(row.int(2)) \(row.int(3)) \(row.text(4) ?? "") \(row.text(5) ?? "NULL") \(row.text(6) ?? "")"
        }
        XCTAssertEqual(rows, ["2026-11-27 10 2 1 VERY_HEAVY nota sintética RED", "2026-11-28 2 4 0 NONE NULL YELLOW"])
        XCTAssertEqual(try connection.scalar("SELECT accepted_at_epoch_ms FROM consent"), .integer(1234))
        XCTAssertEqual(try connection.scalar("SELECT version FROM consent"), .integer(4))
        XCTAssertEqual(try connection.scalar("SELECT plan_json FROM nutrition_plan"), .text("{\"plan\":\"sintético\"}"))
        XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v5"))
    }

    /// Version 7 (M4, ADR-0009, Android `MIGRATION_6_7`): the check-in columns take the wellness names `discomfort`
    /// and `flow_level`. Every row keeps every value, every flow value included, and no other table is touched.
    func testAVersion6DatabaseRenamesTheCheckInColumnsAndKeepsEveryValue() throws {
        let location = directory.location
        try location.prepareDirectory()
        let key = Data(repeating: 3, count: 32)
        let flows = FlowLevelValue.allCases
        let lights = ["GREEN", "YELLOW", "RED"]
        do {
            let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
            for statement in DatabaseSchema.steps.prefix(6).flatMap({ $0 }) {
                try connection.execute(statement)
            }
            try connection.setUserVersion(6)
            for (index, flow) in flows.enumerated() {
                let note = index % 2 == 0 ? "'nota \(index)'" : "NULL"
                try connection.run(
                    "INSERT INTO check_ins VALUES ('2026-11-\(10 + index)', \(index * 2), \(1 + index % 5), \(index % 4), '\(flow.rawValue)', \(note), '\(lights[index % lights.count])')"
                )
            }
            try connection.run("INSERT INTO profile VALUES (0, '2026-11-06', 29, 6)")
            try connection.run("INSERT INTO consent (id, version, accepted_at_epoch_ms) VALUES (0, 4, 1234)")
            try connection.run("INSERT INTO nutrition_plan VALUES (0, 1, '{\"plan\":\"sintético\"}')")
            try connection.run("INSERT INTO install_token (id, token) VALUES (0, 'token-v6')")
            connection.close()
        }
        let connection = try SQLiteConnection(path: location.databaseURL.path, key: key)
        defer { connection.close() }
        try DatabaseSchema.migrate(connection)

        XCTAssertEqual(try connection.userVersion(), DatabaseSchema.currentVersion)
        let columns = try connection.query("SELECT name, type, `notnull`, pk FROM pragma_table_info('check_ins') ORDER BY cid") { row -> String in
            "\(row.text(0) ?? "") \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
        }
        // The same columns, types and primary key as Android's Room `CheckInEntity` (schema 7.json).
        XCTAssertEqual(columns, [
            "date TEXT 1 1", "discomfort INTEGER 1 0", "energy INTEGER 1 0", "bloating INTEGER 1 0",
            "flow_level TEXT 1 0", "note TEXT 0 0", "traffic_light TEXT 1 0"
        ])
        let rows = try connection.query("SELECT date, discomfort, energy, bloating, flow_level, note, traffic_light FROM check_ins ORDER BY date") { row -> String in
            "\(row.text(0) ?? "") \(row.int(1)) \(row.int(2)) \(row.int(3)) \(row.text(4) ?? "") \(row.text(5) ?? "NULL") \(row.text(6) ?? "")"
        }
        let expected = flows.enumerated().map { index, flow in
            "2026-11-\(10 + index) \(index * 2) \(1 + index % 5) \(index % 4) \(flow.rawValue) \(index % 2 == 0 ? "nota \(index)" : "NULL") \(lights[index % lights.count])"
        }
        XCTAssertEqual(rows, expected)
        let profile = try connection.query("SELECT * FROM profile") { row -> String in
            "\(row.int(0)) \(row.text(1) ?? "") \(row.int(2)) \(row.int(3))"
        }
        XCTAssertEqual(profile, ["0 2026-11-06 29 6"])
        XCTAssertEqual(try connection.scalar("SELECT accepted_at_epoch_ms FROM consent"), .integer(1234))
        XCTAssertEqual(try connection.scalar("SELECT plan_json FROM nutrition_plan"), .text("{\"plan\":\"sintético\"}"))
        XCTAssertEqual(try connection.scalar("SELECT token FROM install_token"), .text("token-v6"))
    }

    func testANewerSchemaIsRefusedInsteadOfMisread() throws {
        let path = directory.url.appendingPathComponent("newer.db").path
        let connection = try SQLiteConnection(path: path, key: Data(repeating: 1, count: 32))
        try connection.setUserVersion(DatabaseSchema.currentVersion + 1)
        XCTAssertThrowsError(try DatabaseSchema.migrate(connection)) { error in
            XCTAssertEqual(error as? DatabaseSchema.NewerSchemaError, DatabaseSchema.NewerSchemaError(version: DatabaseSchema.currentVersion + 1))
        }
    }

    func testANegativeSchemaVersionIsRefusedWithATypedError() throws {
        let path = directory.url.appendingPathComponent("negative.db").path
        let connection = try SQLiteConnection(path: path, key: Data(repeating: 1, count: 32))
        defer { connection.close() }
        try connection.setUserVersion(-1)
        XCTAssertThrowsError(try DatabaseSchema.migrate(connection)) { error in
            XCTAssertEqual(error as? DatabaseSchema.InvalidSchemaVersionError, DatabaseSchema.InvalidSchemaVersionError(version: -1))
        }
    }

    func testTransientSQLiteFailuresAreTemporaryAndAWrongKeyIsNot() {
        // SQLITE_FULL 13, SQLITE_IOERR_READ 266 (extended), SQLITE_BUSY 5; SQLITE_NOTADB 26 is LOCKED instead.
        XCTAssertTrue(SQLiteError(code: 13, message: "full").isTransient)
        XCTAssertTrue(SQLiteError(code: 266, message: "read").isTransient)
        XCTAssertTrue(SQLiteError(code: 5, message: "busy").isTransient)
        XCTAssertFalse(SQLiteError(code: 26, message: "notadb").isTransient)
        // SQLITE_CANTOPEN 14 and SQLITE_CANTOPEN_ISDIR 526: a bad path or read-only volume never passes by itself.
        XCTAssertFalse(SQLiteError(code: 14, message: "cantopen").isTransient)
        XCTAssertFalse(SQLiteError(code: 526, message: "isdir").isTransient)
        XCTAssertFalse(SQLiteError(code: SQLiteError.notSQLCipherCode, message: "plain").isTransient)
    }

    func testADatabaseBusyAtOpenIsTemporarilyUnavailable() async throws {
        let storage = TestStorage(directory: directory)
        _ = try await storage.database.cipherVersion()
        // Another connection holds an exclusive lock: the first read at open fails with SQLITE_BUSY. This needs the
        // rollback journal (in WAL an exclusive transaction does not block readers) and no busy timeout, which is
        // how the wrapper opens today; the journal mode is asserted so a change to WAL fails here first.
        let locker = try SQLiteConnection(path: directory.location.databaseURL.path, key: try storage.passphrases.getOrCreate())
        defer { locker.close() }
        XCTAssertEqual(try locker.scalar("PRAGMA journal_mode"), .text("delete"))
        try locker.execute("BEGIN EXCLUSIVE")
        do {
            _ = try await storage.reopened().database.cipherVersion()
            XCTFail("a busy database must not open")
        } catch {
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable, "\(error)")
        }
    }

    func testAFileInTheWayOfTheDirectoryKeepsItsOwnErrorAndIsNotTemporary() async throws {
        try Data("not a directory".utf8).write(to: directory.location.directory)
        do {
            _ = try await TestStorage(directory: directory).database.cipherVersion()
            XCTFail("the directory cannot be prepared")
        } catch {
            // The FileManager error itself reaches the caller, not a reclassified storage state.
            XCTAssertTrue(error is CocoaError, "a permanent misconfiguration must keep its cause: \(error)")
        }
    }

    func testTheDatabaseFileIsEncryptedAndExcludedFromBackup() async throws {
        let storage = TestStorage(directory: directory)
        try await SQLiteCheckInRepository(database: storage.database).save(Fixtures.checkIn(note: "MARKER-NOTE-91b2"))
        let url = directory.location.databaseURL
        let bytes = try Data(contentsOf: url)
        XCTAssertNil(bytes.range(of: Data("MARKER-NOTE-91b2".utf8)))
        let values = try directory.location.directory.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(values.isExcludedFromBackup, true)
        let version: String = try await storage.database.cipherVersion()
        XCTAssertFalse(version.isEmpty)
    }

    // MARK: Repositories

    func testCheckInsRoundTripWithTheirTrafficLight() async throws {
        let storage = TestStorage(directory: directory)
        let repository = SQLiteCheckInRepository(database: storage.database)
        let record = Fixtures.checkIn()
        try await repository.save(record)

        let loaded = try await repository.get(date: Fixtures.day)
        XCTAssertEqual(loaded, record)
        let raw: [String] = try await storage.database.read { connection in
            try connection.query("SELECT date, flow_level, traffic_light FROM check_ins") { row in
                [row.text(0) ?? "", row.text(1) ?? "", row.text(2) ?? ""]
            }.first ?? []
        }
        XCTAssertEqual(raw, ["2026-11-28", "VERY_HEAVY", "RED"])

        // Same date replaces (upsert); a nil note is stored as NULL.
        let replaced = Fixtures.checkIn(pain: 8, note: nil)
        try await repository.save(replaced)
        let reloaded = try await repository.get(date: Fixtures.day)
        XCTAssertEqual(reloaded, replaced)
        let count: SQLiteValue = try await storage.database.read { try $0.scalar("SELECT count(*) FROM check_ins") }
        XCTAssertEqual(count, .integer(1))
    }

    func testRangeIsInclusiveAndOrderedByDate() async throws {
        let repository = SQLiteCheckInRepository(database: TestStorage(directory: directory).database)
        for offset in [3, 0, 2, 5] {
            try await repository.save(Fixtures.checkIn(on: Fixtures.day.adding(days: offset)))
        }
        let found = try await repository.range(from: Fixtures.day, to: Fixtures.day.adding(days: 3))
        XCTAssertEqual(found.map(\.date), [0, 2, 3].map { Fixtures.day.adding(days: $0) })
    }

    func testProfileConsentAndTokenRoundTrip() async throws {
        let database = TestStorage(directory: directory).database
        let profiles = SQLiteProfileRepository(database: database)
        let consents = SQLiteConsentRepository(database: database)
        let tokens = SQLiteInstallTokenStore(database: database)

        let noProfile = try await profiles.get()
        XCTAssertNil(noProfile)
        let profile = UserProfile(lastPeriodStart: Fixtures.day, cycleLength: 30, periodLength: 6)
        try await profiles.save(profile)
        let loadedProfile = try await profiles.get()
        XCTAssertEqual(loadedProfile, profile)

        let record = ConsentRecord(version: 4, acceptedAt: Date(timeIntervalSince1970: 1_790_000_000.123_456))
        try await consents.save(record)
        let loadedConsent = try await consents.get()
        XCTAssertEqual(loadedConsent, record)
        XCTAssertEqual(loadedConsent?.acceptedAtEpochMs, 1_790_000_000_123)

        try await tokens.save("token-a")
        try await tokens.save("token-b")
        let token = try await tokens.get()
        XCTAssertEqual(token, "token-b")
        try await tokens.clear()
        let cleared = try await tokens.get()
        XCTAssertNil(cleared)
    }

    func testThePlanRoundTripsAndAnUnreadableRowReadsAsNoPlan() async throws {
        let database = TestStorage(directory: directory).database
        let plans = SQLiteNutritionPlanRepository(database: database)
        let none = try await plans.getActive()
        XCTAssertNil(none)

        let stored = try XCTUnwrap(StoredNutritionPlan(validating: Fixtures.planJson))
        XCTAssertNotNil(stored.decode())
        try await plans.saveActive(stored)
        let loaded = try await plans.getActive()
        XCTAssertEqual(loaded, stored)

        // Broken JSON: no crash, no plan.
        try await database.write(tables: [SQLiteNutritionPlanRepository.table]) { connection in
            try connection.run("UPDATE nutrition_plan SET plan_json = ?", [.text("{\"days\":")])
        }
        let broken = try await plans.getActive()
        XCTAssertNil(broken)

        // JSON that breaks a contract rule (day_index 9): the shared decoder rejects it without crashing.
        let invalid = Fixtures.planJson.replacingOccurrences(of: "\"day_index\":1", with: "\"day_index\":9")
        XCTAssertNil(StoredNutritionPlan(validating: invalid))
        try await database.write(tables: [SQLiteNutritionPlanRepository.table]) { connection in
            try connection.run("UPDATE nutrition_plan SET plan_json = ?", [.text(invalid)])
        }
        let rejected = try await plans.getActive()
        XCTAssertNil(rejected)

        // A valid plan under an unknown schema version.
        try await database.write(tables: [SQLiteNutritionPlanRepository.table]) { connection in
            try connection.run("UPDATE nutrition_plan SET plan_json = ?, schema_version = 2", [.text(Fixtures.planJson)])
        }
        let unknownVersion = try await plans.getActive()
        XCTAssertNil(unknownVersion)
    }

    func testACorruptEnumNameFailsInsteadOfGuessing() async throws {
        let database = TestStorage(directory: directory).database
        let repository = SQLiteCheckInRepository(database: database)
        try await repository.save(Fixtures.checkIn())
        try await database.write(tables: [SQLiteCheckInRepository.table]) { connection in
            try connection.run("UPDATE check_ins SET traffic_light = 'PURPLE'")
        }
        do {
            _ = try await repository.get(date: Fixtures.day)
            XCTFail("a corrupt row was read")
        } catch {
            XCTAssertEqual(error as? CorruptRowError, CorruptRowError(table: "check_ins"))
        }
    }

    // MARK: Observation

    func testObservationYieldsTheCurrentValueThenEachDistinctChange() async throws {
        let repository = SQLiteCheckInRepository(database: TestStorage(directory: directory).database)
        var iterator = repository.observe(date: Fixtures.day).makeAsyncIterator()
        let first = try await iterator.next()
        XCTAssertEqual(first, .some(nil))

        let record = Fixtures.checkIn()
        try await repository.save(record)
        let second = try await iterator.next()
        XCTAssertEqual(second, .some(record))

        // Saving the same values again is not a change; another date is not this observation's value.
        try await repository.save(record)
        try await repository.save(Fixtures.checkIn(on: Fixtures.day.adding(days: 1)))
        let updated = Fixtures.checkIn(pain: 9)
        try await repository.save(updated)
        let third = try await iterator.next()
        XCTAssertEqual(third, .some(updated))
    }

    // MARK: Lifecycle

    func testDataSurvivesARelaunchWithTheSameKeychain() async throws {
        let storage = TestStorage(directory: directory)
        try await SQLiteCheckInRepository(database: storage.database).save(Fixtures.checkIn())
        let relaunched = storage.reopened()
        let loaded = try await SQLiteCheckInRepository(database: relaunched.database).get(date: Fixtures.day)
        XCTAssertEqual(loaded, Fixtures.checkIn())
    }

    func testAMissingKeychainItemLocksAnExistingDatabaseAndNeverReplacesIt() async throws {
        let storage = TestStorage(directory: directory)
        try await SQLiteCheckInRepository(database: storage.database).save(Fixtures.checkIn())
        storage.keychain.setItem(nil)

        let relaunched = storage.reopened()
        do {
            _ = try await SQLiteCheckInRepository(database: relaunched.database).get(date: Fixtures.day)
            XCTFail("opened without its key")
        } catch {
            XCTAssertEqual(error as? StorageUnavailableError, .locked)
        }
        XCTAssertNil(storage.keychain.item(), "a new passphrase was created for an existing database")
        XCTAssertTrue(directory.location.databaseExists)
    }

    func testADifferentKeyForAnExistingDatabaseIsLocked() async throws {
        let storage = TestStorage(directory: directory)
        try await SQLiteCheckInRepository(database: storage.database).save(Fixtures.checkIn())
        storage.keychain.setItem(Data(repeating: 0xAB, count: 32))
        do {
            _ = try await SQLiteCheckInRepository(database: storage.reopened().database).get(date: Fixtures.day)
            XCTFail("opened with the wrong key")
        } catch {
            XCTAssertEqual(error as? StorageUnavailableError, .locked)
        }
    }

    func testATransientKeychainFailureIsTemporaryAndRetryable() async throws {
        let storage = TestStorage(directory: directory)
        try await SQLiteCheckInRepository(database: storage.database).save(Fixtures.checkIn())
        storage.keychain.failReads(with: errSecInteractionNotAllowed)
        let relaunched = storage.reopened()
        let repository = SQLiteCheckInRepository(database: relaunched.database)
        do {
            _ = try await repository.get(date: Fixtures.day)
            XCTFail("read the database while the Keychain was unavailable")
        } catch {
            XCTAssertEqual(error as? StorageUnavailableError, .temporarilyUnavailable)
        }
        storage.keychain.failReads(with: nil)
        let loaded = try await repository.get(date: Fixtures.day)
        XCTAssertEqual(loaded, Fixtures.checkIn())
    }
}
