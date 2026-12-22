package xinqi.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class ReportsTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private Connection sample() throws Exception {
        Connection db = DriverManager.getConnection("jdbc:sqlite::memory:");
        try (Statement s = db.createStatement()) {
            s.execute("CREATE TABLE counts(day TEXT, contract TEXT, n INTEGER, PRIMARY KEY(day,contract))");
            s.execute("CREATE TABLE dirty(day TEXT PRIMARY KEY)");
            s.execute("INSERT INTO counts VALUES ('2024-12-27','b',1), ('2024-12-30','a',3000000000),"
                    + "('2025-01-02','b',3), ('2025-01-02','a',5), ('2025-01-07','a',10)");
            s.execute("INSERT INTO dirty SELECT DISTINCT day FROM counts");
        }
        return db;
    }

    private void report(Path path, long total, String... rows) throws Exception {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        assertEquals("行情总数\t" + total, lines.get(2));
        assertEquals("合约\t行情条数", lines.get(3));
        assertArrayEquals(rows, lines.subList(4, lines.size()).toArray(new String[0]));
    }

    @Test public void crossYearIsoWeekUsesSeparateCalendarMonthSubtotals() throws Exception {
        Path root = temp.newFolder().toPath();
        try (Connection db = sample()) {
            Reports.publish(db, root);
            report(root.resolve("2025/2025-01/2025-W01/2025-01-02.txt"), 8, "a\t5", "b\t3");
            report(root.resolve("2024/2024-12/2025-W01/week-in-month.txt"), 3000000000L, "a\t3000000000");
            report(root.resolve("2025/2025-01/2025-W01/week-in-month.txt"), 8, "a\t5", "b\t3");
            report(root.resolve("iso-weeks/2025/2025-W01.txt"), 3000000008L, "a\t3000000005", "b\t3");
            report(root.resolve("2024/2024-12/month.txt"), 3000000001L, "a\t3000000000", "b\t1");
            report(root.resolve("2024/year.txt"), 3000000001L, "a\t3000000000", "b\t1");
            report(root.resolve("2025/2025-01/month.txt"), 18, "a\t15", "b\t3");
            report(root.resolve("2025/year.txt"), 18, "a\t15", "b\t3");
            try (Statement s = db.createStatement()) {
                s.execute("UPDATE counts SET n=8 WHERE day='2025-01-02' AND contract='a'");
                s.execute("INSERT INTO dirty VALUES ('2025-01-02')");
            }
            Reports.publish(db, root);
            report(root.resolve("iso-weeks/2025/2025-W01.txt"), 3000000011L, "a\t3000000008", "b\t3");
            report(root.resolve("2025/year.txt"), 21, "a\t18", "b\t3");
        }
    }

    @Test public void partialPublicationLeavesDirtyDatesForRetry() throws Exception {
        Path root = temp.newFolder().toPath();
        Path blockingFile = Files.createFile(root.resolve("iso-weeks"));
        try (Connection db = sample()) {
            assertThrows(IOException.class, () -> Reports.publish(db, root));
            try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM dirty")) {
                assertTrue(r.next());
                assertEquals(4, r.getInt(1));
            }
            Files.delete(blockingFile);
            Reports.publish(db, root);
            Reports.publish(db, root);
            report(root.resolve("iso-weeks/2025/2025-W01.txt"), 3000000008L, "a\t3000000005", "b\t3");
            try (Statement s = db.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM dirty")) {
                assertTrue(r.next());
                assertEquals(0, r.getInt(1));
            }
        }
    }
}
