package cn.myperf4j.base.log;

import static cn.myperf4j.base.log.LogLevel.ERROR;
import static cn.myperf4j.base.log.LogMessageFormatter.ARG_NONE;

/**
 * Created by LinShunkang on 2026/12/31
 * <p>
 * 框架底层 I/O 组件（如 {@code AutoRollingFileWriter}、{@code LoggerContext}）自身发生异常时的标准错误兜底输出，
 * 避免底层组件反向依赖顶层 {@link Logger} 或引发死循环递归写盘。
 */
public final class StatusLogger {

    private StatusLogger() {
        //empty
    }

    public static void error(String loggerName, String msg) {
        error(loggerName, msg, null);
    }

    public static void error(String loggerName, String msg, Throwable t) {
        LogMessageFormatter.formatAndPrint(System.err, ERROR, loggerName, msg, ARG_NONE, null, null, null, t);
    }
}
