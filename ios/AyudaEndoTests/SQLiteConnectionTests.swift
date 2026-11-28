@testable import AyudaEndo
import XCTest

/// P8-S4: the wrapper against a real SQLCipher database in a temporary directory.
final class SQLiteConnectionTests: XCTestCase {
    private var directory: TemporaryDirectory!

    override func setUpWithError() throws {
        directory = try TemporaryDirectory()
    }

    override func tearDown() {
        directory.remove()
    }

    private var path: String { directory.url.appendingPathComponent("wrapper.db").path }

    private func key(_ byte: UInt8) -> Data { Data(repeating: byte, count: 32) }

    func testSQLCipherIsTheLinkedSQLite() throws {
        let connection = try SQLiteConnection(path: path, key: key(1))
        guard case let .text(version) = try connection.scalar("PRAGMA cipher_version") else {
            return XCTFail("PRAGMA cipher_version returned no text: the system SQLite is linked")
        }
        XCTAssertFalse(version.isEmpty)
        XCTAssertTrue(version.hasPrefix("4.20"), "expected SQLCipher 4.20.x, got \(version)")
    }

    func testTypedBindsAndColumnsRoundTrip() throws {
        let connection = try SQLiteConnection(path: path, key: key(2))
        try connection.execute("CREATE TABLE t (i INTEGER, r REAL, s TEXT, b BLOB, n TEXT)")
        try connection.run(
            "INSERT INTO t VALUES (?, ?, ?, ?, ?)",
            [.integer(Int64.max), .real(0.25), .text("ñandú ✓"), .blob(Data([0, 1, 2, 255])), .null]
        )
        let rows = try connection.query("SELECT i, r, s, b, n FROM t") { row in
            [row.value(0), row.value(1), row.value(2), row.value(3), row.value(4)]
        }
        XCTAssertEqual(rows, [[.integer(Int64.max), .real(0.25), .text("ñandú ✓"), .blob(Data([0, 1, 2, 255])), .null]])
    }

    func testATransactionRollsBackWhenItsBodyThrows() throws {
        struct Boom: Error {}
        let connection = try SQLiteConnection(path: path, key: key(3))
        try connection.execute("CREATE TABLE t (v INTEGER)")
        XCTAssertThrowsError(try connection.transaction {
            try connection.run("INSERT INTO t VALUES (1)")
            throw Boom()
        })
        XCTAssertEqual(try connection.scalar("SELECT count(*) FROM t"), .integer(0))
        try connection.transaction { try connection.run("INSERT INTO t VALUES (2)") }
        XCTAssertEqual(try connection.scalar("SELECT count(*) FROM t"), .integer(1))
    }

    func testAWrongKeyCannotOpenTheDatabase() throws {
        do {
            let connection = try SQLiteConnection(path: path, key: key(4))
            try connection.execute("CREATE TABLE t (v TEXT)")
            connection.close()
        }
        XCTAssertThrowsError(try SQLiteConnection(path: path, key: key(5))) { error in
            XCTAssertEqual((error as? SQLiteError)?.isNotADatabase, true, "\(error)")
        }
        XCTAssertNoThrow(try SQLiteConnection(path: path, key: key(4)))
    }

    func testTheFileOnDiskIsNotPlaintext() throws {
        let marker = "PLAINTEXT-MARKER-7f3a9c"
        do {
            let connection = try SQLiteConnection(path: path, key: key(6))
            try connection.execute("CREATE TABLE t (v TEXT)")
            try connection.run("INSERT INTO t VALUES (?)", [.text(marker)])
            connection.close()
        }
        let bytes = try Data(contentsOf: URL(fileURLWithPath: path))
        XCTAssertFalse(bytes.isEmpty)
        XCTAssertNil(bytes.range(of: Data(marker.utf8)), "the inserted text is readable on disk")
        XCTAssertNil(bytes.range(of: Data("SQLite format 3".utf8)), "the file has a plaintext SQLite header")
    }

    func testAClosedConnectionRefusesStatements() throws {
        let connection = try SQLiteConnection(path: path, key: key(7))
        connection.close()
        connection.close()
        XCTAssertThrowsError(try connection.execute("SELECT 1")) { error in
            XCTAssertEqual((error as? SQLiteError)?.code, SQLiteError.closedCode)
        }
    }

    func testUserVersionStartsAtZeroAndIsStored() throws {
        let connection = try SQLiteConnection(path: path, key: key(8))
        XCTAssertEqual(try connection.userVersion(), 0)
        try connection.setUserVersion(5)
        connection.close()
        XCTAssertEqual(try SQLiteConnection(path: path, key: key(8)).userVersion(), 5)
    }
}
