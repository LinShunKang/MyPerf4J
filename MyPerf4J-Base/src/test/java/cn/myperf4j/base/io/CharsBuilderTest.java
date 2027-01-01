package cn.myperf4j.base.io;

import cn.myperf4j.base.util.text.DateFormatUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;

/**
 * Created by LinShunkang on 2026/12/31
 */
public class CharsBuilderTest {

    @Test
    public void testAppendPrimitivesAndStringsWithGrowth() {
        try (CharsBuilder cb = new CharsBuilder(1)) {
            cb.append('A')
                    .append("你好世界")
                    .append("0123456789", 2, 6)
                    .append(new char[]{'x', 'y', 'z'}, 1, 2)
                    .append(true)
                    .append(',')
                    .append(false)
                    .append(',')
                    .append(0)
                    .append(',')
                    .append(-1)
                    .append(',')
                    .append(Integer.MAX_VALUE)
                    .append(',')
                    .append(Integer.MIN_VALUE)
                    .append(',')
                    .append(0L)
                    .append(',')
                    .append(Long.MAX_VALUE)
                    .append(',')
                    .append(Long.MIN_VALUE)
                    .append(',')
                    .append(1.5F)
                    .append(',')
                    .append(-2.25D);

            final String expected = "A你好世界2345yztrue,false,0,-1,"
                    + Integer.MAX_VALUE + "," + Integer.MIN_VALUE + ",0,"
                    + Long.MAX_VALUE + "," + Long.MIN_VALUE + ",1.5,-2.25";
            Assertions.assertEquals(expected, cb.toString());
            Assertions.assertEquals(expected.length(), cb.length());
            Assertions.assertEquals(expected.length(), cb.getCount());
            Assertions.assertEquals(expected, new String(cb.charArray(), 0, cb.length()));
        }
    }

    @Test
    public void testCharSequenceNullsSetLengthAndDateFormat() {
        final CharsBuilder cb = new CharsBuilder(8);
        Assertions.assertTrue(cb.isEmpty());

        cb.append((String) null)
                .append('|')
                .append((CharSequence) null)
                .append('|')
                .append((char[]) null)
                .append('|')
                .append((CharSequence) null, 1, 3);
        Assertions.assertEquals("null|null|null|ul", cb.toString());
        Assertions.assertEquals('u', cb.charAt(1));
        Assertions.assertEquals("null", cb.subSequence(0, 4).toString());

        final CharsBuilder copyTarget = new CharsBuilder(4);
        copyTarget.append(cb);
        Assertions.assertEquals("null|null|null|ul", copyTarget.toString());

        cb.setLength(4);
        Assertions.assertEquals("null", cb.toString());
        cb.setLength(6);
        Assertions.assertEquals(6, cb.length());
        Assertions.assertEquals('\0', cb.charAt(5));

        cb.reset();
        Assertions.assertTrue(cb.isEmpty());
        final long millis = 1798689600123L;
        DateFormatUtils.formatMillisToBuf(millis, cb);
        Assertions.assertEquals(DateFormatUtils.formatToMillis(millis), cb.toString());
    }

    @Test
    public void testAsWriterWithPrintWriterStackTrace() {
        final CharsBuilder cb = new CharsBuilder(64);
        final PrintWriter pw = new PrintWriter(cb.asWriter());
        Assertions.assertSame(cb.asWriter(), cb.asWriter());

        final IllegalStateException ex = new IllegalStateException("chars-builder-stack");
        ex.printStackTrace(pw);
        pw.flush();

        final String rendered = new String(cb.charArray(), 0, cb.length());
        Assertions.assertTrue(rendered.contains("IllegalStateException: chars-builder-stack"));
        Assertions.assertTrue(rendered.contains("testAsWriterWithPrintWriterStackTrace"));
    }
}
