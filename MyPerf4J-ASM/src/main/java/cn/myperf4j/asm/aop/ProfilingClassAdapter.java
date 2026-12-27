package cn.myperf4j.asm.aop;

import cn.myperf4j.base.config.ProfilingFilter;
import cn.myperf4j.base.util.Logger;
import cn.myperf4j.base.util.TypeDescUtils;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;

import java.util.Arrays;

import static cn.myperf4j.asm.util.ClassUtils.isInvocationHandler;
import static cn.myperf4j.asm.util.ClassUtils.isInvocationHandlerMethod;

/**
 * Created by LinShunkang on 2018/4/15
 */
public class ProfilingClassAdapter extends AbstractClassAdapter {

    private boolean isInvocationHandler;

    public ProfilingClassAdapter(final ClassVisitor cv, String innerClassName) {
        super(cv, innerClassName);
    }

    @Override
    public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
        super.visit(version, access, name, signature, superName, interfaces);
        this.isInvocationHandler = isInvocationHandler(interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
        if (isInterface || !isNeedVisit(access, name)) {
            return super.visitMethod(access, name, desc, signature, exceptions);
        }

        final String classMethodName = simpleClassName + "." + name;
        if (ProfilingFilter.isNotNeedInjectMethod(classMethodName)) {
            return super.visitMethod(access, name, desc, signature, exceptions);
        }

        final String desc4Human = TypeDescUtils.getMethodParamsDesc(desc);
        if (ProfilingFilter.isNotNeedInjectMethod(classMethodName + desc4Human)) {
            return super.visitMethod(access, name, desc, signature, exceptions);
        }

        final MethodVisitor mv = cv.visitMethod(access, name, desc, signature, exceptions);
        if (mv == null) {
            return null;
        }

        if (Logger.isDebugEnable()) {
            Logger.debug("ProfilingClassAdapter.visitMethod(" + access + ", " + name + ", " + desc + ", "
                    + signature + ", " + Arrays.toString(exceptions) + "), innerClassName=" + innerClassName);
        }

        if (isInvocationHandler && isInvocationHandlerMethod(name, desc)) {
            return new ProfilingDynamicMethodVisitor(access, name, desc, mv);
        } else {
            return new ProfilingMethodVisitor(access, name, desc, mv, innerClassName, fullClassName, simpleClassName,
                    classLevel, desc4Human);
        }
    }
}
