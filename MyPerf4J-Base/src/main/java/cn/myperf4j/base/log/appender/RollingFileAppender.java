package cn.myperf4j.base.log.appender;

import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.file.AutoRollingFileWriter;
import cn.myperf4j.base.file.DailyRollingFileWriter;
import cn.myperf4j.base.file.HourlyRollingFileWriter;
import cn.myperf4j.base.file.MinutelyRollingFileWriter;
import cn.myperf4j.base.log.AsyncLogDispatcher;
import cn.myperf4j.base.log.LogLevel;

import java.util.concurrent.atomic.AtomicBoolean;

import static cn.myperf4j.base.constant.PropertyValues.Metrics.LOG_ROLLING_HOURLY;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.LOG_ROLLING_MINUTELY;

/**
 * Created by LinShunkang on 2026/12/30
 */
public final class RollingFileAppender implements LogAppender {

    public static final long CLOSE_DRAIN_TIMEOUT_MS = 3000L;

    private final AutoRollingFileWriter writer;

    private final AsyncLogDispatcher dispatcher;

    private final AtomicBoolean writerClosed = new AtomicBoolean();

    private volatile boolean closed;

    RollingFileAppender(String logFile, String rollingTimeUnit, int reserveFileCount) {
        this(createWriter(logFile, rollingTimeUnit, reserveFileCount), AsyncLogDispatcher.INSTANCE);
    }

    private static AutoRollingFileWriter createWriter(String logFile, String rollingTimeUnit, int reserveFileCount) {
        final String unit = rollingTimeUnit == null ? "" : rollingTimeUnit.toUpperCase();
        switch (unit) {
            case LOG_ROLLING_HOURLY:
                return new HourlyRollingFileWriter(logFile, reserveFileCount);
            case LOG_ROLLING_MINUTELY:
                return new MinutelyRollingFileWriter(logFile, reserveFileCount);
            default:
                return new DailyRollingFileWriter(logFile, reserveFileCount);
        }
    }

    @VisibleForTesting
    public RollingFileAppender(AutoRollingFileWriter writer, AsyncLogDispatcher dispatcher) {
        this.writer = writer;
        this.dispatcher = dispatcher;
    }

    @Override
    public void append(String msg) {
        if (!closed && msg != null) {
            dispatcher.publishRaw(writer, msg, false);
        }
    }

    @Override
    public void appendAndFlush(String msg) {
        if (!closed && msg != null) {
            dispatcher.publishRaw(writer, msg, true);
        }
    }

    @Override
    public void appendFormatted(LogLevel level,
                                String loggerName,
                                String msg,
                                byte argCount,
                                Object firstArg,
                                Object secondArg,
                                Object[] args,
                                Throwable thrown) {
        if (!closed) {
            dispatcher.publishFormatted(writer, level, loggerName, msg, argCount, firstArg, secondArg, args, thrown);
        }
    }

    @Override
    public void flush() {
        if (!closed) {
            dispatcher.publishFlush(writer);
        }
    }

    @Override
    public void preClose() {
        closed = true;
    }

    @Override
    public void close() {
        closed = true;
        if (writerClosed.compareAndSet(false, true)) {
            dispatcher.awaitDrain(CLOSE_DRAIN_TIMEOUT_MS);
            writer.close();
        }
    }

    void closeWriterNow() {
        closed = true;
        if (writerClosed.compareAndSet(false, true)) {
            writer.close();
        }
    }

    public boolean isOpen() {
        return !closed && writer.isOpen();
    }

    public boolean isClosed() {
        return closed || writerClosed.get();
    }
}
