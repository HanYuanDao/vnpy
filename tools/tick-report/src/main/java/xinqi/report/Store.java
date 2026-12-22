package xinqi.report;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Map;

/** Local counts and the last consumed ObjectId advance in the same SQLite transaction. */
final class Store {
    private final Connection db;

    Store(Connection db, String sourceId) throws SQLException {
        this.db = db;
        if (!db.getAutoCommit() || sourceId == null || sourceId.isEmpty()) {
            throw new SQLException("Store requires auto-commit and a non-empty source identity");
        }
        try (Statement sql = db.createStatement()) {
            sql.executeUpdate("CREATE TABLE IF NOT EXISTS progress (id INTEGER PRIMARY KEY CHECK(id=1),"
                    + "source TEXT NOT NULL, cursor TEXT, invalid INTEGER NOT NULL DEFAULT 0 "
                    + "CHECK(typeof(invalid)='integer' AND invalid>=0))");
        }
        try (PreparedStatement insert = db.prepareStatement(
                "INSERT OR IGNORE INTO progress(id,source) VALUES(1,?)")) {
            insert.setString(1, sourceId);
            insert.executeUpdate();
        }
        try (Statement sql = db.createStatement(); ResultSet rs = sql.executeQuery(
                "SELECT source FROM progress WHERE id=1")) {
            if (!rs.next() || !sourceId.equals(rs.getString(1))) {
                throw new SQLException("State belongs to a different source or counting policy; use a new state directory");
            }
        }
        try (Statement sql = db.createStatement()) {
            sql.executeUpdate("CREATE TABLE IF NOT EXISTS counts (day TEXT NOT NULL, contract TEXT NOT NULL,"
                    + "n INTEGER NOT NULL CHECK(typeof(n)='integer' AND n>0), PRIMARY KEY(day,contract)) WITHOUT ROWID");
            sql.executeUpdate("CREATE TABLE IF NOT EXISTS dirty (day TEXT PRIMARY KEY) WITHOUT ROWID");
        }
    }

    String checkpoint() throws SQLException {
        try (Statement sql = db.createStatement(); ResultSet rs = sql.executeQuery(
                "SELECT cursor FROM progress WHERE id=1")) {
            if (!rs.next()) throw new SQLException("Missing progress row");
            return rs.getString(1);
        }
    }

    long invalidCount() throws SQLException {
        try (Statement sql = db.createStatement(); ResultSet rs = sql.executeQuery(
                "SELECT invalid FROM progress WHERE id=1")) {
            if (!rs.next()) throw new SQLException("Missing progress row");
            return rs.getLong(1);
        }
    }

    void apply(String expectedPrevious, String lastId, Map<LocalDate, Map<String, Long>> additions,
               long invalidCount) throws SQLException {
        if (!db.getAutoCommit() || invalidCount < 0 || lastId == null || !lastId.matches("[0-9a-f]{24}")
                || (expectedPrevious != null && lastId.compareTo(expectedPrevious) <= 0)) {
            throw new SQLException("Invalid batch or non-advancing checkpoint");
        }
        db.setAutoCommit(false);
        try {
            // IS, unlike =, also matches NULL for the first batch.
            try (PreparedStatement update = db.prepareStatement(
                    "UPDATE progress SET cursor=?, invalid=invalid+? WHERE id=1 AND cursor IS ?")) {
                update.setString(1, lastId);
                update.setLong(2, invalidCount);
                update.setString(3, expectedPrevious);
                if (update.executeUpdate() != 1) throw new SQLException("Stale batch checkpoint");
            }
            try (PreparedStatement count = db.prepareStatement("INSERT INTO counts(day,contract,n) VALUES(?,?,?) "
                         + "ON CONFLICT(day,contract) DO UPDATE SET n=counts.n+excluded.n");
                 PreparedStatement dirty = db.prepareStatement("INSERT OR IGNORE INTO dirty(day) VALUES(?)")) {
                for (Map.Entry<LocalDate, Map<String, Long>> day : additions.entrySet()) {
                    String date = day.getKey().toString();
                    for (Map.Entry<String, Long> contract : day.getValue().entrySet()) {
                        count.setString(1, date);
                        count.setString(2, contract.getKey());
                        count.setLong(3, contract.getValue());
                        count.addBatch();
                    }
                    dirty.setString(1, date);
                    dirty.addBatch();
                }
                count.executeBatch();
                dirty.executeBatch();
            }
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
    }
}
