package cn.myperf4j.bench.util.concurrent;

import cn.myperf4j.base.util.concurrent.MpscRingBuffer;
import org.openjdk.jmh.annotations.AuxCounters;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Group;
import org.openjdk.jmh.annotations.GroupThreads;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Threads;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;

import static java.util.concurrent.TimeUnit.MICROSECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.openjdk.jmh.annotations.Mode.SampleTime;
import static org.openjdk.jmh.annotations.Mode.Throughput;

/**
 * Created by LinShunkang on 2026/12/30
 */
@Threads(value = 1)
@State(Scope.Benchmark)
@BenchmarkMode(Throughput)
@OutputTimeUnit(MICROSECONDS)
@Warmup(iterations = 2, time = 2, timeUnit = SECONDS)
@Measurement(iterations = 5, time = 3, timeUnit = SECONDS)
@Fork(value = 1, jvmArgs = {"-server", "-Xmx2G", "-Xms2G"})
public class MpscRingBufferBenchmark {

    private static final int CAPACITY = 4096;

    private static final int CONCURRENT_DRAIN_BATCH = 256;

    private static final long LATENCY_WORK_TOKENS = 64L;

    private static final String SAMPLE_MSG = "async-info: host=127.0.0.1, port=8086";

    @Benchmark
    public long mpscSingleClaimBatchRoundTrip(BatchState state, ThreadSeed seed) {
        final MpscRingBuffer<BenchEvent> rb = state.ringBuffer;
        final int batch = state.batchSize;
        for (int i = 0; i < batch; i++) {
            final long seq = rb.tryClaim();
            if (seq >= 0L) {
                try {
                    rb.get(seq).fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
                } finally {
                    rb.publish(seq);
                }
            }
        }

        seed.batchChecksum = 0L;
        rb.drain(seed, batch);
        return seed.batchChecksum;
    }

    @Benchmark
    public long mpscBatchClaimRoundTrip(BatchState state, ThreadSeed seed) {
        final MpscRingBuffer<BenchEvent> rb = state.ringBuffer;
        final int batch = state.batchSize;
        final long loSeq = rb.tryClaim(batch);
        if (loSeq >= 0L) {
            final long hiSeq = loSeq + batch - 1L;
            try {
                for (long seq = loSeq; seq <= hiSeq; seq++) {
                    rb.get(seq).fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
                }
            } finally {
                rb.publish(loSeq, hiSeq);
            }
        }

        seed.batchChecksum = 0L;
        rb.drain(seed, batch);
        return seed.batchChecksum;
    }

    @Benchmark
    public long abqBatchRoundTrip(BatchState state, ThreadSeed seed) {
        final ArrayBlockingQueue<BenchEvent> q = state.abq;
        final int batch = state.batchSize;
        for (int i = 0; i < batch; i++) {
            final BenchEvent event = new BenchEvent();
            event.fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
            q.offer(event);
        }

        final List<BenchEvent> list = state.drainList;
        final int n = q.drainTo(list, batch);
        long sum = 0L;
        for (int i = 0; i < n; i++) {
            sum += list.get(i).value;
        }
        list.clear();
        return sum;
    }

    @Benchmark
    @Group("mpsc4P1C")
    @GroupThreads(4)
    public void mpscProduce(WorkState work, GroupState group, ProducerCounters counters, ThreadSeed seed) {
        final long tokens = work.workTokens;
        if (tokens > 0L) {
            Blackhole.consumeCPU(tokens);
        }

        final MpscRingBuffer<BenchEvent> rb = group.ringBuffer;
        final long seq = rb.tryClaim();
        if (seq < 0L) {
            counters.publishFailed++;
            Blackhole.consumeCPU(2);
            return;
        }

        try {
            rb.get(seq).fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
        } finally {
            rb.publish(seq);
        }
        counters.published++;
    }

    @Benchmark
    @Group("mpsc4P1C")
    @GroupThreads(1)
    public long mpscConsume(WorkState work, GroupState group, ConsumerCounters counters) {
        final int n = group.ringBuffer.drain(counters, CONCURRENT_DRAIN_BATCH);
        if (n > 0) {
            counters.consumed += n;
        } else {
            counters.emptyPolls++;
            Blackhole.consumeCPU(2);
        }
        return counters.checksum + work.workTokens;
    }

    @Benchmark
    @Group("abq4P1C")
    @GroupThreads(4)
    public void abqProduce(WorkState work, GroupState group, ProducerCounters counters, ThreadSeed seed) {
        final long tokens = work.workTokens;
        if (tokens > 0L) {
            Blackhole.consumeCPU(tokens);
        }

        final BenchEvent event = new BenchEvent();
        event.fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
        if (group.abq.offer(event)) {
            counters.published++;
        } else {
            counters.publishFailed++;
            Blackhole.consumeCPU(2);
        }
    }

    @Benchmark
    @Group("abq4P1C")
    @GroupThreads(1)
    public long abqConsume(WorkState work, GroupState group, ConsumerCounters counters) {
        final List<BenchEvent> list = counters.drainList;
        final int n = group.abq.drainTo(list, CONCURRENT_DRAIN_BATCH);
        if (n > 0) {
            long sum = counters.checksum;
            for (int i = 0; i < n; i++) {
                sum += list.get(i).value;
            }
            list.clear();
            counters.checksum = sum;
            counters.consumed += n;
        } else {
            counters.emptyPolls++;
            Blackhole.consumeCPU(2);
        }
        return counters.checksum + work.workTokens;
    }

