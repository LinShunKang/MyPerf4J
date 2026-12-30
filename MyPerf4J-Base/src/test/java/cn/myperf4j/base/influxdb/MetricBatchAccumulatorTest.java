package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.config.InfluxDbConfig;
import cn.myperf4j.base.config.InfluxDbV1Config;
import cn.myperf4j.base.config.InfluxDbV2Config;
import cn.myperf4j.base.config.InfluxDbV3Config;
import cn.myperf4j.base.config.MyProperties;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.concurrent.ShutdownManager;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPInputStream;

import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_BATCH_SIZE;
import static cn.myperf4j.base.config.InfluxDbConfig.DEFAULT_LINGER_MS;
import static cn.myperf4j.base.config.InfluxDbConfig.MAX_BATCH_SIZE;
import static cn.myperf4j.base.config.InfluxDbConfig.MAX_LINGER_MS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Created by LinShunkang on 2026/12/30
 */
public class MetricBatchAccumulatorTest {

    @BeforeEach
    public void setUp() {
        MyProperties.initial(new Properties());
    }

    @Test
    public void testLingerCoalescingLineBreakNormalizationAndBufferOverwriteSafety() throws Exception {
        final List<String> sentBatches = new CopyOnWriteArrayList<>();
        final CountDownLatch batchLatch = new CountDownLatch(1);
        final MetricBatchAccumulator accumulator = new MetricBatchAccumulator(
                64 * 1024,
                50,
                "TestClient",
                batch -> {
                    sentBatches.add(batch.toString(UTF_8));
                    batchLatch.countDown();
                });
        try {
            // 模拟复用同一块 ThreadLocal byte[]（如 BinaryMetricsFormatter.BB_TL），每次 append 返回后立刻原地覆写为 'X'
            final byte[] sharedReusableBuf = new byte[256];
            final List<String> expectedLines = new ArrayList<>(9);
            for (int i = 0; i < 9; i++) {
                final String line = "jvm_metrics,app=demo,idx=" + i + " used=" + (i * 100) + "i 1782023598000000000";
                expectedLines.add(line);
                final String rawWithNewlines = (i % 2 == 0) ? (line + "\n") : ("\r\n" + line + "\r\n");
                final byte[] rawBytes = rawWithNewlines.getBytes(UTF_8);
                System.arraycopy(rawBytes, 0, sharedReusableBuf, 0, rawBytes.length);

                Assertions.assertTrue(accumulator.append(Bytes.unsafeWrap(sharedReusableBuf, rawBytes.length)));
                Arrays.fill(sharedReusableBuf, 0, rawBytes.length, (byte) 'X');
            }

            // 空串或纯换行应直接忽略返回 false
            Assertions.assertFalse(accumulator.append(null));
            Assertions.assertFalse(accumulator.append(Bytes.EMPTY_BYTES));
            Assertions.assertFalse(accumulator.append(Bytes.copy("\r\n\n")));

            Assertions.assertTrue(batchLatch.await(2, SECONDS));
            Assertions.assertEquals(1, sentBatches.size());
            Assertions.assertEquals(String.join("\n", expectedLines), sentBatches.get(0));
            Assertions.assertEquals(0, accumulator.bufferedBytes());
        } finally {
            accumulator.close(1000L);
        }
    }

