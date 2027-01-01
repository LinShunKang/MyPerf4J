package cn.myperf4j.base.log.appender;

import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.log.AsyncLogDispatcher;
import cn.myperf4j.base.util.StrUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static cn.myperf4j.base.constant.PropertyValues.Metrics.DEFAULT_LOG_RESERVE_COUNT;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.LOG_ROLLING_DAILY;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.NULL_FILE;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.STDOUT_FILE;
import static cn.myperf4j.base.log.appender.NullAppender.NULL_APPENDER;
import static cn.myperf4j.base.log.appender.RollingFileAppender.CLOSE_DRAIN_TIMEOUT_MS;
import static cn.myperf4j.base.log.appender.StdoutAppender.STDOUT_APPENDER;

/**
 * Created by LinShunkang on 2026/12/30
 */
public final class LogAppenderFactory {

    private static final Map<String, RollingFileAppender> FILE_APPENDER_MAP = new HashMap<>();

    private LogAppenderFactory() {
        //empty
    }

    public static LogAppender getAppender(String filePath) {
        final MetricsConfig config = ProfilingConfig.metricsConfig();
        final String rollingUnit = config != null && StrUtils.isNotBlank(config.logRollingTimeUnit())
                ? config.logRollingTimeUnit()
                : LOG_ROLLING_DAILY;
        final int reserveCount = config != null ? config.logReserveCount() : DEFAULT_LOG_RESERVE_COUNT;
        return getAppender(filePath, rollingUnit, reserveCount);
    }

    private static synchronized LogAppender getAppender(String filePath, String rollingTimeUnit, int reserveFileCnt) {
        if (StrUtils.isBlank(filePath)) {
            return STDOUT_APPENDER;
        }

        final String normalized = filePath.trim();
        if (normalized.equalsIgnoreCase(NULL_FILE)) {
            return NULL_APPENDER;
        } else if (normalized.equalsIgnoreCase(STDOUT_FILE)) {
            return STDOUT_APPENDER;
        }
        return getRollingFileAppender(normalized, rollingTimeUnit, reserveFileCnt);
    }

    public static synchronized RollingFileAppender getRollingFileAppender(String filePath,
                                                                          String rollingTimeUnit,
                                                                          int reserveFileCnt) {
        final String normalized = filePath.trim();
        final RollingFileAppender existed = FILE_APPENDER_MAP.get(normalized);
        if (existed != null && !existed.isClosed()) {
            return existed;
        }

        final RollingFileAppender newAppender = new RollingFileAppender(normalized, rollingTimeUnit, reserveFileCnt);
        if (newAppender.isOpen()) {
            FILE_APPENDER_MAP.put(normalized, newAppender);
        }
        return newAppender;
    }

    public static void closeAppender(String filePath) {
        if (StrUtils.isBlank(filePath)) {
            return;
        }

        final RollingFileAppender appender;
        synchronized (LogAppenderFactory.class) {
            appender = FILE_APPENDER_MAP.remove(filePath.trim());
        }

        if (appender != null) {
            appender.close();
        }
    }

    public static void closeAll() {
        final List<RollingFileAppender> appenders = copyAndClearAppenders();
        for (RollingFileAppender appender : appenders) {
            appender.preClose();
        }

        AsyncLogDispatcher.INSTANCE.awaitDrain(CLOSE_DRAIN_TIMEOUT_MS);
        for (RollingFileAppender appender : appenders) {
            appender.closeWriterNow();
        }
    }

    private static synchronized List<RollingFileAppender> copyAndClearAppenders() {
        final ArrayList<RollingFileAppender> result = new ArrayList<>(FILE_APPENDER_MAP.values());
        FILE_APPENDER_MAP.clear();
        return result;
    }
}
