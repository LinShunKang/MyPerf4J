package cn.myperf4j.base.test;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import org.junit.jupiter.api.Test;

/**
 * Created by LinShunkang on 2018/10/17
 */
public class LoggerTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoggerTest.class);

    @Test
    public void test() {
        LoggerFactory.setDebugEnable(true);
        LOGGER.debug("debug test: {}", 1);
        LOGGER.info("info test: {}, {}", "a", 2);
        LOGGER.warn("warn test: {}, {}, {}", 1, 2, new int[]{3, 4});
        LOGGER.error("error test");
    }
}
