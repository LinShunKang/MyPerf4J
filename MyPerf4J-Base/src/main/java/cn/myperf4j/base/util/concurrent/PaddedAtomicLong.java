package cn.myperf4j.base.util.concurrent;

import cn.myperf4j.base.util.UnsafeUtils;
import sun.misc.Unsafe;

/**
 * Created by LinShunkang on 2026/12/31
 * <p>
 * 采用三层继承结构实现前后各 128 字节缓存行填充的原子 {@code long}，用于消除高频并发读写或 CAS 竞争下的多核伪共享（False Sharing）。
 */
@SuppressWarnings("unused")
public final class PaddedAtomicLong extends PaddedAtomicLongValue {

    private static final long serialVersionUID = -3415778863941386253L;

    private static final Unsafe UNSAFE = UnsafeUtils.getUnsafe();

    private static final long VALUE_OFFSET = UnsafeUtils.fieldOffset(PaddedAtomicLongValue.class, "value");

    long p16, p17, p18, p19, p20, p21, p22, p23;

    long p24, p25, p26, p27, p28, p29, p30, p31;

    public PaddedAtomicLong() {
        //empty
    }

    public PaddedAtomicLong(long initialValue) {
        this.value = initialValue;
    }

    public long getPlain() {
        return UNSAFE.getLong(this, VALUE_OFFSET);
    }

    public void setPlain(long newValue) {
        UNSAFE.putLong(this, VALUE_OFFSET, newValue);
    }

    public long get() {
        return value;
    }

    public void set(long newValue) {
        this.value = newValue;
    }

    public void lazySet(long newValue) {
        UNSAFE.putOrderedLong(this, VALUE_OFFSET, newValue);
    }

    public long getAndSet(long newValue) {
        return UNSAFE.getAndSetLong(this, VALUE_OFFSET, newValue);
    }

    public boolean compareAndSet(long expect, long update) {
        return UNSAFE.compareAndSwapLong(this, VALUE_OFFSET, expect, update);
    }

    public long getAndIncrement() {
        return UNSAFE.getAndAddLong(this, VALUE_OFFSET, 1L);
    }

    public long getAndDecrement() {
        return UNSAFE.getAndAddLong(this, VALUE_OFFSET, -1L);
    }

    public long getAndAdd(long delta) {
        return UNSAFE.getAndAddLong(this, VALUE_OFFSET, delta);
    }

    public long incrementAndGet() {
        return UNSAFE.getAndAddLong(this, VALUE_OFFSET, 1L) + 1L;
    }

    public long decrementAndGet() {
        return UNSAFE.getAndAddLong(this, VALUE_OFFSET, -1L) - 1L;
    }

    public long addAndGet(long delta) {
        return UNSAFE.getAndAddLong(this, VALUE_OFFSET, delta) + delta;
    }

    @Override
    public int intValue() {
        return (int) get();
    }

    @Override
    public long longValue() {
        return get();
    }

    @Override
    public float floatValue() {
        return (float) get();
    }

    @Override
    public double doubleValue() {
        return (double) get();
    }

    @Override
    public String toString() {
        return Long.toString(get());
    }
}

@SuppressWarnings("unused")
abstract class PaddedAtomicLongPrePad extends Number {

    private static final long serialVersionUID = -7997014764587113543L;

    long p00, p01, p02, p03, p04, p05, p06, p07;

    long p08, p09, p10, p11, p12, p13, p14, p15;
}

abstract class PaddedAtomicLongValue extends PaddedAtomicLongPrePad {

    private static final long serialVersionUID = 5185311550231518243L;

    volatile long value;
}
