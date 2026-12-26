package cn.myperf4j.bench.util.concurrent;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import static org.openjdk.jmh.runner.options.TimeValue.seconds;

/**
 * Created by LinShunkang on 2024/02/15
 * # JMH version: 1.37
 * # VM version: JDK 25.0.2, Java HotSpot(TM) 64-Bit Server VM, 25.0.2+10-LTS-69
 * # VM options: -server -Xmx8G -Xms8G
 * <p>
 * 1 Thread
 * Benchmark                                         (arrayLength)   Mode  Cnt    Score    Error   Units
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  128  thrpt    5  761.656 ± 12.302  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  256  thrpt    5  755.660 ± 21.133  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  512  thrpt    5  750.416 ± 16.352  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 1024  thrpt    5  749.810 ± 20.304  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 2048  thrpt    5  748.945 ± 17.320  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 4096  thrpt    5  749.547 ± 21.598  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         128  thrpt    5  768.563 ±  5.633  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         256  thrpt    5  768.476 ±  3.607  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         512  thrpt    5  767.363 ±  3.080  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        1024  thrpt    5  766.697 ±  2.092  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        2048  thrpt    5  765.803 ±  4.072  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        4096  thrpt    5  765.557 ±  2.017  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            128  thrpt    5  719.842 ±  3.228  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            256  thrpt    5  718.981 ±  6.736  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            512  thrpt    5  719.413 ±  7.966  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           1024  thrpt    5  721.033 ±  3.060  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           2048  thrpt    5  721.274 ±  3.324  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           4096  thrpt    5  666.991 ± 14.623  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                128  thrpt    5  777.594 ± 10.879  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                256  thrpt    5  780.858 ±  7.468  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                512  thrpt    5  780.832 ±  6.748  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               1024  thrpt    5  782.558 ±  9.051  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               2048  thrpt    5  781.209 ± 19.016  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               4096  thrpt    5  780.483 ±  8.573  ops/us
 * <p>
 * 2 Threads
 * Benchmark                                         (arrayLength)   Mode  Cnt     Score    Error   Units
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  128  thrpt    5  1480.819 ± 48.151  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  256  thrpt    5  1480.180 ± 46.203  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  512  thrpt    5  1476.427 ± 42.359  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 1024  thrpt    5  1476.587 ± 40.386  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 2048  thrpt    5  1477.131 ± 41.010  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 4096  thrpt    5  1475.308 ± 39.366  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         128  thrpt    5   101.895 ±  2.211  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         256  thrpt    5   111.789 ±  0.931  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         512  thrpt    5   133.675 ±  1.408  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        1024  thrpt    5   151.180 ±  2.073  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        2048  thrpt    5   164.447 ±  9.729  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        4096  thrpt    5   181.837 ±  9.933  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            128  thrpt    5  1422.434 ±  2.659  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            256  thrpt    5  1419.507 ±  4.771  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            512  thrpt    5  1422.338 ±  3.471  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           1024  thrpt    5  1420.115 ±  2.461  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           2048  thrpt    5  1405.790 ±  7.463  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           4096  thrpt    5  1290.549 ± 19.880  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                128  thrpt    5    94.320 ±  1.065  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                256  thrpt    5   108.734 ±  1.575  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                512  thrpt    5   129.482 ±  2.114  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               1024  thrpt    5   149.562 ±  1.350  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               2048  thrpt    5   165.272 ± 18.211  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               4096  thrpt    5   182.050 ±  1.112  ops/us
 * <p>
 * 4 Threads
 * Benchmark                                         (arrayLength)   Mode  Cnt     Score     Error   Units
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  128  thrpt    5  2945.603 ± 106.876  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  256  thrpt    5  2940.652 ± 107.950  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  512  thrpt    5  2939.712 ± 101.785  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 1024  thrpt    5  2936.333 ± 104.199  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 2048  thrpt    5  2934.281 ±  96.952  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 4096  thrpt    5  2932.974 ±  88.295  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         128  thrpt    5    63.700 ±   4.255  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         256  thrpt    5    92.908 ±  13.953  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         512  thrpt    5   112.481 ±  14.337  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        1024  thrpt    5   137.134 ±  12.910  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        2048  thrpt    5   159.242 ±  16.290  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        4096  thrpt    5   172.333 ±  16.082  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            128  thrpt    5  2544.200 ±  64.397  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            256  thrpt    5  2601.292 ±  42.316  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            512  thrpt    5  2791.306 ±   4.611  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           1024  thrpt    5  2817.151 ±   3.640  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           2048  thrpt    5  2712.153 ±  28.560  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           4096  thrpt    5  2519.344 ±  22.732  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                128  thrpt    5    68.332 ±   2.680  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                256  thrpt    5    92.769 ±   6.215  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                512  thrpt    5   114.390 ±  16.646  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               1024  thrpt    5   142.273 ±  15.616  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               2048  thrpt    5   162.439 ±   7.606  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               4096  thrpt    5   173.716 ±   4.410  ops/us
 * <p>
 * 8 Threads
 * Benchmark                                         (arrayLength)   Mode  Cnt     Score     Error   Units
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  128  thrpt    5  5773.816 ± 237.860  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  256  thrpt    5  5630.067 ± 135.048  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                  512  thrpt    5  5651.542 ± 170.993  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 1024  thrpt    5  5677.366 ± 181.786  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 2048  thrpt    5  5689.224 ± 183.381  ops/us
 * AtomicIntArrayIncrBench.fastAtomicIntArray                 4096  thrpt    5  5694.406 ±  67.083  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         128  thrpt    5    48.131 ±   0.219  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         256  thrpt    5    71.910 ±   0.485  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                         512  thrpt    5    91.698 ±   1.026  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        1024  thrpt    5   124.232 ±   0.626  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        2048  thrpt    5   129.312 ±   1.293  ops/us
 * AtomicIntArrayIncrBench.jdkIntArray                        4096  thrpt    5   162.263 ±   1.361  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            128  thrpt    5  4019.901 ± 174.685  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            256  thrpt    5  4269.313 ± 162.835  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray            512  thrpt    5  5271.811 ± 307.826  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           1024  thrpt    5  5357.912 ± 154.840  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           2048  thrpt    5  5090.975 ±  67.171  ops/us
 * AtomicIntArrayIncrBench.legacyFastAtomicIntArray           4096  thrpt    5  4937.183 ±  18.942  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                128  thrpt    5    42.640 ±   0.215  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                256  thrpt    5    71.169 ±   0.196  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray                512  thrpt    5    94.866 ±   0.327  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               1024  thrpt    5   119.017 ±   1.157  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               2048  thrpt    5   148.905 ±   0.304  ops/us
 * AtomicIntArrayIncrBench.simpleAtomicIntArray               4096  thrpt    5   158.716 ±   3.190  ops/us
 */
