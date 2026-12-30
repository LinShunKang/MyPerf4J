package cn.myperf4j.base.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static java.lang.Integer.MAX_VALUE;
import static java.lang.Integer.MIN_VALUE;

/**
 * Created by LinShunkang on 2026/12/28
 */
public class NumUtilsTest {

    @Test
    public void testIsPowerOfTwo() {
        Assertions.assertFalse(NumUtils.isPowerOfTwo(MIN_VALUE));
        Assertions.assertFalse(NumUtils.isPowerOfTwo(-1024));
        Assertions.assertFalse(NumUtils.isPowerOfTwo(-1));
        Assertions.assertFalse(NumUtils.isPowerOfTwo(0));
        Assertions.assertFalse(NumUtils.isPowerOfTwo(MAX_VALUE));

        for (int shift = 0; shift <= 30; shift++) {
            final int pow2 = 1 << shift;
            Assertions.assertTrue(NumUtils.isPowerOfTwo(pow2));
            if (pow2 > 2) {
                Assertions.assertFalse(NumUtils.isPowerOfTwo(pow2 - 1));
                Assertions.assertFalse(NumUtils.isPowerOfTwo(pow2 + 1));
            }
        }
    }

    @Test
    public void testNextPowerOfTwo() {
        Assertions.assertEquals(2, NumUtils.nextPowerOfTwo(1));
        Assertions.assertEquals(4, NumUtils.nextPowerOfTwo(2));
        Assertions.assertEquals(4, NumUtils.nextPowerOfTwo(3));
        Assertions.assertEquals(8, NumUtils.nextPowerOfTwo(4));
        Assertions.assertEquals(8, NumUtils.nextPowerOfTwo(7));

        for (int shift = 1; shift < 30; shift++) {
            final int pow2 = 1 << shift;
            final int nextPow2 = 1 << (shift + 1);
            Assertions.assertEquals(pow2, NumUtils.nextPowerOfTwo(pow2 - 1));
            Assertions.assertEquals(nextPow2, NumUtils.nextPowerOfTwo(pow2));
            Assertions.assertEquals(nextPow2, NumUtils.nextPowerOfTwo(pow2 + 1));
        }
    }

    @Test
    public void testCeilingPowerOfTwo() {
        Assertions.assertEquals(2, NumUtils.ceilingPowerOfTwo(2));
        Assertions.assertEquals(4, NumUtils.ceilingPowerOfTwo(3));
        Assertions.assertEquals(4, NumUtils.ceilingPowerOfTwo(4));
        Assertions.assertEquals(8, NumUtils.ceilingPowerOfTwo(5));
        Assertions.assertEquals(64, NumUtils.ceilingPowerOfTwo(63));
        Assertions.assertEquals(64, NumUtils.ceilingPowerOfTwo(64));
        Assertions.assertEquals(128, NumUtils.ceilingPowerOfTwo(65));

        for (int shift = 1; shift <= 30; shift++) {
            final int pow2 = 1 << shift;
            Assertions.assertEquals(pow2, NumUtils.ceilingPowerOfTwo(pow2));
            if (shift >= 2) {
                Assertions.assertEquals(pow2, NumUtils.ceilingPowerOfTwo((1 << (shift - 1)) + 1));
                Assertions.assertEquals(pow2, NumUtils.ceilingPowerOfTwo(pow2 - 1));
            }
        }
    }

    @Test
    public void testClampPowerOfTwo() {
        // 1. 下界截断（<= min）
        Assertions.assertEquals(32, NumUtils.clampPowerOfTwo(Long.MIN_VALUE, 32, 2048));
        Assertions.assertEquals(32, NumUtils.clampPowerOfTwo(-1L, 32, 2048));
        Assertions.assertEquals(32, NumUtils.clampPowerOfTwo(0L, 32, 2048));
        Assertions.assertEquals(32, NumUtils.clampPowerOfTwo(1L, 32, 2048));
        Assertions.assertEquals(32, NumUtils.clampPowerOfTwo(32L, 32, 2048));

        // 2. 区间内 2 的幂向上取整
        Assertions.assertEquals(64, NumUtils.clampPowerOfTwo(33L, 32, 2048));
        Assertions.assertEquals(64, NumUtils.clampPowerOfTwo(64L, 32, 2048));
        Assertions.assertEquals(128, NumUtils.clampPowerOfTwo(65L, 32, 2048));
        Assertions.assertEquals(2048, NumUtils.clampPowerOfTwo(1025L, 32, 2048));

        // 3. 上界截断（含非 2 的幂自定义上限，如 TimingArrayCapTuner 中的 8000）
        Assertions.assertEquals(4096, NumUtils.clampPowerOfTwo(4096L, 64, 8000));
        Assertions.assertEquals(8000, NumUtils.clampPowerOfTwo(4097L, 64, 8000));
        Assertions.assertEquals(8000, NumUtils.clampPowerOfTwo(6876L, 64, 8000));
        Assertions.assertEquals(8000, NumUtils.clampPowerOfTwo(8000L, 64, 8000));
        Assertions.assertEquals(8000, NumUtils.clampPowerOfTwo(100_000L, 64, 8000));
        Assertions.assertEquals(8000, NumUtils.clampPowerOfTwo(Long.MAX_VALUE, 64, 8000));

        // 4. min == max 退化区间
        Assertions.assertEquals(512, NumUtils.clampPowerOfTwo(100L, 512, 512));
        Assertions.assertEquals(512, NumUtils.clampPowerOfTwo(1024L, 512, 512));
    }

