package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.util.UnsafeUtils;
import sun.misc.Unsafe;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static cn.myperf4j.base.util.NumUtils.isPowerOfTwo;

/**
 * Created by LinShunkang on 2026/12/30
 * <p>
 * 基于预分配槽位与缓存 {@code producerLimit} 快路径的无锁有界 MPSC（多生产者-单消费者）环形队列：
 * <ul>
 *     <li>多生产者通过缓存的 {@code producerLimit} 免除热路径对消费者游标与槽位状态的跨核读取，支持单条与批量单次 CAS 申领槽位
 *     （队列空间不足时刷新一次消费者游标，仍不足则非阻塞返回 {@link #CLAIM_FAILED}），原地填充预分配事件对象后发布序列号，热路径零对象分配；</li>
 *     <li>{@code Slot.publishedSeq} 仅由生产者单向单调写入、单消费者只读校验，消费者回收槽位只需在批尾通过 {@code putOrderedLong}
 *     推进一次 {@code consumerSeq}，彻底消除消费者侧的全内存屏障与双向槽位写冲突；</li>
 *     <li>{@code producerSeq}、{@code producerLimit} 与 {@code consumerSeq} 采用前后各 128 字节缓存行填充，消除多核伪共享。</li>
 * </ul>
 */
public final class MpscRingBuffer<E> {

    public static final long CLAIM_FAILED = -1L;

    private final int capacity;

    private final int mask;

    private final Slot<E>[] slots;

    private final PaddedAtomicLong producerSeq = new PaddedAtomicLong();

    /**
     * 作为消费者游标上界（consumerSeq + capacity）的生产者侧缓存,在队列未满的绝大多数时刻，彻底切断生产者核心与消费者核心在
     * consumerSeq 缓存行上的跨核伪通信（MESI 缓存一致性风暴）
     */
    private final PaddedAtomicLong producerLimit = new PaddedAtomicLong();

    private final PaddedAtomicLong consumerSeq = new PaddedAtomicLong();

    public MpscRingBuffer(int capacity, Supplier<E> slotFactory) {
        Objects.requireNonNull(slotFactory, "slotFactory is null");
        if (capacity < 2 || !isPowerOfTwo(capacity)) {
            throw new IllegalArgumentException("capacity must be a power of two >= 2: " + capacity);
        }

        this.capacity = capacity;
        this.mask = capacity - 1;
        this.slots = generateSlots(capacity, slotFactory);
        this.producerLimit.lazySet(capacity);
    }

    @SuppressWarnings("unchecked")
    private Slot<E>[] generateSlots(int capacity, Supplier<E> slotFactory) {
        final Slot<E>[] slots = (Slot<E>[]) new Slot<?>[capacity];
        for (int i = 0; i < capacity; i++) {
            final E event = Objects.requireNonNull(slotFactory.get(), "slotFactory returned null");
            slots[i] = new Slot<>(event);
        }
        return slots;
    }

    /**
     * 非阻塞申领下一个可写序列号；当队列已满时立即返回 {@link #CLAIM_FAILED}。
     * 调用方申领成功后必须通过 {@link #get(long)} 填充数据，并在 {@code finally} 中调用 {@link #publish(long)}。
     */
    public long tryClaim() {
        long limit = producerLimit.get();
        final int capacity = this.capacity;
        while (true) {
            final long pSeq = producerSeq.get();
            if (pSeq >= limit && pSeq >= (limit = producerLimit.get())) {
                final long newLimit = consumerSeq.get() + capacity;
                if (pSeq >= newLimit) {
                    return CLAIM_FAILED;
                }
                producerLimit.lazySet(limit = newLimit);
            }

            if (producerSeq.compareAndSet(pSeq, pSeq + 1L)) {
                return pSeq;
            }
        }
    }

    /**
     * 单次 CAS 非阻塞批量申领 {@code count} 个连续可写序列号 {@code [loSeq, loSeq + count - 1]}；
     * 当剩余可用空间不足 {@code count} 时立即返回 {@link #CLAIM_FAILED}，返回成功时为起始序列号 {@code loSeq}。
     */
    public long tryClaim(int count) {
        if (count <= 0 || count > capacity) {
            throw new IllegalArgumentException("count must be in [1, " + capacity + "]: " + count);
        }

        long limit = producerLimit.get();
        final int capacity = this.capacity;
        while (true) {
            final long pSeq = producerSeq.get();
            final long nextProdSeq = pSeq + count;
            if (nextProdSeq > limit && nextProdSeq > (limit = producerLimit.get())) {
                final long newLimit = consumerSeq.get() + capacity;
                if (nextProdSeq > newLimit) {
                    return CLAIM_FAILED;
                }
                producerLimit.lazySet(limit = newLimit);
            }

            if (producerSeq.compareAndSet(pSeq, nextProdSeq)) {
                return pSeq;
            }
        }
    }

    public E get(long sequence) {
        return slots[(int) sequence & mask].event;
    }

    public void publish(long sequence) {
        slots[(int) sequence & mask].publish(sequence);
    }

