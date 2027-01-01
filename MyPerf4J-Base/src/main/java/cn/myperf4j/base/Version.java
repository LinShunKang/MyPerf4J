package cn.myperf4j.base;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.StrUtils;

import static cn.myperf4j.base.util.StrUtils.defaultIfBlank;

/**
 * Created by LinShunkang on 2020/08/09
 */
public final class Version {

    private static final Logger LOGGER = LoggerFactory.getLogger(Version.class);

    private static final String VERSION = getVersion(Version.class, "");

    public static String getVersion() {
        return VERSION;
    }

    public static String getVersion(Class<?> clazz, String defaultVersion) {
        try {
            final Package pkg = clazz.getPackage();
            final String version = defaultIfBlank(pkg.getImplementationVersion(), pkg.getSpecificationVersion());
            return StrUtils.isBlank(version) ? defaultVersion : version;
        } catch (Throwable t) {
            LOGGER.error("getVersion({}, {}): catch Exception", clazz, defaultVersion, t);
            return defaultVersion;
        }
    }

    private Version() {
        //empty
    }
}