    @Test
    public void testGetPercent() {
        Assertions.assertEquals(25.0D, NumUtils.getPercent(25.0D, 100.0D), 1e-9D);
        Assertions.assertEquals(25.0D, NumUtils.getPercent(0.25D, 1.0D), 1e-9D);
        Assertions.assertEquals(150.0D, NumUtils.getPercent(150.0D, 100.0D), 1e-9D);

        Assertions.assertEquals(0.0D, NumUtils.getPercent(0.0D, 100.0D), 1e-9D);
        Assertions.assertEquals(0.0D, NumUtils.getPercent(10.0D, 0.0D), 1e-9D);
        Assertions.assertEquals(0.0D, NumUtils.getPercent(-10.0D, 100.0D), 1e-9D);
        Assertions.assertEquals(0.0D, NumUtils.getPercent(10.0D, -100.0D), 1e-9D);
        Assertions.assertEquals(0.0D, NumUtils.getPercent(Double.NaN, 100.0D), 1e-9D);
        Assertions.assertEquals(0.0D, NumUtils.getPercent(10.0D, Double.NaN), 1e-9D);
    }

    @Test
    public void testParseInt() {
        Assertions.assertEquals(0, NumUtils.parseInt("0", -1));
        Assertions.assertEquals(42, NumUtils.parseInt("42", -1));
        Assertions.assertEquals(-128, NumUtils.parseInt("-128", -1));
        Assertions.assertEquals(MAX_VALUE, NumUtils.parseInt(String.valueOf(MAX_VALUE), -1));
        Assertions.assertEquals(MIN_VALUE, NumUtils.parseInt(String.valueOf(MIN_VALUE), 0));

        Assertions.assertEquals(99, NumUtils.parseInt(null, 99));
        Assertions.assertEquals(99, NumUtils.parseInt("", 99));
        Assertions.assertEquals(99, NumUtils.parseInt("   ", 99));
        Assertions.assertEquals(99, NumUtils.parseInt("123abc", 99));
        Assertions.assertEquals(99, NumUtils.parseInt("12.34", 99));
        Assertions.assertEquals(99, NumUtils.parseInt("2147483648", 99));
    }

    @Test
    public void testComposeAndParseKv() {
        final int[] keys = {0, 1, 1024, MAX_VALUE, -1, MIN_VALUE};
        final int[] values = {0, 1, 65535, MAX_VALUE, -1, MIN_VALUE};
        for (int key : keys) {
            for (int value : values) {
                final long kv = NumUtils.composeKv(key, value);
                Assertions.assertEquals(key, NumUtils.parseKey(kv));
                Assertions.assertEquals(value, NumUtils.parseValue(kv));
            }
        }

        // 验证 value 最高位为 1（如 PRIME 标记或负值）时不污染高 32 位 key，且按 long 排序严格保持非负 key 单调递增
        final long[] packed = {
                NumUtils.composeKv(500, 1),
                NumUtils.composeKv(12, MIN_VALUE),
                NumUtils.composeKv(128, -1),
                NumUtils.composeKv(0, 99)
        };
        Arrays.sort(packed);
        Assertions.assertEquals(0, NumUtils.parseKey(packed[0]));
        Assertions.assertEquals(12, NumUtils.parseKey(packed[1]));
        Assertions.assertEquals(MIN_VALUE, NumUtils.parseValue(packed[1]));
        Assertions.assertEquals(128, NumUtils.parseKey(packed[2]));
        Assertions.assertEquals(-1, NumUtils.parseValue(packed[2]));
        Assertions.assertEquals(500, NumUtils.parseKey(packed[3]));
    }
}
