package cn.myperf4j.bench;

import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.config.MetricsConfig;
import cn.myperf4j.base.config.ProfilingConfig;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.core.AbstractMethodTagMaintainer;
import cn.myperf4j.core.MethodTagMaintainer;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static cn.myperf4j.base.util.TypeDescUtils.getMethodParamsDesc;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.openjdk.jmh.annotations.Mode.AverageTime;

/**
 * Created by LinShunkang on 2026/12/26
 * <p>
 * # JMH version: 1.37
 * # VM version: JDK 25.0.2, Java HotSpot(TM) 64-Bit Server VM, 25.0.2+10-LTS-69
 * # VM invoker: /Users/linshunkang/.sdkman/candidates/java/25.0.2-oracle/bin/java
 * # VM options: -server -Xmx2G -Xms2G
 * <p>
 * 1 Thread (AverageTime, ns/op):
 * Benchmark                                                   (scenario)  Mode  Cnt   Score   Error  Units
 * MethodTagMaintainerBenchmark.addMethodTag              UNIQUE_SAME_REF  avgt    5   1.389 ± 0.018  ns/op
 * MethodTagMaintainerBenchmark.addMethodTag            UNIQUE_COPIED_REF  avgt    5   1.398 ± 0.023  ns/op
 * MethodTagMaintainerBenchmark.addMethodTag          OVERLOADED_SAME_REF  avgt    5   1.403 ± 0.027  ns/op
 * MethodTagMaintainerBenchmark.addMethodTag        OVERLOADED_COPIED_REF  avgt    5   1.403 ± 0.019  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag        UNIQUE_SAME_REF  avgt    5   1.871 ± 0.020  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag      UNIQUE_COPIED_REF  avgt    5   3.529 ± 0.030  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag    OVERLOADED_SAME_REF  avgt    5   8.919 ± 0.054  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag  OVERLOADED_COPIED_REF  avgt    5  11.232 ± 0.089  ns/op
 * <p>
 * 8 Threads (Throughput, ops/us):
 * Benchmark                                                   (scenario)   Mode  Cnt  Score   Error   Units
 * MethodTagMaintainerBenchmark.addMethodTag              UNIQUE_SAME_REF  thrpt    5  5.643 ± 0.142  ops/ns
 * MethodTagMaintainerBenchmark.addMethodTag            UNIQUE_COPIED_REF  thrpt    5  5.435 ± 0.103  ops/ns
 * MethodTagMaintainerBenchmark.addMethodTag          OVERLOADED_SAME_REF  thrpt    5  5.389 ± 0.049  ops/ns
 * MethodTagMaintainerBenchmark.addMethodTag        OVERLOADED_COPIED_REF  thrpt    5  5.198 ± 0.018  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag        UNIQUE_SAME_REF  thrpt    5  4.014 ± 0.020  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag      UNIQUE_COPIED_REF  thrpt    5  2.071 ± 0.003  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag    OVERLOADED_SAME_REF  thrpt    5  0.839 ± 0.002  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag  OVERLOADED_COPIED_REF  thrpt    5  0.652 ± 0.002  ops/ns
 * <p>
 * # JMH version: 1.37
 * # VM version: JDK 21.0.10, Java HotSpot(TM) 64-Bit Server VM, 21.0.10+8-LTS-217
 * # VM invoker: /Users/linshunkang/.sdkman/candidates/java/21.0.10-oracle/bin/java
 * # VM options: -server -Xmx2G -Xms2G
 * <p>
 * 1 Thread (AverageTime, ns/op):
 * Benchmark                                                   (scenario)  Mode  Cnt   Score   Error  Units
 * MethodTagMaintainerBenchmark.addMethodTag              UNIQUE_SAME_REF  avgt    5   1.370 ± 0.026  ns/op
 * MethodTagMaintainerBenchmark.addMethodTag            UNIQUE_COPIED_REF  avgt    5   1.374 ± 0.028  ns/op
 * MethodTagMaintainerBenchmark.addMethodTag          OVERLOADED_SAME_REF  avgt    5   1.375 ± 0.020  ns/op
 * MethodTagMaintainerBenchmark.addMethodTag        OVERLOADED_COPIED_REF  avgt    5   1.377 ± 0.024  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag        UNIQUE_SAME_REF  avgt    5   2.211 ± 0.020  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag      UNIQUE_COPIED_REF  avgt    5   4.302 ± 0.080  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag    OVERLOADED_SAME_REF  avgt    5   9.898 ± 0.090  ns/op
 * MethodTagMaintainerBenchmark.legacyAddMethodTag  OVERLOADED_COPIED_REF  avgt    5  12.470 ± 0.072  ns/op
 * <p>
 * 8 Threads (Throughput, ops/us):
 * Benchmark                                                   (scenario)   Mode  Cnt  Score   Error   Units
 * MethodTagMaintainerBenchmark.addMethodTag              UNIQUE_SAME_REF  thrpt    5  5.690 ± 0.009  ops/ns
 * MethodTagMaintainerBenchmark.addMethodTag            UNIQUE_COPIED_REF  thrpt    5  5.612 ± 0.134  ops/ns
 * MethodTagMaintainerBenchmark.addMethodTag          OVERLOADED_SAME_REF  thrpt    5  5.436 ± 0.090  ops/ns
 * MethodTagMaintainerBenchmark.addMethodTag        OVERLOADED_COPIED_REF  thrpt    5  5.449 ± 0.016  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag        UNIQUE_SAME_REF  thrpt    5  2.667 ± 0.301  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag      UNIQUE_COPIED_REF  thrpt    5  1.739 ± 0.024  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag    OVERLOADED_SAME_REF  thrpt    5  0.738 ± 0.011  ops/ns
 * MethodTagMaintainerBenchmark.legacyAddMethodTag  OVERLOADED_COPIED_REF  thrpt    5  0.556 ± 0.001  ops/ns
 */
