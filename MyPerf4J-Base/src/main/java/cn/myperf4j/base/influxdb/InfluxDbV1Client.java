package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.io.Bytes;

import java.util.Base64;
import java.util.Base64.Encoder;

import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_BATCH_SIZE;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_CONNECT_TIMEOUT;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_LINGER_MS;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_READ_TIMEOUT;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static cn.myperf4j.base.util.StrUtils.isNotBlank;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2020/05/18
 */
public final class InfluxDbV1Client extends AbstractInfluxDbClient {

    private static final String CLIENT_NAME = "InfluxDbV1Client";

    private static final String REQ_URL_PATTERN = "http://%s:%d/write?db=%s";

    private static final Encoder BASE64_ENCODER = Base64.getEncoder();

    private final String writeReqUrl;

    private final String authorization;

    public InfluxDbV1Client(Builder builder) {
        super(CLIENT_NAME, builder.connectTimeout, builder.readTimeout, builder.batchSize, builder.lingerMs);
        this.writeReqUrl = String.format(REQ_URL_PATTERN, builder.host, builder.port, builder.database);
        this.authorization = buildAuthorization(builder);
    }

    private static String buildAuthorization(Builder builder) {
        if (isNotBlank(builder.username) && isNotBlank(builder.password)) {
            final String auth = builder.username + ':' + builder.password;
            return "Basic " + BASE64_ENCODER.encodeToString(auth.getBytes(UTF_8));
        }
        return "";
    }

    @Override
    protected boolean doWrite(Bytes payload, boolean compressed) {
        final HttpRequest.Builder reqBuilder = new HttpRequest.Builder().url(writeReqUrl);
        if (isNotBlank(authorization)) {
            reqBuilder.header("Authorization", authorization);
        }

        final HttpRespStatus status = writeRequest(applyPayload(reqBuilder, payload, compressed).build());
        return status.statusClass() == SUCCESS;
    }

    public static class Builder {

        private String host;

        private int port;

        private String database;

        private String username;

        private String password;

        private int connectTimeout;

        private int readTimeout;

        private int batchSize;

        private int lingerMs;

        public Builder() {
            this.connectTimeout = DEFAULT_CONNECT_TIMEOUT;
            this.readTimeout = DEFAULT_READ_TIMEOUT;
            this.batchSize = DEFAULT_BATCH_SIZE;
            this.lingerMs = DEFAULT_LINGER_MS;
        }

        public Builder host(String host) {
            this.host = host;
            return this;
        }

        public Builder port(int port) {
            this.port = port;
            return this;
        }

        public Builder database(String database) {
            this.database = database;
            return this;
        }

        public Builder username(String username) {
            this.username = username;
            return this;
        }

        public Builder password(String password) {
            this.password = password;
            return this;
        }

        public Builder connectTimeout(int connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder readTimeout(int readTimeout) {
            this.readTimeout = readTimeout;
            return this;
        }

        public Builder batchSize(int batchSize) {
            this.batchSize = batchSize;
            return this;
        }

        public Builder lingerMs(int lingerMs) {
            this.lingerMs = lingerMs;
            return this;
        }

        public InfluxDbV1Client build() {
            return new InfluxDbV1Client(this);
        }
    }
}
