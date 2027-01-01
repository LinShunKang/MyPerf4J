package cn.myperf4j.base.test;

import cn.myperf4j.base.file.AutoRollingFileWriter;
import cn.myperf4j.base.file.DailyRollingFileWriter;
import cn.myperf4j.base.file.HourlyRollingFileWriter;
import cn.myperf4j.base.file.MinutelyRollingFileWriter;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Created by LinShunkang on 2018/10/17
 */
public class RollingFileWriterTest {

    @Test
    public void test() throws Exception {
        final Path tempDir = Files.createTempDirectory("myperf4j-rolling-test");
        try {
            final AutoRollingFileWriter writer1 = new MinutelyRollingFileWriter(
                    tempDir.resolve("test1.log").toString(), 1);
            writeAndClose(writer1);

            final AutoRollingFileWriter writer2 = new HourlyRollingFileWriter(
                    tempDir.resolve("test2.log").toString(), 1);
            writeAndClose(writer2);

            final AutoRollingFileWriter writer3 = new DailyRollingFileWriter(
                    tempDir.resolve("test3.log").toString(), 1);
            writeAndClose(writer3);
        } finally {
            deleteRecursively(tempDir.toFile());
        }
    }

    private void writeAndClose(AutoRollingFileWriter writer) {
        writer.writeLine("111111");
        writer.writeLine("222222");
        writer.writeLine("333333");
        writer.writeLine("44444");
        writer.closeFile(true);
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
