package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.log.LoggerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static java.util.Objects.requireNonNull;

/**
 * Created by LinShunkang on 2026/07/03
 */
public class InfluxDbV3ClientTest {

    private final InfluxDbV3Client influxDbV3Client = new InfluxDbV3Client.Builder()
            .host("127.0.0.1")
            .port(8181)
            .connectTimeout(100)
            .readTimeout(1000)
            .database("MyPerf4J")
            .token(requireNonNull(System.getenv("INFLUXDB3_AUTH_TOKEN")))
            .build();

    @BeforeEach
    void setUp() {
        LoggerFactory.setDebugEnable(true);
    }

    @Test
    public void testIdentityWrite() {
        final boolean write = influxDbV3Client.writeMetricsSync(
                Bytes.copy("cpu_load_short,host=server01,region=us-west value=0.68 1782023598000000000\n" +
                        "cpu_load_short,host=server02,region=us-west value=0.98 1782023598000000000"));
        System.out.println("write = " + write);
    }

    @Test
    public void testGzipWrite() {
        final long startMillis = (System.currentTimeMillis() / 1000) * 1000;
        final StringBuilder sb = new StringBuilder(16384);
        for (int i = 0; i < 1024; i++) {
            final long curNanos = (startMillis + i * 1000L) * 1_000_000L;
            sb.append("cpu_load,host=server01,region=china value=3.14 ").append(curNanos).append('\n');
        }

        final boolean write = influxDbV3Client.writeMetricsSync(Bytes.copy(sb.toString()));
        System.out.println("write = " + write);
    }
}
