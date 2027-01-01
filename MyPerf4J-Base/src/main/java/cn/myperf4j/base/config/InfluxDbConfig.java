package cn.myperf4j.base.config;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import static cn.myperf4j.base.config.MyProperties.getInt;
import static cn.myperf4j.base.config.MyProperties.getStr;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.BATCH_SIZE;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.CONN_TIMEOUT;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.DATABASE;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.HOST;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.LINGER_MS;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.ORG_NAME;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.PASSWORD_V1;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.PASSWORD_V2;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.PORT;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.READ_TIMEOUT;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.TOKEN;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.USERNAME_V1;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.USERNAME_V2;
import static cn.myperf4j.base.constant.PropertyKeys.InfluxDB.VERSION;
import static cn.myperf4j.base.util.NumUtils.clamp;
import static cn.myperf4j.base.util.StrUtils.isBlank;

/**
 * Created by LinShunkang on 2020/05/24
 */
public class InfluxDbConfig {

    private static final Logger LOGGER = LoggerFactory.getLogger(InfluxDbConfig.class);

    public static final int DEFAULT_CONNECT_TIMEOUT = 3000;

    public static final int DEFAULT_READ_TIMEOUT = 5000;

    public static final int DEFAULT_BATCH_SIZE = 256 * 1024;

    public static final int MAX_BATCH_SIZE = 4 * 1024 * 1024;

    public static final int DEFAULT_LINGER_MS = 100;

    public static final int MAX_LINGER_MS = 60_000;

    private final String version;

    private final String host;

    private final int port;

    private final String database;

    private final int connectTimeout;

    private final int readTimeout;

    private final int batchSize;

    private final int lingerMs;

    public InfluxDbConfig(String version,
                          String host,
                          int port,
                          String database,
                          int connectTimeout,
                          int readTimeout,
                          int batchSize,
                          int lingerMs) {
        this.version = version;
        this.host = host;
        this.port = port;
        this.database = database;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;
        this.batchSize = normalizeBatchSize(batchSize);
        this.lingerMs = normalizeLingerMs(lingerMs);
    }

    public String version() {
        return version;
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    public String database() {
        return database;
    }

    public int connectTimeout() {
        return connectTimeout;
    }

    public int readTimeout() {
        return readTimeout;
    }

    public int batchSize() {
        return batchSize;
    }

    public int lingerMs() {
        return lingerMs;
    }

    @Override
    public String toString() {
        return "InfluxDbConfig{" +
                "version='" + version + '\'' +
                ", host='" + host + '\'' +
                ", port=" + port +
                ", database='" + database + '\'' +
                ", connectTimeout=" + connectTimeout +
                ", readTimeout=" + readTimeout +
                ", batchSize=" + batchSize +
                ", lingerMs=" + lingerMs +
                '}';
    }

    public static int normalizeBatchSize(int batchSize) {
        return clamp(batchSize, 0, MAX_BATCH_SIZE);
    }

    public static int normalizeLingerMs(int lingerMs) {
        return clamp(lingerMs, 0, MAX_LINGER_MS);
    }

    public static InfluxDbConfig loadInfluxDbConfig() {
        String version = getStr(VERSION);
        if (isBlank(version)) {
            version = "1.x";
            LOGGER.info("{} is not configured, so use '1.x' as default version.", VERSION.key());
        }

        String host = getStr(HOST);
        if (isBlank(host)) {
            host = "127.0.0.1";
            LOGGER.info("{} is not configured, so use '127.0.0.1' as default host.", HOST.key());
        }

        Integer port = getInt(PORT);
        if (port == null) {
            port = 8086;
            LOGGER.info("{} is not configured, so use '8086' as default port.", PORT.key());
        }

        final String db = getStr(DATABASE);
        final int connTimeout = getInt(CONN_TIMEOUT, DEFAULT_CONNECT_TIMEOUT);
        final int readTimeout = getInt(READ_TIMEOUT, DEFAULT_READ_TIMEOUT);
        final int batchSize = getInt(BATCH_SIZE, DEFAULT_BATCH_SIZE);
        final int lingerMs = getInt(LINGER_MS, DEFAULT_LINGER_MS);
        if (version.startsWith("3.")) {
            return loadV3Config(version, host, port, db, connTimeout, readTimeout, batchSize, lingerMs);
        } else if (version.startsWith("2.")) {
            return loadV2Config(version, host, port, db, connTimeout, readTimeout, batchSize, lingerMs);
        } else {
            return loadV1Config(version, host, port, db, connTimeout, readTimeout, batchSize, lingerMs);
        }
    }

    private static InfluxDbV3Config loadV3Config(String v,
                                                 String host,
                                                 int port,
                                                 String db,
                                                 int connTimeout,
                                                 int readTimeout,
                                                 int batchSize,
                                                 int lingerMs) {
        return new InfluxDbV3Config(v, host, port, db, connTimeout, readTimeout, batchSize, lingerMs, getStr(TOKEN));
    }

    private static InfluxDbV2Config loadV2Config(String v,
                                                 String host,
                                                 int port,
                                                 String db,
                                                 int connTimeout,
                                                 int readTimeout,
                                                 int batchSize,
                                                 int lingerMs) {
        final String orgName = getStr(ORG_NAME);
        final String username = getStr(USERNAME_V2);
        final String password = getStr(PASSWORD_V2);
        return new InfluxDbV2Config(v, host, port, db, connTimeout, readTimeout, batchSize, lingerMs, orgName,
                username, password);
    }

    private static InfluxDbV1Config loadV1Config(String v,
                                                 String host,
                                                 int port,
                                                 String db,
                                                 int connTimeout,
                                                 int readTimeout,
                                                 int batchSize,
                                                 int lingerMs) {
        final String username = getStr(USERNAME_V1);
        final String password = getStr(PASSWORD_V1);
        return new InfluxDbV1Config(v, host, port, db, connTimeout, readTimeout, batchSize, lingerMs, username,
                password);
    }
}
