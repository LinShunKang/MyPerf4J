package cn.myperf4j.asm.aop;

import cn.myperf4j.asm.ASMRecorderMaintainer;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.config.ProfilingParams;
import cn.myperf4j.base.config.RecorderConfig;
import cn.myperf4j.base.util.Logger;
import cn.myperf4j.core.MethodTagMaintainer;
import cn.myperf4j.core.recorder.Recorder;

import java.lang.reflect.Method;

/**
 * Created by LinShunkang on 2018/4/15
 */
public final class ProfilingAspect {

    private static final MethodTagMaintainer methodTagMaintainer = MethodTagMaintainer.getInstance();

    private static final ASMRecorderMaintainer recorderMaintainer = ASMRecorderMaintainer.getInstance();

    private ProfilingAspect() {
        //empty
    }

    public static void profiling(final long startNanos, final int methodTagId) {
        try {
            //已注入该方法调用的 methodTagId 对应 Recorder 恒非空，所以不需要判空
            recorderMaintainer.getRecorder(methodTagId).recordTime(startNanos, System.nanoTime());
        } catch (Throwable t) {
            Logger.error("ProfilingAspect.profiling(" + startNanos + ", " + methodTagId + ")", t);
        }
    }

    //InvocationHandler.invoke(Object proxy, Method method, Object[] args)
    public static void profiling(final long startNanos, final Method method) {
        try {
            final int methodTagId = methodTagMaintainer.addMethodTag(method);
            if (methodTagId >= 0) {
                final Recorder recorder = getRecorder(methodTagId, method);
                recorder.recordTime(startNanos, System.nanoTime());
            }
        } catch (Throwable t) {
            Logger.error("ProfilingAspect.profiling(" + startNanos + ", " + method + ")", t);
        }
    }

    private static Recorder getRecorder(final int methodTagId, final Method method) {
        final Recorder recorder = recorderMaintainer.getRecorder(methodTagId);
        if (recorder != null) {
            return recorder;
        }

        synchronized (ProfilingAspect.class) {
            final Recorder newRec = recorderMaintainer.getRecorder(methodTagId);
            if (newRec != null) {
                return newRec;
            }

            final RecorderConfig recorderConf = ProfilingConfig.recorderConfig();
            final ProfilingParams params = recorderConf != null
                    ? recorderConf.getProfilingParam(resolveMethodKey(method))
                    : ProfilingParams.of(1024, 32);
            recorderMaintainer.addRecorder(methodTagId, params);
            return recorderMaintainer.getRecorder(methodTagId);
        }
    }

    private static String resolveMethodKey(final Method method) {
        return method.getDeclaringClass().getName().replace('.', '/') + '/' + method.getName();
    }
}
