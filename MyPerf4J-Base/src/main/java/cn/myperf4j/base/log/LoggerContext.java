package cn.myperf4j.base.log;

import cn.myperf4j.base.log.appender.LogAppender;
import cn.myperf4j.base.log.appender.RollingFileAppender;
import cn.myperf4j.base.util.StrUtils;

import java.io.File;

import static cn.myperf4j.base.constant.PropertyValues.Metrics.LOG_ROLLING_DAILY;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.NULL_FILE;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.STDOUT_FILE;
import static cn.myperf4j.base.log.LogLevel.DEBUG;
import static cn.myperf4j.base.log.LogLevel.ERROR;
import static cn.myperf4j.base.log.LogLevel.INFO;
import static cn.myperf4j.base.log.LogLevel.WARN;
import static cn.myperf4j.base.log.appender.LogAppenderFactory.closeAppender;
import static cn.myperf4j.base.log.appender.LogAppenderFactory.getRollingFileAppender;
import static cn.myperf4j.base.log.appender.NullAppender.NULL_APPENDER;
import static cn.myperf4j.base.log.appender.StdoutAppender.STDOUT_APPENDER;
import static cn.myperf4j.base.util.StrUtils.trimToEmpty;
import static cn.myperf4j.base.util.collections.ArrayUtils.contains;
import static java.lang.String.format;

/**
 * Created by LinShunkang on 2026/12/31
 * <p>
 * 负责维护框架日志级别开关与各级别 {@link LogAppender} 路由快照。
 */
final class LoggerContext {

    private static final LogLevel[] LEVELS = LogLevel.values();

    private static final String[] EMPTY_PATHS = new String[0];

    private static final AppenderRouting CONSOLE_ROUTING = new AppenderRouting(STDOUT_APPENDER, EMPTY_PATHS);

    private static final AppenderRouting NULL_ROUTING = new AppenderRouting(NULL_APPENDER, EMPTY_PATHS);

    private volatile boolean debugEnable;

    private volatile AppenderRouting routing = CONSOLE_ROUTING;

    synchronized void init(String logDir, int reserveFiles) {
        if (StrUtils.isEmpty(logDir = trimToEmpty(logDir)) || STDOUT_FILE.equalsIgnoreCase(logDir)) {
            switchRouting(CONSOLE_ROUTING);
            return;
        }

        if (NULL_FILE.equalsIgnoreCase(logDir)) {
            switchRouting(NULL_ROUTING);
            return;
        }

        final String[] paths = generatePaths(logDir);
        final RollingFileAppender[] appenders = new RollingFileAppender[LEVELS.length];
        for (int i = 0; i < LEVELS.length; i++) {
            final RollingFileAppender appender = getRollingFileAppender(paths[i], LOG_ROLLING_DAILY, reserveFiles);
            if (appender.isOpen()) {
                appenders[i] = appender;
                continue;
            }

            closeAppenders(paths, i);
            switchRouting(CONSOLE_ROUTING);
            StatusLogger.error("LoggerContext", format("failed to open log files at %s, fallback to STDOUT.", logDir));
            return;
        }

        switchRouting(
                new AppenderRouting(
                        appenders[DEBUG.ordinal()],
                        appenders[INFO.ordinal()],
                        appenders[WARN.ordinal()],
                        appenders[ERROR.ordinal()],
                        paths)
        );
    }

    private void switchRouting(AppenderRouting nextRouting) {
        final String[] oldPaths = routing.filePaths;
        routing = nextRouting;
        for (String oldPath : oldPaths) {
            if (!contains(nextRouting.filePaths, oldPath)) {
                closeAppender(oldPath);
            }
        }
    }

    private String[] generatePaths(String logDir) {
        final String[] paths = new String[LEVELS.length];
        for (int i = 0; i < LEVELS.length; i++) {
            paths[i] = new File(logDir, LEVELS[i].fileName()).getPath();
        }
        return paths;
    }

    private void closeAppenders(String[] paths, int toIdx) {
        for (int i = 0; i < toIdx; i++) {
            closeAppender(paths[i]);
        }
    }

    boolean isDebugEnabled() {
        return debugEnable;
    }

    void setDebugEnable(boolean enable) {
        this.debugEnable = enable;
    }

    LogAppender debugAppender() {
        return routing.debugAppender;
    }

    LogAppender infoAppender() {
        return routing.infoAppender;
    }

    LogAppender warnAppender() {
        return routing.warnAppender;
    }

    LogAppender errorAppender() {
        return routing.errorAppender;
    }

    void resetToConsole() {
        routing = CONSOLE_ROUTING;
    }

    synchronized void closeFrameworkAppenders() {
        switchRouting(CONSOLE_ROUTING);
    }

    private static final class AppenderRouting {

        private final LogAppender debugAppender;

        private final LogAppender infoAppender;

        private final LogAppender warnAppender;

        private final LogAppender errorAppender;

        private final String[] filePaths;

        AppenderRouting(LogAppender uniqueAppender, String[] filePaths) {
            this.debugAppender = uniqueAppender;
            this.infoAppender = uniqueAppender;
            this.warnAppender = uniqueAppender;
            this.errorAppender = uniqueAppender;
            this.filePaths = filePaths;
        }

        AppenderRouting(LogAppender debugAppender,
                        LogAppender infoAppender,
                        LogAppender warnAppender,
                        LogAppender errorAppender,
                        String[] filePaths) {
            this.debugAppender = debugAppender;
            this.infoAppender = infoAppender;
            this.warnAppender = warnAppender;
            this.errorAppender = errorAppender;
            this.filePaths = filePaths;
        }
    }
}
