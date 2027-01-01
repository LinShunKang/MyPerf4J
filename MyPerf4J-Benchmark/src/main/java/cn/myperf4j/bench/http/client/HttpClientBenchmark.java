package cn.myperf4j.bench.http.client;

import cn.myperf4j.base.http.HttpHeaders;
import cn.myperf4j.base.http.HttpMethod;
import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.http.client.HttpClient;
import cn.myperf4j.base.io.Bytes;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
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
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static cn.myperf4j.base.http.HttpMethod.POST;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static cn.myperf4j.base.util.collections.ListUtils.isNotEmpty;
import static cn.myperf4j.base.util.concurrent.ThreadUtils.newThreadFactory;
import static cn.myperf4j.base.util.io.InputStreamUtils.toBytes;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.MICROSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.openjdk.jmh.annotations.Mode.AverageTime;

/**
 * Created by LinShunkang on 2026/12/25
 */
@Threads(value = 1)
@State(Scope.Benchmark)
@BenchmarkMode(AverageTime)
@OutputTimeUnit(MICROSECONDS)
@Warmup(iterations = 3, time = 3, timeUnit = SECONDS)
@Measurement(iterations = 5, time = 3, timeUnit = SECONDS)
@Fork(value = 2, jvmArgs = {"-server", "-Xmx2G", "-Xms2G"})
public class HttpClientBenchmark {

    private static final ThreadLocal<byte[]> DRAIN_BUF_TL = ThreadLocal.withInitial(() -> new byte[8192]);

    @Param(value = {"512", "4096", "16384", "65536"})
    private int payloadBytes;

    private HttpServer server;

    private ExecutorService serverExecutor;

    private HttpClient httpClient;

    private LegacyBufferedHttpClient legacyHttpClient;

    private HttpRequest getRequest;

    private HttpRequest postRequest;

    @Setup(Level.Trial)
    public void setup() throws IOException {
        final byte[] payload = buildLineProtocolPayload(payloadBytes);
        final InetAddress loopback = InetAddress.getLoopbackAddress();
        serverExecutor = Executors.newFixedThreadPool(
                Math.max(4, Runtime.getRuntime().availableProcessors()),
                newThreadFactory("MyPerf4J-BenchHttpServer_"));

        server = HttpServer.create(new InetSocketAddress(loopback, 0), 1024);
        server.setExecutor(serverExecutor);
        server.createContext("/write", HttpClientBenchmark::handleWrite);
        server.createContext("/read", exchange -> handleRead(exchange, payload));
        server.start();

        final int port = server.getAddress().getPort();
        final String hostPort = loopback.getHostAddress() + ":" + port;

        httpClient = new HttpClient.Builder()
                .connectTimeout(1000)
                .readTimeout(3000)
                .build();
        legacyHttpClient = new LegacyBufferedHttpClient(1000, 3000);

        getRequest = new HttpRequest.Builder()
                .url(hostPort + "/read")
                .get()
                .build();
        getRequest.getFullUrl();

        postRequest = new HttpRequest.Builder()
                .url(hostPort + "/write")
                .params(Collections.singletonMap("db", Collections.singletonList("myperf4j")))
                .header("Content-Encoding", "identity")
                .post(payload)
                .build();
        postRequest.getFullUrl();
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
    }

    @Benchmark
    public HttpResponse get() throws IOException {
        return httpClient.execute(getRequest);
    }

    @Benchmark
    public HttpResponse post() throws IOException {
        return httpClient.execute(postRequest);
    }

    @Benchmark
    public HttpResponse legacyBufferedPost() throws IOException {
        return legacyHttpClient.execute(postRequest);
    }

    private static void handleWrite(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            drain(is);
            exchange.sendResponseHeaders(204, -1L);
        } finally {
            exchange.close();
        }
    }

    private static void handleRead(HttpExchange exchange, byte[] payload) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            drain(is);
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(payload);
            }
        } finally {
            exchange.close();
        }
    }

    private static void drain(InputStream is) throws IOException {
        final byte[] buf = DRAIN_BUF_TL.get();
        while (is.read(buf) != -1) {
            // discard request bytes without server-side heap allocation
        }
    }

    private static byte[] buildLineProtocolPayload(int targetBytes) {
        final byte[] sampleLine = ("method_metrics,AppName=BenchApp,host=local,ClassName=OrderService,"
                + "Method=OrderService.createOrder,Type=General,Level=Service "
                + "TotalTimePercent=12.5,RPS=1200i,Avg=1.25,Min=0i,Max=18i,StdDev=0.84,Count=1200i,"
                + "TP50=1i,TP90=2i,TP95=3i,TP99=6i,TP999=12i,TP9999=18i 1782023598000000000\n")
                .getBytes(UTF_8);
        final byte[] result = new byte[targetBytes];
        int pos = 0;
        while (pos < targetBytes) {
            final int copyLen = Math.min(sampleLine.length, targetBytes - pos);
            System.arraycopy(sampleLine, 0, result, pos, copyLen);
            pos += copyLen;
        }
        result[targetBytes - 1] = '\n';
        return result;
    }

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder()
                .include(HttpClientBenchmark.class.getSimpleName())
                .addProfiler(GCProfiler.class)
                .build()).run();
    }

    /**
     * Baseline implementation matching commit {@code a0fca93} (with {@link BufferedOutputStream} wrapper).
     */
    private static final class LegacyBufferedHttpClient {

        private final int connectTimeout;

        private final int readTimeout;

        LegacyBufferedHttpClient(int connectTimeout, int readTimeout) {
            this.connectTimeout = connectTimeout;
            this.readTimeout = readTimeout;
        }

        HttpResponse execute(HttpRequest request) throws IOException {
            final HttpURLConnection urlConn = createConnection(request);
            urlConn.connect();

            final HttpHeaders headers = new HttpHeaders(urlConn.getHeaderFields());
            final HttpRespStatus status = HttpRespStatus.valueOf(urlConn.getResponseCode());
            if (SUCCESS.contains(status.code())) {
                return new HttpResponse(status, headers, toBytes(urlConn.getInputStream()));
            } else {
                return new HttpResponse(status, headers, toBytes(urlConn.getErrorStream()));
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
            final HttpHeaders headers = request.getHeaders();
            final List<String> names = headers.names();
            for (final String name : names) {
                final List<String> values = headers.getValues(name);
                if (isNotEmpty(values)) {
                    values.forEach(value -> conn.addRequestProperty(name, value));
                }
            }
        }

        private void writeBody(HttpRequest request, HttpURLConnection conn) throws IOException {
            final Bytes body = request.getBody();
            final HttpMethod method = request.getMethod();
            if (method.isPermitsBody() && body.isNotEmpty()) {
                try (BufferedOutputStream bufferedOs = new BufferedOutputStream(conn.getOutputStream())) {
                    bufferedOs.write(body.bytes(), 0, body.length());
                }
            }
        }
    }
}
