import Foundation

// Repositories over `EncryptedDatabase`, mirroring `RoomRepositories.kt` and `RoomNutritionRepositories.kt`.
// Storage format (ADR-0004, same on both apps): dates as ISO-8601 text, enums by their wire name, the symptom set
// as sorted comma-separated names, the emergency reasons as comma-separated names in their stored order, booleans
// as 0/1, singleton rows with id 0.

/// A stored row that does not match the schema rules (an unknown enum name, a bad date). Never logged: it could
/// carry health data.
struct CorruptRowError: Error, Equatable, Sendable {
    let table: String
}

private let separator = ","

private func joinNames<S: Sequence>(_ names: S) -> String where S.Element == String {
    names.joined(separator: separator)
}

private func splitNames(_ text: String) -> [String] {
    text.isEmpty ? [] : text.components(separatedBy: separator)
}

struct SQLiteCheckInRepository: CheckInRepository {
    static let table = "check_ins"
    private static let columns = "date, pain_score, pain_onset, energy, bloating, bleeding_level, symptoms, note, "
        + "traffic_light, safety_status, emergency_reasons"

    let database: EncryptedDatabase

    func save(_ record: DailyCheckIn) async throws {
        let bindings = Self.bindings(record)
        try await database.write(tables: [Self.table]) { connection in
            try connection.run(
                "INSERT OR REPLACE INTO check_ins (\(Self.columns)) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                bindings
            )
        }
    }

    func get(date: LocalDate) async throws -> DailyCheckIn? {
        let iso = date.iso
        return try await database.read { connection in
            try connection.query("SELECT \(Self.columns) FROM check_ins WHERE date = ?", [.text(iso)], row: Self.decode).first
        }
    }

    func observe(date: LocalDate) -> AsyncThrowingStream<DailyCheckIn?, any Error> {
        observeTable(database, table: Self.table) { try await self.get(date: date) }
    }

    func range(from: LocalDate, to: LocalDate) async throws -> [DailyCheckIn] {
        let bounds: [SQLiteValue] = [.text(from.iso), .text(to.iso)]
        return try await database.read { connection in
            try connection.query(
                "SELECT \(Self.columns) FROM check_ins WHERE date BETWEEN ? AND ? ORDER BY date",
                bounds,
                row: Self.decode
            )
        }
    }

    func observeRange(from: LocalDate, to: LocalDate) -> AsyncThrowingStream<[DailyCheckIn], any Error> {
        observeTable(database, table: Self.table) { try await self.range(from: from, to: to) }
    }

    private static func bindings(_ record: DailyCheckIn) -> [SQLiteValue] {
        let values = record.checkIn
        return [
            .text(record.date.iso),
            .integer(Int64(values.painScore)),
            values.painOnset.map { .text($0.rawValue) } ?? .null,
            .integer(Int64(values.energy)),
            .integer(Int64(values.bloating)),
            .text(values.bleedingLevel.rawValue),
            .text(joinNames(values.symptoms.map(\.rawValue).sorted())),
            record.note.map { .text($0) } ?? .null,
            .text(record.trafficLight.rawValue),
            .text(record.safetyStatus.rawValue),
            .text(joinNames(record.emergencyReasons.map(\.rawValue))),
        ]
    }

    private static func decode(_ row: SQLiteRow) throws -> DailyCheckIn {
        func corrupt() -> CorruptRowError { CorruptRowError(table: table) }
        guard let date = row.text(0).flatMap(LocalDate.init(iso:)),
              let bleeding = row.text(5).flatMap(BleedingLevelValue.init(rawValue:)),
              let light = row.text(8).flatMap(TrafficLightValue.init(rawValue:)),
              let status = row.text(9).flatMap(SafetyStatusValue.init(rawValue:)) else { throw corrupt() }
        let onset: PainOnsetValue?
        if row.isNull(2) {
            onset = nil
        } else {
            guard let value = row.text(2).flatMap(PainOnsetValue.init(rawValue:)) else { throw corrupt() }
            onset = value
        }
        var symptoms = Set<SymptomValue>()
        for name in splitNames(row.text(6) ?? "") {
            guard let symptom = SymptomValue(rawValue: name) else { throw corrupt() }
            symptoms.insert(symptom)
        }
        var reasons: [EmergencyReasonValue] = []
        for name in splitNames(row.text(10) ?? "") {
            guard let reason = EmergencyReasonValue(rawValue: name) else { throw corrupt() }
            reasons.append(reason)
        }
        return DailyCheckIn(
            date: date,
            checkIn: CheckInValues(
                painScore: Int(row.int(1)),
                painOnset: onset,
                energy: Int(row.int(3)),
                bloating: Int(row.int(4)),
                bleedingLevel: bleeding,
                symptoms: symptoms
            ),
            note: row.text(7),
            trafficLight: light,
            safetyStatus: status,
            emergencyReasons: reasons
        )
    }
}

