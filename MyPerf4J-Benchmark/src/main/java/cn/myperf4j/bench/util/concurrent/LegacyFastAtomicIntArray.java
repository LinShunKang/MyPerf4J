package cn.myperf4j.bench.util.concurrent;

import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.util.UnsafeUtils;
import cn.myperf4j.base.util.concurrent.AtomicIntArray;
import sun.misc.Unsafe;

import java.io.Serializable;

import static cn.myperf4j.base.util.NumUtils.isPowerOfTwo;
import static java.lang.Integer.numberOfLeadingZeros;
import static java.lang.Thread.currentThread;

/**
 * Created by LinShunkang on 2026/12/26
 */
public class LegacyFastAtomicIntArray implements AtomicIntArray, Serializable {

    private static final long serialVersionUID = -4361761107900070905L;

    private static final Unsafe UNSAFE = UnsafeUtils.getUnsafe();
    private static final int BASE = Unsafe.ARRAY_INT_BASE_OFFSET;
    private static final int SCALE = Unsafe.ARRAY_INT_INDEX_SCALE;
    private static final int SHIFT = 31 - numberOfLeadingZeros(SCALE);
    private static final int FALSE_SHARING_SHIFT = 31 - numberOfLeadingZeros(64 / SCALE);

    static {
        if (!isPowerOfTwo(SCALE)) {
            throw new Error("data type scale not a power of two");
        }
    }

    private final int shards;

    private final int length;

    private final int actualLength;

    /**
     * Represents a flattened 2D array structure.
     * <ul>
     * <li>{@code n}: shards</li>
     * <li>{@code m}: length</li>
     * </ul>
     * <p><strong>2D Array Structure ({@code int[n][m]}):</strong></p>
     * <pre>{@code
     * [
     * [A11, A12, A13, ... , A1m],
     * [A21, A22, A23, ... , A2m],
     * ...
     * [An1, An2, An3, ... , Anm]
     * ]
     * }</pre>
     * <p><strong>Equivalent 1D Array Structure ({@code int[n * m]}):</strong></p>
     * <pre>{@code
     * [A11, A12, A13, ... , A1m, A21, A22, A23, ... , A2m, ... , An1, An2, An3, ... , Anm]
     * }</pre>
     */
    private final int[] array;

    public LegacyFastAtomicIntArray(int length) {
        this(length, 4);
    }

    public LegacyFastAtomicIntArray(int length, int shards) {
        if (!isPowerOfTwo(shards)) {
            throw new IllegalArgumentException("shards not a power of two");
        }

        this.shards = shards;
        this.length = length;
        this.actualLength = length << (FALSE_SHARING_SHIFT + (31 - numberOfLeadingZeros(shards)));
        this.array = new int[actualLength];
    }

    private long checkedByteOffset(int index) {
        if (index < 0 || index >= this.actualLength) {
            throw new IndexOutOfBoundsException("index " + index);
        }
        return byteOffset(index);
    }

    private static long byteOffset(int index) {
        return ((long) index << SHIFT) + BASE;
    }

    @Override
    public int length() {
        return length;
    }

    @Override
    public int get(int index) {
        int result = 0;
        final int[] array = this.array;
        final int length = this.length;
        for (int shardIdx = 0; shardIdx < shards; shardIdx++) {
            result += UNSAFE.getIntVolatile(array, checkedByteOffset(actualIndex(index, shardIdx, length)));
        }
        return result;
    }

    private static int actualIndex(int index, int shardIdx, int length) {
        return (index + shardIdx * length) << FALSE_SHARING_SHIFT;
    }

    @Override
    public int getAndIncrement(int index) {
        return getAndAdd(index, 1);
    }

    @Override
    public int getAndAdd(int index, int delta) {
        final int shardIdx = (shards - 1) & hash(currentThread().getId());
        final long byteOffset = checkedByteOffset(actualIndex(index, shardIdx, length));
        return UNSAFE.getAndAddInt(array, byteOffset, delta);
    }

    private int hash(long threadId) {
        return (int) (threadId >>> 16 ^ threadId);
    }

    @Override
    public int incrementAndGet(int index) {
        return addAndGet(index, 1);
    }

    @Override
    public int addAndGet(int index, int delta) {
        return getAndAdd(index, delta) + delta;
    }

    @Override
    public void reset() {
        UNSAFE.setMemory(array, byteOffset(0), (long) actualLength * SCALE, (byte) 0);
    }

    @Override
    public long fillSortedKvs(LongBuf longBuf) {
        long totalCount = 0L;
        for (int i = 0, len = length(); i < len; ++i) {
            final int count = get(i);
            if (count > 0) {
                longBuf.write(i, count);
                totalCount += count;
            }
        }
        return totalCount;
    }
}
