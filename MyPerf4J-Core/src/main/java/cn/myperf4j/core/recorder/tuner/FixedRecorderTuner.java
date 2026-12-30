package cn.myperf4j.core.recorder.tuner;

import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.config.RecorderConfig;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.core.recorder.Recorder;
import cn.myperf4j.core.recorder.Recorders;

import static cn.myperf4j.core.recorder.tuner.RecorderTuner.isValidTagId;

/**
 * Created by LinShunkang on 2026/12/28
 */
public final class FixedRecorderTuner implements RecorderTuner {

    public static final FixedRecorderTuner FIXED_RECORDER_TUNER = new FixedRecorderTuner();

    private FixedRecorderTuner() {
        // empty
    }

    @Override
    public Recorder createRecorder(int methodTagId) {
        if (!isValidTagId(methodTagId)) {
            throw new IllegalArgumentException("Illegal argument, methodTagId=" + methodTagId);
        }

        final RecorderConfig config = ProfilingConfig.recorderConfig();
        return new Recorder(methodTagId, config.timingArrSize(), config.timingMapSize());
    }

    @Override
    public void onActiveSlice(Recorder recorder, MethodMetrics metrics, long curMillis) {
        // noop
    }

    @Override
    public void onIdleSlice(Recorder recorder, long curMillis) {
        // noop
    }

    @Override
    public void reconcileOrReset(Recorders recorders) {
        if (!recorders.isWriting()) {
            recorders.resetIfNeeded();
        }
    }
}
