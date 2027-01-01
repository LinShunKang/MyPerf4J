package cn.myperf4j.base.file;

import java.time.Clock;

import static cn.myperf4j.base.file.RollingTimeUnit.DAILY;

/**
 * Created by LinShunkang on 2018/9/7
 */
public class DailyRollingFileWriter extends AutoRollingFileWriter {

    public DailyRollingFileWriter(String fileName, int reserveFileCount) {
        super(fileName, reserveFileCount, DAILY);
    }

    DailyRollingFileWriter(String fileName, int reserveFileCount, Clock clock) {
        super(fileName, reserveFileCount, DAILY, clock);
    }
}
