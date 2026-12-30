package cn.myperf4j.core.recorder.tuner;

/**
 * Created by LinShunkang on 2026/12/28
 * <p>
 * 负责根据观测到的请求吞吐率（{@code RPS}）动态切换 {@code Recorder} 中直方图数组的底层并发实现：
 * 低并发态使用紧凑单数组的 {@code SimpleAtomicIntArray}（{@code fastArray = false}），
 * 高并发态切换为线程分片加缓存行填充的 {@code FastAtomicIntArray}（{@code fastArray = true}）以消除多核 CAS 竞争与伪共享。
 * <p>
 * 核心算法逻辑（双阈值迟滞状态机）：
 * <ol>
 *   <li><b>防抖升级（{@code RPS >= UPGRADE_RPS_THRESHOLD}）</b>：处于 {@code SimpleAtomicIntArray} 模式时，
 *       连续 {@code UPGRADE_STREAK_THRESHOLD} 个时间片吞吐率达标才升级为 {@code FastAtomicIntArray} 并记录变更时间戳；
 *       若中途流量回落或进入空闲分片（{@code onIdle} 等价于 {@code RPS = 0}）则立即清零升级连击，拦截单周期偶发脉冲。</li>
 *   <li><b>迟滞死区保持（{@code [DOWNGRADE_RPS_THRESHOLD, UPGRADE_RPS_THRESHOLD)}）</b>：吞吐率落在高低阈值之间时维持当前数组类型不变，
 *       并重置未完成的升降级连击，避免临界流量下发生乒乓切换。</li>
 *   <li><b>冷却降级与长空闲回收（{@code RPS < DOWNGRADE_RPS_THRESHOLD}）</b>：处于 {@code FastAtomicIntArray} 模式时，
 *       低流量分片与空闲分片（{@code onIdle}）统一累计降级连击；连续满 {@code DOWNGRADE_STREAK_THRESHOLD} 个时间片且距上次升级满
 *       {@code DOWNGRADE_COOLDOWN_MILLIS} 冷却期后降回 {@code SimpleAtomicIntArray} 释放多分片内存，并内置系统时钟回拨重锚保护。</li>
 * </ol>
 */
final class TimingArrayTypeTuner {

    private static final int UPGRADE_RPS_THRESHOLD = 10_000; // 触发升级为 FastAtomicIntArray 的吞吐率下限阈值（RPS）

    private static final int DOWNGRADE_RPS_THRESHOLD = 2_500; // 触发降级回 SimpleAtomicIntArray 的吞吐率上限阈值（RPS）

    private static final int UPGRADE_STREAK_THRESHOLD = 2; // 触发升级所需的连续高吞吐时间片阈值

    private static final int DOWNGRADE_STREAK_THRESHOLD = 60; // 触发降级（含空闲期）所需的连续低吞吐时间片阈值

    private static final long DOWNGRADE_COOLDOWN_MILLIS = 120_000L; // 升级后允许降级的最小冷却时间间隔（ms）

    private boolean fastArray; // 当前目标数组类型标识（true: FastAtomicIntArray, false: SimpleAtomicIntArray）

    private int upgradeStreak; // 连续满足升级条件的时间片计数（仅在 fastArray = false 时累加）

    private int downgradeStreak; // 连续满足降级条件的时间片计数（含 onIdle，仅在 fastArray = true 时累加）

    private long lastChangeMillis; // 上次更新 fastArray 的时间戳（ms）

    TimingArrayTypeTuner(boolean fastArray) {
        this.fastArray = fastArray;
        this.lastChangeMillis = 0L;
    }

    boolean isFastArray() {
        return fastArray;
    }

    boolean onIdle(long curMillis) {
        return onActive(0, curMillis);
    }

    boolean onActive(int rps, long curMillis) {
        if (fastArray) {
            tryDowngrade(rps, curMillis);
        } else {
            tryUpgrade(rps, curMillis);
        }
        return fastArray;
    }

    private void tryDowngrade(int rps, long curMillis) {
        healClockIfRolledBack(curMillis);
        if (rps >= DOWNGRADE_RPS_THRESHOLD) {
            downgradeStreak = 0;
            return;
        }

        if (++downgradeStreak >= DOWNGRADE_STREAK_THRESHOLD && isCooldownElapsed(curMillis)) {
            applyTypeChange(false, 0L);
        }
    }

    private void healClockIfRolledBack(long curMillis) {
        if (0L < curMillis && curMillis < lastChangeMillis) {
            lastChangeMillis = curMillis;
        }
    }

    private boolean isCooldownElapsed(long curMillis) {
        return curMillis - lastChangeMillis >= DOWNGRADE_COOLDOWN_MILLIS;
    }

    private void applyTypeChange(boolean nextFast, long changeMillis) {
        this.fastArray = nextFast;
        this.upgradeStreak = 0;
        this.downgradeStreak = 0;
        this.lastChangeMillis = changeMillis;
    }

    private void tryUpgrade(int rps, long curMillis) {
        if (rps < UPGRADE_RPS_THRESHOLD) {
            upgradeStreak = 0;
            return;
        }

        if (++upgradeStreak >= UPGRADE_STREAK_THRESHOLD) {
            applyTypeChange(true, curMillis);
        }
    }
}
