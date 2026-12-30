package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRequest.Builder;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.http.client.HttpClient;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.Logger;
import cn.myperf4j.base.util.concurrent.ShutdownManager;
import cn.myperf4j.base.util.io.GzipUtils;
import cn.myperf4j.base.util.lang.BytesUtils;

import java.io.IOException;

import static cn.myperf4j.base.http.HttpStatusClass.INFORMATIONAL;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static java.lang.Math.max;

/**
 * Created by LinShunkang on 2026/12/27
 */
public abstract class AbstractInfluxDbClient implements InfluxDbClient {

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
            Logger.error(clientName + ".writeMetricsSync() catch Exception!", t);
        }
        return false;
    }

    private boolean compressAndWrite(Bytes content) {
        final boolean needCompress = content.length() >= MIN_COMPRESS_BYTES;
        final Bytes payload = needCompress ? GzipUtils.compress(content) : content;
        return doWrite(payload, needCompress);
    }

    protected abstract boolean doWrite(Bytes payload, boolean compressed);

    @Override
    public final boolean writeMetricsAsync(Bytes content) {
        if (BytesUtils.isEmpty(content)) {
            return false;
        }

        try {
            return accumulator.append(content);
        } catch (Throwable t) {
            Logger.error(clientName + ".writeMetricsAsync(): t=" + t.getMessage(), t);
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

    protected final boolean writeRequest(HttpRequest request) {
        try {
            final HttpResponse response = httpClient.execute(request);
            final HttpRespStatus status = response.getStatus();
            if (status.statusClass() == SUCCESS) {
                if (Logger.isDebugEnable()) {
                    final int contentLen = request.getBody().length();
                    final String statusDesc = status.simpleString();
                    Logger.debug(clientName + ".writeRequest(): contentLen=" + contentLen + ", status=" + statusDesc);
                }
                return true;
            }

            if (status.statusClass() != INFORMATIONAL) {
                Logger.warn(clientName + ".writeRequest(): respStatus=" + status.simpleString());
            }
        } catch (IOException e) {
            Logger.warn(clientName + ".writeRequest() catch IOException!", e);
        } catch (Throwable t) {
            Logger.error(clientName + ".writeRequest() catch Exception!", t);
        }
        return false;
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
