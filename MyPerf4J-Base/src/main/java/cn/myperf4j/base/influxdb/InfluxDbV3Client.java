package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.io.Bytes;

import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_BATCH_SIZE;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_CONNECT_TIMEOUT;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_LINGER_MS;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_READ_TIMEOUT;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static cn.myperf4j.base.util.StrUtils.isNotBlank;

/**
 * Created by LinShunkang on 2026/07/03
 */
public final class InfluxDbV3Client extends AbstractInfluxDbClient {

    private static final String CLIENT_NAME = "InfluxDbV3Client";

    private final String url;

    private final String writeReqUrl;

    private final String authorization;

    public InfluxDbV3Client(Builder builder) {
        super(CLIENT_NAME, builder.connectTimeout, builder.readTimeout, builder.batchSize, builder.lingerMs);
        this.url = "http://" + builder.host + ":" + builder.port;
        this.writeReqUrl = buildWriteReqUrl(builder);
        this.authorization = buildAuthorization(builder.token);
    }

    private String buildWriteReqUrl(Builder builder) {
        return url + "/api/v3/write_lp?no_sync=true&db=" + builder.database + "&precision=nanosecond";
    }

    private static String buildAuthorization(String token) {
        return isNotBlank(token) ? "Bearer " + token.trim() : "";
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

        private String token;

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

        public Builder token(String token) {
            this.token = token;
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

        public InfluxDbV3Client build() {
            return new InfluxDbV3Client(this);
        }
    }
}
