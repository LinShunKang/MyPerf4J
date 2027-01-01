package cn.myperf4j.base.io;

import cn.myperf4j.base.util.DigitUtils;

import java.io.Writer;
import java.util.Arrays;

import static java.lang.Integer.MAX_VALUE;

/**
 * Created by LinShunkang on 2026/12/31
 */
public final class CharsBuilder implements Appendable, CharSequence, AutoCloseable {

    private static final int DEFAULT_CAPACITY = 16;

    private static final int SOFT_MAX_ARRAY_LENGTH = MAX_VALUE - 8;

    private char[] value;

    private int count;

    private Writer writerView;

    public CharsBuilder() {
        this(DEFAULT_CAPACITY);
    }

    public CharsBuilder(int capacity) {
        this.value = new char[Math.max(capacity, 0)];
    }

    private void ensureCapacity(int minCapacity) {
        final int oldCapacity = this.value.length;
        final int minGrowth = minCapacity - oldCapacity;
        if (minGrowth > 0) {
            this.value = Arrays.copyOf(this.value, newLength(oldCapacity, minGrowth, oldCapacity));
        }
    }

    private static int newLength(int oldLength, int minGrowth, int prefGrowth) {
        final int prefLength = oldLength + Math.max(minGrowth, prefGrowth); // might overflow
        if (0 < prefLength && prefLength <= SOFT_MAX_ARRAY_LENGTH) {
            return prefLength;
        }
        return hugeLength(oldLength, minGrowth); // put code cold in a separate method
    }

    private static int hugeLength(int oldLength, int minGrowth) {
        final int minLength = oldLength + minGrowth;
        if (minLength < 0) { // overflow
            throw new OutOfMemoryError("Required array length " + oldLength + " + " + minGrowth + " is too large");
        }
        return Math.max(minLength, SOFT_MAX_ARRAY_LENGTH);
    }

    @Override
    public CharsBuilder append(char c) {
        ensureCapacity(this.count + 1);
        this.value[this.count++] = c;
        return this;
    }

    public CharsBuilder append(char[] chars) {
        if (chars == null) {
            return append("null");
        }
        return append(chars, 0, chars.length);
    }

    public CharsBuilder append(char[] chars, int offset, int len) {
        if (chars == null) {
            return append("null");
        }

        if (offset < 0 || len < 0 || offset > chars.length - len) {
            throw new IndexOutOfBoundsException("offset=" + offset + ", len=" + len + ", chars.length=" + chars.length);
        }

        if (len == 0) {
            return this;
        }

        final int spaceNeeded = this.count + len;
        ensureCapacity(spaceNeeded);
        System.arraycopy(chars, offset, this.value, this.count, len);
        this.count = spaceNeeded;
        return this;
    }

    public CharsBuilder append(String str) {
        final String s = str != null ? str : "null";
        final int len = s.length();
        if (len == 0) {
            return this;
        }

        final int spaceNeeded = this.count + len;
        ensureCapacity(spaceNeeded);
        s.getChars(0, len, this.value, this.count);
        this.count = spaceNeeded;
        return this;
    }

    public CharsBuilder append(String str, int start, int end) {
        final String s = str != null ? str : "null";
        if (start < 0 || start > end || end > s.length()) {
            throw new IndexOutOfBoundsException("start=" + start + ", end=" + end + ", s.length()=" + s.length());
        }

        final int len = end - start;
        if (len == 0) {
            return this;
        }

        final int spaceNeeded = this.count + len;
        ensureCapacity(spaceNeeded);
        s.getChars(start, end, this.value, this.count);
        this.count = spaceNeeded;
        return this;
    }

    @Override
    public CharsBuilder append(CharSequence csq) {
        if (csq == null) {
            return append("null");
        }

        if (csq instanceof String) {
            return append((String) csq);
        }

        if (csq instanceof CharsBuilder) {
            final CharsBuilder other = (CharsBuilder) csq;
            return append(other.value, 0, other.count);
        }
        return append(csq, 0, csq.length());
    }

