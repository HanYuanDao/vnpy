package xinqi.report;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class MongoSourceTest {
    @Rule public TemporaryFolder dir = new TemporaryFolder();

    private Path settings(Path base, String json) throws Exception {
        Path file = Files.createDirectories(base.resolve(".vntrader")).resolve("vt_setting.json");
        return Files.write(file, json.getBytes(StandardCharsets.UTF_8));
    }

    @Test public void followsVnpyDirectoryAndPreservesCheckpoints() throws Exception {
        Path cwd = dir.newFolder().toPath(), home = dir.newFolder().toPath();
        settings(home, "{'database.host':'localhost','database.port':27017,"
                + "'tick_report.database':'sample_db','tick_report.collection':'sample_quotes'}");
        MongoSource source = MongoSource.load(cwd, home, null, null);
        assertEquals("[localhost:27017]/null/sample_db.sample_quotes", source.identity);
        assertEquals(10000L, source.settings.getClusterSettings().getServerSelectionTimeout(TimeUnit.MILLISECONDS));
        assertEquals(130000, source.settings.getSocketSettings().getReadTimeout(TimeUnit.MILLISECONDS));
        Files.createDirectory(cwd.resolve(".vntrader"));
        assertThrows(IllegalArgumentException.class, () -> MongoSource.load(cwd, home, null, null));
        settings(cwd, "{'database.host':'localhost','database.port':27018,"
                + "'tick_report.database':'sample_db','tick_report.collection':'other'}");
        assertEquals("[localhost:27018]/null/sample_db.other", MongoSource.load(cwd, home, null, null).identity);
    }

    @Test public void acceptsExplicitFileAndCredentialsWithoutEmbeddingThemInSource() throws Exception {
        Path base = dir.newFolder().toPath();
        Path file = settings(base, "{'database.host':'localhost','database.port':27017,"
                + "'database.user':'read@only','database.password':'#:/?% +你',"
                + "'tick_report.database':'archive','tick_report.collection':'sample_quotes'}");
        MongoSource source = MongoSource.load(base, base, file.toString(), null);
        assertEquals("[localhost:27017]/null/archive.sample_quotes", source.identity);
        assertEquals("read@only", source.settings.getCredential().getUserName());
        assertArrayEquals("#:/?% +你".toCharArray(), source.settings.getCredential().getPassword());
    }

    @Test public void explicitUriOverridesOnlyConnectionSettings() throws Exception {
        Path base = dir.newFolder().toPath();
        String uri = "mongodb://reader:test@localhost:28017/other?replicaSet=replica";
        assertThrows(IllegalArgumentException.class, () -> MongoSource.load(base, base, null, uri));
        settings(base, "{'tick_report.database':'sample_db','tick_report.collection':'sample_quotes'}");
        MongoSource source = MongoSource.load(base, base, null, uri);
        assertEquals("[localhost:28017]/replica/sample_db.sample_quotes", source.identity);
        assertEquals("reader", source.settings.getCredential().getUserName());
    }

    @Test public void requiresBothLocalNamesEvenWithExplicitUri() throws Exception {
        Path base = dir.newFolder().toPath();
        for (String key : new String[]{"tick_report.database", "tick_report.collection"}) {
            for (String value : new String[]{"", ":'  '", ":null", ":123"}) {
                String other = key.equals("tick_report.database") ? "tick_report.collection" : "tick_report.database";
                settings(base, "{'" + other + "':'sample'" + (value.isEmpty() ? "" : ",'" + key + "'" + value) + "}");
                IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                        () -> MongoSource.load(base, base, null, "mongodb://localhost/other"));
                assertTrue(error.getMessage().contains(key));
            }
        }
    }

    @Test public void rejectsInvalidSettingsBeforeConnecting() throws Exception {
        Path base = dir.newFolder().toPath();
        for (String json : new String[]{"{'database.port':27017}", "{'database.host':'localhost'}",
                "{'database.host':'localhost','database.port':65536}",
                "{'database.host':'localhost','database.port':'invalid'}", "{'database.password':secret"}) {
            settings(base, "{'tick_report.database':'sample_db','tick_report.collection':'sample_quotes',"
                    + json.substring(1));
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> MongoSource.load(base, base, null, null));
            assertFalse(error.getMessage().contains("secret"));
        }
    }
}
