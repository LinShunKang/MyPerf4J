package cn.myperf4j.core.recorder.tuner;

import cn.myperf4j.base.annotation.VisibleForTesting;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.core.recorder.Recorder;
import cn.myperf4j.core.recorder.RecorderSpec;
import cn.myperf4j.core.recorder.Recorders;

import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Function;

import static cn.myperf4j.core.MethodTagMaintainer.MAX_METHOD_CNT;
import static cn.myperf4j.core.recorder.tuner.RecorderTuner.isValidTagId;

/**
 * Created by LinShunkang on 2026/12/28
 */
public final class AdaptiveRecorderTuner implements RecorderTuner {

    private final AtomicReferenceArray<RecorderSpecTuner> specTuners = new AtomicReferenceArray<>(MAX_METHOD_CNT);

    @Override
    public Recorder createRecorder(int methodTagId) {
        if (!isValidTagId(methodTagId)) {
            throw new IllegalArgumentException("Illegal argument, methodTagId=" + methodTagId);
        }

        final RecorderSpecTuner specTuner = specTuner(methodTagId, RecorderSpecTuner::from, methodTagId);
        return new Recorder(methodTagId, specTuner.targetSpec());
    }

    private <T> RecorderSpecTuner specTuner(int methodTagId, Function<T, RecorderSpecTuner> generator, T t) {
        final RecorderSpecTuner existing = specTuners.get(methodTagId);
        if (existing != null) {
            return existing;
        }

        final RecorderSpecTuner created = generator.apply(t);
        return specTuners.compareAndSet(methodTagId, null, created) ? created : specTuners.get(methodTagId);
    }

    @Override
    public void onActiveSlice(Recorder recorder, MethodMetrics metrics, long curMillis) {
        if (recorder == null || metrics == null || curMillis <= 0L) {
            throw new IllegalArgumentException("Illegal argument, recorder=" + recorder
                    + ", metrics=" + metrics + ", curMillis=" + curMillis);
        }

        final int methodTagId = recorder.methodTagId();
        if (!isValidTagId(methodTagId)) {
            throw new IllegalArgumentException("Illegal methodTagId=" + methodTagId);
        }

        final RecorderSpecTuner specTuner = specTuner(methodTagId, RecorderSpecTuner::from, recorder);
        specTuner.onActive(recorder.timingMapSize(), metrics, curMillis);
    }

    @Override
    public void onIdleSlice(Recorder recorder, long curMillis) {
        if (recorder == null || curMillis <= 0L) {
            throw new IllegalArgumentException("Illegal argument, recorder=" + recorder + ", curMillis=" + curMillis);
        }

        final int methodTagId = recorder.methodTagId();
        if (!isValidTagId(methodTagId)) {
            throw new IllegalArgumentException("Illegal methodTagId=" + methodTagId);
        }
        specTuner(methodTagId, RecorderSpecTuner::from, recorder).onIdle(curMillis);
    }

    @Override
    public void reconcileOrReset(Recorders recorders) {
        if (recorders.isWriting()) {
            return;
        }

        for (int i = 0; i < recorders.getRecorderCount(); ++i) {
            if (recorders.isWriting()) {
                return;
            }

            final Recorder recorder = recorders.getRecorder(i);
            if (recorder == null) {
                continue;
            }

            final int methodTagId = recorder.methodTagId();
            final RecorderSpecTuner specTuner = specTuner(methodTagId, RecorderSpecTuner::from, recorder);
            final RecorderSpec targetSpec = specTuner.targetSpec();
            if (!targetSpec.matches(recorder)) {
                recorders.replaceRecorder(i, new Recorder(methodTagId, targetSpec));
                continue;
            }
            recorder.resetRecord();
        }
        recorders.setNeedsReset(false);
    }

    @VisibleForTesting
    RecorderSpec getTargetSpec(int methodTagId) {
        return specTuner(methodTagId).targetSpec();
    }

    @VisibleForTesting
    RecorderSpecTuner specTuner(int methodTagId) {
        if (!isValidTagId(methodTagId)) {
            throw new IllegalArgumentException("Illegal methodTagId=" + methodTagId);
        }
        return specTuners.get(methodTagId);
    }
}
