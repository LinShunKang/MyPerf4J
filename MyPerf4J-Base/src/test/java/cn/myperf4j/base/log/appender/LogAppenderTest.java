package cn.myperf4j.base.log.appender;

import cn.myperf4j.base.config.BasicConfig;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.MyProperties;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.constant.PropertyValues.Metrics;
import cn.myperf4j.base.log.LogLevel;
import cn.myperf4j.base.log.LogMessageFormatter;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.JvmClassMetrics;
import cn.myperf4j.base.metric.exporter.log.influxdb.InfluxLogJvmClassMetricsExporter;
import cn.myperf4j.base.metric.exporter.log.standard.StdLogJvmClassMetricsExporter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2026/12/30
 */
public class LogAppenderTest {

    private Path tempDir;

    private String prevAppName;

    @BeforeEach
    public void setUp() throws Exception {
        tempDir = Files.createTempDirectory("myperf4j-appender-test");
        prevAppName = System.getProperty("app_name");
        final Properties props = new Properties();
        props.setProperty("app_name", "AppenderTestApp");
        MyProperties.initial(props);
        System.setProperty("app_name", "AppenderTestApp");
        ProfilingConfig.basicConfig(BasicConfig.loadBasicConfig());
        ProfilingConfig.metricsConfig(MetricsConfig.loadMetricsConfig());
        ProfilingConfig.metricsConfig().logRollingTimeUnit(Metrics.LOG_ROLLING_MINUTELY);
        ProfilingConfig.metricsConfig().logReserveCount(Metrics.DEFAULT_LOG_RESERVE_COUNT);
    }

    @AfterEach
    public void tearDown() {
        if (prevAppName == null) {
            System.clearProperty("app_name");
        } else {
            System.setProperty("app_name", prevAppName);
        }
        LoggerFactory.closeAll();
        deleteRecursively(tempDir.toFile());
    }

    @Test
    public void testRollingFileNullAndStdoutAppenders() throws Exception {
        final File logFile = tempDir.resolve("testAppender.log").toFile();
        final LogAppender fileAppender = LogAppenderFactory.getAppender(logFile.getAbsolutePath());
        Assertions.assertSame(fileAppender, LogAppenderFactory.getAppender(logFile.getAbsolutePath()));
        exerciseAppender(fileAppender);

        final List<String> lines = Files.readAllLines(logFile.toPath(), UTF_8);
        Assertions.assertEquals(Arrays.asList("111111111", "222222222", "333333333", "444444444", "555555"), lines);

        final LogAppender nullAppender = LogAppenderFactory.getAppender(Metrics.NULL_FILE);
        Assertions.assertSame(NullAppender.NULL_APPENDER, nullAppender);
        exerciseAppender(nullAppender);

        final LogAppender stdoutAppender = LogAppenderFactory.getAppender(Metrics.STDOUT_FILE);
        Assertions.assertSame(StdoutAppender.STDOUT_APPENDER, stdoutAppender);
        Assertions.assertSame(StdoutAppender.STDOUT_APPENDER, LogAppenderFactory.getAppender(""));
    }

    @Test
    public void testPolymorphicAppendFormattedAndUnwritableFallback() throws Exception {
        final PrintStream origOut = System.out;
        final PrintStream origErr = System.err;
        final ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        final ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        try {
            System.setOut(new PrintStream(outBuf, true, UTF_8.name()));
            System.setErr(new PrintStream(errBuf, true, UTF_8.name()));

            NullAppender.NULL_APPENDER.appendFormatted(
                    LogLevel.INFO, "Test", "ignored={}", LogMessageFormatter.ARG_ONE, 1, null, null, null);
            Assertions.assertEquals(0, outBuf.size());
            Assertions.assertEquals(0, errBuf.size());

            StdoutAppender.STDOUT_APPENDER.appendFormatted(
                    LogLevel.INFO, "Test", "hello={}", LogMessageFormatter.ARG_ONE, "world", null, null, null);
            StdoutAppender.STDOUT_APPENDER.appendFormatted(
                    LogLevel.ERROR, "Test", "err={}", LogMessageFormatter.ARG_ONE, 500, null, null, null);

            final File blockerFile = tempDir.resolve("not-a-dir").toFile();
            Files.write(blockerFile.toPath(), "x".getBytes(UTF_8));
            LoggerFactory.init(blockerFile.getAbsolutePath());
            LoggerFactory.getLogger(LogAppenderTest.class).info("fallback-after-fail={}", 1);
        } finally {
            System.setOut(origOut);
            System.setErr(origErr);
        }

        final String outStr = new String(outBuf.toByteArray(), UTF_8);
        final String errStr = new String(errBuf.toByteArray(), UTF_8);
        Assertions.assertTrue(outStr.contains("INFO  Test [") && outStr.contains("hello=world"));
        Assertions.assertTrue(outStr.contains("fallback-after-fail=1"));
        Assertions.assertTrue(errStr.contains("ERROR Test [") && errStr.contains("err=500"));
        Assertions.assertTrue(errStr.contains("ERROR LoggerContext ["));
    }

    @Test
    public void testLogMetricsExportersEndToEndViaLogAppender() throws Exception {
        final File stdClassFile = tempDir.resolve("class_std.log").toFile();
        ProfilingConfig.metricsConfig().classMetricsFile(stdClassFile.getAbsolutePath());

        final StdLogJvmClassMetricsExporter stdExporter = new StdLogJvmClassMetricsExporter();
        stdExporter.beforeProcess(1L, 1000L, 2000L);
        stdExporter.process(new JvmClassMetrics(120L, 100L, 20L), 1L, 1000L, 2000L);
        stdExporter.afterProcess(1L, 1000L, 2000L);

        final File influxClassFile = tempDir.resolve("class_influx.log").toFile();
        ProfilingConfig.metricsConfig().classMetricsFile(influxClassFile.getAbsolutePath());

        final InfluxLogJvmClassMetricsExporter influxExporter = new InfluxLogJvmClassMetricsExporter();
        influxExporter.beforeProcess(2L, 2000L, 3000L);
        influxExporter.process(new JvmClassMetrics(150L, 130L, 20L), 2L, 2000L, 3000L);
        influxExporter.afterProcess(2L, 2000L, 3000L);

        LogAppenderFactory.closeAll();

        final String stdContent = new String(Files.readAllBytes(stdClassFile.toPath()), UTF_8);
        Assertions.assertTrue(stdContent.contains("120"));
        Assertions.assertTrue(stdContent.contains("100"));

        final String influxContent = new String(Files.readAllBytes(influxClassFile.toPath()), UTF_8);
        Assertions.assertTrue(influxContent.contains("jvm_class_metrics"));
        Assertions.assertTrue(influxContent.contains("Total=150i,Loaded=130i,Unloaded=20i"));
    }

    private static void exerciseAppender(LogAppender appender) {
        appender.append("111111111");
        appender.append("222222222");
        appender.append("333333333");
        appender.append("444444444");
        appender.flush();
        appender.appendAndFlush("555555");
        appender.preClose();
        appender.append("ignored-after-preclose");
        appender.close();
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
}
