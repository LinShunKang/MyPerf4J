package cn.myperf4j.base.log.appender;

import cn.myperf4j.base.log.LogLevel;

/**
 * Created by LinShunkang on 2026/12/30
 */
public interface LogAppender {

    void append(String msg);

    void appendAndFlush(String msg);

    void appendFormatted(LogLevel level,
                         String loggerName,
                         String msg,
                         byte argCount,
                         Object firstArg,
                         Object secondArg,
                         Object[] args,
                         Throwable thrown);

    void flush();

    void preClose();

    void close();
}
