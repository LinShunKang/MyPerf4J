package cn.myperf4j.bench.log;

import cn.myperf4j.base.log.AsyncLogDispatcher;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.OperationsPerInvocation;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.util.concurrent.TimeUnit.MICROSECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.openjdk.jmh.annotations.Mode.SampleTime;
import static org.openjdk.jmh.annotations.Mode.Throughput;

/**
 * Created by LinShunkang on 2026/12/31
 */
@Threads(value = 1)
@State(Scope.Benchmark)
@BenchmarkMode(Throughput)
@OutputTimeUnit(MICROSECONDS)
@Warmup(iterations = 2, time = 2, timeUnit = SECONDS)
@Measurement(iterations = 5, time = 3, timeUnit = SECONDS)
@Fork(value = 1, jvmArgs = {"-server", "-Xmx4G", "-Xms4G"})
public class LoggerBenchmark {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoggerBenchmark.class);

    private static final int SUSTAINED_BATCH_SIZE = 512;

    private static final long DRAIN_TIMEOUT_MS = 3000L;

    private static final String APP = "MyPerf4J-Bench";

    private static final String HOST = "127.0.0.1";

    private static final String PLAIN_MSG = "async-info: host=127.0.0.1, port=8086, status=200";

    private static final String ONE_ARG_PATTERN = "async-info: seq={}";

    private static final String TWO_ARGS_PATTERN = "async-info: host={}, port={}";

    private static final String VAR_ARGS_PATTERN = "async-info: app={}, host={}, port={}, seq={}";

    @Benchmark
    @Threads(4)
    public void debugDisabled4T(DiskLogState state, ThreadSeed seed) {
        if (state.ready) {
            LOGGER.debug(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
    }

    @Benchmark
    @Threads(4)
    public void infoNullTarget4T(NullLogState state, ThreadSeed seed) {
        if (state.ready) {
            LOGGER.info(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
    }

    @Benchmark
    @OperationsPerInvocation(SUSTAINED_BATCH_SIZE)
    public boolean sustainedDiskPlain(DiskLogState state) {
        if (!state.ready) {
            return false;
        }

        for (int i = 0; i < SUSTAINED_BATCH_SIZE; i++) {
            LOGGER.info(PLAIN_MSG);
        }
        return AsyncLogDispatcher.INSTANCE.awaitDrain(DRAIN_TIMEOUT_MS);
    }

    @Benchmark
    @OperationsPerInvocation(SUSTAINED_BATCH_SIZE)
    public boolean sustainedDiskOneArg(DiskLogState state, ThreadSeed seed) {
        if (!state.ready) {
            return false;
        }

        for (int i = 0; i < SUSTAINED_BATCH_SIZE; i++) {
            LOGGER.info(ONE_ARG_PATTERN, seed.nextSeq());
        }
        return AsyncLogDispatcher.INSTANCE.awaitDrain(DRAIN_TIMEOUT_MS);
    }

    @Benchmark
    @OperationsPerInvocation(SUSTAINED_BATCH_SIZE)
    public boolean sustainedDiskTwoArgs(DiskLogState state, ThreadSeed seed) {
        if (!state.ready) {
            return false;
        }

        for (int i = 0; i < SUSTAINED_BATCH_SIZE; i++) {
            LOGGER.info(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
        return AsyncLogDispatcher.INSTANCE.awaitDrain(DRAIN_TIMEOUT_MS);
    }

    @Benchmark
    @Threads(4)
    @OperationsPerInvocation(SUSTAINED_BATCH_SIZE)
    public boolean sustainedDiskTwoArgs4T(DiskLogState state, ThreadSeed seed) {
        if (!state.ready) {
            return false;
        }

        for (int i = 0; i < SUSTAINED_BATCH_SIZE; i++) {
            LOGGER.info(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
        return AsyncLogDispatcher.INSTANCE.awaitDrain(DRAIN_TIMEOUT_MS);
    }

    @Benchmark
    @OperationsPerInvocation(SUSTAINED_BATCH_SIZE)
    public boolean sustainedDiskVarArgs(DiskLogState state, ThreadSeed seed) {
        if (!state.ready) {
            return false;
        }

        for (int i = 0; i < SUSTAINED_BATCH_SIZE; i++) {
            LOGGER.info(VAR_ARGS_PATTERN, APP, HOST, seed.nextPort(), seed.nextSeq());
        }
        return AsyncLogDispatcher.INSTANCE.awaitDrain(DRAIN_TIMEOUT_MS);
    }

    @Benchmark
    @Threads(4)
    public void asyncCallerTwoArgs4T(DiskLogState state, WorkState work, ThreadSeed seed) {
        final long tokens = work.workTokens;
        if (tokens > 0L) {
            Blackhole.consumeCPU(tokens);
        }
        if (state.ready) {
            LOGGER.info(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
    }

    @Benchmark
    @Threads(1)
    @BenchmarkMode(SampleTime)
    @OutputTimeUnit(NANOSECONDS)
    public void asyncCallerLatency1T(DiskLogState state, ThreadSeed seed) {
        if (state.ready) {
            LOGGER.info(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
    }

    @Benchmark
    @Threads(4)
    @BenchmarkMode(SampleTime)
    @OutputTimeUnit(NANOSECONDS)
    public void asyncCallerLatency4T(DiskLogState state, ThreadSeed seed) {
        if (state.ready) {
            LOGGER.info(TWO_ARGS_PATTERN, HOST, seed.nextPort());
        }
    }

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder()
                .include(LoggerBenchmark.class.getSimpleName())
//                .addProfiler(GCProfiler.class)
                .build()).run();
    }

    @State(Scope.Benchmark)
    public static class DiskLogState {

        Path tempDir;

        boolean ready;

        @Setup(Level.Iteration)
        public void setupIteration() throws IOException {
            tempDir = Files.createTempDirectory("myperf4j-logger-bench");
            LoggerFactory.setDebugEnable(false);
            LoggerFactory.init(tempDir.toString(), 1);
            ready = true;
        }

        @TearDown(Level.Iteration)
        public void tearDownIteration() {
            ready = false;
            AsyncLogDispatcher.INSTANCE.awaitDrain(DRAIN_TIMEOUT_MS);
            LoggerFactory.closeAll();
            if (tempDir != null) {
                deleteRecursively(tempDir.toFile());
                tempDir = null;
            }
        }
    }

    @State(Scope.Benchmark)
    public static class NullLogState {

        boolean ready;

        @Setup(Level.Iteration)
        public void setupIteration() {
            LoggerFactory.setDebugEnable(false);
            LoggerFactory.init("NULL", 1);
            ready = true;
        }

        @TearDown(Level.Iteration)
        public void tearDownIteration() {
            ready = false;
            LoggerFactory.closeAll();
        }
    }

    @State(Scope.Benchmark)
    public static class WorkState {

        @Param(value = {"0", "128"})
        long workTokens;
    }

    @State(Scope.Thread)
    public static class ThreadSeed {

        private long seq;

        long nextSeq() {
            return ++seq;
        }

        int nextPort() {
            return 8000 + ((int) (++seq) & 0x3FF);
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        final File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
