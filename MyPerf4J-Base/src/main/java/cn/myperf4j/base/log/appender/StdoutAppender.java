package cn.myperf4j.base.log.appender;

import cn.myperf4j.base.log.LogLevel;
import cn.myperf4j.base.log.LogMessageFormatter;

import java.io.PrintStream;

import static cn.myperf4j.base.log.LogLevel.ERROR;

/**
 * Created by LinShunkang on 2018/10/29
 */
public final class StdoutAppender implements LogAppender {

    public static final StdoutAppender STDOUT_APPENDER = new StdoutAppender();

    private StdoutAppender() {
        //empty
    }

    @Override
    public void append(String msg) {
        System.out.println(msg);
    }

    @Override
    public void appendAndFlush(String msg) {
        append(msg);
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
        final PrintStream stream = level == ERROR ? System.err : System.out;
        LogMessageFormatter.formatAndPrint(stream, level, loggerName, msg, argCount, firstArg, secondArg, args, thrown);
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
