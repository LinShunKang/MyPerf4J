package cn.myperf4j.base.log;

import cn.myperf4j.base.log.appender.LogAppenderFactory;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static cn.myperf4j.base.constant.PropertyValues.Metrics.DEFAULT_LOG_RESERVE_COUNT;

/**
 * Created by LinShunkang on 2018/8/25
 */
public final class LoggerFactory {

    private static final LoggerContext CONTEXT = new LoggerContext();

    private static final ConcurrentMap<Class<?>, Logger> CLASS_LOGGER_MAP = new ConcurrentHashMap<>(64);

    private LoggerFactory() {
        //empty
    }

    public static Logger getLogger(Class<?> clazz) {
        Objects.requireNonNull(clazz, "clazz is null");
        final Logger cached = CLASS_LOGGER_MAP.get(clazz);
        if (cached != null) {
            return cached;
        }
        return CLASS_LOGGER_MAP.computeIfAbsent(clazz, c -> new Logger(resolveLoggerName(c), CONTEXT));
    }

    private static String resolveLoggerName(Class<?> clazz) {
        final String simpleName = clazz.getSimpleName();
        if (!simpleName.isEmpty()) {
            return simpleName;
        }

        final String fullName = clazz.getName();
        final int dotIdx = fullName.lastIndexOf('.');
        return dotIdx >= 0 ? fullName.substring(dotIdx + 1) : fullName;
    }

    public static void init(String logDir) {
        init(logDir, DEFAULT_LOG_RESERVE_COUNT);
    }

    public static void init(String logDir, int reserveFileCount) {
        CONTEXT.init(logDir, reserveFileCount);
    }

    public static void setDebugEnable(boolean debugEnable) {
        CONTEXT.setDebugEnable(debugEnable);
    }

    public static boolean isDebugEnable() {
        return CONTEXT.isDebugEnabled();
    }

    public static void resetToConsole() {
        CONTEXT.resetToConsole();
    }

    public static void closeFrameworkLogger() {
        CONTEXT.closeFrameworkAppenders();
    }

    public static void closeAll() {
        CONTEXT.resetToConsole();
        LogAppenderFactory.closeAll();
    }
}
