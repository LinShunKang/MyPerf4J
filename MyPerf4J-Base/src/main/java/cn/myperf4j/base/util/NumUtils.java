package cn.myperf4j.base.util;

import cn.myperf4j.base.log.Logger;
import cn.myperf4j.base.log.LoggerFactory;

import static cn.myperf4j.base.util.StrUtils.isNotBlank;

/**
 * Created by LinShunkang on 2019/11/03
 */
public final class NumUtils {

    private static final Logger LOGGER = LoggerFactory.getLogger(NumUtils.class);

    private NumUtils() {
        //empty
    }

    public static int clamp(long value, int min, int max) {
        if (min > max) {
            throw new IllegalArgumentException(min + " > " + max);
        }
        return (int) Math.min(max, Math.max(value, min));
    }

    public static boolean isPowerOfTwo(int i) {
        return i > 0 && (i & (i - 1)) == 0;
    }

    public static int nextPowerOfTwo(int i) {
        return Integer.highestOneBit(i) << 1;
    }

    public static int ceilingPowerOfTwo(int i) {
        return i <= 1 ? 1 : nextPowerOfTwo(i - 1);
    }

    public static int clampPowerOfTwo(long i, int min, int max) {
        if (i <= min) {
            return min;
        }

        if (i >= max) {
            return max;
        }

        final int ceil = ceilingPowerOfTwo((int) i);
        return ceil <= 0 || ceil > max ? max : ceil;
    }

    public static double getPercent(double curNum, double maxNum) {
        if (curNum > 0L && maxNum > 0L) {
            return (100D * curNum) / maxNum;
        }
        return 0D;
    }

    public static int parseInt(String str, int defaultValue) {
        try {
            return isNotBlank(str) ? Integer.parseInt(str) : defaultValue;
        } catch (Exception e) {
            LOGGER.debug("parseInt({}, {})", str, defaultValue, e);
        }
        return defaultValue;
    }

    public static long composeKv(int key, int value) {
        return ((long) key) << 32 | (value & 0xFFFFFFFFL);
    }

    public static int parseKey(long kv) {
        return (int) (kv >> 32);
    }

    public static int parseValue(long kv) {
        return (int) kv;
    }
}
