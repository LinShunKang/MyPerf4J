package cn.myperf4j.base.log;

import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.file.AutoRollingFileWriter;
import cn.myperf4j.base.io.CharsBuilder;
import cn.myperf4j.base.util.concurrent.MpscRingBuffer;
import cn.myperf4j.base.util.concurrent.MpscRingBuffer.EventHandler;
import cn.myperf4j.base.util.concurrent.PaddedAtomicLong;

import java.io.PrintWriter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static cn.myperf4j.base.log.LogMessageFormatter.ARG_NONE;
import static cn.myperf4j.base.log.LogMessageFormatter.appendHeader;
import static cn.myperf4j.base.log.LogMessageFormatter.format;
import static cn.myperf4j.base.util.SysProperties.LINE_SEPARATOR;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;

/**
 * Created by LinShunkang on 2026/12/30
 * <p>
 * 参考 Log4j2 {@code AsyncLogger + RingBufferLogEventHandler} 实现的零依赖异步非阻塞日志分发器：
 * 基于 {@link MpscRingBuffer} 承接多线程非阻塞写入（队列满时直接丢弃），单后台 I/O 线程完成占位符替换格式化并按 {@code endOfBatch} 批量刷盘。
 */
public final class AsyncLogDispatcher {

    private static final int DEFAULT_CAPACITY = 4096;

    private static final byte TYPE_RAW = 1;

    private static final byte TYPE_RAW_FLUSH = 2;

    private static final byte TYPE_FLUSH = 3;

    private static final byte TYPE_FORMATTED = 4;

    public static final AsyncLogDispatcher INSTANCE = new AsyncLogDispatcher(DEFAULT_CAPACITY, "MyPerf4J-AsyncLogger");

    private final MpscRingBuffer<LogEvent> ringBuffer;

    private final AtomicBoolean parked = new AtomicBoolean();

    private final PaddedAtomicLong droppedCount = new PaddedAtomicLong();

    private final AtomicInteger drainWaiters = new AtomicInteger();

    private final Object drainMonitor = new Object();

    private final Thread workerThread;

    private volatile boolean stopped;

    @VisibleForTesting
    AsyncLogDispatcher(int capacity, String threadName) {
        this.ringBuffer = new MpscRingBuffer<>(capacity, LogEvent::new);
        this.workerThread = new Thread(new ConsumeTask(), threadName);
        this.workerThread.setDaemon(true);
        this.workerThread.start();
    }

    public boolean publishRaw(AutoRollingFileWriter writer, String msg, boolean flush) {
        if (writer == null || msg == null) {
            return false;
        }

        final byte type = flush ? TYPE_RAW_FLUSH : TYPE_RAW;
        return tryPub(writer, type, null, null, 0L, null, msg, ARG_NONE, null, null, null, null);
    }

    public boolean publishFlush(AutoRollingFileWriter writer) {
        if (writer == null) {
            return false;
        }
        return tryPub(writer, TYPE_FLUSH, null, null, 0L, null, null, ARG_NONE, null, null, null, null);
    }

    public boolean publishFormatted(AutoRollingFileWriter writer,
                                    LogLevel logLevel,
                                    String loggerName,
                                    String msg,
                                    byte argCnt,
                                    Object firstArg,
                                    Object secondArg,
                                    Object[] args,
                                    Throwable t) {
        if (writer == null) {
            return false;
        }

        final String level = logLevel.paddedLabel();
        final long ts = System.currentTimeMillis();
        final String thread = Thread.currentThread().getName();
        return tryPub(writer, TYPE_FORMATTED, level, loggerName, ts, thread, msg, argCnt, firstArg, secondArg, args, t);
    }

    private boolean tryPub(AutoRollingFileWriter writer,
                           byte type,
                           String level,
                           String loggerName,
                           long timestampMillis,
                           String threadName,
                           String msg,
                           byte argCount,
                           Object firstArg,
                           Object secondArg,
                           Object[] args,
                           Throwable thrown) {
        if (stopped) {
            return false;
        }

        final long seq = ringBuffer.tryClaim();
        if (seq < 0L) {
            droppedCount.incrementAndGet();
            unparkWorker();
            return false;
        }

        try {
            final LogEvent slot = ringBuffer.get(seq);
            slot.writer = writer;
            slot.type = type;
            slot.level = level;
            slot.loggerName = loggerName;
            slot.timestampMillis = timestampMillis;
            slot.threadName = threadName;
            slot.msg = msg;
            slot.argCount = argCount;
            slot.firstArg = firstArg;
            slot.secondArg = secondArg;
            slot.args = args;
            slot.thrown = thrown;
        } finally {
            ringBuffer.publish(seq);
        }

        unparkWorker();
        return true;
    }

    private void unparkWorker() {
        if (parked.get() && parked.compareAndSet(true, false)) {
            LockSupport.unpark(workerThread);
        }
    }

