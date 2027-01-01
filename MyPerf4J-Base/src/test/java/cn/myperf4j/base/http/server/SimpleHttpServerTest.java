package cn.myperf4j.base.http.server;

import cn.myperf4j.base.http.HttpRequest.Builder;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.http.client.HttpClient;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.collections.MapUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static cn.myperf4j.base.http.HttpHeaders.defaultHeaders;
import static cn.myperf4j.base.http.HttpRespStatus.OK;
import static java.lang.System.currentTimeMillis;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2020/07/12
 */
public class SimpleHttpServerTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(SimpleHttpServerTest.class);

    private static final String RESP_STR = "Hello, SimpleHttpServer";

    private static final int PORT = 1024;

    private static final HttpClient httpClient = new HttpClient.Builder().connectTimeout(3000).build();

    private static final SimpleHttpServer server = new SimpleHttpServer.Builder()
            .port(PORT)
            .minWorkers(8)
            .maxWorkers(64)
            .acceptCnt(1024)
            .dispatcher(request -> {
                LOGGER.info("dispatching...");
                return new HttpResponse(OK, defaultHeaders(), RESP_STR.getBytes(UTF_8));
            })
            .build();

    @BeforeAll
    public static void start() {
        server.startAsync();
    }

    @AfterAll
    public static void stop() {
        server.stop();
    }

    @Test
    public void test() throws InterruptedException {
        final int TEST_TIMES = 1000;
        final ExecutorService executor = Executors.newFixedThreadPool(10);
        try {
            final CountDownLatch latch = new CountDownLatch(TEST_TIMES);
            for (int i = 0; i < TEST_TIMES; i++) {
                executor.execute(() -> {
                    try {
                        final long start = currentTimeMillis();
                        final HttpResponse resp = httpClient.execute(new Builder()
                                .url("127.0.0.1:" + PORT + "/test")
                                .get()
                                .params(MapUtils.of("k1", Collections.singletonList("v1")))
                                .build());
                        LOGGER.info("Receive resp={}, cost={}ms", resp.getBodyString(), currentTimeMillis() - start);
                        Assertions.assertEquals(RESP_STR, resp.getBodyString());
                    } catch (IOException e) {
                        e.printStackTrace(System.err);
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await();
        } finally {
            executor.shutdownNow();
        }
    }
}
