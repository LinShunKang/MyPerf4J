package cn.myperf4j.base.util.concurrent;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Created by LinShunkang on 2024/02/14
 */
public final class FastAtomicIntArrayTest extends AtomicIntArrayTest {

    @Override
    public AtomicIntArray createInstance() {
        return new FastAtomicIntArray(1024);
    }

    @Test
    public void testIllegalConstructorArguments() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FastAtomicIntArray(-1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FastAtomicIntArray(128, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FastAtomicIntArray(128, -4));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FastAtomicIntArray(128, 3));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new FastAtomicIntArray(128, 6));
    }

    @Test
    public void testShardCollisionConcurrentUpdates() throws InterruptedException, BrokenBarrierException {
        final FastAtomicIntArray smallShardsArray = new FastAtomicIntArray(256, 4);
        final int threadCnt = 16;
        final ExecutorService executor = Executors.newFixedThreadPool(threadCnt);
        try {
            runConcurrentRound(smallShardsArray, executor, threadCnt, 8_192, 16);
            smallShardsArray.reset();
            runConcurrentRound(smallShardsArray, executor, threadCnt, 8_192, 256);
        } finally {
            executor.shutdownNow();
        }
    }
}
