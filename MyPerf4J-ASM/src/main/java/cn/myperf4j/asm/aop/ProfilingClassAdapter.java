package cn.myperf4j.asm.aop;

import cn.myperf4j.base.config.ProfilingFilter;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.TypeDescUtils;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;

import static cn.myperf4j.asm.util.ClassUtils.isInvocationHandler;
import static cn.myperf4j.asm.util.ClassUtils.isInvocationHandlerMethod;

/**
 * Created by LinShunkang on 2018/4/15
 */
public class ProfilingClassAdapter extends AbstractClassAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProfilingClassAdapter.class);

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

        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("visitMethod({}, {}, {}, {}, {}), innerClassName={}",
                    access, name, desc, signature, exceptions, innerClassName);
        }

        if (isInvocationHandler && isInvocationHandlerMethod(name, desc)) {
            return new ProfilingDynamicMethodVisitor(access, name, desc, mv);
        } else {
            return new ProfilingMethodVisitor(access, name, desc, mv, fullClassName, simpleClassName, classLevel,
                    desc4Human);
        }
    }
}
