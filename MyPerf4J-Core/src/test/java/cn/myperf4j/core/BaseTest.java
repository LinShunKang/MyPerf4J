package cn.myperf4j.core;

import cn.myperf4j.base.config.MyProperties;
import cn.myperf4j.base.constant.PropertyValues.Metrics;
import cn.myperf4j.base.file.AutoRollingFileWriter;
import cn.myperf4j.base.file.MinutelyRollingFileWriter;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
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
 * Created by LinShunkang on 2020/05/31
 */
public abstract class BaseTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(BaseTest.class);

    @BeforeAll
    public static void doInit() {
        String propertiesFile = "/tmp/MyPerf4J.properties";
        System.setProperty(PROPS_FILE_NAME, propertiesFile);
        AutoRollingFileWriter writer = new MinutelyRollingFileWriter(propertiesFile, 1);
        writer.writeLine("app_name=Test");
        writer.writeLine("metrics.exporter=" + Metrics.EXPORTER_LOG_INFLUX_DB);
        writer.writeLine("filter.packages.include=MyPerf4J");
        writer.writeLine("metrics.time_slice.method=1000");
        writer.writeLine("metrics.time_slice.jvm=1000");
        writer.closeFile(true);

        new File(propertiesFile).deleteOnExit();
    }

    protected static void initProperties() {
        try (InputStream in = newInputStream(Paths.get(System.getProperty(PROPS_FILE_NAME, DEFAULT_PROPS_FILE)))) {
            Properties properties = new Properties();
            properties.load(in);
            MyProperties.initial(properties);
        } catch (IOException e) {
            LOGGER.error("initProperties()", e);
        }
    }
}
