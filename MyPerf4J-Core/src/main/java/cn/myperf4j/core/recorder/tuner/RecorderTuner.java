package cn.myperf4j.core.recorder.tuner;

import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.core.recorder.Recorder;
import cn.myperf4j.core.recorder.Recorders;

import static cn.myperf4j.core.MethodTagMaintainer.MAX_METHOD_CNT;

/**
 * Created by LinShunkang on 2026/12/28
 */
public interface RecorderTuner {

    Recorder createRecorder(int methodTagId);

    void onActiveSlice(Recorder recorder, MethodMetrics metrics, long curMillis);

    void onIdleSlice(Recorder recorder, long curMillis);

    void reconcileOrReset(Recorders recorders);

    static boolean isValidTagId(int methodTagId) {
        return 0 <= methodTagId && methodTagId < MAX_METHOD_CNT;
    }
}
