package cn.myperf4j.core.recorder.tuner;

import cn.myperf4j.base.metric.MethodMetrics;

import static cn.myperf4j.base.util.NumUtils.clampPowerOfTwo;
import static java.lang.Math.max;

/**
 * Created by LinShunkang on 2026/12/28
 * <p>
 * 负责根据观测到的耗时分位数动态调节 {@code Recorder} 中直方图数组（{@code AtomicIntArray}）的容量（{@code timingArrayCap}）。
 * <p>
 * 核心算法逻辑（动态调整目标对齐为 {@code [MIN_CAPACITY, maxCapacity]} 区间内的 2 的幂，或封顶于专属上限）：
 * <ol>
 *   <li><b>专属上限与毛刺抑制</b>：默认扩容上限为 {@code DEFAULT_MAX_CAPACITY}（若初始配置更大则予以保留）；默认取 {@code TP999}
 *       作为基准耗时，当出现单点极端毛刺（{@code TP999 > OUTLIER_LATENCY_FLOOR} 且 {@code TP999 > 4 * TP99}）时，
 *       将基准钳制为 {@code max(2 * TP99, OUTLIER_LATENCY_FLOOR)}，避免偶发 GC 或网络抖动撑大数组。</li>
 *   <li><b>预留余量防抖扩容</b>：当基准耗时所需容量（{@code 1.25 * baseLatency + 1}，预留 {@code 25%} 余量覆盖长尾波动）超出当前容量时，
 *       过滤样本不足 {@code MIN_EXPAND_SAMPLES} 的稀疏分片，连续 {@code EXPAND_STREAK_THRESHOLD} 个活跃时间片满足条件后向上取
 *       2 的幂扩容。</li>
 *   <li><b>跨窗口冷却缩容</b>：当基准耗时低于更小档位的 {@code 60%}（即 {@code ceil(baseLatency * 5 / 3)} 对齐档位小于当前容量，
 *       留出 {@code 40%} 防抖死区）时，按累计满 {@code MIN_SHRINK_WINDOW_SAMPLES} 次调用闭合一个统计窗口；连续
 *       {@code SHRINK_STREAK_THRESHOLD} 个窗口均满足条件且距上次变更满 {@code SHRINK_COOLDOWN_MILLIS} 冷却期后，按窗口峰值一步直降到
 *       对应档位；若落入稳态死区则立即重置扩缩容状态以消除临界震荡。</li>
 *   <li><b>长空闲空间回收</b>：连续 {@code IDLE_SHRINK_THRESHOLD} 个空闲时间片且满足冷却期后一步缩回 {@code MIN_CAPACITY}，
 *       释放定时任务或启动预热方法执行完毕后长期占用的数组空间，并内置系统时钟回拨重锚保护。</li>
 * </ol>
 */
final class TimingArrayCapTuner {

    private static final int MIN_CAPACITY = 64; // 最小数组容量下限

    private static final int DEFAULT_MAX_CAPACITY = 4096; // 默认动态扩容上限

    private static final int OUTLIER_LATENCY_FLOOR = 1024; // 单点极端毛刺抑制起评线与钳制保底耗时（ms）

    private static final int EXPAND_STREAK_THRESHOLD = 2; // 触发扩容所需的连续超标活跃时间片阈值

    private static final int SHRINK_STREAK_THRESHOLD = 30; // 触发缩容所需的连续低延迟闭合窗口阈值

    private static final int IDLE_SHRINK_THRESHOLD = 60; // 触发长空闲空间回收所需的连续空闲时间片阈值

    private static final long SHRINK_COOLDOWN_MILLIS = 120_000L; // 缩容与长空闲回收的最小冷却时间间隔（ms）

    private static final long MIN_EXPAND_SAMPLES = 8L; // 参与扩容连击统计的单时间片最小样本数门槛

    private static final long MIN_SHRINK_WINDOW_SAMPLES = 64L; // 闭合单个缩容统计子窗口所需的累计最小样本数

    private final int maxCapacity; // 当前实例允许的最大数组容量（保留高于默认上限的初始配置）

    private int capacity; // 当前目标直方图数组容量（对应 mostTimeThreshold）

    private int idleStreak; // 连续空闲时间片计数（按 onIdle 时间片累加）

