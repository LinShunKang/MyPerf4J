package cn.myperf4j.core.recorder.tuner;

import static cn.myperf4j.base.util.NumUtils.clampPowerOfTwo;
import static java.lang.Math.max;

/**
 * Created by LinShunkang on 2026/12/28
 * <p>
 * 负责动态调节 {@code Recorder} 中溢出哈希表（{@code AtomicIntHashCounter}）的容量（{@code timingMapCap}）。
 * <p>
 * 核心算法逻辑（容量始终对齐为 {@code [MIN_CAPACITY, maxCapacity]} 区间内的 2 的幂）：
 * <ol>
 *   <li><b>专属上限保留</b>：默认扩容上限为 {@code DEFAULT_MAX_CAPACITY}，若初始配置更大则向上取 2 的幂保留至
 *       {@code HARD_MAX_CAPACITY}。</li>
 *   <li><b>单片紧急扩容（负载 {@code >= 75%}）</b>：活跃时间片离散溢出键数达到当前容量的 {@code 75%} 时，单周期立即按
 *       {@code 2 * size} 向上取 2 的幂扩容（使扩容后负载降至 {@code <= 50%}），避免业务热路径频繁触发哈希表扩容拷贝。</li>
 *   <li><b>跨窗口冷却缩容（负载 {@code <= 25%}）</b>：低负载时间片按累计满 {@code MIN_SHRINK_WINDOW_SAMPLES} 次调用闭合一个统计窗口；
 *       连续 {@code SHRINK_STREAK_THRESHOLD} 个窗口均满足低负载且距上次变更满 {@code SHRINK_COOLDOWN_MILLIS} 冷却期后，
 *       按 {@code 2 * observedPeak} 一步直降到对应档位；若落入 {@code (25%, 75%)} 稳态死区则立即重置缩容窗口以消除临界震荡。</li>
 *   <li><b>长空闲空间回收</b>：连续 {@code IDLE_SHRINK_THRESHOLD} 个空闲时间片且满足冷却期后一步缩回 {@code MIN_CAPACITY}，
 *       释放定时任务或启动预热方法执行完毕后长期占用的空间，并内置系统时钟回拨重锚保护。</li>
 * </ol>
 */
final class TimingMapCapTuner {

    private static final int MIN_CAPACITY = 128; // 最小溢出哈希表容量下限（2 的幂）

    private static final int DEFAULT_MAX_CAPACITY = 4096; // 默认动态扩容上限（2 的幂）

    private static final int HARD_MAX_CAPACITY = 1 << 20; // 允许保留的自定义专属容量硬上限（2 的幂）

    private static final int SHRINK_STREAK_THRESHOLD = 30; // 触发缩容所需的连续低负载闭合窗口阈值

    private static final int IDLE_SHRINK_THRESHOLD = 60; // 触发长空闲空间回收所需的连续空闲时间片阈值

    private static final long SHRINK_COOLDOWN_MILLIS = 120_000L; // 缩容与长空闲回收的最小冷却时间间隔（ms）

    private static final long MIN_SHRINK_WINDOW_SAMPLES = 64L; // 闭合单个缩容统计子窗口所需的累计最小样本数

    private final int maxCapacity; // 当前实例允许的最大哈希表容量（2 的幂）

    private int capacity; // 当前目标溢出哈希表容量（2 的幂，对应 outThresholdCount）

    private int idleStreak; // 连续空闲时间片计数（按 onIdle 时间片累加）

    private int shrinkStreak; // 连续低负载闭合窗口计数（按满样本子窗口累加）

    private int shrinkStreakWindowMaxSize; // 当前连续缩容周期内跨所有窗口观测到的最大离散溢出键数

    private long shrinkWindowSamples; // 当前未闭合缩容子窗口内已累计的调用样本数

    private long lastChangeMillis; // 上次发生容量变更的时间戳（ms，0 表示尚未发生过动态变更）

    TimingMapCapTuner(int timingMapCap) {
        this.maxCapacity = clampPowerOfTwo(timingMapCap, DEFAULT_MAX_CAPACITY, HARD_MAX_CAPACITY);
        this.capacity = clampPowerOfTwo(timingMapCap, MIN_CAPACITY, this.maxCapacity);
    }

    int capacity() {
        return capacity;
    }

    int onIdle(long curMillis) {
        if (capacity <= MIN_CAPACITY) {
            return capacity;
        }

        healClockIfRolledBack(curMillis);
        if (++idleStreak >= IDLE_SHRINK_THRESHOLD && isCooldownElapsed(curMillis)) {
            applyCapacityChange(MIN_CAPACITY, curMillis);
            resetShrinkWindow();
        }
        return capacity;
    }

    private void healClockIfRolledBack(long curMillis) {
        if (0L < curMillis && curMillis < lastChangeMillis) {
            lastChangeMillis = curMillis;
        }
    }

    private boolean isCooldownElapsed(long curMillis) {
        return lastChangeMillis == 0L || curMillis - lastChangeMillis >= SHRINK_COOLDOWN_MILLIS;
    }

    private void applyCapacityChange(int newCapacity, long curMillis) {
        this.capacity = newCapacity;
        this.lastChangeMillis = curMillis;
    }

    private void resetShrinkWindow() {
        shrinkWindowSamples = 0L;
        shrinkStreakWindowMaxSize = 0;
        shrinkStreak = 0;
        idleStreak = 0;
    }

    int onActive(int actualSize, long totalCount, long curMillis) {
        idleStreak = 0;
        healClockIfRolledBack(curMillis);

        final int size = max(0, actualSize);
        if (isNeedExpand(size)) {
            expand(size, curMillis);
        } else if (isNeedShrink(size)) {
            tryShrink(size, max(0L, totalCount), curMillis);
        } else {
            resetShrinkWindow();
        }
        return capacity;
    }

    // 负载达到 75%（size >= capacity * 0.75）且未达上限时，单周期紧急扩容
    private boolean isNeedExpand(int size) {
        return capacity < maxCapacity && size >= (capacity >> 2) * 3;
    }

    private void expand(int size, long curMillis) {
        applyCapacityChange(calcTargetCapacity(size), curMillis);
        resetShrinkWindow();
    }

    private int calcTargetCapacity(int size) {
        return clampPowerOfTwo((long) size << 1L, MIN_CAPACITY, maxCapacity);
    }

    // 负载不超过 25%（size <= capacity * 0.25）且高于下限时，进入缩容采样窗口
    private boolean isNeedShrink(int size) {
        return capacity > MIN_CAPACITY && size <= (capacity >> 2);
    }

    private void tryShrink(int size, long samples, long curMillis) {
        shrinkWindowSamples += samples;
        shrinkStreakWindowMaxSize = max(size, shrinkStreakWindowMaxSize);
        if (shrinkWindowSamples < MIN_SHRINK_WINDOW_SAMPLES) {
            return;
        }

        final int observedPeak = shrinkStreakWindowMaxSize;
        shrinkWindowSamples = 0L;
        if (++shrinkStreak >= SHRINK_STREAK_THRESHOLD && isCooldownElapsed(curMillis)) {
            shrinkStreak = 0;
            shrinkStreakWindowMaxSize = 0;
            applyCapacityChange(calcTargetCapacity(observedPeak), curMillis);
        }
    }
}