struct SQLiteProfileRepository: ProfileRepository {
    static let table = "profile"

    let database: EncryptedDatabase

    func get() async throws -> UserProfile? {
        try await database.read { connection in
            try connection.query(
                "SELECT last_period_start, cycle_length, period_length, pregnant, breastfeeding, anticoagulants "
                    + "FROM profile WHERE id = ?",
                [.integer(DatabaseSchema.singletonId)]
            ) { (row: SQLiteRow) throws -> UserProfile in
                guard let start = row.text(0).flatMap(LocalDate.init(iso:)) else { throw CorruptRowError(table: Self.table) }
                return UserProfile(
                    lastPeriodStart: start,
                    cycleLength: Int(row.int(1)),
                    periodLength: Int(row.int(2)),
                    risk: RiskFlags(pregnant: row.int(3) != 0, breastfeeding: row.int(4) != 0, anticoagulants: row.int(5) != 0)
                )
            }.first
        }
    }

    func observe() -> AsyncThrowingStream<UserProfile?, any Error> {
        observeTable(database, table: Self.table) { try await self.get() }
    }

    func save(_ profile: UserProfile) async throws {
        let bindings: [SQLiteValue] = [
            .integer(DatabaseSchema.singletonId),
            .text(profile.lastPeriodStart.iso),
            .integer(Int64(profile.cycleLength)),
            .integer(Int64(profile.periodLength)),
            .integer(profile.risk.pregnant ? 1 : 0),
            .integer(profile.risk.breastfeeding ? 1 : 0),
            .integer(profile.risk.anticoagulants ? 1 : 0),
        ]
        try await database.write(tables: [Self.table]) { connection in
            try connection.run(
                "INSERT OR REPLACE INTO profile (id, last_period_start, cycle_length, period_length, pregnant, "
                    + "breastfeeding, anticoagulants) VALUES (?, ?, ?, ?, ?, ?, ?)",
                bindings
            )
        }
    }
}

struct SQLiteConsentRepository: ConsentRepository {
    static let table = "consent"

    let database: EncryptedDatabase

    func get() async throws -> ConsentRecord? {
        try await database.read { connection in
            try connection.query(
                "SELECT version, accepted_at_epoch_ms FROM consent WHERE id = ?",
                [.integer(DatabaseSchema.singletonId)]
            ) { row in
                ConsentRecord(version: Int(row.int(0)), acceptedAt: Date(timeIntervalSince1970: Double(row.int(1)) / 1000))
            }.first
        }
    }

    func observe() -> AsyncThrowingStream<ConsentRecord?, any Error> {
        observeTable(database, table: Self.table) { try await self.get() }
    }

    func save(_ record: ConsentRecord) async throws {
        let bindings: [SQLiteValue] = [
            .integer(DatabaseSchema.singletonId), .integer(Int64(record.version)), .integer(record.acceptedAtEpochMs),
        ]
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("INSERT OR REPLACE INTO consent (id, version, accepted_at_epoch_ms) VALUES (?, ?, ?)", bindings)
        }
    }
}

/// The accepted weekly menu, one row of shared `WeeklyNutritionPlan` JSON. A row with an unknown
/// `schema_version` or JSON the shared rules reject reads as "no plan" (never logged: it describes the menu).
struct SQLiteNutritionPlanRepository: NutritionPlanRepository {
    static let table = "nutrition_plan"

    /// Version of the stored JSON shape: the Phase 5 `WeeklyNutritionPlan` contract (Android `PLAN_SCHEMA_VERSION`).
    static let planSchemaVersion: Int64 = 1

