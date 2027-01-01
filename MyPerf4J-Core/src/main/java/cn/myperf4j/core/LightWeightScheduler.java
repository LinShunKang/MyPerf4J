package cn.myperf4j.core;

import cn.myperf4j.base.Scheduler;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.util.concurrent.ExecutorManager;
import cn.myperf4j.base.util.concurrent.ThreadUtils;

import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy;
import java.util.concurrent.TimeUnit;

import static cn.myperf4j.base.constant.PropertyValues.Metrics.MAX_TIME_SLICE;
import static cn.myperf4j.base.constant.PropertyValues.Metrics.MIN_TIME_SLICE;
import static java.lang.Math.max;
import static java.lang.Math.min;
import static java.lang.System.currentTimeMillis;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

/**
 * Created by LinShunkang on 2018/8/22
 */
public final class LightWeightScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(LightWeightScheduler.class);

    private static final ScheduledThreadPoolExecutor scheduledExecutor = new ScheduledThreadPoolExecutor(2,
            ThreadUtils.newThreadFactory("MyPerf4J-LightWeightScheduler-"),
            new DiscardOldestPolicy());

    static {
        ExecutorManager.addExecutorService(scheduledExecutor);
    }

    private final Scheduler scheduler;

    private final long initialDelay;

    private final long period;

    private final TimeUnit unit;

    private final long milliTimeSlice;

    private volatile long nextTimeSliceEndTime;

    private LightWeightScheduler(Scheduler scheduler,
                                 long initialDelay,
                                 long period,
                                 TimeUnit unit,
                                 long milliTimeSlice) {
        this.scheduler = scheduler;
        this.milliTimeSlice = milliTimeSlice;
        this.initialDelay = initialDelay;
        this.period = period;
        this.unit = unit;
    }

    public static void dispatchScheduleTask(Scheduler scheduler, long milliTimeSlice) {
        new LightWeightScheduler(scheduler, 0, 10, MILLISECONDS, correctMilliTimeSlice(milliTimeSlice)).start();
    }

    private static long correctMilliTimeSlice(long milliTimeSlice) {
        return min(max(milliTimeSlice, MIN_TIME_SLICE), MAX_TIME_SLICE);
    }

    private void start() {
        scheduledExecutor.scheduleAtFixedRate(() -> {
            final long curMillis = currentTimeMillis();
            if (nextTimeSliceEndTime == 0L) {
                nextTimeSliceEndTime = ((curMillis / milliTimeSlice) * milliTimeSlice) + milliTimeSlice;
            }

            //还在当前的时间片里
            if (nextTimeSliceEndTime > curMillis) {
                return;
            }

            nextTimeSliceEndTime = ((curMillis / milliTimeSlice) * milliTimeSlice) + milliTimeSlice;
            runTask(scheduler, curMillis, nextTimeSliceEndTime - 2 * milliTimeSlice);
        }, initialDelay, period, unit);
    }

    private void runTask(Scheduler scheduler, long curMillis, long lastTimeSliceStartTime) {
        try {
            scheduler.run(lastTimeSliceStartTime, milliTimeSlice);
        } catch (Throwable t) {
            LOGGER.error("runTask({}, {})", scheduler, lastTimeSliceStartTime, t);
        } finally {
            if (LOGGER.isDebugEnabled()) {
                final long elapsed = currentTimeMillis() - curMillis;
                LOGGER.debug("runTask({}, {}) cost: {}ms", scheduler.name(), lastTimeSliceStartTime, elapsed);
            }
        }
    }
}