    public boolean awaitDrain(long timeoutMillis) {
        final long targetSeq = ringBuffer.producerSeq();
        if (ringBuffer.consumerSeq() >= targetSeq) {
            return true;
        }

        if (Thread.currentThread() == workerThread) {
            return false;
        }

        final long deadline = System.nanoTime() + MILLISECONDS.toNanos(max(0L, timeoutMillis));
        drainWaiters.incrementAndGet();
        try {
            unparkWorker();
            while (ringBuffer.consumerSeq() < targetSeq) {
                final long remain = deadline - System.nanoTime();
                if (remain <= 0L) {
                    return false;
                }

                synchronized (drainMonitor) {
                    if (ringBuffer.consumerSeq() >= targetSeq) {
                        return true;
                    }

                    final long stepNanos = min(remain, MILLISECONDS.toNanos(5L));
                    drainMonitor.wait(max(1L, NANOSECONDS.toMillis(stepNanos)));
                }
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ringBuffer.consumerSeq() >= targetSeq;
        } finally {
            drainWaiters.decrementAndGet();
        }
    }

    @VisibleForTesting
    void close(long timeoutMillis) {
        awaitDrain(timeoutMillis);
        stopped = true;
        LockSupport.unpark(workerThread);
        if (Thread.currentThread() != workerThread) {
            try {
                workerThread.join(max(50L, timeoutMillis));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @VisibleForTesting
    long droppedCount() {
        return droppedCount.get();
    }

    private void signalDrainWaitersIfNeeded() {
        if (drainWaiters.get() > 0) {
            synchronized (drainMonitor) {
                drainMonitor.notifyAll();
            }
        }
    }

    private final class ConsumeTask implements Runnable, EventHandler<LogEvent> {

        private static final int MAX_BATCH_SIZE = 256;

        private static final int INIT_CB_CAPACITY = 1024;

        private static final int MAX_RETAINED_CB_CAPACITY = 64 * 1024;

        private final long PARK_TIMEOUT_NANOS = MILLISECONDS.toNanos(50L);

        private final Deque<AutoRollingFileWriter> dirtyWriters = new ArrayDeque<>(16);

        private CharsBuilder formatBuf = new CharsBuilder(INIT_CB_CAPACITY);

        private PrintWriter stackTraceWriter = new PrintWriter(formatBuf.asWriter());

        @Override
        public void run() {
            while (!stopped || ringBuffer.hasAvailable()) {
                if (ringBuffer.drain(this, MAX_BATCH_SIZE) > 0) {
                    signalDrainWaitersIfNeeded();
                    continue;
                }

                if (ringBuffer.hasInFlightClaim()) {
                    Thread.yield();
                    continue;
                }

                if (stopped) {
                    break;
                }

                parked.set(true);
                if (ringBuffer.isEmpty() && !stopped) {
                    LockSupport.parkNanos(PARK_TIMEOUT_NANOS);
                }
                parked.set(false);
            }

            flushDirtyWriters();
            signalDrainWaitersIfNeeded();
        }

        private void flushDirtyWriters() {
            AutoRollingFileWriter writer;
            while ((writer = dirtyWriters.pollFirst()) != null) {
                writer.flushIfDirty();
            }
        }

        @Override
        public void onEvent(LogEvent slot, long sequence, boolean endOfBatch) {
            try {
                processEvent(slot);
            } finally {
                slot.clear();
                if (endOfBatch) {
                    flushDirtyWriters();
                }
            }
        }

        private void processEvent(LogEvent slot) {
            final AutoRollingFileWriter writer = slot.writer;
            if (writer == null) {
                return;
            }

            switch (slot.type) {
                case TYPE_RAW:
                    writeRawLine(writer, slot.msg, false);
                    break;
                case TYPE_RAW_FLUSH:
                    writeRawLine(writer, slot.msg, true);
                    break;
                case TYPE_FLUSH:
                    writer.flushIfDirty();
                    break;
                case TYPE_FORMATTED:
                    writeFormattedEvent(writer, slot);
                    break;
                default:
                    break;
            }
        }

        private void writeRawLine(AutoRollingFileWriter writer, String msg, boolean immediateFlush) {
            if (immediateFlush) {
                writer.writeLine(msg);
                writer.flush();
                return;
            }

            final boolean wasDirty = writer.isDirty();
            if (writer.writeLine(msg) && !wasDirty) {
                dirtyWriters.addLast(writer);
            }
        }

        private void writeFormattedEvent(AutoRollingFileWriter writer, LogEvent le) {
            formatBuf.setLength(0);
            appendHeader(formatBuf, le.timestampMillis, le.level, le.loggerName, le.threadName);

            final Throwable t = format(formatBuf, le.msg, le.argCount, le.firstArg, le.secondArg, le.args, le.thrown);
            formatBuf.append(LINE_SEPARATOR);
            if (t != null) {
                t.printStackTrace(stackTraceWriter);
                stackTraceWriter.flush();
            }

            final boolean wasDirty = writer.isDirty();
            if (writer.write(formatBuf) && !wasDirty) {
                dirtyWriters.addLast(writer);
            }

            if (formatBuf.capacity() > MAX_RETAINED_CB_CAPACITY) {
                formatBuf = new CharsBuilder(INIT_CB_CAPACITY);
                stackTraceWriter = new PrintWriter(formatBuf.asWriter());
            }
        }
    }

    private static final class LogEvent {

        AutoRollingFileWriter writer;

        byte type;

        String level;

        String loggerName;

        long timestampMillis;

        String threadName;

        String msg;

        byte argCount;

        Object firstArg;

        Object secondArg;

        Object[] args;

        Throwable thrown;

        void clear() {
            this.writer = null;
            this.level = null;
            this.loggerName = null;
            this.threadName = null;
            this.msg = null;
            this.argCount = ARG_NONE;
            this.firstArg = null;
            this.secondArg = null;
            this.args = null;
            this.thrown = null;
        }
    }
}
