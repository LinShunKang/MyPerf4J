package cn.myperf4j.core;

import cn.myperf4j.base.MethodTag;
import cn.myperf4j.base.buffer.LongBuf;
import cn.myperf4j.base.buffer.LongBufPool;
import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;
import cn.myperf4j.base.metric.MethodMetrics;
import cn.myperf4j.core.recorder.Recorder;

import static cn.myperf4j.base.util.NumUtils.parseKey;
import static cn.myperf4j.base.util.NumUtils.parseValue;

/**
 * Created by LinShunkang on 2018/3/11
 */
public final class MethodMetricsCalculator {

    private static final Logger LOGGER = LoggerFactory.getLogger(MethodMetricsCalculator.class);

    private static final ThreadLocal<long[]> LONG_ARR_TL =
            ThreadLocal.withInitial(() -> new long[MethodMetrics.getPercentiles().length]);

    private static final LongBufPool longBufPool = LongBufPool.getInstance();

    public static MethodMetrics calMetrics(Recorder recorder, MethodTag methodTag, long startTime, long stopTime) {
        if (!recorder.hasRecord()) {
            return MethodMetrics.getInstance(methodTag, recorder.methodTagId(), startTime, stopTime);
        }

        try (LongBuf longBuf = longBufPool.acquire(recorder.estimateDiffCount())) {
            final long totalCount = recorder.fillSortedRecords(longBuf);
            return calMetrics(recorder, methodTag, startTime, stopTime, longBuf, totalCount);
        } catch (Exception e) {
            LOGGER.error("calMetrics({}, {}, {}, {})", recorder, methodTag, startTime, stopTime, e);
        }
        return MethodMetrics.getInstance(methodTag, recorder.methodTagId(), startTime, stopTime);
    }

    private static MethodMetrics calMetrics(Recorder rec,
                                            MethodTag methodTag,
                                            long startTime,
                                            long stopTime,
                                            LongBuf sortedRecords,
                                            long totalCount) {
        final int writerIdx = sortedRecords.writerIndex();
        final MethodMetrics result = MethodMetrics.getInstance(methodTag, rec.methodTagId(), startTime, stopTime);
        if (totalCount <= 0L || writerIdx <= 0) {
            return result;
        }

        final long[] buf = sortedRecords._buf();
        result.setTotalCount(totalCount);
        result.setMinTime(parseKey(buf[0]));
        result.setMaxTime(parseKey(buf[writerIdx - 1]));

        final long[] tpIndexArr = getTpIndexArr(totalCount);
        final int tpIndexArrLen = tpIndexArr.length;
        final int[] tpArr = result.getTpArr();
        int tpIndex = 0, timeCost, count;
        double sigma = 0.0D; //∑
        long countMile = 0L, totalTime = 0L, kvLong;
        for (int i = 0; i < writerIdx;) {
            kvLong = buf[i++];
            timeCost = parseKey(kvLong);
            count = parseValue(kvLong);

            final long costSum = (long) timeCost * count;
            totalTime += costSum;
            countMile += count;

            while (tpIndex < tpIndexArrLen && countMile >= tpIndexArr[tpIndex]) {
                tpArr[tpIndex++] = timeCost;
            }
            sigma += (double) costSum * timeCost;
        }

        final double avgTime = ((double) totalTime) / totalCount;
        result.setAvgTime(avgTime);
        result.setStdDev(Math.sqrt(Math.max(0.0D, (sigma / totalCount) - avgTime * avgTime)));
        result.setTotalTime(totalTime);
        result.setTotalTimePercent((double) totalTime / (stopTime - startTime));
        return reviseStatistic(result);
    }

    private static MethodMetrics reviseStatistic(MethodMetrics metrics) {
        final int[] tpArr = metrics.getTpArr();
        for (int i = 1, len = tpArr.length; i < len; ++i) {
            final int last = tpArr[i - 1];
            final int cur = tpArr[i];
            if (cur <= -1) {
                tpArr[i] = last;
            }
        }
        return metrics;
    }

    private static long[] getTpIndexArr(long totalCount) {
        final long[] result = LONG_ARR_TL.get();
        final double[] percentiles = MethodMetrics.getPercentiles();
        for (int i = 0, len = percentiles.length; i < len; ++i) {
            result[i] = getIndex(totalCount, percentiles[i]);
        }
        return result;
    }

    private static long getIndex(long totalCount, double percentile) {
        return (long) Math.ceil(totalCount * percentile);
    }

    private MethodMetricsCalculator() {
        //empty
    }
}
