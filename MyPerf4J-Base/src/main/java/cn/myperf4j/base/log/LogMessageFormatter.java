package cn.myperf4j.base.log;

import cn.myperf4j.base.io.CharsBuilder;

import java.io.PrintStream;
import java.util.Arrays;

import static cn.myperf4j.base.util.text.DateFormatUtils.formatMillisToBuf;
import static java.lang.System.currentTimeMillis;

/**
 * Created by LinShunkang on 2026/12/30
 * <p>
 * 支持 {@code '{}'} 占位符、{@code '\{}'} 转义、各类型数组格式化及末尾隐式 {@link Throwable} 提取的零中间字符串分配格式化器。
 */
public final class LogMessageFormatter {

    public static final byte ARG_NONE = 0;

    public static final byte ARG_ONE = 1;

    public static final byte ARG_TWO = 2;

    public static final byte ARG_ARRAY = -1;

    private static final String DELIM_STR = "{}";

    private static final char ESCAPE_CHAR = '\\';

    private LogMessageFormatter() {
        //empty
    }

    public static void appendHeader(CharsBuilder cb,
                                    long millis,
                                    String level,
                                    String loggerName,
                                    String threadName) {
        formatMillisToBuf(millis, cb)
                .append(' ')
                .append(level)
                .append(loggerName)
                .append(" [")
                .append(threadName)
                .append("] ");
    }

    public static void formatAndPrint(PrintStream stream,
                                      LogLevel level,
                                      String loggerName,
                                      String msg,
                                      byte argCount,
                                      Object firstArg,
                                      Object secondArg,
                                      Object[] args,
                                      Throwable thrown) {
        final CharsBuilder cb = new CharsBuilder(128);
        final String threadName = Thread.currentThread().getName();
        appendHeader(cb, currentTimeMillis(), level.paddedLabel(), loggerName, threadName);

        final Throwable effectiveThrown = format(cb, msg, argCount, firstArg, secondArg, args, thrown);
        if (effectiveThrown == null) {
            stream.println(cb);
            return;
        }

        synchronized (stream) {
            stream.println(cb);
            effectiveThrown.printStackTrace(stream);
        }
    }

    public static Throwable format(CharsBuilder out,
                                   String pattern,
                                   byte argCount,
                                   Object firstArg,
                                   Object secondArg,
                                   Object[] args,
                                   Throwable explicitThrown) {
        if (pattern == null) {
            out.append("null");
            return resolveTrailingThrowable(0, argCount, firstArg, secondArg, args, explicitThrown);
        }

        if (argCount == ARG_NONE) {
            out.append(pattern);
            return explicitThrown;
        }

        final int totalArgs = totalArgs(argCount, args);
        if (totalArgs == 0) {
            out.append(pattern);
            return explicitThrown;
        }

        int cursor = 0;
        int usedArgs = 0;
        while (usedArgs < totalArgs) {
            final int delimIdx = pattern.indexOf(DELIM_STR, cursor);
            if (delimIdx < 0) {
                break;
            }

            if (isEscapedDelimiter(pattern, delimIdx)) {
                if (isDoubleEscaped(pattern, delimIdx)) {
                    out.append(pattern, cursor, delimIdx - 1);
                    appendArg(out, argAt(usedArgs++, argCount, firstArg, secondArg, args));
                } else {
                    out.append(pattern, cursor, delimIdx - 1).append(DELIM_STR);
                }
            } else {
                out.append(pattern, cursor, delimIdx);
                appendArg(out, argAt(usedArgs++, argCount, firstArg, secondArg, args));
            }
            cursor = delimIdx + 2;
        }

        out.append(pattern, cursor, pattern.length());
        return resolveTrailingThrowable(usedArgs, argCount, firstArg, secondArg, args, explicitThrown);
    }

    private static int totalArgs(byte argCount, Object[] args) {
        switch (argCount) {
            case ARG_ONE:
                return 1;
            case ARG_TWO:
                return 2;
            case ARG_ARRAY:
                return args == null ? 0 : args.length;
            default:
                return 0;
        }
    }

    private static Object argAt(int idx, byte argCount, Object firstArg, Object secondArg, Object[] args) {
        switch (argCount) {
            case ARG_ONE:
                return firstArg;
            case ARG_TWO:
                return idx == 0 ? firstArg : secondArg;
            case ARG_ARRAY:
                return args[idx];
            default:
                return null;
        }
    }

    private static boolean isEscapedDelimiter(String pattern, int delimIdx) {
        return delimIdx > 0 && pattern.charAt(delimIdx - 1) == ESCAPE_CHAR;
    }

    private static boolean isDoubleEscaped(String pattern, int delimIdx) {
        return delimIdx >= 2 && pattern.charAt(delimIdx - 2) == ESCAPE_CHAR;
    }

    private static void appendArg(CharsBuilder out, Object arg) {
        if (arg == null) {
            out.append("null");
            return;
        }

        if (arg instanceof String) {
            out.append((String) arg);
            return;
        }

        if (arg instanceof Integer) {
            out.append((int) arg);
            return;
        }

        if (arg instanceof Long) {
            out.append((long) arg);
            return;
        }

        if (arg instanceof Boolean) {
            out.append((boolean) arg);
            return;
        }

        if (arg instanceof Character) {
            out.append((char) arg);
            return;
        }

        if (!arg.getClass().isArray()) {
            appendSafeToString(out, arg);
            return;
        }

        if (arg instanceof Object[]) {
            out.append(Arrays.deepToString((Object[]) arg));
        } else if (arg instanceof int[]) {
            out.append(Arrays.toString((int[]) arg));
        } else if (arg instanceof long[]) {
            out.append(Arrays.toString((long[]) arg));
        } else if (arg instanceof byte[]) {
            out.append(Arrays.toString((byte[]) arg));
        } else if (arg instanceof boolean[]) {
            out.append(Arrays.toString((boolean[]) arg));
        } else if (arg instanceof char[]) {
            out.append(Arrays.toString((char[]) arg));
        } else if (arg instanceof double[]) {
            out.append(Arrays.toString((double[]) arg));
        } else if (arg instanceof float[]) {
            out.append(Arrays.toString((float[]) arg));
        } else if (arg instanceof short[]) {
            out.append(Arrays.toString((short[]) arg));
        }
    }

    private static void appendSafeToString(CharsBuilder out, Object arg) {
        try {
            if (arg instanceof CharSequence) {
                out.append((CharSequence) arg);
            } else {
                out.append(arg.toString());
            }
        } catch (Throwable t) {
            out.append("[FAILED toString()]");
        }
    }

    private static Throwable resolveTrailingThrowable(int usedArgs,
                                                      byte argCount,
                                                      Object firstArg,
                                                      Object secondArg,
                                                      Object[] args,
                                                      Throwable explicitThrown) {
        if (explicitThrown != null) {
            return explicitThrown;
        }

        final int total = totalArgs(argCount, args);
        if (usedArgs < total) {
            final Object last = argAt(total - 1, argCount, firstArg, secondArg, args);
            if (last instanceof Throwable) {
                return (Throwable) last;
            }
        }
        return null;
    }
}
