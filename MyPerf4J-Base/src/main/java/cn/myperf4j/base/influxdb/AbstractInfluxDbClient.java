package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRequest.Builder;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.http.client.HttpClient;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.concurrent.ShutdownManager;
import cn.myperf4j.base.util.io.GzipUtils;
import cn.myperf4j.base.util.lang.BytesUtils;

import static cn.myperf4j.base.http.HttpStatusClass.INFORMATIONAL;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static java.lang.Math.max;
import static java.lang.System.currentTimeMillis;

/**
 * Created by LinShunkang on 2026/12/27
 */
public abstract class AbstractInfluxDbClient implements InfluxDbClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(AbstractInfluxDbClient.class);

    protected static final int MIN_COMPRESS_BYTES = 1024;

    private static final long MIN_CLOSE_FLUSH_TIMEOUT_MS = 5000L;

    protected final HttpClient httpClient;

    private final String clientName;

    private final long closeFlushTimeoutMs;

    private final MetricBatchAccumulator accumulator;

    private final Runnable shutdownHook = this::close;

    protected AbstractInfluxDbClient(String clientName,
                                     int connectTimeout,
                                     int readTimeout,
                                     int batchSize,
                                     int lingerMs) {
        this.clientName = clientName;
        this.httpClient = new HttpClient.Builder().connectTimeout(connectTimeout).readTimeout(readTimeout).build();
        this.closeFlushTimeoutMs = max(MIN_CLOSE_FLUSH_TIMEOUT_MS, (long) connectTimeout + readTimeout + 1000L);
        this.accumulator = new MetricBatchAccumulator(batchSize, lingerMs, clientName, this::compressAndWrite);
        ShutdownManager.register(this.shutdownHook);
    }

    @Override
    public final boolean writeMetricsSync(Bytes content) {
        if (BytesUtils.isEmpty(content)) {
            return false;
        }

        try {
            return compressAndWrite(content);
        } catch (Throwable t) {
            LOGGER.error("{}.writeMetricsSync() catch Exception!", clientName, t);
        }
        return false;
    }

    private boolean compressAndWrite(Bytes content) {
        final boolean needCompress = content.length() >= MIN_COMPRESS_BYTES;
        final Bytes payload = needCompress ? GzipUtils.compress(content) : content;
        return doWrite(payload, needCompress);
    }

    protected abstract boolean doWrite(Bytes payload, boolean compressed);

    protected final HttpRespStatus writeRequest(HttpRequest request) {
        try {
            final long start = currentTimeMillis();
            final int reqLen = request.getBody().length();
            final HttpResponse response = httpClient.execute(request);
            final HttpRespStatus status = response.getStatus();
            final String statusDesc = status.simpleString();
            final long elapsed = currentTimeMillis() - start;
            if (status.statusClass() == SUCCESS) {
                if (LOGGER.isDebugEnabled()) {
                    LOGGER.debug("{}.writeRequest(): reqLen={}, status={}, cost {}ms",
                            clientName, reqLen, statusDesc, elapsed);
                }
            } else if (status.statusClass() != INFORMATIONAL) {
                LOGGER.warn("{}.writeRequest(): reqLen={}, status={}, cost {}ms",
                        clientName, reqLen, statusDesc, elapsed);
            }
            return status;
        } catch (Throwable t) {
            LOGGER.error("{}.writeRequest(): has error!", clientName, t);
            return new HttpRespStatus(600, t.getMessage());
        }
    }

    @Override
    public final boolean writeMetricsAsync(Bytes content) {
        if (BytesUtils.isEmpty(content)) {
            return false;
        }

        try {
            return accumulator.append(content);
        } catch (Throwable t) {
            LOGGER.error("{}.writeMetricsAsync(): has error!", clientName, t);
        }
        return false;
    }

    @Override
    public final void flush() {
        accumulator.flush();
    }

    @Override
    public final boolean close() {
        ShutdownManager.unregister(shutdownHook);
        accumulator.close(closeFlushTimeoutMs);
        return doClose();
    }

    protected boolean doClose() {
        return true;
    }

    @VisibleForTesting
    public final int batchSize() {
        return accumulator.batchSize();
    }

    @VisibleForTesting
    public final int lingerMs() {
        return accumulator.lingerMs();
    }

    protected static Builder applyPayload(Builder reqBuilder, Bytes payload, boolean compressed) {
        return reqBuilder
                .header("Content-Encoding", compressed ? "gzip" : "identity")
                .post(payload);
    }
}
