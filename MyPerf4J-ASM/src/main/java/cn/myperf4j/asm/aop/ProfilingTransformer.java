package cn.myperf4j.asm.aop;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.Set;

import static cn.myperf4j.base.config.ProfilingFilter.isNeedInject;
import static cn.myperf4j.base.config.ProfilingFilter.isNeedScanAnnotation;
import static cn.myperf4j.base.config.ProfilingFilter.isNotNeedInject;
import static cn.myperf4j.base.config.ProfilingFilter.isNotNeedInjectClassLoader;
import static org.objectweb.asm.ClassReader.EXPAND_FRAMES;
import static org.objectweb.asm.ClassReader.SKIP_CODE;
import static org.objectweb.asm.ClassReader.SKIP_DEBUG;
import static org.objectweb.asm.ClassReader.SKIP_FRAMES;
import static org.objectweb.asm.ClassWriter.COMPUTE_FRAMES;
import static org.objectweb.asm.ClassWriter.COMPUTE_MAXS;
import static org.objectweb.asm.Opcodes.ACC_INTERFACE;

/**
 * Created by LinShunkang on 2018/4/24
 */
public class ProfilingTransformer implements ClassFileTransformer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProfilingTransformer.class);

    @Override
    public byte[] transform(ClassLoader loader,
                            String className,
                            Class<?> classBeingRedefined,
                            ProtectionDomain protectionDomain,
                            byte[] classFileBuffer) {
        final String classLoaderName = getClassLoaderName(loader);
        try {
            if (isNotNeedInject(className) || (loader != null && isNotNeedInjectClassLoader(classLoaderName))) {
                return classFileBuffer;
            }

            if (isNeedInject(className)) {
                LOGGER.info("transform({}, {}, classBeingRedefined, protectionDomain, {})...",
                        classLoaderName, className, classFileBuffer.length);
                return transformWithClassAdapter(loader, className, classFileBuffer);
            }

            if (isNeedScanAnnotation(className)) {
                return transformWithAnnoClassAdapter(loader, className, classFileBuffer);
            }
        } catch (Throwable t) {
            LOGGER.error("transform({}, {}, {}, protectionDomain, {})",
                    classLoaderName, className, classBeingRedefined, classFileBuffer.length, t);
        }
        return classFileBuffer;
    }

    private String getClassLoaderName(ClassLoader classLoader) {
        return classLoader == null ? "null" : classLoader.getClass().getName();
    }

    private byte[] transformWithClassAdapter(ClassLoader loader, String className, byte[] classFileBuffer) {
        final ClassReader cr = new ClassReader(classFileBuffer);
        final ClassWriter cw = new ClassWriter(cr, computeMax(loader) ? COMPUTE_MAXS : COMPUTE_FRAMES);
        cr.accept(new ProfilingClassAdapter(cw, className), EXPAND_FRAMES);
        return cw.toByteArray();
    }

    private boolean computeMax(ClassLoader classLoader) {
        if (classLoader == null) {
            return false;
        }

        final String loaderName = classLoader.getClass().getName();
        return loaderName.equals("org.apache.catalina.loader.WebappClassLoader")
                || loaderName.equals("org.apache.catalina.loader.ParallelWebappClassLoader")
                || loaderName.equals("org.springframework.boot.loader.LaunchedURLClassLoader")
                || loaderName.equals("org.springframework.boot.loader.launch.LaunchedClassLoader")
                || loaderName.startsWith("org.apache.flink.runtime.execution.librarycache.FlinkUserCodeClassLoaders");
    }

    private byte[] transformWithAnnoClassAdapter(ClassLoader loader, String className, byte[] classFileBuffer) {
        final ClassReader cr = new ClassReader(classFileBuffer);
        if ((cr.getAccess() & ACC_INTERFACE) != 0) {
            return classFileBuffer;
        }

        final AnnotationProbeClassVisitor probe = new AnnotationProbeClassVisitor();
        cr.accept(probe, SKIP_CODE | SKIP_DEBUG | SKIP_FRAMES);
        if (!probe.isMatched()) {
            return classFileBuffer;
        }

        final boolean classMatched = probe.classMatched();
        final Set<String> matchedMethods = probe.matchedMethods();
        final ClassWriter cw = new ClassWriter(cr, computeMax(loader) ? COMPUTE_MAXS : COMPUTE_FRAMES);
        cr.accept(new AnnotationProfilingClassAdapter(cw, className, classMatched, matchedMethods), EXPAND_FRAMES);
        return cw.toByteArray();
    }
}