@Threads(value = 1)
@State(Scope.Benchmark)
@BenchmarkMode(AverageTime)
@OutputTimeUnit(NANOSECONDS)
@Warmup(iterations = 2, time = 2, timeUnit = SECONDS)
@Measurement(iterations = 5, time = 3, timeUnit = SECONDS)
@Fork(value = 1, jvmArgs = {"-server", "-Xmx2G", "-Xms2G"})
public class MethodTagMaintainerBenchmark {

    private static final int METHOD_COUNT = 32;

    private static final int METHOD_MASK = METHOD_COUNT - 1;

    private static final Comparator<Method> METHOD_COMPARATOR =
            Comparator.comparing(Method::getName).thenComparing(Method::toGenericString);

    static {
        if (ProfilingConfig.metricsConfig() == null) {
            final MetricsConfig config = new MetricsConfig();
            config.showMethodParams(true);
            ProfilingConfig.metricsConfig(config);
        }
    }

    @Param(value = {
            "UNIQUE_SAME_REF",
            "UNIQUE_COPIED_REF",
            "OVERLOADED_SAME_REF",
            "OVERLOADED_COPIED_REF"
    })
    private String scenario;

    private MethodTagMaintainer methodTagMaintainer;

    private LegacyMethodTagMaintainer legacyMaintainer;

    private Method[] queryMethods;

