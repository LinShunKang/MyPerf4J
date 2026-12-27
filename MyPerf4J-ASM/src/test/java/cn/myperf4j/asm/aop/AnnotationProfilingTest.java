package cn.myperf4j.asm.aop;

import cn.myperf4j.asm.ASMRecorderMaintainer;
import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.config.BasicConfig;
import cn.myperf4j.base.config.FilterConfig;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.config.ProfilingFilter;
import cn.myperf4j.base.config.ProfilingParams;
import cn.myperf4j.base.config.RecorderConfig;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.base.metric.exporter.MethodMetricsExporter;
import cn.myperf4j.core.MethodTagMaintainer;
import cn.myperf4j.core.recorder.Recorder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;

import static org.objectweb.asm.ClassWriter.COMPUTE_FRAMES;
import static org.objectweb.asm.Opcodes.ACC_ABSTRACT;
import static org.objectweb.asm.Opcodes.ACC_INTERFACE;
import static org.objectweb.asm.Opcodes.ACC_PRIVATE;
import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_SUPER;
import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.ARETURN;
import static org.objectweb.asm.Opcodes.ATHROW;
import static org.objectweb.asm.Opcodes.DUP;
import static org.objectweb.asm.Opcodes.GETFIELD;
import static org.objectweb.asm.Opcodes.IADD;
import static org.objectweb.asm.Opcodes.ICONST_1;
import static org.objectweb.asm.Opcodes.ILOAD;
import static org.objectweb.asm.Opcodes.INVOKESPECIAL;
import static org.objectweb.asm.Opcodes.IRETURN;
import static org.objectweb.asm.Opcodes.NEW;
import static org.objectweb.asm.Opcodes.PUTFIELD;
import static org.objectweb.asm.Opcodes.RETURN;
import static org.objectweb.asm.Opcodes.V1_8;

/**
 * Created by LinShunkang on 2026/12/26
 */
public class AnnotationProfilingTest {

    private static final String TARGET_ANNO_NAME = "sample.anno.TargetProfile";

    private static final String TARGET_ANNO_DESC = "Lsample/anno/TargetProfile;";

    private static final String CLASS_RETENTION_ANNO_NAME = "sample.anno.ClassRetentionProfile";

    private static final String CLASS_RETENTION_ANNO_DESC = "Lsample/anno/ClassRetentionProfile;";

    private static final String UNRELATED_ANNO_DESC = "Lsample/anno/UnrelatedAnno;";

    static {
        initConfigsBeforeClassLoad();
    }

    private static void initConfigsBeforeClassLoad() {
        if (ProfilingConfig.basicConfig() == null) {
            ProfilingConfig.basicConfig(new BasicConfig());
        }

        if (ProfilingConfig.metricsConfig() == null) {
            final MetricsConfig metricsConfig = new MetricsConfig();
            metricsConfig.showMethodParams(true);
            ProfilingConfig.metricsConfig(metricsConfig);
        }

        if (ProfilingConfig.filterConfig() == null) {
            final FilterConfig filterConfig = new FilterConfig();
            filterConfig.excludePrivateMethod(true);
            ProfilingConfig.filterConfig(filterConfig);
        }

        if (ProfilingConfig.recorderConfig() == null) {
            final RecorderConfig recorderConfig = new RecorderConfig();
            recorderConfig.backupCount(1);
            recorderConfig.timingArrSize(1024);
            recorderConfig.timingMapSize(32);
            recorderConfig.commonProfilingParams(ProfilingParams.of(1024, 32));
            ProfilingConfig.recorderConfig(recorderConfig);
        }
    }

    @BeforeAll
    public static void setUpEnvironment() {
        ProfilingFilter.addAllExcludePackage(Collections.emptyList());
        ProfilingFilter.addAllIncludePackage(Collections.emptyList());
        ProfilingFilter.addAllAnnotationScanPackages(Collections.singletonList("sample.anno"));
        ProfilingFilter.addIncludeAnnotation(TARGET_ANNO_NAME);
        ProfilingFilter.addIncludeAnnotation(CLASS_RETENTION_ANNO_NAME);

        final ASMRecorderMaintainer maintainer = ASMRecorderMaintainer.getInstance();
        try {
            maintainer.getRecorder(0);
        } catch (NullPointerException ignored) {
            Assertions.assertTrue(maintainer.initial(new NoOpExporter(), 1));
        }
    }

