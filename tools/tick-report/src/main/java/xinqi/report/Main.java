package xinqi.report;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;

import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Sorts.descending;

public final class Main {
    private static final String ID = "_id", SYMBOL = "instrumentID";

    static class Batch {
        final Map<LocalDate, Map<String, Long>> counts = new HashMap<>();
        int size, invalid;
        String lastId;
        private String cachedDay;
        private LocalDate day;

        void add(Document doc, String dayField) {
            lastId = doc.getObjectId(ID).toHexString();
            size++;
            Object rawDay = doc.get(dayField), rawContract = doc.get(SYMBOL);
            if (rawDay instanceof String && rawContract instanceof String) {
                String date = ((String) rawDay).trim();
                String contract = ((String) rawContract).trim();
                if (!date.equals(cachedDay)) {
                    cachedDay = date;
                    day = null;
                    if (date.length() == 8) {
                        try {
                            day = LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE);
                        } catch (DateTimeParseException ignored) { /* counted below */ }
                    }
                }
                if (day != null && !contract.isEmpty()
                        && contract.chars().noneMatch(Character::isISOControl)) {
                    counts.computeIfAbsent(day, k -> new HashMap<>()).merge(contract, 1L, Long::sum);
                    return;
                }
            }
            invalid++;
        }
    }

    static Batch read(MongoCollection<Document> ticks, String dayField, String after,
                      ObjectId endExclusive, int limit) {
        Bson range = lt(ID, endExclusive);
        if (after != null) range = and(gt(ID, new ObjectId(after)), range);
        Batch batch = new Batch();
        try (MongoCursor<Document> rows = ticks.find(range).sort(ascending(ID)).hint(ascending(ID))
                .projection(include(ID, SYMBOL, dayField)).limit(limit).batchSize(limit)
                .maxTime(120, TimeUnit.SECONDS).iterator()) {
            while (rows.hasNext()) batch.add(rows.next(), dayField);
        }
        return batch;
    }

    // Range comparisons on ObjectId cannot see other BSON types. Check both edges of
    // the ordered index before trusting this cursor, instead of silently missing rows.
    static void verifyIdType(MongoCollection<Document> ticks) {
        for (Bson order : new Bson[]{ascending(ID), descending(ID)}) {
            Document row = ticks.find().sort(order).hint(ascending(ID)).projection(include(ID))
                    .maxTime(15, TimeUnit.SECONDS).first();
            if (row != null && !(row.get(ID) instanceof ObjectId)) {
                throw new IllegalStateException("发现非 ObjectId 的 _id，停止扫描，请核对集合。");
            }
        }
    }

    static int option(String key, int fallback, int min, int max) {
        int value = Integer.parseInt(System.getenv().getOrDefault(key, String.valueOf(fallback)));
        if (value < min || value > max) throw new IllegalArgumentException(key + " out of range");
        return value;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !("run".equals(args[0]) || "once".equals(args[0]) || "preview".equals(args[0]))) {
            throw new IllegalArgumentException("Usage: java -jar tick-report.jar {preview|once|run} DATA_DIRECTORY");
        }
        boolean preview = "preview".equals(args[0]);
        Path dir = Files.createDirectories(Paths.get(args[1]).toAbsolutePath());
        Path reports = dir.resolve(preview ? "preview-reports" : "reports");
        String day = System.getenv().getOrDefault("TICK_DAY_FIELD", "tradingDay");
        if (!("tradingDay".equals(day) || "actionDay".equals(day))) {
            throw new IllegalArgumentException("TICK_DAY_FIELD must be tradingDay or actionDay");
        }
        int batchSize = option("TICK_BATCH_SIZE", 10000, 1, 100000);
        int pauseMs = option("TICK_BATCH_PAUSE_MS", 250, 0, 60000);
        int pollSeconds = option("TICK_POLL_SECONDS", 300, 1, 86400);
        int lagSeconds = option("TICK_LAG_SECONDS", 300, 1, 86400);
        MongoSource source = MongoSource.load(Paths.get(""), Paths.get(System.getProperty("user.home")),
                System.getenv("VNPY_SETTING_FILE"), System.getenv("TICK_MONGO_URI"));
        Class.forName("org.sqlite.JDBC");
        try (FileChannel file = FileChannel.open(dir.resolve("report.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = file.tryLock()) {
            if (lock == null) throw new IllegalStateException("目录已被另一个报表进程使用：" + dir);
            if (preview && Files.exists(reports)) throw new IllegalStateException("试跑请使用新的目录：" + dir);
            try (MongoClient client = MongoClients.create(source.settings);
                 Connection db = DriverManager.getConnection(preview ? "jdbc:sqlite::memory:" : "jdbc:sqlite:" + dir.resolve("counts.sqlite"))) {
                Store store = new Store(db, source.identity + "/" + day);
                MongoCollection<Document> ticks = client.getDatabase(source.database).getCollection(source.collection);
                do {
                    verifyIdType(ticks);
                    long end = Instant.now().getEpochSecond() - lagSeconds;
                    ObjectId upper = new ObjectId(String.format(Locale.ROOT, "%08x0000000000000000", end));
                    String cursor = store.checkpoint();
                    long scanned = 0, lastLog = System.nanoTime();
                    int limit = preview ? Math.min(batchSize, 100) : batchSize;
                    System.out.printf("%s mode=%s day=%s resume_after=%s oid_before=%s%n",
                            Instant.now(), args[0], day, cursor, Instant.ofEpochSecond(end));
                    while (true) {
                        Batch page = read(ticks, day, cursor, upper, limit);
                        if (page.size > 0) {
                            store.apply(cursor, page.lastId, page.counts, page.invalid);
                            cursor = page.lastId;
                            scanned += page.size;
                        }
                        if (preview || page.size < limit) break;
                        if (System.nanoTime() - lastLog >= TimeUnit.MINUTES.toNanos(1)) {
                            System.out.printf("%s scanned_this_pass=%d checkpoint=%s invalid_total=%d%n",
                                    Instant.now(), scanned, cursor, store.invalidCount());
                            lastLog = System.nanoTime();
                        }
                        Thread.sleep(pauseMs);
                    }
                    Reports.publish(db, reports);
                    System.out.printf("%s published=%s scanned_this_pass=%d invalid_total=%d checkpoint=%s%n",
                            Instant.now(), reports, scanned, store.invalidCount(), cursor);
                    if (!"run".equals(args[0])) break;
                    Thread.sleep(pollSeconds * 1000L);
                } while (true);
            }
        }
    }
}
