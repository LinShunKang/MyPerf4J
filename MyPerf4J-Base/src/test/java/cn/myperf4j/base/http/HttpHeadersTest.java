package cn.myperf4j.base.http;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Created by LinShunkang on 2020/05/16
 */
public class HttpHeadersTest {

    @Test
    public void testSet() {
        HttpHeaders headers = new HttpHeaders(2);
        headers.set("Connection", "close");
        headers.set("Connection", "Keep-Alive");
        headers.set("Accept-Encoding", "gzip, deflate");

        assertEquals("Keep-Alive", headers.get("Connection"));
        assertEquals("gzip, deflate", headers.get("Accept-Encoding"));

        assertEquals(singletonList("Keep-Alive"), headers.getValues("Connection"));
        assertEquals(singletonList("Keep-Alive"), headers.getValues("connection"));
        assertEquals(singletonList("gzip, deflate"), headers.getValues("Accept-Encoding"));
        assertEquals(singletonList("gzip, deflate"), headers.getValues("accept-Encoding"));
    }

    @Test
    public void testAdd() {
        HttpHeaders headers = new HttpHeaders(2);
        headers.set("Connection", "Keep-Alive");
        headers.add("connection", "close");

        assertEquals("Keep-Alive", headers.get("Connection"));
        assertEquals("Keep-Alive", headers.get("connection"));
        assertEquals(Arrays.asList("Keep-Alive", "close"), headers.getValues("Connection"));
        assertEquals(Arrays.asList("Keep-Alive", "close"), headers.getValues("connection"));
    }

    @Test
    public void testTransfer() {
        final Map<String, List<String>> headerMap = new HashMap<>();
        headerMap.put("K1", singletonList("V1"));
        headerMap.put("K2", singletonList("V2_0"));

        final HttpHeaders headers = new HttpHeaders(headerMap);
        assertEquals("V1", headers.get("K1"));
        assertEquals("V1", headers.get("k1"));
        assertEquals("V2_0", headers.get("K2"));
        assertEquals(singletonList("V2_0"), headers.getValues("K2"));

        headers.add("K2", "V2_1");
        assertEquals(Arrays.asList("V2_0", "V2_1"), headers.getValues("K2"));
        assertEquals(Arrays.asList("V2_0", "V2_1"), headers.getValues("k2"));
    }
}