    /**
     * 批量发布已填充完毕的连续序列区间 {@code [loSeq, hiSeq]}。
     * 采用逆序（{@code hiSeq -> loSeq}）发布，使首槽位 {@code loSeq} 最后可见，确保消费者单次 {@code drain} 即可观察到整批完整数据。
     */
    public void publish(long loSeq, long hiSeq) {
        if (loSeq > hiSeq) {
            throw new IllegalArgumentException("loSeq[" + loSeq + "] must be <= hiSeq[" + hiSeq + "]");
        }

        final int mask = this.mask;
        final Slot<E>[] slots = this.slots;
        for (long seq = hiSeq; seq >= loSeq; seq--) {
            slots[(int) seq & mask].publish(seq);
        }
    }

    public boolean tryPublish(Consumer<E> translator) {
        Objects.requireNonNull(translator, "translator is null");
        final long seq = tryClaim();
        if (seq < 0L) {
            return false;
        }

        try {
            translator.accept(slots[(int) seq & mask].event);
        } finally {
            publish(seq);
        }
        return true;
    }

    /**
     * 仅允许单消费者线程调用：尝试消费至多 1 个已发布槽位。
     */
    public boolean poll(Consumer<E> consumer) {
        Objects.requireNonNull(consumer, "consumer is null");
        final long seq = consumerSeq.getPlain();
        final Slot<E> slot = slots[(int) seq & mask];
        if (!slot.isPublished(seq)) {
            return false;
        }

        try {
            consumer.accept(slot.event);
        } finally {
            consumerSeq.lazySet(seq + 1L);
        }
        return true;
    }

    /**
     * 仅允许单消费者线程调用：批量消费当前所有连续已发布的槽位（上限为 {@link #capacity()}）。
     */
    public int drain(EventHandler<E> handler) {
        return drain(handler, capacity);
    }

    /**
     * 仅允许单消费者线程调用：按序消费至多 {@code maxBatchSize} 个连续已发布槽位。
     */
    public int drain(EventHandler<E> handler, int maxBatchSize) {
        Objects.requireNonNull(handler, "handler is null");
        if (maxBatchSize <= 0) {
            throw new IllegalArgumentException("maxBatchSize must be > 0: " + maxBatchSize);
        }

        final int m = this.mask;
        final Slot<E>[] slots = this.slots;
        final long firstSeq = consumerSeq.getPlain();
        final Slot<E> firstSlot = slots[(int) firstSeq & m];
        if (!firstSlot.isPublished(firstSeq)) {
            return 0;
        }

        long seq = firstSeq;
        Slot<E> slot = firstSlot;
        try {
            while (true) {
                final long nextSeq = seq + 1L;
                final Slot<E> nextSlot = nextSeq - firstSeq < maxBatchSize ? slots[(int) nextSeq & m] : null;
                final boolean endOfBatch = nextSlot == null || !nextSlot.isPublished(nextSeq);
                handler.onEvent(slot.event, seq++, endOfBatch);
                slot = nextSlot;
                if (endOfBatch) {
                    break;
                }
            }
        } finally {
            consumerSeq.lazySet(seq);
        }
        return (int) (seq - firstSeq);
    }

    public int capacity() {
        return capacity;
    }

    public long producerSeq() {
        return producerSeq.get();
    }

    public long consumerSeq() {
        return consumerSeq.get();
    }

    public int size() {
        final long cSeq = consumerSeq.get();
        final long pSeq = producerSeq.get();
        final long diff = pSeq - cSeq;
        if (diff <= 0L) {
            return 0;
        }
        return diff >= capacity ? capacity : (int) diff;
    }

    public boolean isEmpty() {
        return consumerSeq.get() >= producerSeq.get();
    }

    public boolean hasAvailable() {
        final long cSeq = consumerSeq.get();
        return slots[(int) cSeq & mask].isPublished(cSeq);
    }

    /**
     * 仅允许单消费者线程调用：判断是否存在生产者已成功 CAS 申领序列号、但尚未完成 {@link #publish(long)} 发布的槽位。
     */
    public boolean hasInFlightClaim() {
        final long cSeq = consumerSeq.get();
        return cSeq < producerSeq.get() && !slots[(int) cSeq & mask].isPublished(cSeq);
    }

    @FunctionalInterface
    public interface EventHandler<E> {

        void onEvent(E event, long sequence, boolean endOfBatch);
    }

    private static final class Slot<E> {

        private static final Unsafe UNSAFE = UnsafeUtils.getUnsafe();

        private static final long SLOT_SEQ_OFFSET = UnsafeUtils.fieldOffset(Slot.class, "publishedSeq");

        volatile long publishedSeq;

        final E event;

        Slot(E event) {
            this.event = event;
        }

        void publish(long sequence) {
            UNSAFE.putOrderedLong(this, SLOT_SEQ_OFFSET, sequence + 1L);
        }

        boolean isPublished(long sequence) {
            return publishedSeq == sequence + 1L;
        }
    }
}