    @Test
    public void testFastSkipUnannotatedClassAndAnnotatedInterface() {
        final ProfilingTransformer transformer = new ProfilingTransformer();
        final MethodTagMaintainer tagMaintainer = MethodTagMaintainer.getInstance();
        final int beforeCount = tagMaintainer.getMethodTagCount();

        final String plainClass = "sample/anno/PlainUnannotatedService";
        final byte[] plainBytes = buildPlainServiceBytes(plainClass);
        final byte[] plainResult = transformer.transform(
                getClass().getClassLoader(), plainClass, null, null, plainBytes);
        Assertions.assertSame(plainBytes, plainResult);
        Assertions.assertEquals(beforeCount, tagMaintainer.getMethodTagCount());

        final String interfaceName = "sample/anno/AnnotatedServiceApi";
        final byte[] interfaceBytes = buildAnnotatedInterfaceBytes(interfaceName);
        final byte[] interfaceResult = transformer.transform(
                getClass().getClassLoader(), interfaceName, null, null, interfaceBytes);
        Assertions.assertSame(interfaceBytes, interfaceResult);
        Assertions.assertEquals(beforeCount, tagMaintainer.getMethodTagCount());
    }

    @Test
    public void testClassLevelAnnotationWeavingAndMethodFiltering() throws Exception {
        final ProfilingTransformer transformer = new ProfilingTransformer();
        final MethodTagMaintainer tagMaintainer = MethodTagMaintainer.getInstance();
        final int startTagId = tagMaintainer.getMethodTagCount();

        final String innerName = "sample/anno/ClassAnnotatedService";
        final byte[] rawBytes = buildClassAnnotatedServiceBytes(innerName);
        final byte[] transformed = transformer.transform(
                getClass().getClassLoader(), innerName, null, null, rawBytes);
        Assertions.assertNotSame(rawBytes, transformed);
        Assertions.assertEquals(startTagId + 2, tagMaintainer.getMethodTagCount());

        final MethodTag computeTag = tagMaintainer.getMethodTag(startTagId);
        final MethodTag formatTag = tagMaintainer.getMethodTag(startTagId + 1);
        Assertions.assertEquals("ClassAnnotatedService", computeTag.getSimpleClassName());
        Assertions.assertEquals("compute", computeTag.getMethodName());
        Assertions.assertEquals("(int)", computeTag.getMethodParamDesc());
        Assertions.assertEquals("format", formatTag.getMethodName());
        Assertions.assertEquals("(String)", formatTag.getMethodParamDesc());

        final Class<?> clazz = new TestByteClassLoader().define(innerName.replace('/', '.'), transformed);
        final Object instance = clazz.getDeclaredConstructor().newInstance();
        final Method computeMethod = clazz.getMethod("compute", int.class);
        final Method formatMethod = clazz.getMethod("format", String.class);
        final Method setNameMethod = clazz.getMethod("setName", String.class);
        final Method getNameMethod = clazz.getMethod("getName");

        for (int i = 0; i < 4; ++i) {
            Assertions.assertEquals(i + 1, computeMethod.invoke(instance, i));
        }
        for (int i = 0; i < 2; ++i) {
            Assertions.assertEquals("ok", formatMethod.invoke(instance, "ok"));
        }
        setNameMethod.invoke(instance, "myperf");
        Assertions.assertEquals("myperf", getNameMethod.invoke(instance));
        Assertions.assertEquals("ClassAnnotatedService", instance.toString());

        Assertions.assertEquals(4L, countRecordedCalls(startTagId));
        Assertions.assertEquals(2L, countRecordedCalls(startTagId + 1));
    }

