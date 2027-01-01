package cn.myperf4j.base.influxdb;

import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.lang.BytesUtils;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

import static cn.myperf4j.base.config.InfluxDbConfig.normalizeBatchSize;
import static cn.myperf4j.base.config.InfluxDbConfig.normalizeLingerMs;
import static cn.myperf4j.base.io.Bytes.unsafeWrap;
import static cn.myperf4j.base.util.NumUtils.clamp;
import static java.lang.Math.max;
import static java.util.Objects.requireNonNull;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Created by LinShunkang on 2026/12/30
 * <p>
 * 参考 Kafka {@code RecordAccumulator + Sender} 的单队列内存攒批发送器：
 * 所有待发数据统一存放在单个 {@code queue} 中，队尾未封包 {@code Batch} 承接新写入的 {@code '\n'} 拼接，
 * 队首 {@code Batch} 在写满封包（达到 {@code batchSize} / 主动 {@code flush}）或 {@code lingerMs} 到期后由 {@code SendTask} 异步刷出。
 */
final class MetricBatchAccumulator {

    private static final Logger LOGGER = LoggerFactory.getLogger(MetricBatchAccumulator.class);

    private static final int DEFAULT_MAX_BUFFERED_BYTES = 4 * 1024 * 1024;

    private static final int MAX_TOTAL_BUFFERED_BYTES = 16 * 1024 * 1024;

    private static final int MAX_POOLED_BUFFERS = 4;

    private static final long DEFAULT_FLUSH_TIMEOUT_MS = 30_000L;

    private static final long DROP_WARN_INTERVAL_NANOS = SECONDS.toNanos(10L);

    private static final AtomicInteger SENDER_ID = new AtomicInteger(0);

    private final int batchSize;

    private final int lingerMs;

    private final long lingerNanos;

    private final int maxBufferedBytes;

    private final String clientName;

    private final BatchSender sender;

    private final ReentrantLock lock = new ReentrantLock();

    private final Condition workCond = lock.newCondition();

    private final Condition flushCond = lock.newCondition();

    private final ArrayDeque<Batch> queue = new ArrayDeque<>(16);

    private final ArrayDeque<Batch> freePool = new ArrayDeque<>(MAX_POOLED_BUFFERS);

    private final Thread senderThread;

    private int bufferedBytes;

    private long writeSeq;

    private long sendingSeq;

    private boolean senderExited;

    private boolean closed;

    private long totalDroppedBatches;

    private long pendingWarnDrops;

    private long lastDropWarnNano;

    MetricBatchAccumulator(int batchSize, int lingerMs, String clientName, BatchSender sender) {
        this(batchSize, lingerMs, defaultMaxBufferedBytes(normalizeBatchSize(batchSize)), clientName, sender);
    }

    private static int defaultMaxBufferedBytes(int normalizedBatchSize) {
        return clamp((long) normalizedBatchSize * 8L, DEFAULT_MAX_BUFFERED_BYTES, MAX_TOTAL_BUFFERED_BYTES);
    }

    MetricBatchAccumulator(int batchSize, int lingerMs, int maxBufferedBytes, String clientName, BatchSender sender) {
        this.batchSize = normalizeBatchSize(batchSize);
        this.lingerMs = normalizeLingerMs(lingerMs);
        this.lingerNanos = MILLISECONDS.toNanos(this.lingerMs);
        this.maxBufferedBytes = max(maxBufferedBytes, max(1, this.batchSize));
        this.clientName = requireNonNull(clientName, "clientName is null");
        this.sender = requireNonNull(sender, "sender is null");
        this.senderThread = createSenderThread();
        this.senderThread.start();
    }

    private Thread createSenderThread() {
        final Thread t = new Thread(new SendTask(), "MyPerf4J-InfluxDbSender_" + SENDER_ID.getAndIncrement());
        t.setDaemon(true);
        return t;
    }

    boolean append(Bytes content) {
        if (BytesUtils.isEmpty(content)) {
            return false;
        }

        int off = 0, end = content.length();
        final byte[] src = content.bytes();
        while (off < end && isLineBreak(src[off])) {
            off++;
        }

        while (end > off && isLineBreak(src[end - 1])) {
            end--;
        }

        final int len = end - off;
        if (len <= 0) {
            return false;
        }

        lock.lock();
        try {
            return !closed && tryAppendLocked(src, off, len);
        } finally {
            lock.unlock();
        }
    }

    private static boolean isLineBreak(byte b) {
        return b == '\n' || b == '\r';
    }

