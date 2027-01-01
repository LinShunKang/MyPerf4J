package cn.myperf4j.base.test;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static cn.myperf4j.base.util.DigitUtils.stringSize;
import static cn.myperf4j.base.util.DigitUtils.uncheckedGetChars;
import static cn.myperf4j.base.util.DigitUtils.uncheckedGetCharsLatin1;
import static cn.myperf4j.base.util.DigitUtils.uncheckedPutPair;
import static cn.myperf4j.base.util.DigitUtils.uncheckedPutPairLatin1;
import static java.nio.charset.StandardCharsets.ISO_8859_1;

/**
 * Created by LinShunkang on 2026/06/19
 */
public class DigitUtilsTest {

    private static final byte BYTE_SENTINEL = (byte) '#';

    private static final char CHAR_SENTINEL = '#';

    @Test
    public void testStringSizeInt() {
        for (int num : buildIntSamples()) {
            Assertions.assertEquals(Integer.toString(num).length(), stringSize(num), "num=" + num);
        }

        for (int num = -10_000; num <= 10_000; num++) {
            Assertions.assertEquals(Integer.toString(num).length(), stringSize(num));
        }
    }

    @Test
    public void testStringSizeLong() {
        for (long num : buildLongSamples()) {
            Assertions.assertEquals(Long.toString(num).length(), stringSize(num), "num=" + num);
        }

        for (long num = -10_000L; num <= 10_000L; num++) {
            Assertions.assertEquals(Long.toString(num).length(), stringSize(num));
        }
    }

    @Test
    public void testUncheckedPutPairLatin1AndChar() {
        final int offset = 3;
        final byte[] byteBuf = new byte[8];
        final char[] charBuf = new char[8];

        for (int v = 0; v < 100; v++) {
            Arrays.fill(byteBuf, BYTE_SENTINEL);
            Arrays.fill(charBuf, CHAR_SENTINEL);

            uncheckedPutPairLatin1(byteBuf, offset, v);
            uncheckedPutPair(charBuf, offset, v);

            final char expectedHi = (char) ('0' + (v / 10));
            final char expectedLo = (char) ('0' + (v % 10));
            Assertions.assertEquals((byte) expectedHi, byteBuf[offset]);
            Assertions.assertEquals((byte) expectedLo, byteBuf[offset + 1]);
            Assertions.assertEquals(expectedHi, charBuf[offset]);
            Assertions.assertEquals(expectedLo, charBuf[offset + 1]);

            assertByteSentinels(byteBuf, offset, offset + 2);
            assertCharSentinels(charBuf, offset, offset + 2);
        }
    }

    @Test
    public void testUncheckedGetCharsIntLatin1AndChar() {
        for (int num : buildIntSamples()) {
            assertIntEncoding(num);
        }

        for (int num = -10_000; num <= 10_000; num++) {
            assertIntEncoding(num);
        }
    }

    @Test
    public void testUncheckedGetCharsLongLatin1AndChar() {
        for (long num : buildLongSamples()) {
            assertLongEncoding(num);
        }

        for (long num = -2_000L; num <= 2_000L; num++) {
            assertLongEncoding(num);
        }
    }

    private static void assertIntEncoding(int num) {
        final String expected = Integer.toString(num);
        final int size = stringSize(num);
        Assertions.assertEquals(expected.length(), size);

        // 1. 紧凑刚好容纳的数组（起始写入下标返回 0）
        final byte[] exactBytes = new byte[size];
        Assertions.assertEquals(0, uncheckedGetCharsLatin1(num, size, exactBytes));
        Assertions.assertEquals(expected, new String(exactBytes, ISO_8859_1));

        final char[] exactChars = new char[size];
        Assertions.assertEquals(0, uncheckedGetChars(num, size, exactChars));
        Assertions.assertEquals(expected, new String(exactChars));

        // 2. 带前后哨兵偏移量的缓冲区（验证无越界覆写且返回准确的起始下标）
        final int prefix = 4;
        final int suffix = 5;
        final int endIdx = prefix + size;

        final byte[] paddedBytes = new byte[endIdx + suffix];
        Arrays.fill(paddedBytes, BYTE_SENTINEL);
        Assertions.assertEquals(prefix, uncheckedGetCharsLatin1(num, endIdx, paddedBytes));
        Assertions.assertEquals(expected, new String(paddedBytes, prefix, size, ISO_8859_1));
        assertByteSentinels(paddedBytes, prefix, endIdx);

        final char[] paddedChars = new char[endIdx + suffix];
        Arrays.fill(paddedChars, CHAR_SENTINEL);
        Assertions.assertEquals(prefix, uncheckedGetChars(num, endIdx, paddedChars));
        Assertions.assertEquals(expected, new String(paddedChars, prefix, size));
        assertCharSentinels(paddedChars, prefix, endIdx);
    }