    @Setup(Level.Trial)
    public void setup() {
        methodTagMaintainer = MethodTagMaintainer.getInstance();
        legacyMaintainer = new LegacyMethodTagMaintainer();

        final Class<?> apiClass = scenario.startsWith("UNIQUE_") ? UniqueProxyApi.class : OverloadedProxyApi.class;
        final Method[] primaryMethods = loadSortedMethods(apiClass);
        final Method[] candidateMethods = scenario.endsWith("_COPIED_REF")
                ? loadSortedMethods(apiClass)
                : primaryMethods;
        if (primaryMethods.length != METHOD_COUNT) {
            throw new IllegalStateException("Unexpected method count: " + primaryMethods.length);
        }

        for (int i = 0; i < METHOD_COUNT; ++i) {
            final Method primary = primaryMethods[i];
            final Method query = candidateMethods[i];
            if (scenario.endsWith("_COPIED_REF") && primary == query) {
                throw new IllegalStateException("Expected distinct Method copy instance for " + primary);
            }

            final int optPrimaryId = methodTagMaintainer.addMethodTag(primary);
            final int optQueryId = methodTagMaintainer.addMethodTag(query);
            if (optPrimaryId < 0 || optPrimaryId != optQueryId) {
                throw new IllegalStateException("Mismatched tagId in MethodTagMaintainer: "
                        + optPrimaryId + " vs " + optQueryId);
            }

            final int legPrimaryId = legacyMaintainer.addMethodTag(primary);
            final int legQueryId = legacyMaintainer.addMethodTag(query);
            if (legPrimaryId < 0 || legPrimaryId != legQueryId) {
                throw new IllegalStateException("Mismatched tagId in LegacyMethodTagMaintainer: "
                        + legPrimaryId + " vs " + legQueryId);
            }
        }
        queryMethods = candidateMethods;
    }

    private static Method[] loadSortedMethods(Class<?> apiClass) {
        final Method[] methods = apiClass.getDeclaredMethods();
        Arrays.sort(methods, METHOD_COMPARATOR);
        return methods;
    }

    @Benchmark
    public int addMethodTag(ThreadState state) {
        return methodTagMaintainer.addMethodTag(queryMethods[state.nextIndex()]);
    }

