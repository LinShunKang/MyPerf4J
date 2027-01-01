package cn.myperf4j.bench.util.io;

import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.io.UnsafeByteArrayOutputStream;
import cn.myperf4j.base.util.io.GzipUtils;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.MICROSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.openjdk.jmh.annotations.Mode.AverageTime;

/**
 * Created by LinShunkang on 2026/12/27
 * <p>
 * # JMH version: 1.37
 * # VM version: JDK 26.0.1, OpenJDK 64-Bit Server VM, 26.0.1
 * # VM options: -server -Xmx2G -Xms2G
 * <p>
 * Benchmark                                                     (payloadBytes)  Mode  Cnt      Score    Error   Units
 * GzipUtilsBenchmark.gzipUtils                                            1024  avgt    5      7.192 ±  0.096   us/op
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate                              1024  avgt    5     47.740 ±  0.637  MB/sec
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate.norm                         1024  avgt    5    360.017 ±  0.001    B/op
 * GzipUtilsBenchmark.gzipUtils:gc.count                                   1024  avgt    5      1.000           counts
 * GzipUtilsBenchmark.gzipUtils:gc.time                                    1024  avgt    5      1.000               ms
 * GzipUtilsBenchmark.gzipUtils                                            4096  avgt    5     16.646 ±  0.264   us/op
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate                              4096  avgt    5     39.419 ±  0.625  MB/sec
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate.norm                         4096  avgt    5    688.038 ±  0.001    B/op
 * GzipUtilsBenchmark.gzipUtils:gc.count                                   4096  avgt    5        ≈ 0           counts
 * GzipUtilsBenchmark.gzipUtils                                           16384  avgt    5     58.960 ±  1.074   us/op
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate                             16384  avgt    5     30.928 ±  0.563  MB/sec
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate.norm                        16384  avgt    5   1912.137 ±  0.004    B/op
 * GzipUtilsBenchmark.gzipUtils:gc.count                                  16384  avgt    5        ≈ 0           counts
 * GzipUtilsBenchmark.gzipUtils                                           36864  avgt    5    133.558 ±  2.363   us/op
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate                             36864  avgt    5     25.479 ±  0.450  MB/sec
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate.norm                        36864  avgt    5   3568.310 ±  0.007    B/op
 * GzipUtilsBenchmark.gzipUtils:gc.count                                  36864  avgt    5        ≈ 0           counts
 * GzipUtilsBenchmark.gzipUtils                                           65536  avgt    5    245.952 ±  3.874   us/op
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate                             65536  avgt    5     21.777 ±  0.343  MB/sec
 * GzipUtilsBenchmark.gzipUtils:gc.alloc.rate.norm                        65536  avgt    5   5616.572 ±  0.018    B/op
 * GzipUtilsBenchmark.gzipUtils:gc.count                                  65536  avgt    5      1.000           counts
 * GzipUtilsBenchmark.gzipUtils:gc.time                                   65536  avgt    5      1.000               ms
 * GzipUtilsBenchmark.legacyGzipOutputStream                               1024  avgt    5      7.990 ±  0.798   us/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate                 1024  avgt    5    192.984 ± 19.107  MB/sec
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate.norm            1024  avgt    5   1616.019 ±  0.002    B/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.count                      1024  avgt    5      2.000           counts
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.time                       1024  avgt    5      2.000               ms
 * GzipUtilsBenchmark.legacyGzipOutputStream                               4096  avgt    5     18.163 ±  2.679   us/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate                 4096  avgt    5     97.562 ± 14.195  MB/sec
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate.norm            4096  avgt    5   1856.042 ±  0.006    B/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.count                      4096  avgt    5      1.000           counts
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.time                       4096  avgt    5      1.000               ms
 * GzipUtilsBenchmark.legacyGzipOutputStream                              16384  avgt    5     62.151 ±  0.513   us/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate                16384  avgt    5     75.616 ±  0.623  MB/sec
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate.norm           16384  avgt    5   4928.144 ±  0.005    B/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.count                     16384  avgt    5      1.000           counts
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.time                      16384  avgt    5      1.000               ms
 * GzipUtilsBenchmark.legacyGzipOutputStream                              36864  avgt    5    137.605 ±  2.900   us/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate                36864  avgt    5     69.639 ±  1.471  MB/sec
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate.norm           36864  avgt    5  10048.319 ±  0.008    B/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.count                     36864  avgt    5      1.000           counts
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.time                      36864  avgt    5      1.000               ms
 * GzipUtilsBenchmark.legacyGzipOutputStream                              65536  avgt    5    253.645 ±  2.493   us/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate                65536  avgt    5     64.730 ±  0.637  MB/sec
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.alloc.rate.norm           65536  avgt    5  17216.587 ±  0.005    B/op
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.count                     65536  avgt    5      1.000           counts
 * GzipUtilsBenchmark.legacyGzipOutputStream:gc.time                      65536  avgt    5      1.000               ms
 */
