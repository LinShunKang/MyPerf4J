package cn.myperf4j.base.log;

import static cn.myperf4j.base.log.LogLevel.DEBUG;
import static cn.myperf4j.base.log.LogLevel.ERROR;
import static cn.myperf4j.base.log.LogLevel.INFO;
import static cn.myperf4j.base.log.LogLevel.WARN;
import static cn.myperf4j.base.log.LogMessageFormatter.ARG_ARRAY;
import static cn.myperf4j.base.log.LogMessageFormatter.ARG_NONE;
import static cn.myperf4j.base.log.LogMessageFormatter.ARG_ONE;
import static cn.myperf4j.base.log.LogMessageFormatter.ARG_TWO;

/**
 * Created by LinShunkang on 2018/3/20
 */
public final class Logger {

    public static final String DEBUG_LOG_FILE = DEBUG.fileName();

    public static final String INFO_LOG_FILE = INFO.fileName();

    public static final String WARN_LOG_FILE = WARN.fileName();

    public static final String ERROR_LOG_FILE = ERROR.fileName();

    private final String name;

    private final LoggerContext context;

    Logger(String name, LoggerContext context) {
        this.name = name;
        this.context = context;
    }

    public String name() {
        return name;
    }

    public boolean isDebugEnabled() {
        return context.isDebugEnabled();
    }

    public void debug(String msg) {
        if (context.isDebugEnabled()) {
            context.debugAppender().appendFormatted(DEBUG, name, msg, ARG_NONE, null, null, null, null);
        }
    }

    public void debug(String format, Object arg) {
        if (context.isDebugEnabled()) {
            context.debugAppender().appendFormatted(DEBUG, name, format, ARG_ONE, arg, null, null, null);
        }
    }

    public void debug(String format, Object firstArg, Object secondArg) {
        if (context.isDebugEnabled()) {
            context.debugAppender().appendFormatted(DEBUG, name, format, ARG_TWO, firstArg, secondArg, null, null);
        }
    }

    public void debug(String format, Object... args) {
        if (context.isDebugEnabled()) {
            context.debugAppender().appendFormatted(DEBUG, name, format, ARG_ARRAY, null, null, args, null);
        }
    }

    public void debug(String msg, Throwable t) {
        if (context.isDebugEnabled()) {
            context.debugAppender().appendFormatted(DEBUG, name, msg, ARG_NONE, null, null, null, t);
        }
    }

    public void info(String msg) {
        context.infoAppender().appendFormatted(INFO, name, msg, ARG_NONE, null, null, null, null);
    }

    public void info(String format, Object arg) {
        context.infoAppender().appendFormatted(INFO, name, format, ARG_ONE, arg, null, null, null);
    }

    public void info(String format, Object firstArg, Object secondArg) {
        context.infoAppender().appendFormatted(INFO, name, format, ARG_TWO, firstArg, secondArg, null, null);
    }

    public void info(String format, Object... args) {
        context.infoAppender().appendFormatted(INFO, name, format, ARG_ARRAY, null, null, args, null);
    }

    public void info(String msg, Throwable t) {
        context.infoAppender().appendFormatted(INFO, name, msg, ARG_NONE, null, null, null, t);
    }

    public void warn(String msg) {
        context.warnAppender().appendFormatted(WARN, name, msg, ARG_NONE, null, null, null, null);
    }

    public void warn(String format, Object arg) {
        context.warnAppender().appendFormatted(WARN, name, format, ARG_ONE, arg, null, null, null);
    }

    public void warn(String format, Object firstArg, Object secondArg) {
        context.warnAppender().appendFormatted(WARN, name, format, ARG_TWO, firstArg, secondArg, null, null);
    }

    public void warn(String format, Object... args) {
        context.warnAppender().appendFormatted(WARN, name, format, ARG_ARRAY, null, null, args, null);
    }

    public void warn(String msg, Throwable t) {
        context.warnAppender().appendFormatted(WARN, name, msg, ARG_NONE, null, null, null, t);
    }

    public void error(String msg) {
        context.errorAppender().appendFormatted(ERROR, name, msg, ARG_NONE, null, null, null, null);
    }

    public void error(String format, Object arg) {
        context.errorAppender().appendFormatted(ERROR, name, format, ARG_ONE, arg, null, null, null);
    }

    public void error(String format, Object firstArg, Object secondArg) {
        context.errorAppender().appendFormatted(ERROR, name, format, ARG_TWO, firstArg, secondArg, null, null);
    }

    public void error(String format, Object... args) {
        context.errorAppender().appendFormatted(ERROR, name, format, ARG_ARRAY, null, null, args, null);
    }

    public void error(String msg, Throwable t) {
        context.errorAppender().appendFormatted(ERROR, name, msg, ARG_NONE, null, null, null, t);
    }
}