    @Benchmark
    @Group("mpsc4P1CLatency")
    @GroupThreads(4)
    @BenchmarkMode(SampleTime)
    @OutputTimeUnit(NANOSECONDS)
    public boolean mpscProduceLatency(GroupState group, ThreadSeed seed) {
        Blackhole.consumeCPU(LATENCY_WORK_TOKENS);
        final MpscRingBuffer<BenchEvent> rb = group.ringBuffer;
        final long seq = rb.tryClaim();
        if (seq < 0L) {
            Blackhole.consumeCPU(2);
            return false;
        }

        try {
            rb.get(seq).fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
        } finally {
            rb.publish(seq);
        }
        return true;
    }

    @Benchmark
    @Group("mpsc4P1CLatency")
    @GroupThreads(1)
    @BenchmarkMode(SampleTime)
    @OutputTimeUnit(NANOSECONDS)
    public long mpscConsumeLatency(GroupState group, ThreadSeed consumerSink) {
        consumerSink.batchChecksum = 0L;
        final int n = group.ringBuffer.drain(consumerSink, CONCURRENT_DRAIN_BATCH);
        if (n == 0) {
            Blackhole.consumeCPU(2);
        }
        return consumerSink.batchChecksum;
    }

    @Benchmark
    @Group("abq4P1CLatency")
    @GroupThreads(4)
    @BenchmarkMode(SampleTime)
    @OutputTimeUnit(NANOSECONDS)
    public boolean abqProduceLatency(GroupState group, ThreadSeed seed) {
        Blackhole.consumeCPU(LATENCY_WORK_TOKENS);
        final BenchEvent event = new BenchEvent();
        event.fill(seed.threadId, seed.nextVal(), SAMPLE_MSG);
        final boolean ok = group.abq.offer(event);
        if (!ok) {
            Blackhole.consumeCPU(2);
        }
        return ok;
    }

    @Benchmark
    @Group("abq4P1CLatency")
    @GroupThreads(1)
    @BenchmarkMode(SampleTime)
    @OutputTimeUnit(NANOSECONDS)
    public long abqConsumeLatency(GroupState group, LatencyDrainBuffer sink) {
        final List<BenchEvent> list = sink.drainList;
        final int n = group.abq.drainTo(list, CONCURRENT_DRAIN_BATCH);
        if (n == 0) {
            Blackhole.consumeCPU(2);
            return 0L;
        }

        long sum = 0L;
        for (int i = 0; i < n; i++) {
            sum += list.get(i).value;
        }
        list.clear();
        return sum;
    }

    public static void main(String[] args) throws RunnerException {
        new Runner(new OptionsBuilder()
                .include(MpscRingBufferBenchmark.class.getSimpleName())
//                .addProfiler(GCProfiler.class)
                .build()).run();
    }

    @State(Scope.Benchmark)
    public static class BatchState {

        @Param(value = {"1", "32", "256"})
        int batchSize;

        MpscRingBuffer<BenchEvent> ringBuffer;

        ArrayBlockingQueue<BenchEvent> abq;

        List<BenchEvent> drainList;

        @Setup(Level.Iteration)
        public void setupIteration() {
            ringBuffer = new MpscRingBuffer<>(CAPACITY, BenchEvent::new);
            abq = new ArrayBlockingQueue<>(CAPACITY);
            drainList = new ArrayList<>(batchSize);
        }
    }

    @State(Scope.Benchmark)
    public static class WorkState {

        @Param(value = {"0", "64"})
        long workTokens;
    }

    @State(Scope.Group)
    public static class GroupState {

        MpscRingBuffer<BenchEvent> ringBuffer;

        ArrayBlockingQueue<BenchEvent> abq;

        @Setup(Level.Iteration)
        public void setupIteration() {
            ringBuffer = new MpscRingBuffer<>(CAPACITY, BenchEvent::new);
            abq = new ArrayBlockingQueue<>(CAPACITY);
        }
    }

    @State(Scope.Thread)
    public static class ThreadSeed implements MpscRingBuffer.EventHandler<BenchEvent> {

        long threadId;

        long cursor;

        long batchChecksum;

        @Setup(Level.Trial)
        public void setup() {
            threadId = Thread.currentThread().getId();
        }

        long nextVal() {
            return ++cursor;
        }

        @Override
        public void onEvent(BenchEvent event, long sequence, boolean endOfBatch) {
            batchChecksum += event.value;
            event.clear();
        }
    }

    @State(Scope.Thread)
    public static class LatencyDrainBuffer {

        final List<BenchEvent> drainList = new ArrayList<>(CONCURRENT_DRAIN_BATCH);
    }

    @AuxCounters(AuxCounters.Type.EVENTS)
    @State(Scope.Thread)
    public static class ProducerCounters {

        public long published;

        public long publishFailed;
    }

    @AuxCounters(AuxCounters.Type.EVENTS)
    @State(Scope.Thread)
    public static class ConsumerCounters implements MpscRingBuffer.EventHandler<BenchEvent> {

        public long consumed;

        public long emptyPolls;

        long checksum;

        final List<BenchEvent> drainList = new ArrayList<>(CONCURRENT_DRAIN_BATCH);

        @Override
        public void onEvent(BenchEvent event, long sequence, boolean endOfBatch) {
            checksum += event.value;
            event.clear();
        }
    }

    private static final class BenchEvent {

        long threadId;

        long value;

        String msg;

        void fill(long tid, long val, String message) {
            this.threadId = tid;
            this.value = val;
            this.msg = message;
        }

        void clear() {
            this.msg = null;
        }
    }
}
