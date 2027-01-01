package cn.myperf4j.core.recorder;

import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.util.concurrent.AtomicIntArray;
import cn.myperf4j.base.util.concurrent.AtomicIntHashCounter;
import cn.myperf4j.base.util.concurrent.FastAtomicIntArray;
import cn.myperf4j.base.util.concurrent.IntHashCounter;
import cn.myperf4j.base.util.concurrent.SimpleAtomicIntArray;

import static java.lang.Integer.MAX_VALUE;

/**
 * Created by LinShunkang on 2018/3/13
 */
public final class Recorder {

    private final int methodTagId;

    private final int timingArrLen;

    private final AtomicIntArray timingArr;

    private final IntHashCounter timingMap;

    private volatile boolean hasRecord;

    public Recorder(int methodTagId, RecorderSpec spec) {
        this(methodTagId, spec.timingArrayCap(), spec.timingMapCap(), spec.isFastArray());
    }

    public Recorder(int methodTagId, int timingArrayCap, int timingMapCap) {
        this(methodTagId, timingArrayCap, timingMapCap, false);
    }

    public Recorder(int methodTagId, int timingArrayCap, int timingMapCap, boolean fastArray) {
        this.methodTagId = methodTagId;
        this.timingArrLen = timingArrayCap;
        this.timingArr = buildTimingArr(timingArrayCap, fastArray);
        this.timingMap = new AtomicIntHashCounter(timingMapCap);
    }

    private AtomicIntArray buildTimingArr(int capacity, boolean fastArray) {
        return fastArray ? new FastAtomicIntArray(capacity) : new SimpleAtomicIntArray(capacity);
    }

    public void recordTime(final long startNanoTime, final long endNanoTime) {
        final long elapsedNanos = endNanoTime - startNanoTime;
        if (elapsedNanos < 0L) {
            return;
        }

        final long rawMillis = elapsedNanos / 1_000_000L;
        final int millis = rawMillis > MAX_VALUE ? MAX_VALUE : (int) rawMillis;
        final int old = millis < timingArrLen ? timingArr.getAndIncrement(millis) : timingMap.getAndIncrement(millis);
        if (old == 0 && !hasRecord) {
            hasRecord = true;
        }
    }

    /**
     * 为了节省内存的使用，利用 LongBuf 承载返回结果
     *
     * @param longBuf : intBuf#capacity 至少为 diffCount!
     *                其中：
     *                第 0 位存 ((long)timeCost << 32) | count，
     *                第 1 位存 ((long)timeCost << 32) | count，
     *                以此类推
     * @return 总请求数
     */
    public long fillSortedRecords(LongBuf longBuf) {
        return timingArr.fillSortedKvs(longBuf) + timingMap.fillSortedKvs(longBuf);
    }

    public void resetRecord() {
        if (hasRecord) {
            hasRecord = false;
            timingArr.reset();
            timingMap.reset();
        }
    }

    public boolean hasRecord() {
        return hasRecord;
    }

    public int methodTagId() {
        return methodTagId;
    }

    public int estimateDiffCount() {
        return hasRecord ? timingArrLen + timingMap.size() : 0;
    }

    public int timingMapSize() {
        return hasRecord ? timingMap.size() : 0;
    }

    public int timingArrayCap() {
        return timingArrLen;
    }

    public int timingMapCap() {
        return timingMap.capacity();
    }

    public boolean isFastArray() {
        return timingArr instanceof FastAtomicIntArray;
    }
}