    private boolean tryAppendLocked(byte[] src, int off, int len) {
        if (len > maxBufferedBytes) {
            recordDropLocked("single payload (" + len + "B) exceeds maxBufferedBytes (" + maxBufferedBytes + "B)");
            return false;
        }

        final Batch tail = queue.peekLast();
        if (tail != null && tail.hasRoomFor(len)) {
            final int delta = tail.neededBytes(len);
            evictOldestLocked(delta, 1);
            bufferedBytes += delta;
            if (tail.append(src, off, len)) {
                workCond.signal();
            }
            return true;
        }

        if (tail != null) {
            tail.seal(); //将尾部的 Batch 标记为已封包
        }
        evictOldestLocked(len, 0);

        final Batch next = acquireBatchLocked(len);
        next.init(++writeSeq, System.nanoTime());
        next.append(src, off, len);
        queue.addLast(next);
        bufferedBytes += len;
        workCond.signal();
        return true;
    }

    private void evictOldestLocked(int neededBytes, int minKeepBatches) {
        boolean evicted = false;
        while (bufferedBytes + neededBytes > maxBufferedBytes && queue.size() > minKeepBatches) {
            recycleBatchLocked(pollFirstLocked());
            recordDropLocked("buffer full (maxBufferedBytes=" + maxBufferedBytes + "B)");
            evicted = true;
        }

        if (evicted) {
            flushCond.signalAll();
        }
    }

    private Batch pollFirstLocked() {
        final Batch head = queue.pollFirst();
        if (head != null) {
            bufferedBytes -= head.size();
        }
        return head;
    }

    private void recycleBatchLocked(Batch batch) {
        if (!closed && batchSize > 0 && batch.capacity() == batchSize && freePool.size() < MAX_POOLED_BUFFERS) {
            batch.reset();
            freePool.addFirst(batch);
        }
    }

    private void recordDropLocked(String reason) {
        totalDroppedBatches++;
        pendingWarnDrops++;

        final long now = System.nanoTime();
        if (lastDropWarnNano == 0L || now - lastDropWarnNano >= DROP_WARN_INTERVAL_NANOS) {
            LOGGER.warn("{} dropped {} metric batch(es): {}", clientName, pendingWarnDrops, reason);
            pendingWarnDrops = 0L;
            lastDropWarnNano = now;
        }
    }

    private Batch acquireBatchLocked(int len) {
        if (batchSize > 0 && len <= batchSize) {
            final Batch pooled = freePool.pollFirst();
            return pooled != null ? pooled : new Batch(batchSize);
        }
        return new Batch(len);
    }

