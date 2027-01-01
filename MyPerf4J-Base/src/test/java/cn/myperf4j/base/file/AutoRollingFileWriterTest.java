package cn.myperf4j.base.file;

import cn.myperf4j.base.io.CharsBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2026/12/31
 */
public class AutoRollingFileWriterTest {

    private Path tempDir;

    @BeforeEach
    public void setUp() throws Exception {
        tempDir = Files.createTempDirectory("myperf4j-auto-rolling-test");
    }

    @AfterEach
    public void tearDown() {
        deleteRecursively(tempDir.toFile());
    }

    @Test
    public void testDailyRollingLocalMidnightAndStartupRollover() throws Exception {
        final ZoneId shanghai = ZoneId.of("Asia/Shanghai");
        // 2026-12-30 23:50:00+08:00 (UTC 为 15:50，验证按本地零点而非 UTC 零点滚动)
        final Instant day1Late = ZonedDateTime.of(2026, 12, 30, 23, 50, 0, 0, shanghai).toInstant();
        final MutableClock clock = new MutableClock(day1Late, shanghai);

        final File logFile = tempDir.resolve("app.log").toFile();
        final File expiredOldFile = tempDir.resolve("app.log.2026-12-25").toFile();
        Files.write(expiredOldFile.toPath(), "expired".getBytes(UTF_8));
        Assertions.assertTrue(expiredOldFile.exists());

        final DailyRollingFileWriter writer = new DailyRollingFileWriter(logFile.getAbsolutePath(), 1, clock);
        Assertions.assertFalse(expiredOldFile.exists(), "Expired file should be cleaned on startup");

        writer.writeLine("day1-line1");
        writer.flush();

        // 同一天 23:59:59 仍不触发滚动（即使 UTC 早已超过 12:00）
        clock.setInstant(ZonedDateTime.of(2026, 12, 30, 23, 59, 59, 0, shanghai).toInstant());
        writer.writeLine("day1-line2");
        writer.flush();
        Assertions.assertFalse(tempDir.resolve("app.log.2026-12-30").toFile().exists());

        // 跨过本地零点 2026-12-31 00:00:01+08:00 触发滚动
        final Instant day2Early = ZonedDateTime.of(2026, 12, 31, 0, 0, 1, 0, shanghai).toInstant();
        clock.setInstant(day2Early);
        writer.writeLine("day2-line1");
        writer.close();

        final File rolledDay1 = tempDir.resolve("app.log.2026-12-30").toFile();
        Assertions.assertTrue(rolledDay1.exists());
        Assertions.assertEquals(2, Files.readAllLines(rolledDay1.toPath(), UTF_8).size());

        final List<String> activeLines = Files.readAllLines(logFile.toPath(), UTF_8);
        Assertions.assertEquals(1, activeLines.size());
        Assertions.assertEquals("day2-line1", activeLines.get(0));

        // 模拟进程重启：同日重启应追加写入
        logFile.setLastModified(day2Early.toEpochMilli());
        final DailyRollingFileWriter sameDayReopen = new DailyRollingFileWriter(logFile.getAbsolutePath(), 1, clock);
        sameDayReopen.writeLine("day2-line2");
        sameDayReopen.close();
        Assertions.assertEquals(2, Files.readAllLines(logFile.toPath(), UTF_8).size());

        // 模拟跨日重启：旧文件 lastModified 为 12-31，新启动时间为 2027-01-01，且 reserveFileCount=1 清理 12-30
        logFile.setLastModified(day2Early.toEpochMilli());
        clock.setInstant(ZonedDateTime.of(2027, 1, 1, 0, 5, 0, 0, shanghai).toInstant());
        final DailyRollingFileWriter nextDayReopen = new DailyRollingFileWriter(logFile.getAbsolutePath(), 1, clock);
        nextDayReopen.writeLine("day3-line1");
        nextDayReopen.close();

        Assertions.assertTrue(tempDir.resolve("app.log.2026-12-31").toFile().exists());
        Assertions.assertFalse(rolledDay1.exists(), "12-30 should be deleted when reserveFileCount=1 on 01-01");
        Assertions.assertEquals("day3-line1", Files.readAllLines(logFile.toPath(), UTF_8).get(0));
    }

