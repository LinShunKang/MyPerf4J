package cn.myperf4j.bench.util.concurrent;

import cn.myperf4j.base.util.concurrent.AtomicIntArray;
import cn.myperf4j.base.util.concurrent.FastAtomicIntArray;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.openjdk.jmh.runner.options.TimeValue.seconds;

/**
 * Created by LinShunkang on 2024/02/15
 * <p>
 * # JMH version: 1.37
 * # VM version: JDK 25.0.2, Java HotSpot(TM) 64-Bit Server VM, 25.0.2+10-LTS-69
 * # VM invoker: /Users/linshunkang/.sdkman/candidates/java/25.0.2-oracle/bin/java
 * # VM options: -server -Xmx8G -Xms8G
 * <p>
 * Benchmark                                          (activeShards)  (arrayLength)   Mode  Cnt    Score   Error   Units
 * AtomicIntArrayResetBench.fastAtomicIntArray                     0            128  thrpt    5  139.302 ± 2.505  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     0            256  thrpt    5  138.463 ± 1.017  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     0            512  thrpt    5  139.014 ± 1.314  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     0           1024  thrpt    5  138.994 ± 0.782  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     0           2048  thrpt    5  138.901 ± 0.817  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     0           4096  thrpt    5  138.651 ± 0.580  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     1            128  thrpt    5  108.320 ± 2.235  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     1            256  thrpt    5   52.223 ± 1.413  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     1            512  thrpt    5   49.269 ± 0.797  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     1           1024  thrpt    5   28.327 ± 0.444  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     1           2048  thrpt    5   13.034 ± 1.610  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     1           4096  thrpt    5    5.938 ± 1.205  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     4            128  thrpt    5   44.935 ± 0.431  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     4            256  thrpt    5   18.572 ± 0.668  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     4            512  thrpt    5   14.870 ± 0.236  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     4           1024  thrpt    5    4.790 ± 0.801  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     4           2048  thrpt    5    2.473 ± 0.509  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     4           4096  thrpt    5    1.353 ± 0.091  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     8            128  thrpt    5   23.001 ± 0.629  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     8            256  thrpt    5    9.920 ± 0.165  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     8            512  thrpt    5    6.931 ± 0.300  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     8           1024  thrpt    5    1.902 ± 0.258  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     8           2048  thrpt    5    1.183 ± 0.116  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                     8           4096  thrpt    5    0.694 ± 0.053  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                    16            128  thrpt    5    2.037 ± 0.080  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                    16            256  thrpt    5    5.419 ± 0.113  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                    16            512  thrpt    5    2.546 ± 0.027  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                    16           1024  thrpt    5    0.618 ± 0.035  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                    16           2048  thrpt    5    0.389 ± 0.033  ops/us
 * AtomicIntArrayResetBench.fastAtomicIntArray                    16           4096  thrpt    5    0.279 ± 0.030  ops/us
 * AtomicIntArrayResetBench.jdkIntArray                          N/A            128  thrpt    5   30.310 ± 1.228  ops/us
 * AtomicIntArrayResetBench.jdkIntArray                          N/A            256  thrpt    5   12.718 ± 0.239  ops/us
 * AtomicIntArrayResetBench.jdkIntArray                          N/A            512  thrpt    5    6.818 ± 0.731  ops/us
 * AtomicIntArrayResetBench.jdkIntArray                          N/A           1024  thrpt    5    3.419 ± 0.086  ops/us
 * AtomicIntArrayResetBench.jdkIntArray                          N/A           2048  thrpt    5    1.741 ± 0.102  ops/us
 * AtomicIntArrayResetBench.jdkIntArray                          N/A           4096  thrpt    5    0.864 ± 0.078  ops/us
 * AtomicIntArrayResetBench.legacyFastAtomicIntArray             N/A            128  thrpt    5    0.809 ± 0.053  ops/us
 * AtomicIntArrayResetBench.legacyFastAtomicIntArray             N/A            256  thrpt    5    0.438 ± 0.032  ops/us
 * AtomicIntArrayResetBench.legacyFastAtomicIntArray             N/A            512  thrpt    5    0.237 ± 0.020  ops/us
 * AtomicIntArrayResetBench.legacyFastAtomicIntArray             N/A           1024  thrpt    5    0.124 ± 0.004  ops/us
 * AtomicIntArrayResetBench.legacyFastAtomicIntArray             N/A           2048  thrpt    5    0.064 ± 0.002  ops/us
 * AtomicIntArrayResetBench.legacyFastAtomicIntArray             N/A           4096  thrpt    5    0.032 ± 0.001  ops/us
 * AtomicIntArrayResetBench.simpleAtomicIntArray                 N/A            128  thrpt    5  211.938 ± 4.259  ops/us
 * AtomicIntArrayResetBench.simpleAtomicIntArray                 N/A            256  thrpt    5   84.964 ± 1.582  ops/us
 * AtomicIntArrayResetBench.simpleAtomicIntArray                 N/A            512  thrpt    5   63.609 ± 0.918  ops/us
 * AtomicIntArrayResetBench.simpleAtomicIntArray                 N/A           1024  thrpt    5   32.884 ± 0.750  ops/us
 * AtomicIntArrayResetBench.simpleAtomicIntArray                 N/A           2048  thrpt    5   15.035 ± 1.098  ops/us
 * AtomicIntArrayResetBench.simpleAtomicIntArray                 N/A           4096  thrpt    5    6.776 ± 0.304  ops/us
 */
