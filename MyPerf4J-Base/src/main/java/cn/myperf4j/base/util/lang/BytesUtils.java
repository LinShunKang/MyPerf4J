package cn.myperf4j.base.util.lang;

import cn.myperf4j.base.io.Bytes;

/**
 * Created by LinShunkang on 2026/12/27
 */
public final class BytesUtils {

    public static boolean isEmpty(Bytes bytes) {
        return bytes == null || bytes.isEmpty();
    }

    public static void writeIntLE(byte[] buf, int offset, int v) {
        if (offset < 0 || offset > buf.length - 4) {
            throw new IndexOutOfBoundsException("offset=" + offset + ", length=" + buf.length);
        }

        buf[offset] = (byte) (v & 0xff);
        buf[offset + 1] = (byte) ((v >>> 8) & 0xff);
        buf[offset + 2] = (byte) ((v >>> 16) & 0xff);
        buf[offset + 3] = (byte) ((v >>> 24) & 0xff);
    }

    private BytesUtils() {
    }
}