    let database: EncryptedDatabase

    func getActive() async throws -> StoredNutritionPlan? {
        let stored: (version: Int64, json: String)? = try await database.read { connection in
            try connection.query(
                "SELECT schema_version, plan_json FROM nutrition_plan WHERE id = ?",
                [.integer(DatabaseSchema.singletonId)]
            ) { row in (version: row.int(0), json: row.text(1) ?? "") }.first
        }
        guard let stored, stored.version == Self.planSchemaVersion else { return nil }
        // Decoded outside the actor: the shared decoder is pure and the JSON string is all that crossed.
        return StoredNutritionPlan(validating: stored.json)
    }

    func observeActive() -> AsyncThrowingStream<StoredNutritionPlan?, any Error> {
        observeTable(database, table: Self.table) { try await self.getActive() }
    }

    func saveActive(_ plan: StoredNutritionPlan) async throws {
        let bindings: [SQLiteValue] = [
            .integer(DatabaseSchema.singletonId), .integer(Self.planSchemaVersion), .text(plan.json),
        ]
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("INSERT OR REPLACE INTO nutrition_plan (id, schema_version, plan_json) VALUES (?, ?, ?)", bindings)
        }
    }
}

/// The install token lives in the same encrypted database, so erasing everything also forgets the install id.
struct SQLiteInstallTokenStore: InstallTokenStore {
    static let table = "install_token"

    let database: EncryptedDatabase

    func get() async throws -> String? {
        try await database.read { connection in
            try connection.query("SELECT token FROM install_token WHERE id = ?", [.integer(DatabaseSchema.singletonId)]) {
                $0.text(0)
            }.first ?? nil
        }
    }

    func save(_ token: String) async throws {
        try await database.write(tables: [Self.table]) { connection in
            try connection.run(
                "INSERT OR REPLACE INTO install_token (id, token) VALUES (?, ?)",
                [.integer(DatabaseSchema.singletonId), .text(token)]
            )
        }
    }

    func clear() async throws {
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("DELETE FROM install_token")
        }
    }
}

/// Saved report scans (P9-S3, ADR-0008), mirroring Android `RoomReportRepositories.kt`: the report date as an epoch
/// day, the creation time in epoch milliseconds. The recognized text is stored as read and never logged.
struct SQLiteMedicalReportRepository: MedicalReportRepository {
    static let table = "medical_report"
    private static let columns = "id, title, report_date, recognized_text, created_at"

    /// About 8,000 years either side of 1970: a value outside it was never written by this app.
    private static let epochDayBounds: ClosedRange<Int64> = -3_000_000...3_000_000

    let database: EncryptedDatabase

    func save(_ report: MedicalReport) async throws {
        let bindings: [SQLiteValue] = [
            .text(report.id),
            .text(report.title),
            .integer(Int64(report.reportDate.epochDay)),
            .text(report.recognizedText),
            .integer(report.createdAtEpochMs),
        ]
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("INSERT OR REPLACE INTO medical_report (\(Self.columns)) VALUES (?, ?, ?, ?, ?)", bindings)
        }
    }

    func all() async throws -> [MedicalReport] {
        try await database.read { connection in
            try connection.query(
                "SELECT \(Self.columns) FROM medical_report ORDER BY report_date DESC, created_at DESC",
                row: Self.decode
            )
        }
    }

    func observeAll() -> AsyncThrowingStream<[MedicalReport], any Error> {
        observeTable(database, table: Self.table) { try await self.all() }
    }

    func delete(id: String) async throws {
        try await database.write(tables: [Self.table]) { connection in
            try connection.run("DELETE FROM medical_report WHERE id = ?", [.text(id)])
        }
    }

    private static func decode(_ row: SQLiteRow) throws -> MedicalReport {
        let epochDay = row.int(2)
        guard let id = row.text(0), let title = row.text(1), let text = row.text(3),
              epochDayBounds.contains(epochDay) else { throw CorruptRowError(table: table) }
        return MedicalReport(
            id: id,
            title: title,
            reportDate: LocalDate(epochDay: Int(epochDay)),
            recognizedText: text,
            createdAtEpochMs: row.int(4)
        )
    }
}
