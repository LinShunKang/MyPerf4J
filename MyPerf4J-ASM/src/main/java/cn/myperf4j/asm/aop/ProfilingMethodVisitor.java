package cn.myperf4j.asm.aop;

import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.core.MethodTagMaintainer;
import cn.myperf4j.core.recorder.RecorderMaintainer;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;

import static org.objectweb.asm.Type.LONG_TYPE;

/**
 * Created by LinShunkang on 2018/4/15
 */
public class ProfilingMethodVisitor extends AdviceAdapter {

    private static final String PROFILING_ASPECT_INNER_NAME = Type.getInternalName(ProfilingAspect.class);

    private static final MethodTagMaintainer METHOD_TAG_MAINTAINER = MethodTagMaintainer.getInstance();

    private static final RecorderMaintainer RECORDER_MAINTAINER = RecorderMaintainer.getInstance();

    private static final MetricsConfig METRICS_CONF = ProfilingConfig.metricsConfig();

    private final int methodTagId;

    private int startTimeIdentifier;

    public ProfilingMethodVisitor(int access,
                                  String name,
                                  String desc,
                                  MethodVisitor mv,
                                  String fullClassName,
                                  String simpleClassName,
                                  String classLevel,
                                  String humanMethodDesc) {
        super(ASM9, mv, access, name, desc);
        this.methodTagId = METHOD_TAG_MAINTAINER.addMethodTag(
                getMethodTag(fullClassName, simpleClassName, classLevel, name, humanMethodDesc));
    }

    private MethodTag getMethodTag(String fullClassName,
                                   String simpleClassName,
                                   String classLevel,
                                   String methodName,
                                   String humanMethodDesc) {
        final String methodParamDesc = METRICS_CONF.showMethodParams() ? humanMethodDesc : "";
        return MethodTag.getGeneralInstance(fullClassName, simpleClassName, classLevel, methodName, methodParamDesc);
    }

    @Override
    protected void onMethodEnter() {
        if (profiling()) {
            RECORDER_MAINTAINER.addRecorder(methodTagId);

            mv.visitMethodInsn(INVOKESTATIC, "java/lang/System", "nanoTime", "()J", false);
            startTimeIdentifier = newLocal(LONG_TYPE);
            mv.visitVarInsn(LSTORE, startTimeIdentifier);
        }
    }

    @Override
    protected void onMethodExit(int opcode) {
        if (profiling() && (IRETURN <= opcode && opcode <= RETURN || opcode == ATHROW)) {
            mv.visitVarInsn(LLOAD, startTimeIdentifier);
            mv.visitLdcInsn(methodTagId);
            mv.visitMethodInsn(INVOKESTATIC, PROFILING_ASPECT_INNER_NAME, "profiling", "(JI)V", false);
        }
    }

    private boolean profiling() {
        return methodTagId >= 0;
    }
}