    @Test
    public void testMethodLevelAnnotationWeavingWithoutLeakingTagIds() throws Exception {
        final ProfilingTransformer transformer = new ProfilingTransformer();
        final MethodTagMaintainer tagMaintainer = MethodTagMaintainer.getInstance();
        final int startTagId = tagMaintainer.getMethodTagCount();

        final String innerName = "sample/anno/MethodAnnotatedService";
        final byte[] rawBytes = buildMethodAnnotatedServiceBytes(innerName);
        final byte[] transformed = transformer.transform(
                getClass().getClassLoader(), innerName, null, null, rawBytes);
        Assertions.assertNotSame(rawBytes, transformed);
        Assertions.assertEquals(startTagId + 2, tagMaintainer.getMethodTagCount());

        final MethodTag runtimeTag = tagMaintainer.getMethodTag(startTagId);
        final MethodTag classRetentionTag = tagMaintainer.getMethodTag(startTagId + 1);
        Assertions.assertEquals("runtimeAnnotatedWork", runtimeTag.getMethodName());
        Assertions.assertEquals("classRetentionWork", classRetentionTag.getMethodName());

        final Class<?> clazz = new TestByteClassLoader().define(innerName.replace('/', '.'), transformed);
        final Object instance = clazz.getDeclaredConstructor().newInstance();
        final Method unannotated = clazz.getMethod("unannotatedWork", int.class);
        final Method unrelated = clazz.getMethod("unrelatedAnnotatedWork", int.class);
        final Method runtimeAnnotated = clazz.getMethod("runtimeAnnotatedWork", int.class);
        final Method classRetAnnotated = clazz.getMethod("classRetentionWork", int.class);
        final Method getTitle = clazz.getMethod("getTitle");

        for (int i = 0; i < 10; ++i) {
            unannotated.invoke(instance, i);
            unrelated.invoke(instance, i);
            getTitle.invoke(instance);
        }
        for (int i = 0; i < 5; ++i) {
            Assertions.assertEquals(i + 1, runtimeAnnotated.invoke(instance, i));
        }
        for (int i = 0; i < 3; ++i) {
            Assertions.assertEquals(i + 1, classRetAnnotated.invoke(instance, i));
        }

        Assertions.assertEquals(5L, countRecordedCalls(startTagId));
        Assertions.assertEquals(3L, countRecordedCalls(startTagId + 1));
    }

    @Test
    public void testOverloadedMethodsOnlyAnnotatedOverloadInstrumented() throws Exception {
        final ProfilingTransformer transformer = new ProfilingTransformer();
        final MethodTagMaintainer tagMaintainer = MethodTagMaintainer.getInstance();
        final int startTagId = tagMaintainer.getMethodTagCount();

        final String innerName = "sample/anno/OverloadedMethodService";
        final byte[] rawBytes = buildOverloadedMethodServiceBytes(innerName);
        final byte[] transformed = transformer.transform(
                getClass().getClassLoader(), innerName, null, null, rawBytes);
        Assertions.assertNotSame(rawBytes, transformed);
        Assertions.assertEquals(startTagId + 1, tagMaintainer.getMethodTagCount());

        final MethodTag tag = tagMaintainer.getMethodTag(startTagId);
        Assertions.assertEquals("handle", tag.getMethodName());
        Assertions.assertEquals("(int, String)", tag.getMethodParamDesc());

        final Class<?> clazz = new TestByteClassLoader().define(innerName.replace('/', '.'), transformed);
        final Object instance = clazz.getDeclaredConstructor().newInstance();
        final Method handleInt = clazz.getMethod("handle", int.class);
        final Method handleIntString = clazz.getMethod("handle", int.class, String.class);
        final Method handleIntLong = clazz.getMethod("handle", int.class, long.class);

        for (int i = 0; i < 10; ++i) {
            handleInt.invoke(instance, i);
            handleIntLong.invoke(instance, i, 2L);
        }
        for (int i = 0; i < 6; ++i) {
            Assertions.assertEquals(i + 1, handleIntString.invoke(instance, i, "payload"));
        }

        Assertions.assertEquals(6L, countRecordedCalls(startTagId));
    }

