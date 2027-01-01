package cn.myperf4j.base.log.appender;

import cn.myperf4j.base.log.LogLevel;

/**
 * Created by LinShunkang on 2018/8/25
 */
public final class NullAppender implements LogAppender {

    public static final NullAppender NULL_APPENDER = new NullAppender();

    private NullAppender() {
        //empty
    }

    @Override
    public void append(String msg) {
        //discard
    }

    @Override
    public void appendAndFlush(String msg) {
        //discard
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
        //discard
    }

    @Override
    public void flush() {
        //empty
    }

    @Override
    public void preClose() {
        //empty
    }

    @Override
    public void close() {
        //empty
    }
}