    void close(long timeoutMillis) {
        lock.lock();
        try {
            closed = true;
            freePool.clear();
            workCond.signalAll();
        } finally {
            lock.unlock();
        }

        if (Thread.currentThread() == senderThread) {
            return;
        }

        if (!flush(timeoutMillis)) {
            clearQueue();
            senderThread.interrupt();
        }

        try {
            senderThread.join(100L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void clearQueue() {
        lock.lock();
        try {
            clearQueueLocked();
            flushCond.signalAll();
        } finally {
            lock.unlock();
        }
    }

    private void clearQueueLocked() {
        queue.clear();
        freePool.clear();
        bufferedBytes = 0;
    }

    //只代表“队列已排空”，不代表“服务端已接收”
    void flush() {
        flush(DEFAULT_FLUSH_TIMEOUT_MS);
    }

    boolean flush(long timeoutMillis) {
        if (Thread.currentThread() == senderThread) {
            return false;
        }

        long remainNanos = MILLISECONDS.toNanos(max(0L, timeoutMillis));
        lock.lock();
        try {
            final Batch tail = queue.peekLast();
            if (tail != null) {
                tail.seal();
            }

            final long targetSeq = writeSeq;
            if (isFlushedLocked(targetSeq)) {
                return true;
            }

            workCond.signalAll();
            while (!isFlushedLocked(targetSeq) && !senderExited) {
                if (remainNanos <= 0L) {
                    return false;
                }
                remainNanos = flushCond.awaitNanos(remainNanos);
            }
            return isFlushedLocked(targetSeq);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            lock.unlock();
        }
    }

    private boolean isFlushedLocked(long targetSeq) {
        final Batch head = queue.peekFirst();
        return (head == null || head.seq() > targetSeq) && (sendingSeq == 0L || sendingSeq > targetSeq);
    }

    @VisibleForTesting
    int batchSize() {
        return batchSize;
    }

    @VisibleForTesting
    int lingerMs() {
        return lingerMs;
    }

    @VisibleForTesting
    int bufferedBytes() {
        lock.lock();
        try {
            return bufferedBytes;
        } finally {
            lock.unlock();
        }
    }

    @VisibleForTesting
    int freePoolSize() {
        lock.lock();
        try {
            return freePool.size();
        } finally {
            lock.unlock();
        }
    }

    @VisibleForTesting
    long droppedBatches() {
        lock.lock();
        try {
            return totalDroppedBatches;
        } finally {
            lock.unlock();
        }
    }

    @VisibleForTesting
    boolean isSenderAlive() {
        return senderThread.isAlive();
    }

    interface BatchSender {

        /**
         * 注意：入参 Bytes 仅在 send 调用栈内有效，禁止异步持有
         */
        void send(Bytes batch);
    }

    private final class SendTask implements Runnable {

        @Override
        public void run() {
            try {
                while (true) {
                    final Batch batch = pollReadyBatch();
                    if (batch != null) {
                        sendBatch(batch);
                        continue;
                    }
                    break;
                }
            } finally {
                onExit();
            }
        }

        private Batch pollReadyBatch() {
            lock.lock();
            try {
                while (true) {
                    if (Thread.interrupted() && closed) {
                        return null;
                    }

                    final Batch head = queue.peekFirst();
                    if (head == null) {
                        if (closed || !awaitWorkCondLocked(0L)) {
                            return null;
                        }
                        continue;
                    }

                    final long remainNanos = (head.isSealed() || closed) ? 0L : head.remainingLingerNanos(lingerNanos);
                    if (remainNanos <= 0L) {
                        pollFirstLocked();
                        sendingSeq = head.seq();
                        return head;
                    }

                    if (!awaitWorkCondLocked(remainNanos)) {
                        return null;
                    }
                }
            } finally {
                lock.unlock();
            }
        }

        private boolean awaitWorkCondLocked(long nanos) {
            try {
                if (nanos <= 0L) {
                    workCond.await();
                } else {
                    workCond.awaitNanos(nanos);
                }
                return true;
            } catch (InterruptedException e) {
                return !closed;
            }
        }

        private void sendBatch(Batch batch) {
            try {
                sender.send(batch.toBytes());
            } catch (Throwable t) {
                LOGGER.error("{}.senderLoop() catch Exception!", clientName, t);
            } finally {
                onBatchComplete(batch);
            }
        }

        private void onBatchComplete(Batch batch) {
            lock.lock();
            try {
                recycleBatchLocked(batch);
                sendingSeq = 0L;
                flushCond.signalAll();
            } finally {
                lock.unlock();
            }
        }

        private void onExit() {
            lock.lock();
            try {
                clearQueueLocked();
                sendingSeq = 0L;
                senderExited = true;
                flushCond.signalAll();
            } finally {
                lock.unlock();
            }
        }
    }

    private static final class Batch {

        private final byte[] buffer;

        private int writeIdx;

        private long createdNano;

        private long seq;

        private boolean sealed;

        Batch(int capacity) {
            this.buffer = new byte[capacity];
        }

        void init(long seq, long createdNano) {
            this.seq = seq;
            this.createdNano = createdNano;
        }

        int capacity() {
            return buffer.length;
        }

        int size() {
            return writeIdx;
        }

        long seq() {
            return seq;
        }

        boolean isSealed() {
            return sealed;
        }

        void seal() {
            this.sealed = true;
        }

        long remainingLingerNanos(long lingerNanos) {
            if (lingerNanos <= 0L) {
                return 0L;
            }

            final long elapsed = System.nanoTime() - createdNano;
            return elapsed >= lingerNanos ? 0L : lingerNanos - elapsed;
        }

        boolean hasRoomFor(int length) {
            return !sealed && writeIdx + neededBytes(length) <= buffer.length;
        }

        int neededBytes(int length) {
            return writeIdx == 0 ? length : length + 1;
        }

        /**
         * @return true：表示写入后没有剩余空间并封包；false：表示写入后还有剩余空间
         */
        boolean append(byte[] src, int offset, int length) {
            if (writeIdx > 0) {
                buffer[writeIdx++] = '\n';
            }

            System.arraycopy(src, offset, buffer, writeIdx, length);
            writeIdx += length;
            return sealed = writeIdx >= buffer.length;
        }

        void reset() {
            this.writeIdx = 0;
            this.sealed = false;
        }

        Bytes toBytes() {
            return unsafeWrap(buffer, writeIdx);
        }
    }
}
