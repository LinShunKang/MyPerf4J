package cn.myperf4j.base.http;

import cn.myperf4j.base.util.collections.MapUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static cn.myperf4j.base.http.HttpHeaderNames.CHARSET;
import static cn.myperf4j.base.http.HttpHeaderNames.CONNECTION;
import static cn.myperf4j.base.http.HttpHeaderNames.USER_AGENT;
import static cn.myperf4j.base.util.collections.ListUtils.isNotEmpty;
import static cn.myperf4j.base.util.collections.MapUtils.isEmpty;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Locale.ROOT;

/**
 * Created by LinShunkang on 2020/05/15
 */
public final class HttpHeaders {

    private final Map<String, List<String>> headers;

    public HttpHeaders(int size) {
        this.headers = MapUtils.createHashMap(size);
    }

    public HttpHeaders(Map<String, List<String>> headers) {
        Objects.requireNonNull(headers, "headers is null");
        this.headers = transferHeaders(headers);
    }

    private static Map<String, List<String>> transferHeaders(Map<String, List<String>> headers) {
        if (isEmpty(headers)) {
            return new HashMap<>();
        }

        final Map<String, List<String>> result = MapUtils.createHashMap(headers.size());
        headers.forEach((key, value) -> {
            if (key != null && isNotEmpty(value)) {
                result.computeIfAbsent(key.toLowerCase(ROOT), k -> new ArrayList<>(value.size()))
                        .addAll(value);
            }
        });
        return result;
    }

    public String get(String name) {
        final List<String> values = getValues(name);
        return isNotEmpty(values) ? values.get(0) : null;
    }

    public List<String> getValues(String name) {
        return name != null ? headers.get(name.toLowerCase(ROOT)) : null;
    }

    public void set(String name, String value) {
        Objects.requireNonNull(name, "name is null");
        Objects.requireNonNull(value, "value is null");

        List<String> values = headers.get(name = name.toLowerCase(ROOT));
        if (values == null) {
            headers.put(name, values = new ArrayList<>(1));
        } else {
            values.clear();
        }
        values.add(value);
    }

    public void add(String name, String value) {
        Objects.requireNonNull(name, "name is null");
        Objects.requireNonNull(value, "value is null");

        List<String> values = headers.get(name = name.toLowerCase(ROOT));
        if (values == null) {
            headers.put(name, values = new ArrayList<>(1));
        }
        values.add(value);
    }

    public List<String> names() {
        return new ArrayList<>(headers.keySet());
    }

    public Map<String, List<String>> headers() {
        return headers;
    }

    public static HttpHeaders defaultHeaders() {
        final HttpHeaders headers = new HttpHeaders(6);
        headers.set(USER_AGENT, "MyPerf4J");
        headers.set(CONNECTION, "Keep-Alive");
        headers.set(CHARSET, UTF_8.name());
        return headers;
    }
}