    private int expandStreak; // 连续超标活跃时间片计数（按有效 onActive 时间片累加）

    private int shrinkStreak; // 连续低延迟闭合窗口计数（按满样本子窗口累加）

    private int shrinkStreakMaxLatency; // 当前连续缩容周期内跨所有窗口观测到的最大基准耗时（ms）

    private long shrinkWindowSamples; // 当前未闭合缩容子窗口内已累计的调用样本数

    private long lastChangeMillis; // 上次发生容量变更的时间戳（ms，0 表示尚未发生过动态变更）

    TimingArrayCapTuner(int timingArrayCap) {
        this.capacity = max(MIN_CAPACITY, timingArrayCap);
        this.maxCapacity = max(DEFAULT_MAX_CAPACITY, this.capacity);
    }

    int capacity() {
        return capacity;
    }

    int onIdle(long curMillis) {
        expandStreak = 0;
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
        shrinkStreakMaxLatency = 0;
        shrinkStreak = 0;
        idleStreak = 0;
    }

    int onActive(MethodMetrics metrics, long curMillis) {
        idleStreak = 0;
        healClockIfRolledBack(curMillis);

        final int baseLatency = effectiveBaseLatency(metrics);
        final long samples = max(0L, metrics.getTotalCount());
        if (isNeedExpand(baseLatency)) {
            tryExpand(baseLatency, samples, curMillis);
        } else if (isNeedShrink(baseLatency)) {
            tryShrink(baseLatency, samples, curMillis);
        } else {
            expandStreak = 0;
            resetShrinkWindow();
        }
        return capacity;
    }

    private static int effectiveBaseLatency(MethodMetrics metrics) {
        final int tp99 = max(0, metrics.getTP99());
        final int tp999 = max(0, metrics.getTP999());
        if (tp999 > OUTLIER_LATENCY_FLOOR && tp999 > tp99 * 4L) {
            return (int) max(tp99 * 2L, OUTLIER_LATENCY_FLOOR);
        }
        return tp999;
    }

    private boolean isNeedExpand(int baseLatency) {
        return capacity < maxCapacity && requiredExpandCap(baseLatency) > capacity;
    }

    // 预留 25% 容量余量（1.25 * baseLatency + 1），确保下标 [0, capacity) 覆盖长尾波动
    private static long requiredExpandCap(int baseLatency) {
        return (long) baseLatency + (baseLatency >> 2) + 1L;
    }

    private void tryExpand(int baseLatency, long samples, long curMillis) {
        resetShrinkWindow();
        if (samples < MIN_EXPAND_SAMPLES) {
            expandStreak = 0;
            return;
        }

        if (++expandStreak >= EXPAND_STREAK_THRESHOLD) {
            expandStreak = 0;
            final int targetCap = clampPowerOfTwo(requiredExpandCap(baseLatency), MIN_CAPACITY, maxCapacity);
            applyCapacityChange(targetCap, curMillis);
        }
    }

    private boolean isNeedShrink(int baseLatency) {
        return capacity > MIN_CAPACITY && calcShrinkTarget(baseLatency) < capacity;
    }

    // 要求窗口峰值不超过目标档位的 60%（tier >= ceil(peak * 5 / 3)），留出 40% 防抖死区
    private int calcShrinkTarget(int latency) {
        final long required = ((long) latency * 5L + 2L) / 3L;
        return clampPowerOfTwo(required, MIN_CAPACITY, maxCapacity);
    }

    private void tryShrink(int baseLatency, long samples, long curMillis) {
        expandStreak = 0;
        shrinkWindowSamples += samples;
        shrinkStreakMaxLatency = max(baseLatency, shrinkStreakMaxLatency);
        if (shrinkWindowSamples < MIN_SHRINK_WINDOW_SAMPLES) {
            return;
        }

        final int observedPeak = shrinkStreakMaxLatency;
        shrinkWindowSamples = 0L;
        if (++shrinkStreak >= SHRINK_STREAK_THRESHOLD && isCooldownElapsed(curMillis)) {
            shrinkStreak = 0;
            shrinkStreakMaxLatency = 0;
            applyCapacityChange(calcShrinkTarget(observedPeak), curMillis);
        }
    }
}