    @Benchmark
    public int legacyAddMethodTag(ThreadState state) {
        return legacyMaintainer.addMethodTag(queryMethods[state.nextIndex()]);
    }

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder()
                .include(MethodTagMaintainerBenchmark.class.getSimpleName())
                .build()
        ).run();
    }

    @State(Scope.Thread)
    public static class ThreadState {

        private int cursor;

        int nextIndex() {
            return cursor++ & METHOD_MASK;
        }
    }

    /**
     * Baseline matching pre-L1-cache {@code MethodTagMaintainer} (backed solely by {@link ConcurrentHashMap}).
     */
    private static final class LegacyMethodTagMaintainer extends AbstractMethodTagMaintainer {

        private static final Logger LOGGER = LoggerFactory.getLogger(LegacyMethodTagMaintainer.class);

        private static final int MAX_NUM = 1024 * 32;

        private static final MetricsConfig METRICS_CONFIG = ProfilingConfig.metricsConfig();

        private final AtomicInteger index = new AtomicInteger(0);

        private final AtomicReferenceArray<MethodTag> methodTagArr = new AtomicReferenceArray<>(MAX_NUM);

        private final ConcurrentHashMap<Method, Integer> methodMap = new ConcurrentHashMap<>(4096);

        @Override
        public int addMethodTag(MethodTag methodTag) {
            final int methodId = index.getAndIncrement();
            if (methodId >= MAX_NUM) {
                LOGGER.warn("addMethodTag({}): methodId[{}] >= MAX_NUM[{}], ignored!", methodTag, methodId, MAX_NUM);
                return -1;
            }

            methodTagArr.set(methodId, methodTag);
            return methodId;
        }

        @Override
        public int addMethodTag(Method method) {
            Integer tagId = methodMap.get(method);
            if (tagId != null) {
                return tagId;
            }

            synchronized (this) {
                tagId = methodMap.get(method);
                if (tagId != null) {
                    return tagId;
                }

                tagId = addMethodTag(createMethodTag(method));
                if (tagId >= 0) {
                    methodMap.put(method, tagId);
                }
            }
            return tagId;
        }

        private static MethodTag createMethodTag(Method method) {
            final String methodParamDesc = METRICS_CONFIG.showMethodParams() ? getMethodParamsDesc(method) : "";
            final Class<?> declaringClass = method.getDeclaringClass();
            return MethodTag.getDynamicProxyInstance(declaringClass.getName(),
                    declaringClass.getSimpleName(),
                    method.getName(),
                    methodParamDesc);
        }

        @Override
        public MethodTag getMethodTag(int methodId) {
            if (methodId >= 0 && methodId < MAX_NUM) {
                return methodTagArr.get(methodId);
            }
            return null;
        }

        @Override
        public int getMethodTagCount() {
            return Math.min(index.get(), MAX_NUM);
        }
    }

    private interface UniqueProxyApi {

        Object call00(long id, String tenant, int flag, boolean async);

        Object call01(long id, String tenant, int flag, boolean async);

        Object call02(long id, String tenant, int flag, boolean async);

        Object call03(long id, String tenant, int flag, boolean async);

        Object call04(long id, String tenant, int flag, boolean async);

        Object call05(long id, String tenant, int flag, boolean async);

        Object call06(long id, String tenant, int flag, boolean async);

        Object call07(long id, String tenant, int flag, boolean async);

        Object call08(long id, String tenant, int flag, boolean async);

        Object call09(long id, String tenant, int flag, boolean async);

        Object call10(long id, String tenant, int flag, boolean async);

        Object call11(long id, String tenant, int flag, boolean async);

        Object call12(long id, String tenant, int flag, boolean async);

        Object call13(long id, String tenant, int flag, boolean async);

        Object call14(long id, String tenant, int flag, boolean async);

        Object call15(long id, String tenant, int flag, boolean async);

        Object call16(long id, String tenant, int flag, boolean async);

        Object call17(long id, String tenant, int flag, boolean async);

        Object call18(long id, String tenant, int flag, boolean async);

        Object call19(long id, String tenant, int flag, boolean async);

        Object call20(long id, String tenant, int flag, boolean async);

        Object call21(long id, String tenant, int flag, boolean async);

        Object call22(long id, String tenant, int flag, boolean async);

        Object call23(long id, String tenant, int flag, boolean async);

        Object call24(long id, String tenant, int flag, boolean async);

        Object call25(long id, String tenant, int flag, boolean async);

        Object call26(long id, String tenant, int flag, boolean async);

        Object call27(long id, String tenant, int flag, boolean async);

        Object call28(long id, String tenant, int flag, boolean async);

        Object call29(long id, String tenant, int flag, boolean async);

        Object call30(long id, String tenant, int flag, boolean async);

        Object call31(long id, String tenant, int flag, boolean async);
    }

    private interface OverloadedProxyApi {

        Object queryOrder(long a, String b, int c, boolean d);

        Object queryOrder(long a, String b, int c, long d);

        Object queryOrder(long a, String b, int c, String d);

        Object queryOrder(long a, String b, long c, int d);

        Object queryOrder(long a, int b, String c, boolean d);

        Object queryOrder(String a, long b, int c, boolean d);

        Object queryOrder(int a, long b, String c, boolean d);

        Object queryOrder(long a, String b, String c, int d);

        Object updateOrder(long a, String b, int c, boolean d);

        Object updateOrder(long a, String b, int c, long d);

        Object updateOrder(long a, String b, int c, String d);

        Object updateOrder(long a, String b, long c, int d);

        Object updateOrder(long a, int b, String c, boolean d);

        Object updateOrder(String a, long b, int c, boolean d);

        Object updateOrder(int a, long b, String c, boolean d);

        Object updateOrder(long a, String b, String c, int d);

        Object listOrders(long a, String b, int c, boolean d);

        Object listOrders(long a, String b, int c, long d);

        Object listOrders(long a, String b, int c, String d);

        Object listOrders(long a, String b, long c, int d);

        Object listOrders(long a, int b, String c, boolean d);

        Object listOrders(String a, long b, int c, boolean d);

        Object listOrders(int a, long b, String c, boolean d);

        Object listOrders(long a, String b, String c, int d);

        Object countOrders(long a, String b, int c, boolean d);

        Object countOrders(long a, String b, int c, long d);

        Object countOrders(long a, String b, int c, String d);

        Object countOrders(long a, String b, long c, int d);

        Object countOrders(long a, int b, String c, boolean d);

        Object countOrders(String a, long b, int c, boolean d);

        Object countOrders(int a, long b, String c, boolean d);

        Object countOrders(long a, String b, String c, int d);
    }
}