    @Override
    public CharsBuilder append(CharSequence csq, int start, int end) {
        final CharSequence s = csq != null ? csq : "null";
        if (start < 0 || start > end || end > s.length()) {
            throw new IndexOutOfBoundsException("start=" + start + ", end=" + end + ", s.length()=" + s.length());
        }

        if (s instanceof String) {
            return append((String) s, start, end);
        }

        final int len = end - start;
        if (len == 0) {
            return this;
        }

        final int spaceNeeded = this.count + len;
        ensureCapacity(spaceNeeded);
        for (int i = start, j = this.count; i < end; i++, j++) {
            this.value[j] = s.charAt(i);
        }
        this.count = spaceNeeded;
        return this;
    }

    public CharsBuilder append(boolean b) {
        return append(Boolean.toString(b));
    }

    public CharsBuilder append(int i) {
        final int spaceNeeded = this.count + DigitUtils.stringSize(i);
        ensureCapacity(spaceNeeded);
        DigitUtils.uncheckedGetChars(i, spaceNeeded, this.value);
        this.count = spaceNeeded;
        return this;
    }

    public CharsBuilder append(long l) {
        final int spaceNeeded = this.count + DigitUtils.stringSize(l);
        ensureCapacity(spaceNeeded);
        DigitUtils.uncheckedGetChars(l, spaceNeeded, this.value);
        this.count = spaceNeeded;
        return this;
    }

    public CharsBuilder append(float f) {
        return append(Float.toString(f));
    }

    public CharsBuilder append(double d) {
        return append(Double.toString(d));
    }

    public CharsBuilder append(Object obj) {
        return append(String.valueOf(obj));
    }

    public char[] charArray() {
        return this.value;
    }

    @Override
    public int length() {
        return this.count;
    }

    public int getCount() {
        return this.count;
    }

    public int capacity() {
        return this.value.length;
    }

    public boolean isEmpty() {
        return this.count == 0;
    }

    public void setLength(int newLength) {
        if (newLength < 0) {
            throw new StringIndexOutOfBoundsException(newLength);
        }

        ensureCapacity(newLength);
        if (this.count < newLength) {
            Arrays.fill(this.value, this.count, newLength, '\0');
        }
        this.count = newLength;
    }

    public CharsBuilder reset() {
        this.count = 0;
        return this;
    }

    public Writer asWriter() {
        return writerView != null ? writerView : (writerView = new CharsBuilderWriter(this));
    }

    @Override
    public char charAt(int index) {
        if (index < 0 || index >= this.count) {
            throw new StringIndexOutOfBoundsException(index);
        }
        return this.value[index];
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        if (start < 0 || start > end || end > this.count) {
            throw new StringIndexOutOfBoundsException("start=" + start + ", end=" + end + ", count=" + this.count);
        }
        return new String(this.value, start, end - start);
    }

    @Override
    public String toString() {
        return new String(this.value, 0, this.count);
    }

    @Override
    public void close() {
        this.count = 0;
    }

    private static final class CharsBuilderWriter extends Writer {

        private final CharsBuilder cb;

        CharsBuilderWriter(CharsBuilder cb) {
            this.cb = cb;
        }

        @Override
        public void write(int c) {
            cb.append((char) c);
        }

        @Override
        public void write(char[] cbuf, int off, int len) {
            cb.append(cbuf, off, len);
        }

        @Override
        public void write(String str) {
            cb.append(str);
        }

        @Override
        public void write(String str, int off, int len) {
            cb.append(str, off, off + len);
        }

        @Override
        public Writer append(CharSequence csq) {
            cb.append(csq);
            return this;
        }

        @Override
        public Writer append(CharSequence csq, int start, int end) {
            cb.append(csq, start, end);
            return this;
        }

        @Override
        public Writer append(char c) {
            cb.append(c);
            return this;
        }

        @Override
        public void flush() {
            //empty
        }

        @Override
        public void close() {
            //empty
        }
    }
}