    @Test
    public void testHourlyRollingAcrossDstFallBackOverlap() throws Exception {
        final ZoneId losAngeles = ZoneId.of("America/Los_Angeles");
        // 2026-11-01 为北美夏令时回拨日：01:00~01:59 PDT (-07:00) 后回拨至 01:00~01:59 PST (-08:00)
        final Instant firstOneThirty = ZonedDateTime.of(2026, 11, 1, 1, 30, 0, 0, losAngeles)
                .withEarlierOffsetAtOverlap()
                .toInstant();
        final Instant secondOneThirty = ZonedDateTime.of(2026, 11, 1, 1, 30, 0, 0, losAngeles)
                .withLaterOffsetAtOverlap()
                .toInstant();
        final Instant twoOhFive = ZonedDateTime.of(2026, 11, 1, 2, 5, 0, 0, losAngeles).toInstant();

        final MutableClock clock = new MutableClock(firstOneThirty, losAngeles);
        final File logFile = tempDir.resolve("hourly.log").toFile();
        final HourlyRollingFileWriter writer = new HourlyRollingFileWriter(logFile.getAbsolutePath(), 2, clock);
        writer.writeLine("pdt-0130");

        // 进入回拨后的第二个 01:30 PST，文件名仍同属 .2026-11-01-01，不应关闭或覆盖原 writer
        clock.setInstant(secondOneThirty);
        writer.writeLine("pst-0130");
        Assertions.assertTrue(writer.isOpen());
        Assertions.assertFalse(tempDir.resolve("hourly.log.2026-11-01-01").toFile().exists());

        // 到 02:05 PST 正常滚动至 .2026-11-01-01
        clock.setInstant(twoOhFive);
        writer.writeLine("pst-0205");
        writer.close();

        final File rolled01 = tempDir.resolve("hourly.log.2026-11-01-01").toFile();
        Assertions.assertTrue(rolled01.exists());
        final List<String> hour01Lines = Files.readAllLines(rolled01.toPath(), UTF_8);
        Assertions.assertEquals(2, hour01Lines.size());
        Assertions.assertEquals("pdt-0130", hour01Lines.get(0));
        Assertions.assertEquals("pst-0130", hour01Lines.get(1));
        Assertions.assertEquals("pst-0205", Files.readAllLines(logFile.toPath(), UTF_8).get(0));
    }

    @Test
    public void testMinutelyRollingAndRetentionCleanup() throws Exception {
        final ZoneId zone = ZoneId.of("Asia/Shanghai");
        final Instant m0 = ZonedDateTime.of(2026, 12, 31, 10, 0, 15, 0, zone).toInstant();
        final MutableClock clock = new MutableClock(m0, zone);
        final File logFile = tempDir.resolve("minute.log").toFile();

        final MinutelyRollingFileWriter writer = new MinutelyRollingFileWriter(logFile.getAbsolutePath(), 1, clock);
        writer.writeLine("m0");

        clock.setInstant(m0.plusSeconds(60));
        writer.writeLine("m1");
        Assertions.assertTrue(tempDir.resolve("minute.log.2026-12-31-10-00").toFile().exists());

        clock.setInstant(m0.plusSeconds(120));
        writer.writeLine("m2");
        writer.close();

        Assertions.assertFalse(tempDir.resolve("minute.log.2026-12-31-10-00").toFile().exists());
        Assertions.assertTrue(tempDir.resolve("minute.log.2026-12-31-10-01").toFile().exists());
        Assertions.assertEquals("m2", Files.readAllLines(logFile.toPath(), UTF_8).get(0));
    }

    @Test
    public void testLargeStringBuilderWriteAndCloseMonotonicity() throws Exception {
        final ZoneId zone = ZoneId.of("Asia/Shanghai");
        final Instant t0 = ZonedDateTime.of(2026, 12, 31, 12, 0, 0, 0, zone).toInstant();
        final MutableClock clock = new MutableClock(t0, zone);
        final File logFile = tempDir.resolve("chunked.log").toFile();

        final DailyRollingFileWriter writer = new DailyRollingFileWriter(logFile.getAbsolutePath(), 1, clock);
        final CharsBuilder largeCb = new CharsBuilder(10000);
        for (int i = 0; i < 1000; i++) {
            largeCb.append("0123456789");
        }
        largeCb.append('\n');

        Assertions.assertTrue(writer.write(largeCb));
        Assertions.assertTrue(writer.isDirty());
        writer.flushIfDirty();
        Assertions.assertFalse(writer.isDirty());

        // 验证 close() 后调用 closeFile(false) 不会将 closed 重新翻转为 false，后续写入也不会生效
        writer.close();
        Assertions.assertFalse(writer.isOpen());
        writer.closeFile(false);
        Assertions.assertFalse(writer.isOpen());
        Assertions.assertFalse(writer.writeLine("ignored-after-close"));
        Assertions.assertFalse(writer.write(largeCb));

        final List<String> lines = Files.readAllLines(logFile.toPath(), UTF_8);
        Assertions.assertEquals(1, lines.size());
        Assertions.assertEquals(10000, lines.get(0).length());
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

    private static final class MutableClock extends Clock {

        private final ZoneId zone;

        private Instant currentInstant;

        MutableClock(Instant initialInstant, ZoneId zone) {
            this.currentInstant = initialInstant;
            this.zone = zone;
        }

        void setInstant(Instant instant) {
            this.currentInstant = instant;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId targetZone) {
            return new MutableClock(currentInstant, targetZone);
        }

        @Override
        public Instant instant() {
            return currentInstant;
        }
    }
}
