package cn.myperf4j.base.config;

import static cn.myperf4j.base.config.MyProperties.getBoolean;
import static cn.myperf4j.base.config.MyProperties.getInt;
import static cn.myperf4j.base.constant.PropertyKeys.Recorder.ADAPTIVE_ENABLE;
import static cn.myperf4j.base.constant.PropertyKeys.Recorder.BACKUP_COUNT;
import static cn.myperf4j.base.constant.PropertyKeys.Recorder.SIZE_TIMING_ARR;
import static cn.myperf4j.base.constant.PropertyKeys.Recorder.SIZE_TIMING_MAP;

/**
 * Created by LinShunkang on 2020/05/24
 */
public class RecorderConfig {

    private int backupCount;

    private int timingArrSize;

    private int timingMapSize;

    private boolean adaptiveEnable = true;

    public int backupCount() {
        return backupCount;
    }

    public void backupCount(int backupCount) {
        this.backupCount = backupCount;
    }

    public int timingArrSize() {
        return timingArrSize;
    }

    public void timingArrSize(int timingArrSize) {
        this.timingArrSize = timingArrSize;
    }

    public int timingMapSize() {
        return timingMapSize;
    }

    public void timingMapSize(int timingMapSize) {
        this.timingMapSize = timingMapSize;
    }

    public boolean adaptiveEnable() {
        return adaptiveEnable;
    }

    public void adaptiveEnable(boolean adaptiveEnable) {
        this.adaptiveEnable = adaptiveEnable;
    }

    @Override
    public String toString() {
        return "RecorderConfig{" +
                "backupCount=" + backupCount +
                ", timingArrSize=" + timingArrSize +
                ", timingMapSize=" + timingMapSize +
                ", adaptiveEnable=" + adaptiveEnable +
                '}';
    }

    public static RecorderConfig loadRecorderConfig() {
        final RecorderConfig config = new RecorderConfig();
        config.backupCount(getInt(BACKUP_COUNT, 1));
        config.timingArrSize(getInt(SIZE_TIMING_ARR, 1024));
        config.timingMapSize(getInt(SIZE_TIMING_MAP, 128));
        config.adaptiveEnable(getBoolean(ADAPTIVE_ENABLE, true));
        return config;
    }
}