    @Test
    public void testBatchSizeThresholdImmediateFlushWithoutWaitingForLongLinger() throws Exception {
        final List<String> sentBatches = new CopyOnWriteArrayList<>();
        final CountDownLatch twoBatchesLatch = new CountDownLatch(2);
        final MetricBatchAccumulator accumulator = new MetricBatchAccumulator(
                120,
                30_000,
                "TestClient",
                batch -> {
                    sentBatches.add(batch.toString(UTF_8));
                    twoBatchesLatch.countDown();
                });
        try {
            final String line50A = repeatChar('a', 50);
            final String line50B = repeatChar('b', 50);
            final String line50C = repeatChar('c', 50);
            final String line34D = repeatChar('d', 34);
            final String line34E = repeatChar('e', 34);

            // 50 + 1 + 50 = 101 <= 120 留在批次 1；写入第 3 条 50B 时超出 120，立即封包批次 1 并开启批次 2
            Assertions.assertTrue(accumulator.append(Bytes.copy(line50A)));
            Assertions.assertTrue(accumulator.append(Bytes.copy(line50B)));
            Assertions.assertTrue(accumulator.append(Bytes.copy(line50C)));

            // 50 + 1 + 34 + 1 + 34 = 120 == batchSize，恰好填满批次 2 立即封包，无需等待 30s lingerMs
            Assertions.assertTrue(accumulator.append(Bytes.copy(line34D)));
            Assertions.assertTrue(accumulator.append(Bytes.copy(line34E)));

            Assertions.assertTrue(twoBatchesLatch.await(1, SECONDS));
            Assertions.assertEquals(2, sentBatches.size());
            Assertions.assertEquals(line50A + "\n" + line50B, sentBatches.get(0));
            Assertions.assertEquals(line50C + "\n" + line34D + "\n" + line34E, sentBatches.get(1));
            Assertions.assertTrue(accumulator.freePoolSize() <= 4);
        } finally {
            accumulator.close(1000L);
        }
    }

    @Test
    public void testOversizedPayloadAndZeroBatchSizeChronologicalOrder() {
        final List<String> sentBatches = new CopyOnWriteArrayList<>();
        final MetricBatchAccumulator accumulator = new MetricBatchAccumulator(
                100,
                10_000,
                "TestClient",
                batch -> sentBatches.add(batch.toString(UTF_8)));
        try {
            final String small = repeatChar('s', 40);
            final String oversized = repeatChar('o', 260);
            final String exact = repeatChar('e', 100);

            Assertions.assertTrue(accumulator.append(Bytes.copy(small)));
            Assertions.assertTrue(accumulator.append(Bytes.copy(oversized)));
            Assertions.assertTrue(accumulator.append(Bytes.copy(exact)));
            Assertions.assertTrue(accumulator.flush(2000L));

            Assertions.assertEquals(Arrays.asList(small, oversized, exact), sentBatches);
            Assertions.assertEquals(0, accumulator.bufferedBytes());
            // 超大包不进入常驻池，池内仅缓存标准 batchSize 缓冲区（small + exact 最多回收 2 个）
            Assertions.assertTrue(accumulator.freePoolSize() <= 2);
        } finally {
            accumulator.close(1000L);
        }

        // batchSize = 0 等价于禁用攒批，单条立即封包发送，不阻塞等待 lingerMs
        final List<String> unbatched = new CopyOnWriteArrayList<>();
        final MetricBatchAccumulator zeroBatchAcc = new MetricBatchAccumulator(
                0,
                10_000,
                "ZeroBatchClient",
                batch -> unbatched.add(batch.toString(UTF_8)));
        try {
            Assertions.assertTrue(zeroBatchAcc.append(Bytes.copy("m1 v=1i")));
            Assertions.assertTrue(zeroBatchAcc.append(Bytes.copy("m2 v=2i")));
            Assertions.assertTrue(zeroBatchAcc.flush(2000L));
            Assertions.assertEquals(Arrays.asList("m1 v=1i", "m2 v=2i"), unbatched);
        } finally {
            zeroBatchAcc.close(1000L);
        }
    }

