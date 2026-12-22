package xinqi.report;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.MongoCredential;
import org.bson.Document;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

final class MongoSource {
    final MongoClientSettings settings;
    final String database, collection, identity;

    static MongoSource load(Path cwd, Path home, String file, String override) throws IOException {
        Path local = cwd.resolve(".vntrader");
        Path path = file != null ? Paths.get(file) :
                (Files.exists(local) ? local : home.resolve(".vntrader")).resolve("vt_setting.json");
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("找不到 vn.py 配置文件：" + path
                    + "，请在文件中设置 tick_report.database 和 tick_report.collection");
        }
        String json = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        Document config;
        try {
            config = Document.parse(json);
        } catch (RuntimeException invalid) {
            // BSON parser errors can include the contents of other accounts' settings.
            throw new IllegalArgumentException("无法解析 vn.py 配置文件：" + path);
        }
        return new MongoSource(config, override);
    }

    private static String requiredName(Document config, String key) {
        Object value = config.get(key);
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IllegalArgumentException("请在 vn.py 配置文件中设置 " + key + "（非空字符串）");
        }
        return ((String) value).trim();
    }

    private MongoSource(Document config, String override) {
        database = requiredName(config, "tick_report.database");
        collection = requiredName(config, "tick_report.collection");
        ConnectionString uri;
        if (override != null) {
            try {
                uri = new ConnectionString(override);
            } catch (RuntimeException invalid) {
                throw new IllegalArgumentException("TICK_MONGO_URI 格式错误");
            }
        } else {
            String host = config.get("database.host", "").trim();
            Object port = config.get("database.port");
            if (!(port instanceof Integer) || (int) port < 1 || (int) port > 65535) {
                throw new IllegalArgumentException("database.port 必须在 1 到 65535 之间");
            }
            if (host.isEmpty()) throw new IllegalArgumentException("缺少 database.host");
            try {
                uri = new ConnectionString(new URI("mongodb", null, host, (int) port, "/",
                        "serverSelectionTimeoutMS=10000&socketTimeoutMS=130000", null).toASCIIString());
            } catch (URISyntaxException | IllegalArgumentException invalid) {
                throw new IllegalArgumentException("database.host 必须是有效的主机名或 IP 地址");
            }
        }
        MongoClientSettings.Builder builder = MongoClientSettings.builder().applyConnectionString(uri);
        if (override == null) {
            String user = config.get("database.user", "");
            String password = config.get("database.password", "");
            if (user.isEmpty() && !password.isEmpty()) {
                throw new IllegalArgumentException("配置 database.password 时必须同时提供 database.user");
            }
            if (!user.isEmpty()) {
                builder.credential(MongoCredential.createCredential(user, "admin", password.toCharArray()));
            }
        }
        settings = builder.build();
        // Keep existing checkpoints usable, without persisting the URI or credentials.
        identity = uri.getHosts() + "/" + uri.getRequiredReplicaSetName() + "/" + database + "." + collection;
    }
}
