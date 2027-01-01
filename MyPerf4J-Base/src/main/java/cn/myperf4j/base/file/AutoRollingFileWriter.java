package cn.myperf4j.base.file;

import cn.myperf4j.base.io.CharsBuilder;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.log.StatusLogger;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static cn.myperf4j.base.util.SysProperties.LINE_SEPARATOR;
import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Created by LinShunkang on 2018/9/7
 */
public abstract class AutoRollingFileWriter {

    private static final Logger LOGGER = LoggerFactory.getLogger(AutoRollingFileWriter.class);

    private static final String LOGGER_NAME = "AutoRollingFileWriter";

    private static final char[] LINE_SEPARATOR_CHARS = LINE_SEPARATOR.toCharArray();

    private static final int MAX_INACTIVITY_EPOCHS = 30;

    private static final int BUFFER_SIZE = 64 * 1024;

    private final String fileName;

    private final File activeFile;

    private final int reserveFileCount;

    private final Clock clock;

    private final ZoneId zoneId;

    private final RollingTimeUnit rollingUnit;

    private final DateTimeFormatter fileDateFormatter;

    private String rollingFileName;

    private long nextRollingTime;

    private volatile BufferedWriter bufferedWriter;

    private volatile boolean closed;

    private volatile boolean dirty;

    AutoRollingFileWriter(String fileName, int reserveFileCount, RollingTimeUnit rollingUnit) {
        this(fileName, reserveFileCount, rollingUnit, Clock.systemDefaultZone());
    }

    AutoRollingFileWriter(String fileName, int reserveFileCount, RollingTimeUnit rollingUnit, Clock clock) {
        this.fileName = fileName;
        this.activeFile = new File(fileName);
        this.reserveFileCount = Math.max(reserveFileCount, 0);
        this.clock = clock;
        this.zoneId = clock.getZone();
        this.rollingUnit = rollingUnit;
        this.fileDateFormatter = rollingUnit.formatter(this.zoneId);

        final Instant now = clock.instant();
        this.nextRollingTime = computeNextRollingTime(now);
        this.rollingFileName = formattedDateFileName(now);
        initWriter(now);
    }

    private long computeNextRollingTime(Instant now) {
        return rollingUnit.computeEpoch(now, 1, zoneId).toEpochMilli();
    }

    String formattedDateFileName(Instant instant) {
        return fileName + fileDateFormatter.format(instant);
    }

    private void initWriter(Instant now) {
        try {
            if (!activeFile.exists()) {
                openWriterLocked(false);
                return;
            }

            final Instant lastModified = Instant.ofEpochMilli(activeFile.lastModified());
            if (rollingUnit.isSameEpoch(now, lastModified, zoneId)) {
                openWriterLocked(true);
                return;
            }
            archiveAndReopenLocked(formattedDateFileName(lastModified), rollingFileName, now);
        } finally {
            cleanExpiredFiles(now, MAX_INACTIVITY_EPOCHS);
        }
    }

    private void openWriterLocked(boolean append) {
        try {
            final File parent = activeFile.getParentFile();
            if (parent != null && !parent.exists()) {
                final String mkDirsStatus = parent.mkdirs() ? "success" : "fail";
                LOGGER.info("openWriterLocked({}): make {} {}", append, parent.getPath(), mkDirsStatus);
            }

            final FileOutputStream fileOS = new FileOutputStream(activeFile, append);
            bufferedWriter = new BufferedWriter(new OutputStreamWriter(fileOS, UTF_8), BUFFER_SIZE);
        } catch (IOException e) {
            bufferedWriter = null;
            StatusLogger.error(LOGGER_NAME, "openWriterLocked(" + append + ")", e);
        }
    }

    private void archiveAndReopenLocked(String archiveFileName, String nextRollingFileName, Instant now) {
        try {
            closeWriterLocked();

            final File archiveFile = new File(archiveFileName);
            if (archiveFile.exists()) {
                final boolean deleted = archiveFile.delete();
                LOGGER.info("archiveAndReopenLocked({}): archiveFile={}, delete={}", now, archiveFileName, deleted);
            }

            final boolean renamed = activeFile.renameTo(archiveFile);
            LOGGER.info("archiveAndReopenLocked({}, {}, {}): rename {}",
                    archiveFileName, nextRollingFileName, now, renamed ? "success" : "fail");

            openWriterLocked(false);
            rollingFileName = nextRollingFileName;
        } catch (Exception e) {
            StatusLogger.error(LOGGER_NAME, "archiveAndReopenLocked(" + archiveFileName + ", " + nextRollingFileName
                    + ", " + now + "): has error!", e);
        }
    }

