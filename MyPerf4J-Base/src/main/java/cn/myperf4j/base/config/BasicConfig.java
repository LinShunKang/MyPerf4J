package cn.myperf4j.base.config;

import cn.myperf4j.base.util.StrUtils;

import static cn.myperf4j.base.config.MyProperties.getBoolean;
import static cn.myperf4j.base.config.MyProperties.getStr;
import static cn.myperf4j.base.constant.PropertyKeys.Basic.APP_NAME;
import static cn.myperf4j.base.constant.PropertyKeys.Basic.DEBUG;
import static cn.myperf4j.base.constant.PropertyKeys.Basic.LOG_DIR;
import static cn.myperf4j.base.constant.PropertyKeys.Basic.PROPERTIES_FILE_DIR;
import static cn.myperf4j.base.constant.PropertyValues.Basic.DEFAULT_LOG_DIR;
import static cn.myperf4j.base.util.StrUtils.defaultIfBlank;
import static cn.myperf4j.base.util.StrUtils.trimToEmpty;

/**
 * Created by LinShunkang on 2020/05/24
 */
public class BasicConfig {

    private String appName;

    private String configFileDir;

    private boolean debug;

    private String logDir;

    public String appName() {
        return appName;
    }

    public void appName(String appName) {
        if (StrUtils.isBlank(appName)) {
            throw new IllegalArgumentException("AppName is required!!!");
        }
        this.appName = appName;
    }

    public String configFileDir() {
        return configFileDir;
    }

    public void configFileDir(String configFileDir) {
        this.configFileDir = configFileDir;
    }

    public boolean debug() {
        return debug;
    }

    public void debug(boolean debug) {
        this.debug = debug;
    }

    public String logDir() {
        return logDir;
    }

    public void logDir(String logDir) {
        this.logDir = defaultIfBlank(trimToEmpty(logDir), DEFAULT_LOG_DIR);
    }

    @Override
    public String toString() {
        return "BasicConfig{" +
                "appName='" + appName + '\'' +
                ", configFileDir='" + configFileDir + '\'' +
                ", debug=" + debug +
                ", logDir='" + logDir + '\'' +
                '}';
    }

    public static BasicConfig loadBasicConfig() {
        String appName = getStr(APP_NAME);
        if (StrUtils.isBlank(appName)) {
            throw new IllegalArgumentException(APP_NAME.key() + "|" + APP_NAME.legacyKey() + " is required!!!");
        }

        BasicConfig config = new BasicConfig();
        config.appName(appName);
        config.configFileDir(getStr(PROPERTIES_FILE_DIR));
        config.debug(getBoolean(DEBUG, false));
        config.logDir(getStr(LOG_DIR, DEFAULT_LOG_DIR));
        return config;
    }
}
