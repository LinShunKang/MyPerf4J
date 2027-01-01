package cn.myperf4j.base.util.io;

import cn.myperf4j.base.io.Bytes;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;

import static cn.myperf4j.base.io.Bytes.EMPTY_BYTES;
import static java.lang.Integer.MAX_VALUE;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2026/12/27
 */
public class GzipUtilsTest {

    private static final int INIT_OUT_CAPACITY = 16 * 1024;

    private static final int MAX_RETAINED_CAPACITY = 256 * 1024;

    @Test
    public void testNullAndEmptyInputs() {
        Assertions.assertSame(EMPTY_BYTES, GzipUtils.compress(null));
        Assertions.assertSame(EMPTY_BYTES, GzipUtils.compress(EMPTY_BYTES));
        Assertions.assertSame(EMPTY_BYTES, GzipUtils.compress(Bytes.unsafeWrap(new byte[16], 0)));
        Assertions.assertSame(EMPTY_BYTES, GzipUtils.compress(new byte[16], 8, 0));
    }

    @Test
    public void testInvalidArguments() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> GzipUtils.compress(null, 0, 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> GzipUtils.compress(new byte[8], -1, 4));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> GzipUtils.compress(new byte[8], 0, -1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> GzipUtils.compress(new byte[8], 5, 4));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> GzipUtils.compress(new byte[8], MAX_VALUE, 2));
    }

    @Test
    public void testJdkGzipInputStreamRoundTrip() throws IOException {
        assertGzipRoundTrip(new byte[]{0x42});
        assertGzipRoundTrip("你好世界,こんにちは,안녕하세요,🚀MyPerf4J!".getBytes(UTF_8));
        assertGzipRoundTrip(new byte[64 * 1024]);
        assertGzipRoundTrip(buildLineProtocolPayload(1024));
        assertGzipRoundTrip(buildLineProtocolPayload(36 * 1024));
        assertGzipRoundTrip(buildLineProtocolPayload(128 * 1024));
    }

    @Test
    public void testSubArrayOffsetAndBorrowedBytesView() throws IOException {
        final int offset = 17;
        final byte[] payload = buildLineProtocolPayload(4096);
        final byte[] backing = new byte[offset + payload.length + 29];
        Arrays.fill(backing, (byte) 0x5A);
        System.arraycopy(payload, 0, backing, offset, payload.length);

        final Bytes sliceCompressed = GzipUtils.compress(backing, offset, payload.length);
        Assertions.assertArrayEquals(payload, gunzip(sliceCompressed));
        assertRfc1952HeaderAndTrailer(sliceCompressed, payload);

        final byte[] prefixBacking = new byte[payload.length + 64];
        Arrays.fill(prefixBacking, (byte) 0xA5);
        System.arraycopy(payload, 0, prefixBacking, 0, payload.length);

        final Bytes viewCompressed = GzipUtils.compress(Bytes.unsafeWrap(prefixBacking, payload.length));
        Assertions.assertArrayEquals(payload, gunzip(viewCompressed));
        assertRfc1952HeaderAndTrailer(viewCompressed, payload);
    }

    @Test
    public void testIncompressibleRandomExpansionAndOversizedShrink() throws Exception {
        final Random random = new Random(20261227L);

        // 1. 32 KB 不可压缩随机数据：触发 outBuf 从 16 KB 扩容，但未超过 256 KB 保留上限
        final byte[] mediumRandom = new byte[32 * 1024];
        random.nextBytes(mediumRandom);

        final Bytes mediumCompressed = GzipUtils.compress(mediumRandom, 0, mediumRandom.length);
        Assertions.assertTrue(mediumCompressed.length() > mediumRandom.length);
        Assertions.assertArrayEquals(mediumRandom, gunzip(mediumCompressed));
        assertRfc1952HeaderAndTrailer(mediumCompressed, mediumRandom);

        final Object tlCtx = getCurrentThreadContext();
        final int expandedLen = getOutBuf(tlCtx).length;
        Assertions.assertTrue(expandedLen > INIT_OUT_CAPACITY && expandedLen <= MAX_RETAINED_CAPACITY);
        Assertions.assertFalse(getInUse(tlCtx));

        // 2. 320 KB 不可压缩随机数据：触发 outBuf 扩容超过 256 KB 上限，结束后在 finally 中自动缩容回 16 KB
        final byte[] hugeRandom = new byte[320 * 1024];
        random.nextBytes(hugeRandom);

        final Bytes hugeCompressed = GzipUtils.compress(hugeRandom, 0, hugeRandom.length);
        Assertions.assertTrue(hugeCompressed.length() > MAX_RETAINED_CAPACITY);
        Assertions.assertArrayEquals(hugeRandom, gunzip(hugeCompressed));
        assertRfc1952HeaderAndTrailer(hugeCompressed, hugeRandom);

        Assertions.assertEquals(INIT_OUT_CAPACITY, getOutBuf(tlCtx).length);
        Assertions.assertFalse(getInUse(tlCtx));

        // 3. 缩容后继续复用同一线程上下文压缩常规数据，验证状态机完全正常
        final byte[] followUp = buildLineProtocolPayload(8 * 1024);
        Assertions.assertArrayEquals(followUp, gunzip(GzipUtils.compress(Bytes.unsafeWrap(followUp))));
        Assertions.assertEquals(INIT_OUT_CAPACITY, getOutBuf(tlCtx).length);
    }

    @Test
    public void testSameThreadReentrancyIsolation() throws Exception {
        final byte[] warmup = buildLineProtocolPayload(2048);
        Assertions.assertArrayEquals(warmup, gunzip(GzipUtils.compress(Bytes.unsafeWrap(warmup))));

        final Object tlCtx = getCurrentThreadContext();
        final byte[] outerOutBuf = getOutBuf(tlCtx);
        Arrays.fill(outerOutBuf, (byte) 0x3C);

        final byte[] expectedOuterSnapshot = outerOutBuf.clone();

        // 模拟外层调用正在占用当前线程 GzipContext 的重入场景
        setInUse(tlCtx, true);
        try {
            final byte[] innerLineProtocol = buildLineProtocolPayload(12 * 1024);
            final Bytes innerCompressed1 = GzipUtils.compress(Bytes.unsafeWrap(innerLineProtocol));
            Assertions.assertArrayEquals(innerLineProtocol, gunzip(innerCompressed1));

            final byte[] innerRandom = new byte[48 * 1024];
            new Random(99L).nextBytes(innerRandom);
            final Bytes innerCompressed2 = GzipUtils.compress(innerRandom, 0, innerRandom.length);
            Assertions.assertArrayEquals(innerRandom, gunzip(innerCompressed2));

            // 验证内层降级上下文未篡改外层 ThreadLocal 上下文的缓冲区引用、内容及 inUse 租约状态
            Assertions.assertTrue(getInUse(tlCtx));
            Assertions.assertSame(outerOutBuf, getOutBuf(tlCtx));
            Assertions.assertArrayEquals(expectedOuterSnapshot, outerOutBuf);
        } finally {
            setInUse(tlCtx, false);
        }

        final byte[] afterReentrancy = buildLineProtocolPayload(4096);
        Assertions.assertArrayEquals(afterReentrancy, gunzip(GzipUtils.compress(Bytes.unsafeWrap(afterReentrancy))));
        Assertions.assertFalse(getInUse(tlCtx));
    }

    @Test
    public void testMultiThreadConcurrentCompression() throws Exception {
        final int threads = 8, iterations = 80;
        final CountDownLatch startGate = new CountDownLatch(1);
        final List<Future<Void>> futures = new ArrayList<>(threads);
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int t = 0; t < threads; t++) {
                final int threadIdx = t;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    final Random rnd = new Random(1000L + threadIdx);
                    for (int i = 0; i < iterations; i++) {
                        final byte[] data;
                        if ((i & 3) == 0) {
                            data = new byte[20 * 1024 + threadIdx * 137];
                            rnd.nextBytes(data);
                        } else {
                            data = buildLineProtocolPayload(2048 + (i * 251) + threadIdx * 31);
                        }

                        final Bytes compressed = GzipUtils.compress(data, 0, data.length);
                        Assertions.assertArrayEquals(data, gunzip(compressed));
                    }
                    return null;
                }));
            }

            startGate.countDown();
            for (Future<Void> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdown();
        }
    }

    private static void assertGzipRoundTrip(byte[] raw) throws IOException {
        final Bytes compressed = GzipUtils.compress(Bytes.unsafeWrap(raw));
        Assertions.assertArrayEquals(raw, gunzip(compressed));
        assertRfc1952HeaderAndTrailer(compressed, raw);
    }

    private static void assertRfc1952HeaderAndTrailer(Bytes compressed, byte[] raw) {
        final byte[] gz = compressed.bytes();
        final int len = compressed.length();
        Assertions.assertEquals(len, gz.length);
        Assertions.assertTrue(len >= 18);
        Assertions.assertEquals((byte) 0x1f, gz[0]);
        Assertions.assertEquals((byte) 0x8b, gz[1]);
        Assertions.assertEquals((byte) Deflater.DEFLATED, gz[2]);

        final CRC32 crc32 = new CRC32();
        crc32.update(raw, 0, raw.length);
        Assertions.assertEquals((int) crc32.getValue(), readIntLE(gz, len - 8));
        Assertions.assertEquals(raw.length, readIntLE(gz, len - 4));
    }

    private static int readIntLE(byte[] buf, int offset) {
        return (buf[offset] & 0xff)
                | ((buf[offset + 1] & 0xff) << 8)
                | ((buf[offset + 2] & 0xff) << 16)
                | ((buf[offset + 3] & 0xff) << 24);
    }

    private static byte[] gunzip(Bytes compressed) throws IOException {
        try (ByteArrayInputStream bis = new ByteArrayInputStream(compressed.bytes(), 0, compressed.length());
             GZIPInputStream gis = new GZIPInputStream(bis);
             ByteArrayOutputStream bos = new ByteArrayOutputStream(compressed.length() * 2)) {
            int n;
            final byte[] buf = new byte[4096];
            while ((n = gis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    private static byte[] buildLineProtocolPayload(int targetBytes) {
        int idx = 0;
        final StringBuilder sb = new StringBuilder(targetBytes + 256);
        while (sb.length() < targetBytes) {
            sb.append("method_metrics,AppName=MyPerf4JTest,host=node-")
                    .append(idx & 7)
                    .append(",ClassName=OrderService")
                    .append(idx & 31)
                    .append(",Method=OrderService")
                    .append(idx & 31)
                    .append(".processOrder")
                    .append(idx)
                    .append(",Type=General,Level=Service TotalTimePercent=")
                    .append((idx % 100) * 0.25D)
                    .append(",RPS=")
                    .append(100 + idx * 3)
                    .append("i,Avg=")
                    .append(1.15D + (idx % 17) * 0.3D)
                    .append(",Min=0i,Max=")
                    .append(20 + (idx % 50))
                    .append("i,StdDev=0.84,Count=")
                    .append(100 + idx * 3)
                    .append("i,TP50=1i,TP90=3i,TP95=5i,TP99=11i,TP999=18i,TP9999=")
                    .append(20 + (idx % 50))
                    .append("i ")
                    .append(1782023598000000000L + idx * 1000_000L)
                    .append('\n');
            idx++;
        }

        final byte[] full = sb.toString().getBytes(UTF_8);
        return Arrays.copyOf(full, targetBytes);
    }

    @SuppressWarnings("unchecked")
    private static Object getCurrentThreadContext() throws Exception {
        final Field field = GzipUtils.class.getDeclaredField("CTX_TL");
        field.setAccessible(true);
        return ((ThreadLocal<Object>) field.get(null)).get();
    }

    private static byte[] getOutBuf(Object ctx) throws Exception {
        final Field field = ctx.getClass().getDeclaredField("outBuf");
        field.setAccessible(true);
        return (byte[]) field.get(ctx);
    }

    private static boolean getInUse(Object ctx) throws Exception {
        final Field field = ctx.getClass().getDeclaredField("inUse");
        field.setAccessible(true);
        return field.getBoolean(ctx);
    }

    private static void setInUse(Object ctx, boolean value) throws Exception {
        final Field field = ctx.getClass().getDeclaredField("inUse");
        field.setAccessible(true);
        field.setBoolean(ctx, value);
    }
}
