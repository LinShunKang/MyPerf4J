package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.Logger;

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
        super(builder.connectTimeout, builder.readTimeout);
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
    public boolean writeMetricsSync(Bytes content) {
        if (content == null || content.isEmpty()) {
            return false;
        }

        try {
            return executeWriteRequest(buildWriteReq(content, false), CLIENT_NAME);
        } catch (Throwable t) {
            Logger.error("InfluxDbV3Client.writeMetricsSync() catch Exception!", t);
        }
        return false;
    }

    private HttpRequest buildWriteReq(Bytes content, boolean copy) {
        final HttpRequest.Builder reqBuilder = new HttpRequest.Builder().url(writeReqUrl);
        if (isNotBlank(authorization)) {
            reqBuilder.header("Authorization", authorization);
        }

        final boolean compress = shouldCompress(content);
        final Bytes payload = preparePayload(content, compress, copy);
        return applyPayload(reqBuilder, payload, compress).build();
    }

    @Override
    public boolean writeMetricsAsync(Bytes content) {
        if (content == null || content.isEmpty()) {
            return false;
        }

        try {
            final HttpRequest request = buildWriteReq(content, true);
            submitAsync(() -> executeWriteRequest(request, CLIENT_NAME));
            return true;
        } catch (Throwable t) {
            Logger.error("InfluxDbV3Client.writeMetricsAsync(): t=" + t.getMessage(), t);
        }
        return false;
    }

    @Override
    public boolean close() {
        return true;
    }

    public static class Builder {

        private static final int DEFAULT_CONNECT_TIMEOUT = 3000;

        private static final int DEFAULT_READ_TIMEOUT = 5000;

        private String host;

        private int port;

        private String database;

        private String token;

        private int connectTimeout;

        private int readTimeout;

        public Builder() {
            this.connectTimeout = DEFAULT_CONNECT_TIMEOUT;
            this.readTimeout = DEFAULT_READ_TIMEOUT;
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

        public InfluxDbV3Client build() {
            return new InfluxDbV3Client(this);
        }
    }
}
