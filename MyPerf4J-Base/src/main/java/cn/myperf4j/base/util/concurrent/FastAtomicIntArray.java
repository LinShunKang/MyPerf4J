package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.util.UnsafeUtils;
import sun.misc.Unsafe;

import java.io.Serializable;

import static cn.myperf4j.base.util.NumUtils.isPowerOfTwo;
import static java.lang.Integer.numberOfLeadingZeros;
import static java.lang.Thread.currentThread;

/**
 * Created by LinShunkang on 2024/02/14
 */
public final class FastAtomicIntArray implements AtomicIntArray, Serializable {

    private static final long serialVersionUID = -4361761107900070905L;

    private static final Unsafe UNSAFE = UnsafeUtils.getUnsafe();
    private static final int I_BASE = Unsafe.ARRAY_INT_BASE_OFFSET;
    private static final int I_SCALE = Unsafe.ARRAY_INT_INDEX_SCALE;
    private static final int I_SHIFT = 31 - numberOfLeadingZeros(I_SCALE);

    private static final int O_BASE = Unsafe.ARRAY_OBJECT_BASE_OFFSET;
    private static final int O_SCALE = Unsafe.ARRAY_OBJECT_INDEX_SCALE;
    private static final int O_SHIFT = 31 - numberOfLeadingZeros(O_SCALE);

    // 32 ints (128 bytes) head/tail padding isolates adjacent heap objects and L2 cache-line sectors.
    private static final int PADDING_INTS = 32;
    private static final long DATA_BASE_OFFSET = I_BASE + ((long) PADDING_INTS << I_SHIFT);
    private static final int DEFAULT_SHARDS = defaultShards();

    static {
        if (!isPowerOfTwo(I_SCALE) || !isPowerOfTwo(O_SCALE)) {
            throw new Error("data type scale not a power of two");
        }
    }

    private final int shards;

    private final int shardMask;

    private final int length;

    /**
     * Lazily allocated per-shard padded arrays ({@code int[shards][PADDING_INTS + length + PADDING_INTS]}).
     * Elements within each shard are contiguous for L1D/TLB spatial locality, while shards are lazily allocated
     * and isolated by 128-byte padding to eliminate false sharing across threads.
     */
    private final int[][] cells;

    public FastAtomicIntArray(int length) {
        this(length, DEFAULT_SHARDS);
    }

    public FastAtomicIntArray(int length, int shards) {
        if (length < 0) {
            throw new IllegalArgumentException("negative length: " + length);
        }

        if (!isPowerOfTwo(shards)) {
            throw new IllegalArgumentException("shards not a power of two");
        }

        this.shards = shards;
        this.shardMask = shards - 1;
        this.length = length;
        this.cells = new int[shards][];
    }

    private static int defaultShards() {
        final int cpus = Runtime.getRuntime().availableProcessors();
        final int n = -1 >>> numberOfLeadingZeros(cpus - 1);
        final int pow2 = n < 0 ? 4 : n + 1;
        return Math.min(32, Math.max(4, pow2));
    }

    private void checkIndex(int index) {
        if (index < 0 || index >= this.length) {
            throw new IndexOutOfBoundsException("index " + index);
        }
    }

    private static long dataByteOffset(int index) {
        return DATA_BASE_OFFSET + ((long) index << I_SHIFT);
    }

    private static long cellByteOffset(int shardIdx) {
        return O_BASE + ((long) shardIdx << O_SHIFT);
    }

    private int[] getCellPlain(int shardIdx) {
        return (int[]) UNSAFE.getObject(cells, cellByteOffset(shardIdx));
    }

    private int[] getCellVolatile(int shardIdx) {
        return (int[]) UNSAFE.getObjectVolatile(cells, cellByteOffset(shardIdx));
    }

    private int[] initCell(int shardIdx) {
        final long offset = cellByteOffset(shardIdx);
        final int[] newCell = new int[PADDING_INTS + length + PADDING_INTS];
        if (UNSAFE.compareAndSwapObject(cells, offset, null, newCell)) {
            return newCell;
        }
        return (int[]) UNSAFE.getObjectVolatile(cells, offset);
    }

    @Override
    public int length() {
        return length;
    }

    @Override
    public int get(int index) {
        checkIndex(index);

        int result = 0;
        final long offset = dataByteOffset(index);
        for (int shardIdx = 0; shardIdx < shards; shardIdx++) {
            final int[] cell = getCellVolatile(shardIdx);
            if (cell != null) {
                result += UNSAFE.getIntVolatile(cell, offset);
            }
        }
        return result;
    }

    @Override
    public int getAndIncrement(int index) {
        return getAndAdd(index, 1);
    }

    @Override
    public int getAndAdd(int index, int delta) {
        checkIndex(index);

        final int shardIdx = shardMask & hash(currentThread().getId());
        int[] cell = getCellPlain(shardIdx);
        if (cell == null) {
            cell = initCell(shardIdx);
        }
        return UNSAFE.getAndAddInt(cell, dataByteOffset(index), delta);
    }

    private static int hash(long threadId) {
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
        final long bytesToZero = (long) length * I_SCALE;
        for (int shardIdx = 0; shardIdx < shards; shardIdx++) {
            final int[] cell = getCellVolatile(shardIdx);
            if (cell != null) {
                UNSAFE.setMemory(cell, DATA_BASE_OFFSET, bytesToZero, (byte) 0);
            }
        }
    }

    @Override
    public long fillSortedKvs(LongBuf longBuf) {
        int activeCnt = 0;
        final int[][] activeCells = new int[shards][];
        for (int shardIdx = 0; shardIdx < shards; shardIdx++) {
            final int[] cell = getCellVolatile(shardIdx);
            if (cell != null) {
                activeCells[activeCnt++] = cell;
            }
        }

        if (activeCnt == 0) {
            return 0L;
        }

        long totalCount = 0L;
        if (activeCnt == 1) {
            final int[] cell = activeCells[0];
            for (int i = 0; i < length; ++i) {
                final int count = UNSAFE.getIntVolatile(cell, dataByteOffset(i));
                if (count > 0) {
                    longBuf.write(i, count);
                    totalCount += count;
                }
            }
            return totalCount;
        }

        for (int i = 0; i < length; ++i) {
            int count = 0;
            final long offset = dataByteOffset(i);
            for (int s = 0; s < activeCnt; ++s) {
                count += UNSAFE.getIntVolatile(activeCells[s], offset);
            }

            if (count > 0) {
                longBuf.write(i, count);
                totalCount += count;
            }
        }
        return totalCount;
    }
}
