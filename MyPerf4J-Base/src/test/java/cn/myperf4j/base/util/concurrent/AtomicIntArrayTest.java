package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.util.NumUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Created by LinShunkang on 2020/11/24
 */
public abstract class AtomicIntArrayTest {

    protected AtomicIntArray atomicIntArray;

    @BeforeEach
    public void setUp() {
        this.atomicIntArray = createInstance();
    }

    protected abstract AtomicIntArray createInstance();

    @Test
    public void testReset() {
        final int length = atomicIntArray.length();
        for (int i = 0; i < length; i++) {
            atomicIntArray.getAndAdd(i, i);
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(i, atomicIntArray.get(i));
        }

        atomicIntArray.reset();

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(0, atomicIntArray.get(i));
        }
    }

    @Test
    public void testIncrementAndGet() {
        final int length = atomicIntArray.length();
        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(1, atomicIntArray.incrementAndGet(i));
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(1, atomicIntArray.get(i));
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(2, atomicIntArray.incrementAndGet(i));
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(2, atomicIntArray.get(i));
        }
    }

    @Test
    public void testGetAndIncrement() {
        final int length = atomicIntArray.length();
        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(0, atomicIntArray.getAndIncrement(i));
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(1, atomicIntArray.get(i));
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(1, atomicIntArray.getAndIncrement(i));
        }

        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(2, atomicIntArray.get(i));
        }
    }

    @Test
    public void testAddAndGetAndBounds() {
        final int length = atomicIntArray.length();
        for (int i = 0; i < length; i++) {
            Assertions.assertEquals(i + 3, atomicIntArray.addAndGet(i, i + 3));
            Assertions.assertEquals(i + 3, atomicIntArray.getAndAdd(i, 5));
            Assertions.assertEquals(i + 8, atomicIntArray.get(i));
        }

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> atomicIntArray.get(-1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> atomicIntArray.get(length));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> atomicIntArray.getAndIncrement(-1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> atomicIntArray.getAndIncrement(length));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> atomicIntArray.getAndAdd(-1, 2));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> atomicIntArray.getAndAdd(length, 2));
    }

    @Test
    public void testFillSortedKvsSingleThread() {
        final int length = atomicIntArray.length();
        try (LongBuf emptyBuf = new LongBuf(length)) {
            Assertions.assertEquals(0L, atomicIntArray.fillSortedKvs(emptyBuf));
            Assertions.assertEquals(0, emptyBuf.writerIndex());
        }

        long expectedTotal = 0L;
        int expectedKinds = 0;
        for (int i = 0; i < length; i += 3) {
            final int count = (i % 7) + 1;
            atomicIntArray.addAndGet(i, count);
            expectedTotal += count;
            expectedKinds++;
        }

        try (LongBuf longBuf = new LongBuf(length)) {
            Assertions.assertEquals(expectedTotal, atomicIntArray.fillSortedKvs(longBuf));
            Assertions.assertEquals(expectedKinds, longBuf.writerIndex());

            int expectedKey = 0;
            for (int idx = 0; idx < longBuf.writerIndex(); idx++) {
                final long kv = longBuf.getLong(idx);
                Assertions.assertEquals(expectedKey, NumUtils.parseKey(kv));
                Assertions.assertEquals((expectedKey % 7) + 1, NumUtils.parseValue(kv));
                expectedKey += 3;
            }
        }
    }

    @Test
    public void testConcurrentHotSpotUpdates() throws InterruptedException, BrokenBarrierException {
        final int length = atomicIntArray.length();
        final int hotBound = Math.min(16, length);
        final int threadCnt = Math.max(16, Runtime.getRuntime().availableProcessors() * 2);
        final int opsPerThread = 10_000;
        final ExecutorService executor = Executors.newFixedThreadPool(threadCnt);
        try {
            runConcurrentRound(atomicIntArray, executor, threadCnt, opsPerThread, hotBound);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void testConcurrentRandomUpdatesAndMultiRoundReset() throws InterruptedException, BrokenBarrierException {
        final int rounds = 256;
        final int opsPerThread = 4_096;
        final int length = atomicIntArray.length();
        final int threadCnt = Math.max(8, Runtime.getRuntime().availableProcessors());
        final ExecutorService executor = Executors.newFixedThreadPool(threadCnt);
        try {
            for (int r = 0; r < rounds; r++) {
                final int keyBound = (r & 1) == 0 ? Math.min(32, length) : length;
                runConcurrentRound(atomicIntArray, executor, threadCnt, opsPerThread, keyBound);

                atomicIntArray.reset();
                for (int i = 0; i < length; i++) {
                    Assertions.assertEquals(0, atomicIntArray.get(i), "round=" + r + ", index=" + i);
                }

                try (LongBuf longBuf = new LongBuf(length)) {
                    Assertions.assertEquals(0L, atomicIntArray.fillSortedKvs(longBuf), "round=" + r);
                    Assertions.assertEquals(0, longBuf.writerIndex(), "round=" + r);
                }
            }
        } finally {
            executor.shutdownNow();
        }
    }

    protected static void runConcurrentRound(AtomicIntArray target,
                                             ExecutorService executor,
                                             int threadCnt,
                                             int opsPerThread,
                                             int keyBound) throws InterruptedException, BrokenBarrierException {
        final int length = target.length();
        final AtomicIntegerArray expected = new AtomicIntegerArray(length);
        final CyclicBarrier startBarrier = new CyclicBarrier(threadCnt + 1);
        final CyclicBarrier endBarrier = new CyclicBarrier(threadCnt + 1);
        final AtomicReference<Throwable> workerError = new AtomicReference<>();
        for (int t = 0; t < threadCnt; t++) {
            final int workerId = t;
            executor.execute(() -> {
                try {
                    startBarrier.await();
                    final ThreadLocalRandom random = ThreadLocalRandom.current();
                    for (int i = 0; i < opsPerThread; i++) {
                        final int idx = random.nextInt(keyBound);
                        final int delta = random.nextInt(1, 16);
                        switch ((workerId + i) & 3) {
                            case 0:
                                target.getAndIncrement(idx);
                                expected.getAndIncrement(idx);
                                break;
                            case 1:
                                target.incrementAndGet(idx);
                                expected.incrementAndGet(idx);
                                break;
                            case 2:
                                target.getAndAdd(idx, delta);
                                expected.getAndAdd(idx, delta);
                                break;
                            default:
                                target.addAndGet(idx, delta);
                                expected.addAndGet(idx, delta);
                                break;
                        }
                    }
                } catch (Throwable err) {
                    workerError.compareAndSet(null, err);
                } finally {
                    try {
                        endBarrier.await();
                    } catch (InterruptedException | BrokenBarrierException e) {
                        workerError.compareAndSet(null, e);
                    }
                }
            });
        }

        startBarrier.await();
        endBarrier.await();
        if (workerError.get() != null) {
            Assertions.fail("Worker thread failed", workerError.get());
        }

        long expectedTotal = 0L;
        int expectedNonZero = 0;
        for (int i = 0; i < length; i++) {
            final int expVal = expected.get(i);
            Assertions.assertEquals(expVal, target.get(i), "index=" + i);
            if (expVal > 0) {
                expectedTotal += expVal;
                expectedNonZero++;
            }
        }

        try (LongBuf longBuf = new LongBuf(length)) {
            final long actualTotal = target.fillSortedKvs(longBuf);
            Assertions.assertEquals(expectedTotal, actualTotal);
            Assertions.assertEquals(expectedNonZero, longBuf.writerIndex());

            int prevKey = -1;
            for (int pos = 0; pos < longBuf.writerIndex(); pos++) {
                final long kv = longBuf.getLong(pos);
                final int key = NumUtils.parseKey(kv);
                final int val = NumUtils.parseValue(kv);
                Assertions.assertTrue(key > prevKey, "Keys must be strictly ascending: " + prevKey + " -> " + key);
                Assertions.assertEquals(expected.get(key), val, "LongBuf mismatch at key=" + key);
                prevKey = key;
            }
        }
    }

    @Test
    public void testBitShift() {
        for (int i = 0; i < 1024; i++) {
            Assertions.assertEquals(i << 1, i * 2);
            Assertions.assertEquals(i << 1, i * (1 << 1));

            Assertions.assertEquals(i << 2, i * 4);
            Assertions.assertEquals(i << 2, i * (1 << 2));

            Assertions.assertEquals(i << 3, i * 8);
            Assertions.assertEquals(i << 3, i * (1 << 3));

            Assertions.assertEquals(i << 4, i * 16);
            Assertions.assertEquals(i << 4, i * (1 << 4));
        }
    }
}
