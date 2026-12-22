package xinqi.report;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

final class Reports {
    private Reports() {}

    private static final class Period {
        final LocalDate first, last;
        final String title;

        Period(String title, LocalDate first, LocalDate last) {
            this.title = title;
            this.first = first;
            this.last = last;
        }
    }

    /** Called by the single writer between committed input batches. */
    static void publish(Connection db, Path output) throws Exception {
        Map<Path, Period> pending = new LinkedHashMap<>();
        try (Statement s = db.createStatement();
             ResultSet r = s.executeQuery("SELECT day FROM dirty ORDER BY day")) {
            while (r.next()) {
                LocalDate day = LocalDate.parse(r.getString(1));
                LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                LocalDate sunday = monday.plusDays(6);
                int weekYear = monday.get(IsoFields.WEEK_BASED_YEAR);
                String week = String.format(Locale.ROOT, "%04d-W%02d",
                        weekYear, monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
                YearMonth month = YearMonth.from(day);
                LocalDate first = month.atDay(1), last = month.atEndOfMonth();
                Path yearDir = output.resolve(Integer.toString(day.getYear()));
                Path monthDir = yearDir.resolve(month.toString());
                Path weekDir = monthDir.resolve(week);
                pending.put(weekDir.resolve(day + ".txt"), new Period("日报", day, day));
                pending.put(weekDir.resolve("week-in-month.txt"), new Period("月内周小计",
                        monday.isBefore(first) ? first : monday, sunday.isAfter(last) ? last : sunday));
                pending.put(monthDir.resolve("month.txt"), new Period("月报", first, last));
                pending.put(yearDir.resolve("year.txt"), new Period("年报", day.withDayOfYear(1),
                        LocalDate.of(day.getYear(), 12, 31)));
                pending.put(output.resolve("iso-weeks").resolve(Integer.toString(weekYear))
                        .resolve(week + ".txt"), new Period("完整周报", monday, sunday));
            }
        }
        if (pending.isEmpty()) {
            return;
        }

        // Query the compact daily counters, never the remote tick collection.
        String sql = "SELECT contract, SUM(n) FROM counts WHERE day BETWEEN ? AND ? "
                + "GROUP BY contract ORDER BY contract COLLATE BINARY";
        try (PreparedStatement query = db.prepareStatement(sql)) {
            for (Map.Entry<Path, Period> entry : pending.entrySet()) {
                writeReport(query, entry.getKey(), entry.getValue());
            }
        }
        // Any exception before here leaves all dirty days available for a safe retry.
        try (Statement s = db.createStatement()) {
            s.executeUpdate("DELETE FROM dirty");
        }
    }

    private static void writeReport(PreparedStatement query, Path file, Period period) throws Exception {
        query.setString(1, period.first.toString());
        query.setString(2, period.last.toString());
        Map<String, Long> counts = new LinkedHashMap<>();
        long total = 0;
        try (ResultSet r = query.executeQuery()) {
            while (r.next()) {
                long n = r.getLong(2);
                counts.put(r.getString(1), n);
                total = Math.addExact(total, n);
            }
        }
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), ".report-", ".tmp");
        try {
            try (BufferedWriter out = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                out.write(period.title + "\n日期范围（含首尾）\t" + period.first + "\t" + period.last
                        + "\n行情总数\t" + total + "\n合约\t行情条数\n");
                for (Map.Entry<String, Long> row : counts.entrySet()) {
                    String contract = row.getKey().replace("\\", "\\\\").replace("\t", "\\t")
                            .replace("\r", "\\r").replace("\n", "\\n");
                    out.write(contract + "\t" + row.getValue() + "\n");
                }
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