    @Test
    public void testBoundedMemoryDropOldestAndStarvationFreeFlush() throws Exception {
        final CountDownLatch firstInFlight = new CountDownLatch(1);
        final CountDownLatch unblockSender = new CountDownLatch(1);
        final List<String> sentBatches = new CopyOnWriteArrayList<>();

        final MetricBatchAccumulator accumulator = new MetricBatchAccumulator(
                100,
                10_000,
                250,
                "BoundedClient",
                batch -> {
                    final String payload = batch.toString(UTF_8);
                    if ("batch-1".equals(payload)) {
                        firstInFlight.countDown();
                        try {
                            unblockSender.await(5, SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    sentBatches.add(payload);
                });
        try {
            // 先让 batch-1 进入 Sender 处于 in-flight 阻塞态
            Assertions.assertTrue(accumulator.append(Bytes.copy("batch-1")));
            final FutureTask<Boolean> flushFirstTask = new FutureTask<>(() -> accumulator.flush(5000L));
            final Thread flushThread = new Thread(flushFirstTask);
            flushThread.start();
            Assertions.assertTrue(firstInFlight.await(2, SECONDS));

            // 单包超过 maxBufferedBytes (250B) 直接非阻塞拒绝，不影响已有缓冲
            Assertions.assertFalse(accumulator.append(Bytes.copy(repeatChar('x', 300))));
            Assertions.assertEquals(1L, accumulator.droppedBatches());

            // Sender 阻塞期间连续打入 4 个 90B 批次（总计 360B > 250B），触发非阻塞 Drop-Oldest 淘汰最老排队批次
            for (int i = 2; i <= 5; i++) {
                final String item = "b" + i + "-" + repeatChar((char) ('0' + i), 87);
                Assertions.assertTrue(accumulator.append(Bytes.copy(item)));
                Assertions.assertTrue(accumulator.bufferedBytes() <= 250);
            }
            Assertions.assertTrue(accumulator.droppedBatches() >= 3L);

            // 尽管后续批次发生了淘汰，等待 batch-1 的 flush 绝不能在 batch-1 完成前提前返回
            Assertions.assertFalse(flushFirstTask.isDone());

            unblockSender.countDown();
            Assertions.assertTrue(flushFirstTask.get(3, SECONDS));
            Assertions.assertTrue(accumulator.flush(3000L));
            Assertions.assertEquals(0, accumulator.bufferedBytes());
            Assertions.assertEquals("batch-1", sentBatches.get(0));
            // 最新写入的 b5 必须被保留并成功发出（Drop-Oldest 而非 Drop-Newest）
            Assertions.assertTrue(sentBatches.get(sentBatches.size() - 1).startsWith("b5-"));
        } finally {
            unblockSender.countDown();
            accumulator.close(1000L);
        }
    }

    @Test
    public void testSenderLifecycleCloseFlushAndPostCloseRejection() {
        final List<String> sentBatches = new CopyOnWriteArrayList<>();
        final MetricBatchAccumulator unusedAcc = new MetricBatchAccumulator(1024, 100, "UnusedClient", batch -> {
        });
        Assertions.assertTrue(unusedAcc.isSenderAlive());
        unusedAcc.flush();
        unusedAcc.close(500L);
        Assertions.assertFalse(unusedAcc.isSenderAlive());
        Assertions.assertFalse(unusedAcc.append(Bytes.copy("m v=1i")));

        final MetricBatchAccumulator activeAcc = new MetricBatchAccumulator(
                4096,
                60_000,
                "ActiveClient",
                batch -> sentBatches.add(batch.toString(UTF_8)));
        Assertions.assertTrue(activeAcc.isSenderAlive());
        Assertions.assertTrue(activeAcc.append(Bytes.copy("m1 v=1i")));
        Assertions.assertTrue(activeAcc.append(Bytes.copy("m2 v=2i")));

        // close() 必须把尚处于 linger 期内未封包的尾批次刷空并终止守护线程后再退出
        activeAcc.close(2000L);
        Assertions.assertFalse(activeAcc.isSenderAlive());
        Assertions.assertEquals(Collections.singletonList("m1 v=1i\nm2 v=2i"), sentBatches);
        Assertions.assertFalse(activeAcc.append(Bytes.copy("m3 v=3i")));
    }

    @Test
    public void testSenderInterruptDuringActiveAndTimedOutClose() throws Exception {
        // 1. 运行期外部误中断（closed == false）：下一批已就绪直出时不得将脏中断标记泄漏至下游 send
        final CountDownLatch firstEntered = new CountDownLatch(1);
        final CountDownLatch releaseFirst = new CountDownLatch(1);
        final AtomicReference<Thread> capturedSender = new AtomicReference<>();
        final AtomicBoolean dirtyInterruptSeen = new AtomicBoolean(false);
        final List<String> activeSent = new CopyOnWriteArrayList<>();
        final MetricBatchAccumulator activeAcc = new MetricBatchAccumulator(
                0,
                10_000,
                "InterruptActiveClient",
                batch -> {
                    final String text = batch.toString(UTF_8);
                    capturedSender.set(Thread.currentThread());
                    if ("b1".equals(text)) {
                        firstEntered.countDown();
                        try {
                            releaseFirst.await(3, SECONDS);
                        } catch (InterruptedException e) {
                            // 模拟阻塞 BIO Socket 不清除线程中断位或恢复中断位
                            Thread.currentThread().interrupt();
                        }
                    } else if (Thread.currentThread().isInterrupted()) {
                        dirtyInterruptSeen.set(true);
                    }
                    activeSent.add(text);
                });
        try {
            Assertions.assertTrue(activeAcc.append(Bytes.copy("b1")));
            Assertions.assertTrue(firstEntered.await(2, SECONDS));
            Assertions.assertTrue(activeAcc.append(Bytes.copy("b2")));
            capturedSender.get().interrupt();
            releaseFirst.countDown();
            Assertions.assertTrue(activeAcc.flush(2000L));
            Assertions.assertFalse(dirtyInterruptSeen.get());
            Assertions.assertEquals(Arrays.asList("b1", "b2"), activeSent);
            Assertions.assertTrue(activeAcc.isSenderAlive());
        } finally {
            releaseFirst.countDown();
            activeAcc.close(1000L);
        }

        // 2. 停机超时（closed == true）：即便下游吞掉中断标记，close 超时后也必须在返回前清空排队批次且不再继续发送
        final CountDownLatch slowEntered = new CountDownLatch(1);
        final CountDownLatch releaseSlow = new CountDownLatch(1);
        final List<String> closeSent = new CopyOnWriteArrayList<>();
        final MetricBatchAccumulator slowAcc = new MetricBatchAccumulator(
                0,
                10_000,
                "InterruptCloseClient",
                batch -> {
                    final String text = batch.toString(UTF_8);
                    closeSent.add(text);
                    if ("slow-1".equals(text)) {
                        slowEntered.countDown();
                        try {
                            releaseSlow.await(3, SECONDS);
                        } catch (InterruptedException e) {
                            // 刻意模拟下游吞掉 InterruptedException（不恢复中断标志），验证清空队列仍可确定性终止发送
                            try {
                                releaseSlow.await(3, SECONDS);
                            } catch (InterruptedException ex) {
                                // ignore
                            }
                        }
                    }
                });
        Assertions.assertTrue(slowAcc.append(Bytes.copy("slow-1")));
        Assertions.assertTrue(slowEntered.await(2, SECONDS));
        Assertions.assertTrue(slowAcc.append(Bytes.copy("queued-2")));
        Assertions.assertTrue(slowAcc.append(Bytes.copy("queued-3")));
        Assertions.assertTrue(slowAcc.bufferedBytes() > 0);

        // close(20ms) 超时返回瞬间（slow-1 仍在阻塞中），排队中的残余队列必须已被立即清空
        slowAcc.close(20L);
        Assertions.assertEquals(0, slowAcc.bufferedBytes());

        releaseSlow.countDown();
        for (int i = 0; i < 50 && slowAcc.isSenderAlive(); i++) {
            Thread.sleep(10L);
        }
        Assertions.assertFalse(slowAcc.isSenderAlive());
        Assertions.assertEquals(0, slowAcc.bufferedBytes());
        Assertions.assertEquals(Collections.singletonList("slow-1"), closeSent);

        // 3. 并发写入触发 Drop-Oldest 淘汰时，阻塞中的 flush 必须能被及时唤醒而不挂起至长 lingerMs
        final MetricBatchAccumulator evictFlushAcc = new MetricBatchAccumulator(
                128,
                60_000,
                128,
                "EvictFlushClient",
                batch -> {
                });
        try {
            final Thread writer = new Thread(() -> {
                for (int i = 0; i < 200; i++) {
                    evictFlushAcc.append(Bytes.copy("item-" + i + "-" + repeatChar('v', 80)));
                }
            });
            writer.start();
            for (int i = 0; i < 20; i++) {
                Assertions.assertTrue(evictFlushAcc.flush(1000L));
            }
            writer.join(2000L);
            Assertions.assertTrue(evictFlushAcc.flush(1000L));
        } finally {
            evictFlushAcc.close(1000L);
        }
    }

    @Test
    public void testAbstractInfluxDbClientSyncAsyncGzipThresholdAndCloseOrder() {
        final List<String> events = new CopyOnWriteArrayList<>();
        final List<String> payloads = new CopyOnWriteArrayList<>();
        final List<Boolean> compressedFlags = new CopyOnWriteArrayList<>();
        final AtomicBoolean failNextSync = new AtomicBoolean(false);
        final AbstractInfluxDbClient client = new AbstractInfluxDbClient("MemClient", 1000, 1000, 64 * 1024, 5000) {
            @Override
            protected boolean doWrite(Bytes payload, boolean compressed) {
                if (failNextSync.compareAndSet(true, false)) {
                    return false;
                }

                try {
                    final byte[] raw = Arrays.copyOf(payload.bytes(), payload.length());
                    final String decoded = compressed ? new String(gunzip(raw), UTF_8) : payload.toString(UTF_8);
                    payloads.add(decoded);
                    compressedFlags.add(compressed);
                    events.add("doWrite");
                    return true;
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }

            @Override
            protected boolean doClose() {
                events.add("doClose");
                return true;
            }
        };

        Assertions.assertEquals(64 * 1024, client.batchSize());
        Assertions.assertEquals(5000, client.lingerMs());

        // 1. writeMetricsSync：空值返回 false；< 1024B 不压缩直发；下游失败原样返回 false
        Assertions.assertFalse(client.writeMetricsSync(null));
        Assertions.assertFalse(client.writeMetricsSync(Bytes.EMPTY_BYTES));
        Assertions.assertTrue(client.writeMetricsSync(Bytes.copy("sync_small v=1i 1000")));
        Assertions.assertEquals(1, payloads.size());
        Assertions.assertFalse(compressedFlags.get(0));
        Assertions.assertEquals("sync_small v=1i 1000", payloads.get(0));

        failNextSync.set(true);
        Assertions.assertFalse(client.writeMetricsSync(Bytes.copy("sync_fail v=1i 1000")));

        // 2. writeMetricsAsync：12 条 < 200B 小指标在内存中拼接超过 1024B 后，由 Sender 统一单次 GZIP 压缩写出
        payloads.clear();
        compressedFlags.clear();
        events.clear();

        final List<String> asyncLines = new ArrayList<>(12);
        for (int i = 0; i < 12; i++) {
            final String line = "method_metrics,app=demo,host=node1,method=invoke" + i
                    + " rps=200i,avg=2.50,count=200i,tp99=8i 1782023598000000000";
            asyncLines.add(line);
            Assertions.assertTrue(client.writeMetricsAsync(Bytes.copy(line)));
        }
        client.flush();
        Assertions.assertEquals(1, payloads.size());
        Assertions.assertTrue(compressedFlags.get(0));
        Assertions.assertEquals(String.join("\n", asyncLines), payloads.get(0));

        // 3. close() 顺序契约与 ShutdownManager 自动注销（防 GC Root 泄漏）
        final int regBeforeClose = ShutdownManager.registeredCount();
        Assertions.assertTrue(regBeforeClose >= 1);
        events.clear();
        Assertions.assertTrue(client.writeMetricsAsync(Bytes.copy("tail_metric v=42i 2000")));
        Assertions.assertTrue(client.close());
        Assertions.assertEquals(regBeforeClose - 1, ShutdownManager.registeredCount());
        Assertions.assertEquals(Arrays.asList("doWrite", "doClose"), events);
        Assertions.assertEquals("tail_metric v=42i 2000", payloads.get(1));
        Assertions.assertFalse(client.writeMetricsAsync(Bytes.copy("after_close v=1i")));

        // 4. 未手动 close 的实例在 ShutdownManager.closeAll() 时自动刷盘并清空注册表
        final List<String> hookPayloads = new CopyOnWriteArrayList<>();
        final AbstractInfluxDbClient unclosedClient = new AbstractInfluxDbClient(
                "ShutdownHookClient", 1000, 1000, 64 * 1024, 30_000) {
            @Override
            protected boolean doWrite(Bytes payload, boolean compressed) {
                hookPayloads.add(payload.toString(UTF_8));
                return true;
            }
        };
        Assertions.assertTrue(unclosedClient.writeMetricsAsync(Bytes.copy("hook_flush v=7i 3000")));
        ShutdownManager.closeAll();
        Assertions.assertEquals(0, ShutdownManager.registeredCount());
        Assertions.assertEquals(Collections.singletonList("hook_flush v=7i 3000"), hookPayloads);
        Assertions.assertFalse(unclosedClient.writeMetricsAsync(Bytes.copy("rejected v=1i")));
    }

    @Test
    public void testEndToEndV1V2V3HttpBatchGzipAndV2SessionLifecycle() throws Exception {
        final List<RecordedRequest> writeRequests = new CopyOnWriteArrayList<>();
        final List<String> eventOrder = new CopyOnWriteArrayList<>();
        final AtomicInteger signInCount = new AtomicInteger(0);
        final AtomicBoolean expireFirstV2Write = new AtomicBoolean(true);

        final HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (SocketException e) {
            Assumptions.assumeTrue(false, "Loopback socket bind restricted: " + e.getMessage());
            return;
        }
        server.createContext("/", exchange -> {
            final String path = exchange.getRequestURI().getPath();
            final String query = exchange.getRequestURI().getRawQuery();
            final String encoding = exchange.getRequestHeaders().getFirst("Content-Encoding");
            final String auth = exchange.getRequestHeaders().getFirst("Authorization");
            final String cookie = exchange.getRequestHeaders().getFirst("Cookie");
            final byte[] rawBody = readAllBytes(exchange.getRequestBody());

            if ("/api/v2/signin".equals(path)) {
                final int ver = signInCount.incrementAndGet();
                eventOrder.add("signin-" + ver);
                exchange.getResponseHeaders().add("Set-Cookie", "influx-session=tok" + ver + "; Path=/; HttpOnly");
                sendEmptyResponse(exchange, 204);
                return;
            }

            if ("/api/v2/signout".equals(path)) {
                eventOrder.add("signout:" + cookie);
                sendEmptyResponse(exchange, 204);
                return;
            }

            if ("/api/v2/write".equals(path) && expireFirstV2Write.compareAndSet(true, false)) {
                eventOrder.add("v2-write-401:" + cookie);
                sendEmptyResponse(exchange, 401);
                return;
            }

            final byte[] decoded = "gzip".equalsIgnoreCase(encoding) ? gunzip(rawBody) : rawBody;
            final String bodyText = new String(decoded, UTF_8);
            writeRequests.add(new RecordedRequest(path, query, encoding, auth, cookie, bodyText));
            eventOrder.add("write:" + path);
            sendEmptyResponse(exchange, 204);
        });
        server.start();

        final int port = server.getAddress().getPort();
        try {
            // 1. V1：12 条 < 200B 的小指标合并为 > 1KB 的单个批次，触发单次 GZIP HTTP POST
            final InfluxDbV1Client v1 = new InfluxDbV1Client.Builder()
                    .host("127.0.0.1")
                    .port(port)
                    .database("perf_v1")
                    .username("u1")
                    .password("p1")
                    .batchSize(64 * 1024)
                    .lingerMs(60)
                    .build();
            try {
                Assertions.assertEquals(64 * 1024, v1.batchSize());
                Assertions.assertEquals(60, v1.lingerMs());
                final List<String> v1Lines = new ArrayList<>(12);
                for (int i = 0; i < 12; i++) {
                    final String line = "method_metrics,app=myperf4j,host=local,method=m" + i
                            + " rps=100i,avg=1.23,count=100i,tp99=5i 1782023598000000000";
                    v1Lines.add(line);
                    Assertions.assertTrue(v1.writeMetricsAsync(Bytes.copy(line)));
                }
                v1.flush();

                Assertions.assertEquals(1, writeRequests.size());
                final RecordedRequest req1 = writeRequests.get(0);
                Assertions.assertEquals("/write", req1.path);
                Assertions.assertEquals("db=perf_v1", req1.query);
                Assertions.assertEquals("gzip", req1.contentEncoding);
                Assertions.assertTrue(req1.authorization.startsWith("Basic "));
                Assertions.assertEquals(String.join("\n", v1Lines), req1.body);

                // Sync 小包保持直发 identity，立即可得服务端状态
                Assertions.assertTrue(v1.writeMetricsSync(Bytes.copy("sync_metric v=1i 1000")));
                Assertions.assertEquals(2, writeRequests.size());
                Assertions.assertEquals("identity", writeRequests.get(1).contentEncoding);
            } finally {
                Assertions.assertTrue(v1.close());
            }

            // 2. V2：验证攒批写入遭遇 401 自动重登重试零丢数据，且 close() 先刷空残余批次再调用 signout
            writeRequests.clear();
            eventOrder.clear();
            final InfluxDbV2Client v2 = new InfluxDbV2Client.Builder()
                    .host("127.0.0.1")
                    .port(port)
                    .orgName("my_org")
                    .database("perf_v2")
                    .username("u2")
                    .password("p2")
                    .batchSize(64 * 1024)
                    .lingerMs(10_000)
                    .build();
            Assertions.assertTrue(v2.writeMetricsAsync(Bytes.copy("v2_m1 val=10i 1000")));
            Assertions.assertTrue(v2.writeMetricsAsync(Bytes.copy("v2_m2 val=20i 1000")));
            v2.flush();

            Assertions.assertEquals(1, writeRequests.size());
            Assertions.assertEquals("influx-session=tok2", writeRequests.get(0).cookie);
            Assertions.assertEquals("v2_m1 val=10i 1000\nv2_m2 val=20i 1000", writeRequests.get(0).body);

            // 再写入一条未满 lingerMs 的残余指标并直接 close()，确认 write 发生在 signout 之前
            Assertions.assertTrue(v2.writeMetricsAsync(Bytes.copy("v2_final val=99i 2000")));
            Assertions.assertTrue(v2.close());
            Assertions.assertEquals(2, writeRequests.size());
            Assertions.assertEquals("v2_final val=99i 2000", writeRequests.get(1).body);
            final int lastWriteIdx = eventOrder.lastIndexOf("write:/api/v2/write");
            final int signOutIdx = eventOrder.indexOf("signout:influx-session=tok2");
            Assertions.assertTrue(lastWriteIdx >= 0 && signOutIdx > lastWriteIdx);

            // 3. V3：验证 Bearer Token 与合并刷盘
            writeRequests.clear();
            final InfluxDbV3Client v3 = new InfluxDbV3Client.Builder()
                    .host("127.0.0.1")
                    .port(port)
                    .database("perf_v3")
                    .token("  secret-v3-token  ")
                    .batchSize(64 * 1024)
                    .lingerMs(10_000)
                    .build();
            try {
                Assertions.assertTrue(v3.writeMetricsAsync(Bytes.copy("v3_m1 v=1i")));
                Assertions.assertTrue(v3.writeMetricsAsync(Bytes.copy("v3_m2 v=2i")));
                v3.flush();
                Assertions.assertEquals(1, writeRequests.size());
                Assertions.assertEquals("/api/v3/write_lp", writeRequests.get(0).path);
                Assertions.assertEquals("Bearer secret-v3-token", writeRequests.get(0).authorization);
                Assertions.assertEquals("v3_m1 v=1i\nv3_m2 v=2i", writeRequests.get(0).body);
            } finally {
                Assertions.assertTrue(v3.close());
            }
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void testInfluxDbConfigLoadAndBoundaryNormalization() {
        try {
            clearInfluxSystemProps();
            final InfluxDbConfig defaultCfg = InfluxDbConfig.loadInfluxDbConfig();
            Assertions.assertInstanceOf(InfluxDbV1Config.class, defaultCfg);
            Assertions.assertEquals(DEFAULT_BATCH_SIZE, defaultCfg.batchSize());
            Assertions.assertEquals(DEFAULT_LINGER_MS, defaultCfg.lingerMs());

            System.setProperty("influxdb.version", "2.7");
            System.setProperty("influxdb.batch_size", "524288");
            System.setProperty("influxdb.linger_ms", "250");
            final InfluxDbConfig v2Cfg = InfluxDbConfig.loadInfluxDbConfig();
            Assertions.assertInstanceOf(InfluxDbV2Config.class, v2Cfg);
            Assertions.assertEquals(524288, v2Cfg.batchSize());
            Assertions.assertEquals(250, v2Cfg.lingerMs());

            System.setProperty("influxdb.version", "3.0");
            System.setProperty("influxdb.batch_size", "999999999");
            System.setProperty("influxdb.linger_ms", "999999");
            final InfluxDbConfig v3ClampedHigh = InfluxDbConfig.loadInfluxDbConfig();
            Assertions.assertInstanceOf(InfluxDbV3Config.class, v3ClampedHigh);
            Assertions.assertEquals(MAX_BATCH_SIZE, v3ClampedHigh.batchSize());
            Assertions.assertEquals(MAX_LINGER_MS, v3ClampedHigh.lingerMs());

            System.setProperty("influxdb.batch_size", "-100");
            System.setProperty("influxdb.linger_ms", "-5");
            final InfluxDbConfig clampedLow = InfluxDbConfig.loadInfluxDbConfig();
            Assertions.assertEquals(0, clampedLow.batchSize());
            Assertions.assertEquals(0, clampedLow.lingerMs());

            // 验证 Builder 与 InfluxDbClientFactory 的配置透传与边界归一化
            final InfluxDbV1Client v1 = new InfluxDbV1Client.Builder()
                    .host("127.0.0.1").port(8086).database("db").batchSize(131072).lingerMs(80).build();
            final InfluxDbV2Client v2 = new InfluxDbV2Client.Builder()
                    .host("127.0.0.1").port(8086).orgName("org").database("db")
                    .batchSize(MAX_BATCH_SIZE + 1024).lingerMs(MAX_LINGER_MS + 100).build();
            final InfluxDbV3Client v3 = new InfluxDbV3Client.Builder()
                    .host("127.0.0.1").port(8181).database("db").token("tok").batchSize(-1).lingerMs(-1).build();
            Assertions.assertEquals(131072, v1.batchSize());
            Assertions.assertEquals(80, v1.lingerMs());
            Assertions.assertEquals(MAX_BATCH_SIZE, v2.batchSize());
            Assertions.assertEquals(MAX_LINGER_MS, v2.lingerMs());
            Assertions.assertEquals(0, v3.batchSize());
            Assertions.assertEquals(0, v3.lingerMs());
            Assertions.assertEquals(3, ShutdownManager.registeredCount());
            Assertions.assertTrue(v1.close());
            Assertions.assertTrue(v2.close());
            Assertions.assertTrue(v3.close());
            Assertions.assertEquals(0, ShutdownManager.registeredCount());

            ProfilingConfig.influxDBConfig(v2Cfg);
            final InfluxDbClient factoryClient = InfluxDbClientFactory.getClient();
            Assertions.assertInstanceOf(InfluxDbV2Client.class, factoryClient);
            Assertions.assertEquals(524288, ((AbstractInfluxDbClient) factoryClient).batchSize());
            Assertions.assertEquals(250, ((AbstractInfluxDbClient) factoryClient).lingerMs());
            Assertions.assertTrue(factoryClient.close());
        } finally {
            clearInfluxSystemProps();
        }
    }

    private static void clearInfluxSystemProps() {
        System.clearProperty("influxdb.version");
        System.clearProperty("influxdb.batch_size");
        System.clearProperty("influxdb.linger_ms");
    }

    private static String repeatChar(char c, int len) {
        final char[] chars = new char[len];
        Arrays.fill(chars, c);
        return new String(chars);
    }

    private static void sendEmptyResponse(HttpExchange exchange, int statusCode) throws IOException {
        exchange.sendResponseHeaders(statusCode, -1L);
        exchange.close();
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream(256);
        final byte[] buf = new byte[1024];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static byte[] gunzip(byte[] compressed) throws IOException {
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            return readAllBytes(gis);
        }
    }

    private static final class RecordedRequest {

        final String path;

        final String query;

        final String contentEncoding;

        final String authorization;

        final String cookie;

        final String body;

        RecordedRequest(String path,
                        String query,
                        String contentEncoding,
                        String authorization,
                        String cookie,
                        String body) {
            this.path = path;
            this.query = query;
            this.contentEncoding = contentEncoding;
            this.authorization = authorization;
            this.cookie = cookie;
            this.body = body;
        }
    }
}
