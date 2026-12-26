package cn.myperf4j.base.http.client;

import cn.myperf4j.base.http.HttpHeaders;
import cn.myperf4j.base.http.HttpMethod;
import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.io.Bytes;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import static cn.myperf4j.base.http.HttpMethod.POST;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static cn.myperf4j.base.util.collections.ListUtils.isNotEmpty;
import static cn.myperf4j.base.util.io.InputStreamUtils.toBytes;

/**
 * Created by LinShunkang on 2020/05/15
 */
public final class HttpClient {

    private final int connectTimeout;

    private final int readTimeout;

    public HttpClient(Builder builder) {
        this.connectTimeout = builder.connectTimeout;
        this.readTimeout = builder.readTimeout;
    }

    public HttpResponse execute(HttpRequest request) throws IOException {
        final HttpURLConnection urlConn = createConnection(request);
        urlConn.connect();

        final HttpHeaders headers = new HttpHeaders(urlConn.getHeaderFields());
        final HttpRespStatus status = HttpRespStatus.valueOf(urlConn.getResponseCode());
        try (InputStream is = SUCCESS.contains(status.code())
                ? urlConn.getInputStream()
                : urlConn.getErrorStream()) {
            return new HttpResponse(status, headers, toBytes(is));
        }
    }

    private HttpURLConnection createConnection(HttpRequest request) throws IOException {
        final URL url = new URL(request.getFullUrl());
        final HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(connectTimeout);
        conn.setReadTimeout(readTimeout);

        final HttpMethod method = request.getMethod();
        conn.setRequestMethod(method.getName());
        conn.setDoOutput(method == POST);
        conn.setDoInput(true);
        conn.setUseCaches(false);

        configureHeaders(request, conn);
        writeBody(request, conn);
        return conn;
    }

    private void configureHeaders(HttpRequest request, HttpURLConnection conn) {
        final Map<String, List<String>> headerMap = request.getHeaders().headers();
        for (final Entry<String, List<String>> entry : headerMap.entrySet()) {
            final String name = entry.getKey();
            final List<String> values = entry.getValue();
            if (isNotEmpty(values)) {
                for (String value : values) {
                    conn.addRequestProperty(name, value);
                }
            }
        }
    }

    private void writeBody(HttpRequest request, HttpURLConnection conn) throws IOException {
        final Bytes body = request.getBody();
        final HttpMethod method = request.getMethod();
        if (method.isPermitsBody() && body.isNotEmpty()) {
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.bytes(), 0, body.length());
            }
        }
    }

    public static class Builder {

        private static final int DEFAULT_CONNECT_TIMEOUT = 1000;

        private static final int DEFAULT_READ_TIMEOUT = 3000;

        private int connectTimeout;

        private int readTimeout;

        public Builder() {
            this.connectTimeout = DEFAULT_CONNECT_TIMEOUT;
            this.readTimeout = DEFAULT_READ_TIMEOUT;
        }

        public Builder connectTimeout(int connectTimeout) {
            this.connectTimeout = connectTimeout;
            return this;
        }

        public Builder readTimeout(int readTimeout) {
            this.readTimeout = readTimeout;
            return this;
        }

        public HttpClient build() {
            return new HttpClient(this);
        }
    }
}
