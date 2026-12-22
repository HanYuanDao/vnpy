package xinqi.report;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class StoreTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String SOURCE = "test-source/tradingDay";
    private static final String A = "00000000000000000000000a";
    private static final String B = "00000000000000000000000b";

    private static Map<LocalDate, Map<String, Long>> counts(long n) {
        return Collections.singletonMap(LocalDate.of(2026, 11, 27), Collections.singletonMap("IF2612", n));
    }

    private static long value(Connection db, String query) throws SQLException {
        try (Statement sql = db.createStatement(); ResultSet rs = sql.executeQuery(query)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    @Test public void restartContinuesFromCommittedIdAndDoesNotDoubleCount() throws Exception {
        Path state = folder.getRoot().toPath().resolve("state.db");
        String url = "jdbc:sqlite:" + state;
        try (Connection db = DriverManager.getConnection(url)) {
            Store s = new Store(db, SOURCE);
            assertNull(s.checkpoint());
            s.apply(null, A, counts(3_000_000_000L), 4);
        }
        try (Connection db = DriverManager.getConnection(url)) {
            Store s = new Store(db, SOURCE);
            assertEquals(A, s.checkpoint());
            assertThrows(SQLException.class, () -> s.apply(null, A, counts(10), 10));
            assertThrows(SQLException.class, () -> s.apply(null, B, counts(10), 10));
            assertThrows(SQLException.class, () -> s.apply(A, A, counts(10), 10));
            s.apply(A, B, counts(12), 2);
            assertEquals(B, s.checkpoint());
            assertEquals(6, s.invalidCount());
            assertEquals(3_000_000_012L, value(db, "SELECT n FROM counts"));
            assertEquals(1, value(db, "SELECT count(*) FROM dirty"));
        }
    }

    @Test public void failingLastStatementRollsBackCountsCursorAndInvalidTotal() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement sql = db.createStatement()) {
            Store s = new Store(db, SOURCE);
            sql.executeUpdate("CREATE TRIGGER fail_publish_marker BEFORE INSERT ON dirty BEGIN "
                    + "SELECT RAISE(ABORT, 'interrupted batch'); END");
            assertThrows(SQLException.class, () -> s.apply(null, A, counts(7), 5));
            assertTrue(db.getAutoCommit());
            assertNull(s.checkpoint());
            assertEquals(0, s.invalidCount());
            assertEquals(0, value(db, "SELECT count(*) FROM counts"));
            assertEquals(0, value(db, "SELECT count(*) FROM dirty"));
            sql.executeUpdate("DROP TRIGGER fail_publish_marker");
            s.apply(null, A, counts(7), 5);
            s.apply(A, B, Collections.emptyMap(), 3);
            assertEquals(B, s.checkpoint());
            assertEquals(8, s.invalidCount());
            assertEquals(7, value(db, "SELECT n FROM counts"));
        }
    }

    @Test public void differentSourceOrDayFieldCannotReuseState() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            Store original = new Store(db, SOURCE);
            original.apply(null, A, counts(1), 0);
            assertThrows(SQLException.class, () -> new Store(db, "other-source/tradingDay"));
            assertThrows(SQLException.class, () -> new Store(db, "test-source/actionDay"));
            assertEquals(A, new Store(db, SOURCE).checkpoint());
        }
    }
}
