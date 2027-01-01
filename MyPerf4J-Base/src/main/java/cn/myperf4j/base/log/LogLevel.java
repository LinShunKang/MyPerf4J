package cn.myperf4j.base.log;

/**
 * Created by LinShunkang on 2026/12/31
 */
public enum LogLevel {

    DEBUG("DEBUG ", "myperf4j_debug.log"),

    INFO("INFO  ", "myperf4j_info.log"),

    WARN("WARN  ", "myperf4j_warn.log"),

    ERROR("ERROR ", "myperf4j_error.log");

    private final String paddedLabel;

    private final String fileName;

    LogLevel(String paddedLabel, String fileName) {
        this.paddedLabel = paddedLabel;
        this.fileName = fileName;
    }

    public String paddedLabel() {
        return paddedLabel;
    }

    public String fileName() {
        return fileName;
    }
}
