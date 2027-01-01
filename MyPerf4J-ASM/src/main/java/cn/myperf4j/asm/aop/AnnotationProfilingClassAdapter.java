package cn.myperf4j.asm.aop;

import cn.myperf4j.base.config.ProfilingFilter;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.TypeDescUtils;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;

import java.util.Objects;
import java.util.Set;

import static cn.myperf4j.asm.util.ClassUtils.isInvocationHandler;
import static cn.myperf4j.asm.util.ClassUtils.isInvocationHandlerMethod;
import static cn.myperf4j.base.config.ProfilingFilter.isNeedInjectAnnotation;

/**
 * Created by LinShunkang on 2026/07/05
 */
public class AnnotationProfilingClassAdapter extends AbstractClassAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger(AnnotationProfilingClassAdapter.class);

    private final Set<String> annotatedMethods;

    private boolean classAnnotated;

    private boolean isInvocationHandler;

    public AnnotationProfilingClassAdapter(ClassVisitor cv,
                                           String innerClassName,
                                           boolean classAnnotated,
                                           Set<String> annotatedMethods) {
        super(cv, innerClassName);
        Objects.requireNonNull(annotatedMethods, "annotatedMethods is null");
        this.classAnnotated = classAnnotated;
        this.annotatedMethods = annotatedMethods;
    }

    @Override
    public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
        super.visit(version, access, name, signature, superName, interfaces);
        this.isInvocationHandler = isInvocationHandler(interfaces);
    }

    @Override
    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
        if (!classAnnotated && isNeedInjectAnnotation(descriptor)) {
            classAnnotated = true;
        }
        return super.visitAnnotation(descriptor, visible);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
        if (isInterface || !isNeedVisit(access, name) || (!classAnnotated && !annotatedMethods.contains(name + desc))) {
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
            LOGGER.debug("visitMethod({}, {}, {}, {}, {}), class={}",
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