@State(Scope.Benchmark)
public class AtomicIntArrayIncrBench extends AbstractAtomicIntArrayBench {

    @Param(value = {"128", "256", "512", "1024", "2048", "4096"})
    private int arrayLength;

    @Override
    int arrayLength() {
        return arrayLength;
    }

    @Benchmark
    public int jdkIntArray(ThreadState state) {
        return jdkIntArray.incrementAndGet(randomKey(state));
    }

    private int randomKey(ThreadState state) {
        return state.next() & (arrayLength - 1);
    }

    @Benchmark
    public int simpleAtomicIntArray(ThreadState state) {
        return simpleAtomicIntArray.getAndIncrement(randomKey(state));
    }

    @Benchmark
    public int fastAtomicIntArray(ThreadState state) {
        return fastAtomicIntArray.getAndIncrement(randomKey(state));
    }

    @Benchmark
    public int legacyFastAtomicIntArray(ThreadState state) {
        return legacyFastAtomicIntArray.getAndIncrement(randomKey(state));
    }

    public static void main(String[] args) throws RunnerException {
        // 使用一个单独进程执行测试，执行3遍warmup，然后执行5遍测试
        final Options opt = new OptionsBuilder()
                .include(AtomicIntArrayIncrBench.class.getSimpleName())
                .jvmArgs("-server", "-Xmx8G", "-Xms8G")
//                .addProfiler(AsyncProfiler.class, "output=flamegraph;dir=jmh.csv")
//                .addProfiler(StackProfiler.class)
                .forks(1)
                .threads(8)
                .warmupTime(seconds(3))
                .warmupIterations(1)
                .measurementTime(seconds(5))
                .measurementIterations(5)
                .build();
        new Runner(opt).run();
    }
}