    private void closeWriterLocked() {
        if (bufferedWriter != null) {
            try {
                bufferedWriter.close();
            } catch (IOException e) {
                StatusLogger.error(LOGGER_NAME, "closeWriterLocked()", e);
            }
        }
        bufferedWriter = null;
        dirty = false;
    }

    private void cleanExpiredFiles(Instant now, int epochs) {
        for (int i = 0; i < epochs; ++i) {
            final int epochOffset = (-reserveFileCount - 1) - i;
            final Instant targetInstant = rollingUnit.computeEpoch(now, epochOffset, zoneId);
            final File file2Del = new File(formattedDateFileName(targetInstant));
            if (file2Del.exists() && file2Del.isFile()) {
                final String deleteStatus = file2Del.delete() ? "success" : "fail";
                LOGGER.info("cleanExpiredFiles({}, {}): delete {} {}",
                        now, epochs, file2Del.getName(), deleteStatus);
            }
        }
    }

    public synchronized boolean writeLine(String msg) {
        if (msg == null || !isOpen() || !ensureRollingLocked()) {
            return false;
        }

        try {
            bufferedWriter.write(msg);
            bufferedWriter.write(LINE_SEPARATOR_CHARS);
            dirty = true;
            return true;
        } catch (Exception e) {
            StatusLogger.error(LOGGER_NAME, "writeLine(msg)", e);
            return false;
        }
    }

    private boolean ensureRollingLocked() {
        final long time = clock.millis();
        if (time >= nextRollingTime) {
            final Instant now = Instant.ofEpochMilli(time);
            nextRollingTime = computeNextRollingTime(now);
            rollFileLocked(now);
        }
        return bufferedWriter != null;
    }

    private void rollFileLocked(Instant now) {
        try {
            final String datedFilename = formattedDateFileName(now);
            if (rollingFileName.equals(datedFilename)) { //应对 夏令时回拨 导致时间重叠的情况
                LOGGER.info("rollFileLocked({}): rollingFileName={} equals to datedFilename, return!",
                        now, rollingFileName);
                return;
            }

            archiveAndReopenLocked(rollingFileName, datedFilename, now);
            cleanExpiredFiles(now, 1);
        } catch (Exception e) {
            StatusLogger.error(LOGGER_NAME, "rollFileLocked(" + now + "): rollingFile=" + rollingFileName, e);
        }
    }

    public synchronized boolean write(CharsBuilder cb) {
        if (cb == null || cb.isEmpty() || !isOpen() || !ensureRollingLocked()) {
            return false;
        }

        try {
            bufferedWriter.write(cb.charArray(), 0, cb.length());
            dirty = true;
            return true;
        } catch (Exception e) {
            StatusLogger.error(LOGGER_NAME, "write(cb)", e);
            return false;
        }
    }

    public void flushIfDirty() {
        if (dirty) {
            flush();
        }
    }

    public synchronized void flush() {
        try {
            if (isOpen()) {
                bufferedWriter.flush();
                dirty = false;
            }
        } catch (Exception e) {
            StatusLogger.error(LOGGER_NAME, "flush()", e);
        }
    }

    public synchronized void close() {
        closed = true;
        closeWriterLocked();
    }

    public synchronized void closeFile(boolean markClosed) {
        if (markClosed) {
            closed = true;
        }
        closeWriterLocked();
    }

    public boolean isOpen() {
        return bufferedWriter != null && !closed;
    }

    public boolean isDirty() {
        return dirty;
    }

    @Override
    public String toString() {
        return "AutoRollingFileWriter{" +
                "fileName='" + fileName + '\'' +
                ", reserveFileCount=" + reserveFileCount +
                ", rollingUnit=" + rollingUnit +
                ", fileDateFormatter=" + fileDateFormatter +
                ", clock=" + clock +
                ", zoneId=" + zoneId +
                ", rollingFileName='" + rollingFileName + '\'' +
                ", bufferedWriter=" + bufferedWriter +
                ", closed=" + closed +
                ", nextRollingTime=" + nextRollingTime +
                ", dirty=" + dirty +
                '}';
    }
}