    @Test
    public void testMethodAnnotatedExceptionExitRecordsLatency() throws Exception {
        final ProfilingTransformer transformer = new ProfilingTransformer();
        final MethodTagMaintainer tagMaintainer = MethodTagMaintainer.getInstance();
        final int startTagId = tagMaintainer.getMethodTagCount();

        final String innerName = "sample/anno/ExceptionAnnotatedService";
        final byte[] rawBytes = buildExceptionMethodServiceBytes(innerName);
        final byte[] transformed = transformer.transform(
                getClass().getClassLoader(), innerName, null, null, rawBytes);
        Assertions.assertNotSame(rawBytes, transformed);
        Assertions.assertEquals(startTagId + 1, tagMaintainer.getMethodTagCount());

        final Class<?> clazz = new TestByteClassLoader().define(innerName.replace('/', '.'), transformed);
        final Object instance = clazz.getDeclaredConstructor().newInstance();
        final Method failAlways = clazz.getMethod("failAlways");

        for (int i = 0; i < 3; ++i) {
            final InvocationTargetException ex = Assertions.assertThrows(
                    InvocationTargetException.class, () -> failAlways.invoke(instance));
            Assertions.assertTrue(ex.getCause() instanceof IllegalStateException);
        }
        Assertions.assertEquals(3L, countRecordedCalls(startTagId));
    }

    private static long countRecordedCalls(int methodTagId) {
        final Recorder recorder = ASMRecorderMaintainer.getInstance().getRecorder(methodTagId);
        Assertions.assertNotNull(recorder);
        Assertions.assertTrue(recorder.hasRecord());
        try (LongBuf buf = new LongBuf(recorder.getDiffCount())) {
            return recorder.fillSortedRecords(buf);
        }
    }

