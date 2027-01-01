package cn.myperf4j.bench;

import cn.myperf4j.base.file.AutoRollingFileWriter;
import cn.myperf4j.base.file.MinutelyRollingFileWriter;
import cn.myperf4j.core.Bootstrap;

import static cn.myperf4j.base.constant.PropertyKeys.Basic.PROPS_FILE_NAME;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.EXPORTER_LOG_STDOUT;

/**
 * Created by LinShunkang on 2019/08/31
 */
public final class EnvUtils {

    private EnvUtils() {
        //empty
    }

    public static synchronized boolean initASMBootstrap(long milliTimeSlice) {
        initProperties(milliTimeSlice);
        return Bootstrap.initial();
    }

    private static void initProperties(long milliTimeSlice) {
        final String propertiesFile = "/tmp/MyPerf4J.properties";
        buildPropertiesFile(propertiesFile, milliTimeSlice);
        System.setProperty(PROPS_FILE_NAME, propertiesFile);
    }

    private static void buildPropertiesFile(String propertiesFile, long milliTimeSlice) {
        final AutoRollingFileWriter writer = new MinutelyRollingFileWriter(propertiesFile, 1);
        writer.writeLine("app_name=MyPerf4JTest");
        writer.writeLine("metrics.exporter=" + EXPORTER_LOG_STDOUT);
        writer.writeLine("filter.packages.include=MyPerf4J");
        writer.writeLine("metrics.time_slice.method=" + milliTimeSlice);
        writer.writeLine("metrics.time_slice.jvm=" + milliTimeSlice);
        writer.closeFile(true);
    }
}
