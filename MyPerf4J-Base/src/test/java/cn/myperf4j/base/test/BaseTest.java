package cn.myperf4j.base.test;

import cn.myperf4j.base.config.MyProperties;
import cn.myperf4j.base.constant.PropertyValues.Metrics;
import cn.myperf4j.base.file.AutoRollingFileWriter;
import cn.myperf4j.base.file.MinutelyRollingFileWriter;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Paths;
import java.util.Properties;

import static cn.myperf4j.base.constant.PropertyKeys.Basic.PROPS_FILE_NAME;
import static cn.myperf4j.base.constant.PropertyValues.Basic.DEFAULT_PROPS_FILE;
import static java.nio.file.Files.newInputStream;

/**
 * Created by LinShunkang on 2018/10/28
 */
public abstract class BaseTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(BaseTest.class);

    public static final String TEMP_FILE = "/tmp/MyPerf4J.properties";

    public static final String APP_NAME = "MyPerf4JBaseTest";

    public static final String METRICS_EXPORTER = Metrics.EXPORTER_LOG_STDOUT;

    public static final String INCLUDE_PACKAGES = "MyPerf4J";

    public static final int MILLI_TIMES_LICE = 1000;

    @BeforeAll
    public static void init() {
        System.setProperty(PROPS_FILE_NAME, TEMP_FILE);
        AutoRollingFileWriter writer = new MinutelyRollingFileWriter(TEMP_FILE, 1);
        writer.writeLine("AppName=" + APP_NAME);
        writer.writeLine("metrics.exporter=" + METRICS_EXPORTER);
        writer.writeLine("IncludePackages=" + INCLUDE_PACKAGES);
        writer.writeLine("MilliTimeSlice=" + MILLI_TIMES_LICE);
        writer.closeFile(true);

        new File(TEMP_FILE).deleteOnExit();

        initProperties();
    }

    private static void initProperties() {
        try (InputStream in = newInputStream(Paths.get(System.getProperty(PROPS_FILE_NAME, DEFAULT_PROPS_FILE)))) {
            Properties properties = new Properties();
            properties.load(in);
            MyProperties.initial(properties);
        } catch (IOException e) {
            LOGGER.error("initProperties()", e);
        }
    }

    @AfterEach
    public void clean() {
        new File(TEMP_FILE).delete();
    }
}