    private static byte[] buildPlainServiceBytes(String innerName) {
        final ClassWriter cw = new ClassWriter(COMPUTE_FRAMES);
        cw.visit(V1_8, ACC_PUBLIC | ACC_SUPER, innerName, null, "java/lang/Object", null);
        emitDefaultConstructor(cw);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "work", "(I)I", null, true);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildAnnotatedInterfaceBytes(String innerName) {
        final ClassWriter cw = new ClassWriter(COMPUTE_FRAMES);
        cw.visit(V1_8, ACC_PUBLIC | ACC_INTERFACE | ACC_ABSTRACT, innerName, null, "java/lang/Object", null);
        cw.visitAnnotation(TARGET_ANNO_DESC, true).visitEnd();
        final MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, "defaultWork", "(I)I", null, null);
        mv.visitAnnotation(TARGET_ANNO_DESC, true).visitEnd();
        mv.visitCode();
        mv.visitVarInsn(ILOAD, 1);
        mv.visitInsn(IRETURN);
        mv.visitMaxs(1, 2);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildClassAnnotatedServiceBytes(String innerName) {
        final ClassWriter cw = new ClassWriter(COMPUTE_FRAMES);
        cw.visit(V1_8, ACC_PUBLIC | ACC_SUPER, innerName, null, "java/lang/Object", null);
        cw.visitAnnotation(TARGET_ANNO_DESC, true).visitEnd();

        final FieldVisitor fv = cw.visitField(ACC_PRIVATE, "name", "Ljava/lang/String;", null, null);
        fv.visitEnd();

        emitDefaultConstructor(cw);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "compute", "(I)I", null, true);
        emitIdentityStringMethod(cw, "format");
        emitGetter(cw, innerName, "name", "getName", null);
        emitSetter(cw, innerName, "name", "setName");
        emitIntIncrementMethod(cw, ACC_PRIVATE, "secretHelper", "(I)I", null, true);
        emitConstantStringMethod(cw, "toString", "ClassAnnotatedService");

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildMethodAnnotatedServiceBytes(String innerName) {
        final ClassWriter cw = new ClassWriter(COMPUTE_FRAMES);
        cw.visit(V1_8, ACC_PUBLIC | ACC_SUPER, innerName, null, "java/lang/Object", null);
        cw.visitAnnotation(UNRELATED_ANNO_DESC, true).visitEnd();

        final FieldVisitor fv = cw.visitField(ACC_PRIVATE, "title", "Ljava/lang/String;", null, null);
        fv.visitEnd();

        emitDefaultConstructor(cw);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "unannotatedWork", "(I)I", null, true);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "unrelatedAnnotatedWork", "(I)I", UNRELATED_ANNO_DESC, true);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "runtimeAnnotatedWork", "(I)I", TARGET_ANNO_DESC, true);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "classRetentionWork", "(I)I", CLASS_RETENTION_ANNO_DESC, false);
        emitGetter(cw, innerName, "title", "getTitle", TARGET_ANNO_DESC);

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildOverloadedMethodServiceBytes(String innerName) {
        final ClassWriter cw = new ClassWriter(COMPUTE_FRAMES);
        cw.visit(V1_8, ACC_PUBLIC | ACC_SUPER, innerName, null, "java/lang/Object", null);
        emitDefaultConstructor(cw);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "handle", "(I)I", null, true);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "handle", "(ILjava/lang/String;)I", TARGET_ANNO_DESC, true);
        emitIntIncrementMethod(cw, ACC_PUBLIC, "handle", "(IJ)I", null, true);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildExceptionMethodServiceBytes(String innerName) {
        final ClassWriter cw = new ClassWriter(COMPUTE_FRAMES);
        cw.visit(V1_8, ACC_PUBLIC | ACC_SUPER, innerName, null, "java/lang/Object", null);
        emitDefaultConstructor(cw);

        final MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, "failAlways", "()V", null, null);
        mv.visitAnnotation(TARGET_ANNO_DESC, true).visitEnd();
        mv.visitCode();
        mv.visitTypeInsn(NEW, "java/lang/IllegalStateException");
        mv.visitInsn(DUP);
        mv.visitLdcInsn("expected failure");
        mv.visitMethodInsn(INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V", false);
        mv.visitInsn(ATHROW);
        mv.visitMaxs(3, 1);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void emitDefaultConstructor(ClassWriter cw) {
        final MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    private static void emitIntIncrementMethod(ClassWriter cw,
                                               int access,
                                               String name,
                                               String desc,
                                               String annoDesc,
                                               boolean visible) {
        final MethodVisitor mv = cw.visitMethod(access, name, desc, null, null);
        if (annoDesc != null) {
            mv.visitAnnotation(annoDesc, visible).visitEnd();
        }
        mv.visitCode();
        mv.visitVarInsn(ILOAD, 1);
        mv.visitInsn(ICONST_1);
        mv.visitInsn(IADD);
        mv.visitInsn(IRETURN);
        mv.visitMaxs(2, 4);
        mv.visitEnd();
    }

    private static void emitIdentityStringMethod(ClassWriter cw, String name) {
        final MethodVisitor mv = cw.visitMethod(
                ACC_PUBLIC, name, "(Ljava/lang/String;)Ljava/lang/String;", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 1);
        mv.visitInsn(ARETURN);
        mv.visitMaxs(1, 2);
        mv.visitEnd();
    }

    private static void emitConstantStringMethod(ClassWriter cw, String name, String constant) {
        final MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, name, "()Ljava/lang/String;", null, null);
        mv.visitCode();
        mv.visitLdcInsn(constant);
        mv.visitInsn(ARETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    private static void emitGetter(ClassWriter cw,
                                   String owner,
                                   String fieldName,
                                   String getterName,
                                   String annoDesc) {
        final MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, getterName, "()Ljava/lang/String;", null, null);
        if (annoDesc != null) {
            mv.visitAnnotation(annoDesc, true).visitEnd();
        }
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, owner, fieldName, "Ljava/lang/String;");
        mv.visitInsn(ARETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    private static void emitSetter(ClassWriter cw, String owner, String fieldName, String setterName) {
        final MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, setterName, "(Ljava/lang/String;)V", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 1);
        mv.visitFieldInsn(PUTFIELD, owner, fieldName, "Ljava/lang/String;");
        mv.visitInsn(RETURN);
        mv.visitMaxs(2, 2);
        mv.visitEnd();
    }

    private static final class TestByteClassLoader extends ClassLoader {

        TestByteClassLoader() {
            super(AnnotationProfilingTest.class.getClassLoader());
        }

        Class<?> define(String binaryName, byte[] classBytes) {
            return defineClass(binaryName, classBytes, 0, classBytes.length);
        }
    }

    private static final class NoOpExporter implements MethodMetricsExporter {

        @Override
        public void beforeProcess(long processId, long startMillis, long stopMillis) {
            //empty
        }

        @Override
        public void process(MethodMetrics metrics, long processId, long startMillis, long stopMillis) {
            //empty
        }

        @Override
        public void afterProcess(long processId, long startMillis, long stopMillis) {
            //empty
        }
    }
}
