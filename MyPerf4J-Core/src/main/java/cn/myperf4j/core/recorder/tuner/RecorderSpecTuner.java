package cn.myperf4j.core.recorder.tuner;

import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.config.RecorderConfig;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.core.recorder.Recorder;
import cn.myperf4j.core.recorder.RecorderSpec;

/**
 * Created by LinShunkang on 2026/12/28
 */
final class RecorderSpecTuner {

    private static final Logger LOGGER = LoggerFactory.getLogger(RecorderSpecTuner.class);

    private final int methodTagId;

    private final TimingArrayTypeTuner timingArrayTypeTuner;

    private final TimingArrayCapTuner timingArrayCapTuner;

    private final TimingMapCapTuner timingMapCapTuner;

    private volatile RecorderSpec targetSpec;

    private RecorderSpecTuner(int methodTagId, int timingArrayCap, int timingMapCap, boolean fastArray) {
        this.methodTagId = methodTagId;
        this.timingArrayTypeTuner = new TimingArrayTypeTuner(fastArray);
        this.timingArrayCapTuner = new TimingArrayCapTuner(timingArrayCap);
        this.timingMapCapTuner = new TimingMapCapTuner(timingMapCap);
        this.targetSpec = new RecorderSpec(
                timingArrayTypeTuner.isFastArray(),
                timingArrayCapTuner.capacity(),
                timingMapCapTuner.capacity()
        );
    }

    RecorderSpec targetSpec() {
        return targetSpec;
    }

    void onIdle(long curMillis) {
        final boolean fastArray = timingArrayTypeTuner.onIdle(curMillis);
        final int timingArrayCap = timingArrayCapTuner.onIdle(curMillis);
        final int timingMapCap = timingMapCapTuner.onIdle(curMillis);
        updateTargetSpec(fastArray, timingArrayCap, timingMapCap);
    }

    private void updateTargetSpec(boolean fastArray, int timingArrayCap, int timingMapCap) {
        final RecorderSpec curSpec = this.targetSpec;
        if (curSpec.isFastArray() == fastArray
                && curSpec.timingArrayCap() == timingArrayCap
                && curSpec.timingMapCap() == timingMapCap) {
            LOGGER.debug("[{}] keep spec: {}", methodTagId, curSpec);
            return;
        }

        this.targetSpec = new RecorderSpec(fastArray, timingArrayCap, timingMapCap);
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("[{}] update spec: {} -> {}", methodTagId, curSpec, targetSpec);
        }
    }

    void onActive(int timingMapSize, MethodMetrics metrics, long curMillis) {
        final boolean fastArray = timingArrayTypeTuner.onActive(metrics.getRPS(), curMillis);
        final int timingArrayCap = timingArrayCapTuner.onActive(metrics, curMillis);
        final int timingMapCap = timingMapCapTuner.onActive(timingMapSize, metrics.getTotalCount(), curMillis);
        updateTargetSpec(fastArray, timingArrayCap, timingMapCap);
    }

    static RecorderSpecTuner from(int methodTagId) {
        final RecorderConfig config = ProfilingConfig.recorderConfig();
        return new RecorderSpecTuner(methodTagId, config.timingArrSize(), config.timingMapSize(), false);
    }

    static RecorderSpecTuner from(Recorder r) {
        return new RecorderSpecTuner(r.methodTagId(), r.timingArrayCap(), r.timingMapCap(), r.isFastArray());
    }
}
