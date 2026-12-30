package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.http.HttpHeaders;
import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.Logger;

import java.io.IOException;
import java.util.Base64;
import java.util.Base64.Encoder;
import java.util.List;

import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_BATCH_SIZE;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_CONNECT_TIMEOUT;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_LINGER_MS;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_READ_TIMEOUT;
import static cn.myperf4j.base.http.HttpRespStatus.UNAUTHORIZED;
import static cn.myperf4j.base.http.HttpStatusClass.INFORMATIONAL;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static cn.myperf4j.base.util.StrUtils.isBlank;
import static cn.myperf4j.base.util.StrUtils.isNotBlank;
import static cn.myperf4j.base.util.collections.ListUtils.isEmpty;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Created by LinShunkang on 2022/02/02
 */
public final class InfluxDbV2Client extends AbstractInfluxDbClient {

    private static final String CLIENT_NAME = "InfluxDbV2Client";

    private static final String API_SIGN_IN = "/api/v2/signin";

    private static final String API_SIGN_OUT = "/api/v2/signout";

    private static final long RELOGIN_COOLDOWN_NANOS = SECONDS.toNanos(3L);

    private static final Encoder BASE64_ENCODER = Base64.getEncoder();

    private final String url;

    private final String writeReqUrl;

    private final String authorization;

    private final Object signInLock = new Object();

    private volatile String cookie;

    private long lastSignInFailNano;

    public InfluxDbV2Client(Builder builder) {
        super(CLIENT_NAME, builder.connectTimeout, builder.readTimeout, builder.batchSize, builder.lingerMs);
        this.url = "http://" + builder.host + ":" + builder.port;
        this.writeReqUrl = buildWriteReqUrl(builder);
        this.authorization = buildAuthorization(builder);
        this.cookie = "";
        this.trySignIn();
    }

    private String buildWriteReqUrl(Builder builder) {
        return url + "/api/v2/write?org=" + builder.orgName + "&bucket=" + builder.database + "&precision=ns";
    }

    private static String buildAuthorization(Builder builder) {
        if (isNotBlank(builder.username) && isNotBlank(builder.password)) {
            final String auth = builder.username + ':' + builder.password;
            return "Basic " + BASE64_ENCODER.encodeToString(auth.getBytes(UTF_8));
        }
        return "";
    }

    private boolean trySignIn() {
        if (isNotBlank(this.cookie)) {
            return true;
        }

        if (isBlank(authorization)) {
            return false;
        }

        synchronized (signInLock) {
            if (isNotBlank(this.cookie)) {
                return true;
            }

            final long now = System.nanoTime();
            if (lastSignInFailNano != 0L && now - lastSignInFailNano < RELOGIN_COOLDOWN_NANOS) {
                return false;
            }

            final HttpRequest req = new HttpRequest.Builder()
                    .url(url + API_SIGN_IN)
                    .header("Authorization", authorization)
                    .post(" ")
                    .build();
            try {
                final HttpResponse response = httpClient.execute(req);
                Logger.info("InfluxDbV2Client login response.status=" + response.getStatus());

                if (response.getStatus().statusClass() == SUCCESS) {
                    final String parsedCookie = extractCookieHeader(response.getHeaders());
                    if (isNotBlank(parsedCookie)) {
                        this.cookie = parsedCookie;
                        this.lastSignInFailNano = 0L;
                        return true;
                    }
                    Logger.warn("InfluxDbV2Client.trySignIn(): Set-Cookie header is missing!");
                }
            } catch (IOException e) {
                Logger.error("InfluxDbV2Client.trySignIn(): e=" + e.getMessage(), e);
            }

            this.lastSignInFailNano = System.nanoTime();
            return false;
        }
    }

    private static String extractCookieHeader(HttpHeaders headers) {
        final List<String> cookies = headers.getValues("Set-Cookie");
        if (isEmpty(cookies)) {
            return "";
        }

        final StringBuilder sb = new StringBuilder(128);
        for (final String rawCookie : cookies) {
            if (isBlank(rawCookie)) {
                continue;
            }

            final int semiIdx = rawCookie.indexOf(';');
            final String pair = (semiIdx >= 0 ? rawCookie.substring(0, semiIdx) : rawCookie).trim();
            if (pair.indexOf('=') > 0) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(pair);
            }
        }
        return sb.toString();
    }

    @Override
    protected boolean doWrite(Bytes payload, boolean compressed) {
        if (!trySignIn()) {
            Logger.warn("InfluxDbV2Client try login fails, skip writing metrics!");
            return false;
        }

        final String usedCookie = this.cookie;
        final HttpRespStatus status = writeWithCookie(payload, compressed, usedCookie);
        if (status == null) {
            return false;
        }

        if (status.statusClass() == SUCCESS) {
            return true;
        }

        if (status.code() == UNAUTHORIZED.code()) {
            invalidateCookie(usedCookie);
            if (trySignIn()) {
                final HttpRespStatus retryStatus = writeWithCookie(payload, compressed, this.cookie);
                return retryStatus != null && retryStatus.statusClass() == SUCCESS;
            }
        }
        return false;
    }

    private HttpRespStatus writeWithCookie(Bytes payload, boolean compressed, String sessionCookie) {
        final HttpRequest.Builder reqBuilder = new HttpRequest.Builder().url(writeReqUrl);
        if (isNotBlank(sessionCookie)) {
            reqBuilder.header("Cookie", sessionCookie);
        }

        try {
            final HttpRequest request = applyPayload(reqBuilder, payload, compressed).build();
            final HttpResponse response = httpClient.execute(request);
            final HttpRespStatus status = response.getStatus();
            if (status.statusClass() == SUCCESS) {
                if (Logger.isDebugEnable()) {
                    Logger.debug("InfluxDbV2Client.writeWithCookie(): respStatus=" + status.simpleString());
                }
            } else if (status.statusClass() != INFORMATIONAL) {
                Logger.warn("InfluxDbV2Client.writeWithCookie(): respStatus=" + status.simpleString());
            }
            return status;
        } catch (IOException e) {
            Logger.warn("InfluxDbV2Client.writeWithCookie() catch IOException!", e);
        } catch (Throwable t) {
            Logger.error("InfluxDbV2Client.writeWithCookie() catch Exception!", t);
        }
        return null;
    }

    private void invalidateCookie(String staleCookie) {
        if (isBlank(staleCookie)) {
            return;
        }

        synchronized (signInLock) {
            if (staleCookie.equals(this.cookie)) {
                this.cookie = "";
            }
        }
    }

    @Override
    protected boolean doClose() {
        return trySignOut();
    }

    private boolean trySignOut() {
        final String curCookie = this.cookie;
        if (isBlank(curCookie)) {
            return true;
        }

        final HttpRequest req = new HttpRequest.Builder()
                .url(url + API_SIGN_OUT)
                .header("Cookie", curCookie)
                .post(" ")
                .build();
        try {
            final HttpResponse response = httpClient.execute(req);
            Logger.info("InfluxDbV2Client sign out response.status=" + response.getStatus());

            if (response.getStatus().statusClass() == SUCCESS) {
                invalidateCookie(curCookie);
                return true;
            }
        } catch (IOException e) {
            Logger.error("InfluxDbV2Client.trySignOut(): e=" + e.getMessage(), e);
        }
        return false;
    }

    public static class Builder {

        private String host;

        private int port;

        private String orgName;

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

        public Builder orgName(String organized) {
            this.orgName = organized;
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

        public InfluxDbV2Client build() {
            return new InfluxDbV2Client(this);
        }
    }
}
