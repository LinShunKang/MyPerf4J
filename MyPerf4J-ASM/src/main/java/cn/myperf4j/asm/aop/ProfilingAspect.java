package cn.myperf4j.asm.aop;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.core.MethodTagMaintainer;
import cn.myperf4j.core.recorder.Recorder;
import cn.myperf4j.core.recorder.RecorderMaintainer;

import java.lang.reflect.Method;

/**
 * Created by LinShunkang on 2018/4/15
 */
public final class ProfilingAspect {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProfilingAspect.class);

    private static final MethodTagMaintainer METHOD_TAG_MAINTAINER = MethodTagMaintainer.getInstance();

    private static final RecorderMaintainer RECORDER_MAINTAINER = RecorderMaintainer.getInstance();

    private ProfilingAspect() {
        //empty
    }

    public static void profiling(final long startNanos, final int methodTagId) {
        try {
            //已注入该方法调用的 methodTagId 对应 Recorder 恒非空，但稳妥起见还是加个判空
            final Recorder recorder = RECORDER_MAINTAINER.getRecorder(methodTagId);
            if (recorder != null) {
                recorder.recordTime(startNanos, System.nanoTime());
            }
        } catch (Throwable t) {
            LOGGER.error("profiling({}, {})", startNanos, methodTagId, t);
        }
    }

    //InvocationHandler.invoke(Object proxy, Method method, Object[] args)
    public static void profiling(final long startNanos, final Method method) {
        try {
            Recorder recorder;
            final int methodTagId = METHOD_TAG_MAINTAINER.addMethodTag(method);
            if (methodTagId >= 0 && (recorder = getRecorder(methodTagId)) != null) {
                recorder.recordTime(startNanos, System.nanoTime());
            }
        } catch (Throwable t) {
            LOGGER.error("profiling({}, {})", startNanos, method, t);
        }
    }

    private static Recorder getRecorder(final int methodTagId) {
        final Recorder recorder = RECORDER_MAINTAINER.getRecorder(methodTagId);
        if (recorder != null) {
            return recorder;
        }

        synchronized (ProfilingAspect.class) {
            final Recorder newRec = RECORDER_MAINTAINER.getRecorder(methodTagId);
            if (newRec != null) {
                return newRec;
            }

            RECORDER_MAINTAINER.addRecorder(methodTagId);
            return RECORDER_MAINTAINER.getRecorder(methodTagId);
        }
    }
}
