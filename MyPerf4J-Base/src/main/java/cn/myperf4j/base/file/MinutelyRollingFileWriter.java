package cn.myperf4j.base.file;

import java.time.Clock;

import static cn.myperf4j.base.file.RollingTimeUnit.MINUTELY;

/**
 * Created by LinShunkang on 2018/9/7
 */
public class MinutelyRollingFileWriter extends AutoRollingFileWriter {

    public MinutelyRollingFileWriter(String fileName, int reserveFileCount) {
        super(fileName, reserveFileCount, MINUTELY);
    }

    MinutelyRollingFileWriter(String fileName, int reserveFileCount, Clock clock) {
        super(fileName, reserveFileCount, MINUTELY, clock);
    }
}
