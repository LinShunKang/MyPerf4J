package cn.myperf4j.asm.aop;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;

import java.util.HashSet;
import java.util.Set;

import static cn.myperf4j.base.config.ProfilingFilter.isNeedInjectAnnotation;
import static java.util.Collections.emptySet;
import static org.objectweb.asm.Opcodes.ACC_ABSTRACT;
import static org.objectweb.asm.Opcodes.ACC_BRIDGE;
import static org.objectweb.asm.Opcodes.ACC_NATIVE;
import static org.objectweb.asm.Opcodes.ACC_SYNTHETIC;
import static org.objectweb.asm.Opcodes.ASM9;

/**
 * Created by LinShunkang on 2026/12/27
 */
public class AnnotationProbeClassVisitor extends ClassVisitor {

    private static final int SKIP_METHOD_ACCESS = ACC_ABSTRACT | ACC_NATIVE | ACC_BRIDGE | ACC_SYNTHETIC;

    private final MethodAnnotationProbe methodProbe;

    private boolean classMatched;

    private Set<String> matchedMethods;

    public AnnotationProbeClassVisitor() {
        super(ASM9);
        this.methodProbe = new MethodAnnotationProbe();
    }

    @Override
    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
        if (!classMatched && isNeedInjectAnnotation(descriptor)) {
            classMatched = true;
        }
        return null;
    }

    @Override
    public MethodVisitor visitMethod(int access,
                                     String name,
                                     String descriptor,
                                     String signature,
                                     String[] exceptions) {
        if (classMatched
                || (access & SKIP_METHOD_ACCESS) != 0
                || "<init>".equals(name)
                || "<clinit>".equals(name)) {
            return null;
        }
        return methodProbe.methodName(name).methodDesc(descriptor);
    }

    public boolean isMatched() {
        return classMatched || (matchedMethods != null && !matchedMethods.isEmpty());
    }

    public boolean classMatched() {
        return classMatched;
    }

    public Set<String> matchedMethods() {
        return matchedMethods != null ? matchedMethods : emptySet();
    }

    private final class MethodAnnotationProbe extends MethodVisitor {

        private String methodName = "";

        private String methodDesc = "";

        MethodAnnotationProbe() {
            super(ASM9);
        }

        public MethodAnnotationProbe methodName(String methodName) {
            this.methodName = methodName;
            return this;
        }

        public MethodAnnotationProbe methodDesc(String methodDesc) {
            this.methodDesc = methodDesc;
            return this;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            if (isNeedInjectAnnotation(descriptor)) {
                if (matchedMethods == null) {
                    matchedMethods = new HashSet<>(4);
                }
                matchedMethods.add(methodName + methodDesc);
            }
            return null;
        }
    }
}