@State(Scope.Thread)
public class AtomicIntArrayResetBench extends AbstractAtomicIntArrayBench {

    private static final int SHARDS = 16;

    @Param(value = {"128", "256", "512", "1024", "2048", "4096"})
    private int arrayLength;

    @Override
    int arrayLength() {
        return arrayLength;
    }

    @Setup
    public void setup() {
        super.setup();
    }

    @Benchmark
    public int jdkIntArray() {
        final AtomicIntegerArray jdkArray = this.jdkIntArray;
        for (int i = 0, length = jdkArray.length(); i < length; ++i) {
            jdkArray.set(i, 0);
        }
        return jdkArray.length();
    }

    @Benchmark
    public int simpleAtomicIntArray() {
        final AtomicIntArray intArray = this.simpleAtomicIntArray;
        intArray.reset();
        return intArray.length();
    }

    @Benchmark
    public int fastAtomicIntArray(FastShardState shardState) {
        final AtomicIntArray myArray = shardState.array;
        myArray.reset();
        return myArray.length();
    }

    @Benchmark
    public int legacyFastAtomicIntArray() {
        final AtomicIntArray myArray = this.legacyFastAtomicIntArray;
        myArray.reset();
        return myArray.length();
    }

    private static void preTouchShards(FastAtomicIntArray array, int targetShards) throws InterruptedException {
        if (targetShards <= 0) {
            return;
        }

        final Set<Integer> touchedShards = new HashSet<>(targetShards << 1);
        for (int attempts = 0; touchedShards.size() < targetShards && attempts < 256; attempts++) {
            final Thread probe = new Thread(() -> array.getAndIncrement(0));
            final long tid = probe.getId();
            final int shardIdx = (SHARDS - 1) & (int) (tid >>> 16 ^ tid);
            if (touchedShards.add(shardIdx)) {
                probe.start();
                probe.join();
            }
        }

        if (touchedShards.size() != targetShards) {
            throw new IllegalStateException("Expected " + targetShards + " active shards, got " + touchedShards.size());
        }
        array.reset();
    }

    @State(Scope.Thread)
    public static class FastShardState {

        @Param(value = {"0", "1", "4", "8", "16"})
        public int activeShards;

        private FastAtomicIntArray array;

        @Setup(Level.Trial)
        public void setup(AtomicIntArrayResetBench bench) throws InterruptedException {
            array = new FastAtomicIntArray(bench.arrayLength(), SHARDS);
            preTouchShards(array, activeShards);
        }
    }

    public static void main(String[] args) throws RunnerException {
        final Options opt = new OptionsBuilder()
                .include(AtomicIntArrayResetBench.class.getSimpleName())
                .jvmArgs("-server", "-Xmx8G", "-Xms8G")
                .forks(1)
                .threads(1)
                .warmupTime(seconds(2))
                .warmupIterations(1)
                .measurementTime(seconds(2))
                .measurementIterations(5)
                .build();
        new Runner(opt).run();
    }
}
