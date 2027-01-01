package cn.myperf4j.base.http;

import java.util.Arrays;
import java.util.Objects;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2020/05/15
 */
public final class HttpResponse {

    private static final byte[] EMPTY = new byte[0];

    private final HttpRespStatus status;

    private final HttpHeaders headers;

    private final byte[] body;

    private String bodyString;

    public HttpResponse(HttpRespStatus status, HttpHeaders headers, String bodyString) {
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(headers, "headers is required");
        Objects.requireNonNull(bodyString, "bodyString is required");

        this.status = status;
        this.headers = headers;
        this.body = bodyString.getBytes(UTF_8);
        this.bodyString = bodyString;
    }

    public HttpResponse(HttpRespStatus status, HttpHeaders headers, byte[] body) {
        Objects.requireNonNull(status, "status is required");
        Objects.requireNonNull(headers, "headers is required");

        this.status = status;
        this.headers = headers;
        this.body = body != null ? body : EMPTY;
    }

    public HttpRespStatus getStatus() {
        return status;
    }

    public HttpHeaders getHeaders() {
        return headers;
    }

    public byte[] getBody() {
        return body;
    }

    public String getBodyString() {
        return bodyString != null ? bodyString : (bodyString = new String(body, UTF_8));
    }

    @Override
    public String toString() {
        return "HttpResponse{" +
                "status=" + status +
                ", headers=" + headers +
                ", body=" + Arrays.toString(body) +
                '}';
    }
}