@Threads(value = 1)
@State(Scope.Benchmark)
@BenchmarkMode(AverageTime)
@OutputTimeUnit(MICROSECONDS)
@Warmup(iterations = 2, time = 2, timeUnit = SECONDS)
@Measurement(iterations = 5, time = 3, timeUnit = SECONDS)
@Fork(value = 1, jvmArgs = {"-server", "-Xmx2G", "-Xms2G"})
public class GzipUtilsBenchmark {

    @Param(value = {"1024", "4096", "16384", "36864", "65536"})
    private int payloadBytes;

    private Bytes payload;

    @Setup(Level.Trial)
    public void setup() throws IOException {
        final byte[] raw = buildLineProtocolPayload(payloadBytes);
        payload = Bytes.unsafeWrap(raw);

        final byte[] actual = gunzip(GzipUtils.compress(payload));
        final byte[] legacy = gunzip(legacyCompress(payload));
        if (!Arrays.equals(raw, actual) || !Arrays.equals(raw, legacy)) {
            throw new IllegalStateException("Decompressed payload mismatch for size=" + payloadBytes);
        }
    }

    @Benchmark
    public Bytes gzipUtils() {
        return GzipUtils.compress(payload);
    }

    @Benchmark
    public Bytes legacyGzipOutputStream() throws IOException {
        return legacyCompress(payload);
    }

    private static Bytes legacyCompress(Bytes content) throws IOException {
        try (UnsafeByteArrayOutputStream bos = new UnsafeByteArrayOutputStream(content.length() / 4);
             GZIPOutputStream gzipOs = new GZIPOutputStream(bos)) {
            gzipOs.write(content.bytes(), 0, content.length());
            gzipOs.finish();
            return bos.toBytes();
        }
    }

    private static byte[] gunzip(Bytes compressed) throws IOException {
        try (ByteArrayInputStream bis = new ByteArrayInputStream(compressed.bytes(), 0, compressed.length());
             GZIPInputStream gis = new GZIPInputStream(bis);
             ByteArrayOutputStream bos = new ByteArrayOutputStream(compressed.length() * 2)) {
            final byte[] buf = new byte[4096];
            int n;
            while ((n = gis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    private static byte[] buildLineProtocolPayload(int targetBytes) {
        final StringBuilder sb = new StringBuilder(targetBytes + 256);
        int idx = 0;
        while (sb.length() < targetBytes) {
            sb.append("method_metrics,AppName=BenchApp,host=node-")
                    .append(idx & 7)
                    .append(",ClassName=OrderService")
                    .append(idx & 63)
                    .append(",Method=OrderService")
                    .append(idx & 63)
                    .append(".createOrder")
                    .append(idx)
                    .append(",Type=General,Level=Service TotalTimePercent=")
                    .append((idx % 100) * 0.25D)
                    .append(",RPS=")
                    .append(120 + idx * 5)
                    .append("i,Avg=")
                    .append(1.25D + (idx % 19) * 0.2D)
                    .append(",Min=0i,Max=")
                    .append(18 + (idx % 40))
                    .append("i,StdDev=0.84,Count=")
                    .append(120 + idx * 5)
                    .append("i,TP50=1i,TP90=2i,TP95=3i,TP99=6i,TP999=12i,TP9999=")
                    .append(18 + (idx % 40))
                    .append("i ")
                    .append(1782023598000000000L + idx * 1000_000L)
                    .append('\n');
            idx++;
        }
        final byte[] full = sb.toString().getBytes(UTF_8);
        final byte[] result = Arrays.copyOf(full, targetBytes);
        result[targetBytes - 1] = '\n';
        return result;
    }

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder()
                .include(GzipUtilsBenchmark.class.getSimpleName())
                .addProfiler(GCProfiler.class)
                .build()).run();
    }
}