    private static void assertLongEncoding(long num) {
        final String expected = Long.toString(num);
        final int size = stringSize(num);
        Assertions.assertEquals(expected.length(), size);

        // 1. 紧凑刚好容纳的数组（起始写入下标返回 0）
        final byte[] exactBytes = new byte[size];
        Assertions.assertEquals(0, uncheckedGetCharsLatin1(num, size, exactBytes));
        Assertions.assertEquals(expected, new String(exactBytes, ISO_8859_1));

        final char[] exactChars = new char[size];
        Assertions.assertEquals(0, uncheckedGetChars(num, size, exactChars));
        Assertions.assertEquals(expected, new String(exactChars));

        // 2. 带前后哨兵偏移量的缓冲区（验证无越界覆写且返回准确的起始下标）
        final int prefix = 5;
        final int suffix = 4;
        final int endIdx = prefix + size;

        final byte[] paddedBytes = new byte[endIdx + suffix];
        Arrays.fill(paddedBytes, BYTE_SENTINEL);
        Assertions.assertEquals(prefix, uncheckedGetCharsLatin1(num, endIdx, paddedBytes));
        Assertions.assertEquals(expected, new String(paddedBytes, prefix, size, ISO_8859_1));
        assertByteSentinels(paddedBytes, prefix, endIdx);

        final char[] paddedChars = new char[endIdx + suffix];
        Arrays.fill(paddedChars, CHAR_SENTINEL);
        Assertions.assertEquals(prefix, uncheckedGetChars(num, endIdx, paddedChars));
        Assertions.assertEquals(expected, new String(paddedChars, prefix, size));
        assertCharSentinels(paddedChars, prefix, endIdx);
    }

    private static void assertByteSentinels(byte[] buf, int writtenStart, int writtenEnd) {
        for (int i = 0; i < writtenStart; i++) {
            Assertions.assertEquals(BYTE_SENTINEL, buf[i]);
        }
        for (int i = writtenEnd; i < buf.length; i++) {
            Assertions.assertEquals(BYTE_SENTINEL, buf[i]);
        }
    }

    private static void assertCharSentinels(char[] buf, int writtenStart, int writtenEnd) {
        for (int i = 0; i < writtenStart; i++) {
            Assertions.assertEquals(CHAR_SENTINEL, buf[i]);
        }
        for (int i = writtenEnd; i < buf.length; i++) {
            Assertions.assertEquals(CHAR_SENTINEL, buf[i]);
        }
    }

    private static List<Integer> buildIntSamples() {
        final List<Integer> samples = new ArrayList<>(128);
        samples.addAll(Arrays.asList(
                0, 1, -1, 5, -5, 9, -9,
                10, -10, 19, -19, 99, -99,
                100, -100, 101, -101, 999, -999,
                1000, -1000, 1005, -1005, 1020304050, -1020304050,
                Integer.MAX_VALUE, Integer.MAX_VALUE - 1,
                Integer.MIN_VALUE, Integer.MIN_VALUE + 1
        ));

        int pow10 = 1;
        for (int exp = 1; exp <= 9; exp++) {
            pow10 *= 10;
            samples.add(pow10 - 1);
            samples.add(pow10);
            samples.add(pow10 + 1);
            samples.add(-(pow10 - 1));
            samples.add(-pow10);
            samples.add(-(pow10 + 1));
        }
        return samples;
    }

    private static List<Long> buildLongSamples() {
        final List<Long> samples = new ArrayList<>(256);
        samples.addAll(Arrays.asList(
                0L, 1L, -1L, 9L, -9L,
                10L, -10L, 99L, -99L,
                100L, -100L, 101L, -101L, 999L, -999L,
                // 覆盖 long 循环 (i < Integer.MIN_VALUE) 向 int 循环切换的精确边界
                (long) Integer.MAX_VALUE - 1L,
                (long) Integer.MAX_VALUE,
                (long) Integer.MAX_VALUE + 1L,
                (long) Integer.MAX_VALUE + 2L,
                (long) Integer.MIN_VALUE + 1L,
                (long) Integer.MIN_VALUE,
                (long) Integer.MIN_VALUE - 1L,
                (long) Integer.MIN_VALUE - 2L,
                1020304050607080900L, -1020304050607080900L,
                1000000000000000005L, -1000000000000000005L,
                Long.MAX_VALUE, Long.MAX_VALUE - 1L,
                Long.MIN_VALUE, Long.MIN_VALUE + 1L
        ));

        long pow10 = 1L;
        for (int exp = 1; exp <= 18; exp++) {
            pow10 *= 10L;
            samples.add(pow10 - 1L);
            samples.add(pow10);
            samples.add(pow10 + 1L);
            samples.add(-(pow10 - 1L));
            samples.add(-pow10);
            samples.add(-(pow10 + 1L));
        }
        return samples;
    }
}
