package cn.myperf4j.base.util.concurrent;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import static cn.myperf4j.base.util.concurrent.MpscRingBuffer.CLAIM_FAILED;
import static java.util.concurrent.TimeUnit.SECONDS;

/**
 * Created by LinShunkang on 2026/12/30
 */
public class MpscRingBufferTest {

    private static final class MutableCell {

        int producerId;

        int seqInProducer;

        void reset() {
            producerId = 0;
            seqInProducer = 0;
        }
    }

    @Test
    public void testInvalidConstructorAndDrainArguments() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MpscRingBuffer<>(1, MutableCell::new));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new MpscRingBuffer<>(3, MutableCell::new));
        Assertions.assertThrows(NullPointerException.class, () -> new MpscRingBuffer<>(4, null));
        Assertions.assertThrows(NullPointerException.class, () -> new MpscRingBuffer<MutableCell>(4, () -> null));

        final MpscRingBuffer<MutableCell> rb = new MpscRingBuffer<>(4, MutableCell::new);
        Assertions.assertThrows(IllegalArgumentException.class, () -> rb.tryClaim(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> rb.tryClaim(5));
        Assertions.assertThrows(NullPointerException.class, () -> rb.drain(null, 2));
        Assertions.assertThrows(IllegalArgumentException.class, () -> rb.drain((e, s, end) -> e.reset(), 0));
    }

    @Test
    public void testBatchClaimAndReverseBatchPublishWrapAround() {
        final MpscRingBuffer<MutableCell> rb = new MpscRingBuffer<>(8, MutableCell::new);
        final long lo1 = rb.tryClaim(5);
        Assertions.assertEquals(0L, lo1);
        // 剩余 3 个槽位，再申领 4 个应非阻塞返回 CLAIM_FAILED
        Assertions.assertEquals(CLAIM_FAILED, rb.tryClaim(4));
        for (int i = 0; i < 5; i++) {
            rb.get(lo1 + i).seqInProducer = 10 + i;
        }
        rb.publish(lo1, lo1 + 4);

        final List<Integer> values = new ArrayList<>();
        final int[] endCount = {0};
        Assertions.assertEquals(5, rb.drain((cell, seq, endOfBatch) -> {
            values.add(cell.seqInProducer);
            cell.reset();
            if (endOfBatch) {
                endCount[0]++;
            }
        }));
        Assertions.assertEquals(Arrays.asList(10, 11, 12, 13, 14), values);
        Assertions.assertEquals(1, endCount[0]);

        // 跨越环形数组末尾回绕批量申领 6 个槽位（序列号 5..10，索引 5,6,7,0,1,2）
        final long lo2 = rb.tryClaim(6);
        Assertions.assertEquals(5L, lo2);
        for (int i = 0; i < 6; i++) {
            rb.get(lo2 + i).seqInProducer = 20 + i;
        }
        rb.publish(lo2, lo2 + 5);

        values.clear();
        Assertions.assertEquals(6, rb.drain((cell, seq, endOfBatch) -> {
            values.add(cell.seqInProducer);
            cell.reset();
        }));
        Assertions.assertEquals(Arrays.asList(20, 21, 22, 23, 24, 25), values);
        Assertions.assertTrue(rb.isEmpty());
    }

    @Test
    public void testClaimPublishEndOfBatchInFlightAndHandlerExceptionRecovery() {
        final MpscRingBuffer<MutableCell> rb = new MpscRingBuffer<>(4, MutableCell::new);
        Assertions.assertEquals(4, rb.capacity());
        Assertions.assertTrue(rb.isEmpty());
        Assertions.assertEquals(0, rb.size());
        Assertions.assertFalse(rb.hasAvailable());
        Assertions.assertFalse(rb.hasInFlightClaim());

        // 1. 申领但尚未 publish 时应识别为 in-flight claim
        final long firstSeq = rb.tryClaim();
        Assertions.assertEquals(0L, firstSeq);
        Assertions.assertFalse(rb.hasAvailable());
        Assertions.assertTrue(rb.hasInFlightClaim());
        rb.get(firstSeq).seqInProducer = 100;
        rb.publish(firstSeq);
        Assertions.assertTrue(rb.hasAvailable());
        Assertions.assertFalse(rb.hasInFlightClaim());

        // 2. 填满剩余 3 个槽位，第 5 次非阻塞返回 CLAIM_FAILED
        for (int i = 1; i < 4; i++) {
            final int val = 100 + i;
            Assertions.assertTrue(rb.tryPublish(cell -> cell.seqInProducer = val));
        }
        Assertions.assertEquals(4, rb.size());
        Assertions.assertEquals(CLAIM_FAILED, rb.tryClaim());
        Assertions.assertFalse(rb.tryPublish(cell -> cell.seqInProducer = 999));

        // 3. 验证 maxBatchSize=2 时的 endOfBatch 边界标记
        final List<String> batchTrace = new ArrayList<>();
        final int c1 = rb.drain((cell, seq, endOfBatch) -> {
            batchTrace.add(seq + ":" + cell.seqInProducer + ":" + endOfBatch);
            cell.reset();
        }, 2);
        Assertions.assertEquals(2, c1);
        Assertions.assertEquals("0:100:false", batchTrace.get(0));
        Assertions.assertEquals("1:101:true", batchTrace.get(1));
        Assertions.assertEquals(2, rb.size());

        // 4. 验证 handler 抛异常时槽位依然被回收且 consumerSeq 正常推进，不会卡死队列
        Assertions.assertThrows(IllegalStateException.class, () -> rb.drain((cell, seq, endOfBatch) -> {
            cell.reset();
            throw new IllegalStateException("handler-boom");
        }, 2));
        Assertions.assertEquals(3L, rb.consumerSeq());
        Assertions.assertEquals(1, rb.size());

        final List<Integer> lastOne = new ArrayList<>();
        Assertions.assertTrue(rb.poll(cell -> {
            lastOne.add(cell.seqInProducer);
            cell.reset();
        }));
        Assertions.assertEquals(1, lastOne.size());
        Assertions.assertEquals(103, lastOne.get(0).intValue());
        Assertions.assertFalse(rb.poll(MutableCell::reset));
        Assertions.assertTrue(rb.isEmpty());

        // 5. 环形回绕后再写满一轮确保所有槽位均正常复用
        for (int i = 0; i < 4; i++) {
            final int v = 200 + i;
            Assertions.assertTrue(rb.tryPublish(cell -> cell.seqInProducer = v));
        }
        Assertions.assertEquals(4, rb.drain((cell, seq, end) -> cell.reset()));
        Assertions.assertTrue(rb.isEmpty());
    }

    @Test
    public void testMultiProducerSingleConsumerHighContentionOrderAndZeroLoss() throws Exception {
        final MpscRingBuffer<MutableCell> rb = new MpscRingBuffer<>(64, MutableCell::new);
        final int producers = 8;
        final int itemsPerProducer = 2000;
        final CountDownLatch startGate = new CountDownLatch(1);
        final AtomicBoolean producersDone = new AtomicBoolean();

        final List<Thread> threads = new ArrayList<>(producers);
        for (int p = 0; p < producers; p++) {
            final int pid = p;
            final Thread t = new Thread(() -> {
                try {
                    startGate.await(2, SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                for (int seq = 1; seq <= itemsPerProducer; seq++) {
                    long slotSeq;
                    while ((slotSeq = rb.tryClaim()) < 0L) {
                        Thread.yield();
                    }
                    try {
                        final MutableCell cell = rb.get(slotSeq);
                        cell.producerId = pid;
                        cell.seqInProducer = seq;
                    } finally {
                        rb.publish(slotSeq);
                    }
                }
            });
            threads.add(t);
            t.start();
        }

        final int[] expectedNextSeq = new int[producers];
        Arrays.fill(expectedNextSeq, 1);

        final int[] totalConsumed = {0};
        final Thread consumer = new Thread(() -> {
            while (!producersDone.get() || !rb.isEmpty()) {
                final int n = rb.drain((cell, sequence, endOfBatch) -> {
                    final int pid = cell.producerId;
                    final int s = cell.seqInProducer;
                    cell.reset();
                    Assertions.assertEquals(expectedNextSeq[pid], s, "Out-of-order for producer " + pid);
                    expectedNextSeq[pid] = s + 1;
                    totalConsumed[0]++;
                }, 16);
                if (n == 0) {
                    Thread.yield();
                }
            }
        });
        consumer.start();

        startGate.countDown();
        for (Thread t : threads) {
            t.join(5000L);
        }
        producersDone.set(true);
        consumer.join(5000L);

        Assertions.assertEquals(producers * itemsPerProducer, totalConsumed[0]);
        Assertions.assertEquals((long) producers * itemsPerProducer, rb.consumerSeq());
        Assertions.assertTrue(rb.isEmpty());
    }
}
