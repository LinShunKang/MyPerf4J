package cn.myperf4j.base.log;

import cn.myperf4j.base.config.BasicConfig;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.MyProperties;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.file.DailyRollingFileWriter;
import cn.myperf4j.base.io.CharsBuilder;
import cn.myperf4j.base.log.appender.LogAppender;
import cn.myperf4j.base.log.appender.LogAppenderFactory;
import cn.myperf4j.base.log.appender.RollingFileAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;

import static cn.myperf4j.base.constant.PropertyValues.Basic.DEFAULT_LOG_DIR;
import static cn.myperf4j.base.log.Logger.DEBUG_LOG_FILE;
import static cn.myperf4j.base.log.Logger.ERROR_LOG_FILE;
import static cn.myperf4j.base.log.Logger.INFO_LOG_FILE;
import static cn.myperf4j.base.log.Logger.WARN_LOG_FILE;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Created by LinShunkang on 2026/12/30
 */
public class AsyncLoggerTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(AsyncLoggerTest.class);

    private static final Pattern DATE_PREFIX_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2} .*");

    private static final Pattern LOG_LINE_PATTERN = Pattern.compile(
            "^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} (DEBUG|INFO |WARN |ERROR) [A-Za-z0-9_$]+ \\[.+] .+$");

    private Path tempDir;

    @BeforeEach
    public void setUp() throws Exception {
        tempDir = Files.createTempDirectory("myperf4j-async-log-test");
        final Properties props = new Properties();
        props.setProperty("app_name", "AsyncLogDemo");
        MyProperties.initial(props);
        LoggerFactory.resetToConsole();
        LoggerFactory.setDebugEnable(false);
    }

    @AfterEach
    public void tearDown() {
        LoggerFactory.closeAll();
        LoggerFactory.setDebugEnable(false);
        deleteRecursively(tempDir.toFile());
    }

    @Test
    public void testGetLoggerCachingAndPlaceholderFormatting() {
        final Logger sameLogger = LoggerFactory.getLogger(AsyncLoggerTest.class);
        Assertions.assertSame(LOGGER, sameLogger);
        Assertions.assertEquals("AsyncLoggerTest", LOGGER.name());

        final CharsBuilder sb = new CharsBuilder();
        // 1. 0/1/2/N 参数替换、转义与数组格式化
        Throwable t = LogMessageFormatter.format(sb, "port={}", LogMessageFormatter.ARG_ONE, 2048, null, null, null);
        Assertions.assertNull(t);
        Assertions.assertEquals("port=2048", sb.toString());

        sb.setLength(0);
        t = LogMessageFormatter.format(sb, "k={}, v={}", LogMessageFormatter.ARG_TWO, "app", null, null, null);
        Assertions.assertNull(t);
        Assertions.assertEquals("k=app, v=null", sb.toString());

        sb.setLength(0);
        t = LogMessageFormatter.format(
                sb,
                "escaped=\\{}, double=\\\\{}, arr={}, objArr={}, rest={}",
                LogMessageFormatter.ARG_ARRAY,
                null,
                null,
                new Object[]{"ok", new int[]{1, 2}, new String[]{"x", "y"}},
                null);
        Assertions.assertNull(t);
        Assertions.assertEquals("escaped={}, double=\\ok, arr=[1, 2], objArr=[x, y], rest={}", sb.toString());

        // 2. 末尾未消耗的 Throwable 自动作为异常栈提取（1 参数、2 参数与变长参数）
        final IllegalStateException ex = new IllegalStateException("boom");
        sb.setLength(0);
        t = LogMessageFormatter.format(sb, "only-msg", LogMessageFormatter.ARG_ONE, ex, null, null, null);
        Assertions.assertSame(ex, t);
        Assertions.assertEquals("only-msg", sb.toString());

        sb.setLength(0);
        t = LogMessageFormatter.format(sb, "key={}", LogMessageFormatter.ARG_TWO, "k1", ex, null, null);
        Assertions.assertSame(ex, t);
        Assertions.assertEquals("key=k1", sb.toString());

        sb.setLength(0);
        t = LogMessageFormatter.format(
                sb, "a={}, b={}, c={}", LogMessageFormatter.ARG_ARRAY, null, null, new Object[]{1, 2, 3, ex}, null);
        Assertions.assertSame(ex, t);
        Assertions.assertEquals("a=1, b=2, c=3", sb.toString());
    }

    @Test
    public void testBasicConfigLogDirAndLevelSeparatedAsyncLogger() throws Exception {
        final String prevAppName = System.getProperty("app_name");
        final String prevLogDir = System.getProperty("log.dir");
        final BasicConfig customCfg;
        final File logDir = tempDir.resolve("logs").toFile();
        try {
            System.setProperty("app_name", "AsyncLogDemo");
            System.clearProperty("log.dir");
            final BasicConfig defaultCfg = BasicConfig.loadBasicConfig();
            Assertions.assertEquals(DEFAULT_LOG_DIR, defaultCfg.logDir());

            System.setProperty("log.dir", "  " + logDir.getAbsolutePath() + "  ");
            customCfg = BasicConfig.loadBasicConfig();
            Assertions.assertEquals(logDir.getAbsolutePath(), customCfg.logDir());
        } finally {
            restoreSysProp("app_name", prevAppName);
            restoreSysProp("log.dir", prevLogDir);
        }

        LoggerFactory.init(customCfg.logDir());
        LOGGER.debug("hidden-debug={}", 1);
        LoggerFactory.setDebugEnable(true);
        LOGGER.debug("visible-debug={}, tags={}", 42, new String[]{"d1", "d2"});
        LOGGER.debug("debug-ex={}", "d-ctx", new IllegalArgumentException("debug-boom"));
        LOGGER.info("async-info-中文消息: host={}, port={}", "127.0.0.1", 8086);
        LOGGER.warn("warn-plain: count={}", 7);
        LOGGER.warn("warn-ex: step={}", "s1", new IllegalStateException("warn-boom"));
        LOGGER.error("error-plain: a={}, b={}, c={}", 10, 20, 30);
        LOGGER.error("error-ex: op={}, id={}", "write", 99, new RuntimeException("error-boom"));
        LoggerFactory.closeFrameworkLogger();

        final File debugFile = new File(logDir, DEBUG_LOG_FILE);
        final File infoFile = new File(logDir, INFO_LOG_FILE);
        final File warnFile = new File(logDir, WARN_LOG_FILE);
        final File errorFile = new File(logDir, ERROR_LOG_FILE);
        for (File f : Arrays.asList(debugFile, infoFile, warnFile, errorFile)) {
            assertTrue(f.exists());
        }

        final String debugText = readFileContent(debugFile);
        final String infoText = readFileContent(infoFile);
        final String warnText = readFileContent(warnFile);
        final String errorText = readFileContent(errorFile);
        final String threadTag = " [" + Thread.currentThread().getName() + "] ";

        // 1. DEBUG 文件：仅包含启用 debug 后的 DEBUG 日志、占位符替换与异常栈
        assertFalse(debugText.contains("hidden-debug=1"));
        assertTrue(debugText.contains("DEBUG AsyncLoggerTest" + threadTag + "visible-debug=42, tags=[d1, d2]"));
        assertTrue(debugText.contains("DEBUG AsyncLoggerTest" + threadTag + "debug-ex=d-ctx"));
        assertTrue(debugText.contains("IllegalArgumentException: debug-boom"));
        assertFalse(debugText.contains("async-info-中文消息"));

        // 2. INFO 文件：仅包含 INFO 日志（%-5level 右补 1 个空格，与分隔空格合为 2 个空格）
        assertTrue(infoText.contains(
                "INFO  AsyncLoggerTest" + threadTag + "async-info-中文消息: host=127.0.0.1, port=8086"));
        assertFalse(infoText.contains("visible-debug"));
        assertFalse(infoText.contains("warn-plain"));
        assertFalse(infoText.contains("error-plain"));

        // 3. WARN 文件：仅包含 WARN 日志与异常栈（%-5level 右补 1 个空格）
        assertTrue(warnText.contains("WARN  AsyncLoggerTest" + threadTag + "warn-plain: count=7"));
        assertTrue(warnText.contains("WARN  AsyncLoggerTest" + threadTag + "warn-ex: step=s1"));
        assertTrue(warnText.contains("IllegalStateException: warn-boom"));
        assertFalse(warnText.contains("async-info-中文消息"));
        assertFalse(warnText.contains("error-plain"));

        // 4. ERROR 文件：仅包含 ERROR 日志与异常栈
        assertTrue(errorText.contains("ERROR AsyncLoggerTest" + threadTag + "error-plain: a=10, b=20, c=30"));
        assertTrue(errorText.contains("ERROR AsyncLoggerTest" + threadTag + "error-ex: op=write, id=99"));
        assertTrue(errorText.contains("RuntimeException: error-boom"));
        assertFalse(errorText.contains("async-info-中文消息"));
        assertFalse(errorText.contains("warn-plain"));

        for (File f : new File[]{debugFile, infoFile, warnFile, errorFile}) {
            assertHeaderFormat(Files.readAllLines(f.toPath(), UTF_8));
        }

        // 验证 NULL 与 STDOUT 控制台输出同样严格遵循 ENCODER_PATTERN
        final PrintStream origOut = System.out;
        final ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(outBuf, true, UTF_8.name()));
            LoggerFactory.init("NULL");
            LOGGER.info("discarded-in-null-mode={}", true);
            Assertions.assertEquals(0, outBuf.size());

            LoggerFactory.init("STDOUT");
            LOGGER.info("stdout-fallback-ok={}", 200);
        } finally {
            System.setOut(origOut);
        }

        final String stdoutLine = new String(outBuf.toByteArray(), UTF_8).trim();
        assertTrue(LOG_LINE_PATTERN.matcher(stdoutLine).matches(), "Unexpected stdout: " + stdoutLine);
        assertTrue(stdoutLine.contains("INFO  AsyncLoggerTest" + threadTag + "stdout-fallback-ok=200"));
    }

    private static String readFileContent(File file) throws Exception {
        return String.join("\n", Files.readAllLines(file.toPath(), UTF_8));
    }

    private static void assertHeaderFormat(List<String> lines) {
        int headerCount = 0;
        for (String line : lines) {
            if (DATE_PREFIX_PATTERN.matcher(line).matches()) {
                assertTrue(LOG_LINE_PATTERN.matcher(line).matches(), "Unexpected format: " + line);
                headerCount++;
            }
        }
        assertTrue(headerCount >= 1);
    }

    @Test
    public void testConcurrentAsyncMetricsAppenderAndPreCloseDrain() throws Exception {
        ProfilingConfig.metricsConfig(MetricsConfig.loadMetricsConfig());

        final File metricsFile = tempDir.resolve("metrics.log").toFile();
        final LogAppender appender = LogAppenderFactory.getAppender(metricsFile.getAbsolutePath());

        final int threads = 8;
        final int linesPerThread = 500;
        final CountDownLatch startGate = new CountDownLatch(1);
        final List<Thread> workers = new ArrayList<>(threads);
        for (int t = 0; t < threads; t++) {
            final int tid = t;
            final Thread worker = new Thread(() -> {
                try {
                    startGate.await(2, SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                for (int i = 0; i < linesPerThread; i++) {
                    appender.append("t" + tid + "-line-" + i);
                }
            });
            workers.add(worker);
            worker.start();
        }

        startGate.countDown();
        for (Thread worker : workers) {
            worker.join(5000L);
        }

        appender.flush();
        appender.appendAndFlush("final-flushed-line");
        appender.preClose();
        appender.append("dropped-after-pre-close");
        appender.close();

        final List<String> writtenLines = Files.readAllLines(metricsFile.toPath(), UTF_8);
        Assertions.assertEquals(threads * linesPerThread + 1, writtenLines.size());
        final Set<String> uniqueLines = new HashSet<>(writtenLines);
        Assertions.assertEquals(threads * linesPerThread + 1, uniqueLines.size());
        assertTrue(uniqueLines.contains("final-flushed-line"));
        assertFalse(uniqueLines.contains("dropped-after-pre-close"));

        final LogAppender reopened = LogAppenderFactory.getAppender(metricsFile.getAbsolutePath());
        Assertions.assertNotSame(appender, reopened);
        reopened.append("reopened-line");
        reopened.close();
        final List<String> reopenedLines = Files.readAllLines(metricsFile.toPath(), UTF_8);
        Assertions.assertEquals(threads * linesPerThread + 2, reopenedLines.size());
    }

    @Test
    public void testRingBufferFullNonBlockingDiscardAndRecovery() throws Exception {
        final File slowFile = tempDir.resolve("slow.log").toFile();
        final CountDownLatch consumerEntered = new CountDownLatch(1);
        final CountDownLatch releaseConsumer = new CountDownLatch(1);

        final DailyRollingFileWriter blockingWriter = new DailyRollingFileWriter(slowFile.getAbsolutePath(), 1) {
            @Override
            public synchronized boolean writeLine(String msg) {
                if ("block-0".equals(msg)) {
                    consumerEntered.countDown();
                    try {
                        releaseConsumer.await(3, SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.writeLine(msg);
            }
        };

        final AsyncLogDispatcher smallDispatcher = new AsyncLogDispatcher(8, "TestSmallAsyncLogger");
        final RollingFileAppender asyncAppender = new RollingFileAppender(blockingWriter, smallDispatcher);
        try {
            asyncAppender.append("block-0");
            assertTrue(consumerEntered.await(2, SECONDS));

            final long startNs = System.nanoTime();
            for (int i = 1; i <= 200; i++) {
                asyncAppender.append("burst-" + i);
            }
            final long elapsedMs = NANOSECONDS.toMillis(System.nanoTime() - startNs);

            assertTrue(elapsedMs < 500L, "Non-blocking publish took too long: " + elapsedMs + "ms");
            assertTrue(smallDispatcher.droppedCount() >= 190L);

            releaseConsumer.countDown();
            assertTrue(smallDispatcher.awaitDrain(2000L));

            asyncAppender.append("recovered-tail");
            asyncAppender.close();

            final List<String> lines = Files.readAllLines(slowFile.toPath(), UTF_8);
            Assertions.assertEquals("block-0", lines.get(0));
            Assertions.assertEquals("recovered-tail", lines.get(lines.size() - 1));
        } finally {
            releaseConsumer.countDown();
            asyncAppender.close();
            smallDispatcher.close(1000L);
        }
    }

    @Test
    public void testInnerAndAnonymousClassLoggerNameResolution() throws Exception {
        final class LocalTask {
            //empty
        }

        final Runnable anonymousTask = new Runnable() {
            @Override
            public void run() {
                //empty
            }
        };

        final Logger staticInnerLogger = LoggerFactory.getLogger(StaticInnerTask.class);
        Assertions.assertSame(staticInnerLogger, LoggerFactory.getLogger(StaticInnerTask.class));
        Assertions.assertEquals("StaticInnerTask", staticInnerLogger.name());

        final Logger deepNestedLogger = LoggerFactory.getLogger(StaticInnerTask.DeepNestedWorker.class);
        Assertions.assertEquals("DeepNestedWorker", deepNestedLogger.name());
        Assertions.assertEquals("MemberInnerHandler", LoggerFactory.getLogger(MemberInnerHandler.class).name());
        Assertions.assertEquals("LocalTask", LoggerFactory.getLogger(LocalTask.class).name());

        final String anonName = LoggerFactory.getLogger(anonymousTask.getClass()).name();
        assertTrue(anonName.matches("^AsyncLoggerTest\\$\\d+$"), "Unexpected anonymous logger name: " + anonName);

        final PrintStream origOut = System.out;
        final ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(outBuf, true, UTF_8.name()));
            LoggerFactory.init("STDOUT");
            staticInnerLogger.info("inner-task-done={}", 1);
        } finally {
            System.setOut(origOut);
        }

        final String stdoutLine = new String(outBuf.toByteArray(), UTF_8).trim();
        final String threadTag = " [" + Thread.currentThread().getName() + "] ";
        assertTrue(LOG_LINE_PATTERN.matcher(stdoutLine).matches(), "Unexpected stdout: " + stdoutLine);
        assertTrue(stdoutLine.contains("INFO  StaticInnerTask" + threadTag + "inner-task-done=1"));
        assertFalse(stdoutLine.contains("AsyncLoggerTest$StaticInnerTask"));
    }

    private static void restoreSysProp(String key, String prev) {
        if (prev == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, prev);
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        final File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }

    private static final class StaticInnerTask {

        private static final class DeepNestedWorker {
            //empty
        }
    }

    private final class MemberInnerHandler {
        //empty
    }
}
