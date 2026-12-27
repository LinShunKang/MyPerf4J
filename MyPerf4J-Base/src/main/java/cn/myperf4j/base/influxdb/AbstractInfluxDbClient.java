package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.http.HttpRequest;
import cn.myperf4j.base.http.HttpRequest.Builder;
import cn.myperf4j.base.http.HttpRespStatus;
import cn.myperf4j.base.http.HttpResponse;
import cn.myperf4j.base.http.client.HttpClient;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.Logger;
import cn.myperf4j.base.util.concurrent.ExecutorManager;
import cn.myperf4j.base.util.io.GzipUtils;

import java.io.IOException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy;

import static cn.myperf4j.base.http.HttpStatusClass.INFORMATIONAL;
import static cn.myperf4j.base.http.HttpStatusClass.SUCCESS;
import static cn.myperf4j.base.util.concurrent.ThreadUtils.newThreadFactory;
import static java.util.concurrent.TimeUnit.MINUTES;

/**
 * Created by LinShunkang on 2026/12/27
 */
public abstract class AbstractInfluxDbClient implements InfluxDbClient {

    protected static final int MIN_COMPRESS_BYTES = 1024;

    protected final HttpClient httpClient;

    protected AbstractInfluxDbClient(int connectTimeout, int readTimeout) {
        this.httpClient = new HttpClient.Builder()
                .connectTimeout(connectTimeout)
                .readTimeout(readTimeout)
                .build();
    }

    protected static boolean shouldCompress(Bytes content) {
        return content.length() >= MIN_COMPRESS_BYTES;
    }

    /**
     * 在调用线程内完成压缩或按需深拷贝解耦，确保异步入队前已脱离上游 ThreadLocal<BytesBuilder> 作用域。
     */
    protected static Bytes preparePayload(Bytes content, boolean compress, boolean copy) {
        if (compress) {
            return GzipUtils.compress(content);
        }
        return copy ? Bytes.copy(content) : content;
    }

    protected static Builder applyPayload(Builder reqBuilder, Bytes payload, boolean compressed) {
        return reqBuilder
                .header("Content-Encoding", compressed ? "gzip" : "identity")
                .post(payload);
    }

    protected static void submitAsync(Runnable task) {
        AsyncExecutorHolder.ASYNC_EXECUTOR.execute(task);
    }

    protected final boolean executeWriteRequest(HttpRequest request, String clientName) {
        try {
            final HttpResponse response = httpClient.execute(request);
            final HttpRespStatus status = response.getStatus();
            if (status.statusClass() == SUCCESS) {
                if (Logger.isDebugEnable()) {
                    Logger.debug(clientName + ".writeMetrics0(): respStatus=" + status.simpleString());
                }
                return true;
            }

            if (status.statusClass() != INFORMATIONAL) {
                Logger.warn(clientName + ".writeMetrics0(): respStatus=" + status.simpleString());
            }
        } catch (IOException e) {
            Logger.warn(clientName + ".writeMetrics0() catch IOException!", e);
        } catch (Throwable t) {
            Logger.error(clientName + ".writeMetrics0() catch Exception!", t);
        }
        return false;
    }

    private static final class AsyncExecutorHolder {

        static final ThreadPoolExecutor ASYNC_EXECUTOR = createAsyncExecutor();

        private static ThreadPoolExecutor createAsyncExecutor() {
            final ThreadPoolExecutor executor = new ThreadPoolExecutor(
                    1,
                    2,
                    3,
                    MINUTES,
                    new LinkedBlockingQueue<>(1024),
                    newThreadFactory("MyPerf4J-InfluxDbClient_"),
                    new DiscardOldestPolicy());
            ExecutorManager.addExecutorService(executor);
            return executor;
        }
    }
}
