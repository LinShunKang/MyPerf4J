package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.util.UnsafeUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Created by LinShunkang on 2026/12/31
 */
public class PaddedAtomicLongTest {

    @Test
    public void testMemoryLayoutAndBasicOperations() {
        final long valueOffset = UnsafeUtils.fieldOffset(PaddedAtomicLongValue.class, "value");
        final long postPadStartOffset = UnsafeUtils.fieldOffset(PaddedAtomicLong.class, "p16");
        Assertions.assertTrue(valueOffset >= 128L, "Expected >= 128B pre-padding, actual offset=" + valueOffset);
        Assertions.assertTrue(postPadStartOffset >= valueOffset + 8L,
                "Expected post-padding after value, actual=" + postPadStartOffset);

        final PaddedAtomicLong val = new PaddedAtomicLong();
        Assertions.assertEquals(0L, val.get());
        Assertions.assertEquals(0L, val.getPlain());

        val.setPlain(7L);
        Assertions.assertEquals(7L, val.getPlain());

        val.set(42L);
        Assertions.assertEquals(42L, val.get());
        Assertions.assertEquals(42, val.intValue());
        Assertions.assertEquals(42L, val.longValue());
        Assertions.assertEquals("42", val.toString());

        val.lazySet(100L);
        Assertions.assertEquals(100L, val.get());

        Assertions.assertFalse(val.compareAndSet(99L, 200L));
        Assertions.assertTrue(val.compareAndSet(100L, 200L));
        Assertions.assertEquals(200L, val.getAndSet(10L));
        Assertions.assertEquals(10L, val.getAndIncrement());
        Assertions.assertEquals(12L, val.incrementAndGet());
        Assertions.assertEquals(12L, val.getAndDecrement());
        Assertions.assertEquals(10L, val.decrementAndGet());
        Assertions.assertEquals(10L, val.getAndAdd(5L));
        Assertions.assertEquals(25L, val.addAndGet(10L));

        final PaddedAtomicLong initialized = new PaddedAtomicLong(-123L);
        Assertions.assertEquals(-123L, initialized.get());
    }

    @Test
    public void testConcurrentIncrementAndCas() throws Exception {
        final int threads = 8, loops = 50_000;
        final PaddedAtomicLong counter = new PaddedAtomicLong();
        final PaddedAtomicLong casCounter = new PaddedAtomicLong();
        final CountDownLatch startGate = new CountDownLatch(1);
        final List<Thread> workers = new ArrayList<>(threads);
        for (int t = 0; t < threads; t++) {
            final Thread worker = new Thread(() -> {
                try {
                    startGate.await(2, SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                for (int i = 0; i < loops; i++) {
                    counter.incrementAndGet();
                    while (true) {
                        final long cur = casCounter.get();
                        if (casCounter.compareAndSet(cur, cur + 1L)) {
                            break;
                        }
                    }
                }
            });
            workers.add(worker);
            worker.start();
        }

        startGate.countDown();
        for (Thread worker : workers) {
            worker.join(5000L);
        }

        final long expected = (long) threads * loops;
        Assertions.assertEquals(expected, counter.get());
        Assertions.assertEquals(expected, casCounter.get());
    }
}
