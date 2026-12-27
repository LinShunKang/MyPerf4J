package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.Logger;

import java.util.Base64;
import java.util.Base64.Encoder;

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
        super(builder.connectTimeout, builder.readTimeout);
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
    public boolean writeMetricsSync(Bytes content) {
        if (content == null || content.isEmpty()) {
            return false;
        }

        try {
            return executeWriteRequest(buildWriteReq(content, false), CLIENT_NAME);
        } catch (Throwable t) {
            Logger.error("InfluxDbV1Client.writeMetricsSync() catch Exception!", t);
        }
        return false;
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
            Logger.error("InfluxDbV1Client.writeMetricsAsync(): t=" + t.getMessage(), t);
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
    public boolean close() {
        return true;
    }

    public static class Builder {

        private static final int DEFAULT_CONNECT_TIMEOUT = 3000;

        private static final int DEFAULT_READ_TIMEOUT = 5000;

        private String host;

        private int port;

        private String database;

        private String username;

        private String password;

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

        public InfluxDbV1Client build() {
            return new InfluxDbV1Client(this);
        }
    }
}
