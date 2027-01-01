package cn.myperf4j.base.file;

import java.time.Clock;

import static cn.myperf4j.base.file.RollingTimeUnit.HOURLY;

/**
 * Created by LinShunkang on 2018/9/7
 */
public class HourlyRollingFileWriter extends AutoRollingFileWriter {

    public HourlyRollingFileWriter(String fileName, int reserveFileCount) {
        super(fileName, reserveFileCount, HOURLY);
    }

    HourlyRollingFileWriter(String fileName, int reserveFileCount, Clock clock) {
        super(fileName, reserveFileCount, HOURLY, clock);
    }
}
