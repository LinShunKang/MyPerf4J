package cn.myperf4j.base.util.io;

import cn.myperf4j.base.io.Bytes;
import cn.myperf4j.base.util.lang.BytesUtils;

import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static cn.myperf4j.base.io.Bytes.EMPTY_BYTES;
import static cn.myperf4j.base.util.lang.BytesUtils.writeIntLE;
import static java.util.zip.Deflater.DEFAULT_COMPRESSION;

/**
 * Created by LinShunkang on 2026/12/27
 * <p>
 * Reusable ThreadLocal GZIP compressor compliant with RFC 1952.
 */
public final class GzipUtils {

    private static final ThreadLocal<GzipContext> CTX_TL = ThreadLocal.withInitial(GzipContext::new);

    public static Bytes compress(Bytes content) {
        if (BytesUtils.isEmpty(content)) {
            return EMPTY_BYTES;
        }
        return compress(content.bytes(), 0, content.length());
    }

    public static Bytes compress(byte[] src, int offset, int length) {
        if (src == null) {
            throw new IllegalArgumentException("src is null!");
        }

        if (offset < 0 || length < 0 || offset > src.length - length) {
            throw new IndexOutOfBoundsException(
                    "offset=" + offset + ", length=" + length + ", src.length=" + src.length);
        }

        if (length == 0) {
            return EMPTY_BYTES;
        }

        final GzipContext tlCtx = CTX_TL.get();
        if (!tlCtx.inUse) {
            return tlCtx.compress(src, offset, length);
        }

        final GzipContext fallbackCtx = new GzipContext();
        try {
            return fallbackCtx.compress(src, offset, length);
        } finally {
            fallbackCtx.destroy();
        }
    }

    private static final class GzipContext {

        private static final int INIT_OUT_CAPACITY = 16 * 1024;

        private static final int MAX_RETAINED_CAPACITY = 256 * 1024;

        private static final int MIN_DEFLATE_SPACE = 512;

        private static final int TRAILER_SIZE = 8;

        private static final int SOFT_MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

        private static final byte[] GZIP_HEADER = {
                (byte) 0x1f,
                (byte) 0x8b,
                Deflater.DEFLATED,
                0,
                0, 0, 0, 0,
                0,
                (byte) 0xff
        };

        private final Deflater deflater = new Deflater(DEFAULT_COMPRESSION, true);

        private final CRC32 crc32 = new CRC32();

        private byte[] outBuf = new byte[INIT_OUT_CAPACITY];

        private boolean inUse;

        Bytes compress(byte[] src, int offset, int length) {
            inUse = true;
            try {
                System.arraycopy(GZIP_HEADER, 0, outBuf, 0, GZIP_HEADER.length);

                int pos = GZIP_HEADER.length;
                deflater.setInput(src, offset, length);
                deflater.finish();
                while (!deflater.finished()) {
                    ensureCapacity(pos + MIN_DEFLATE_SPACE);

                    final int n = deflater.deflate(outBuf, pos, outBuf.length - pos);
                    if (n == 0 && deflater.needsInput()) {
                        break;
                    }
                    pos += n;
                }

                crc32.update(src, offset, length);
                ensureCapacity(pos + TRAILER_SIZE);
                writeIntLE(outBuf, pos, (int) crc32.getValue());
                writeIntLE(outBuf, pos + 4, length);
                pos += TRAILER_SIZE;
                return Bytes.copy(outBuf, 0, pos);
            } finally {
                deflater.reset();
                crc32.reset();
                inUse = false;
                if (outBuf.length > MAX_RETAINED_CAPACITY) {
                    outBuf = new byte[INIT_OUT_CAPACITY];
                }
            }
        }

        private void ensureCapacity(int minCapacity) {
            final int oldCapacity = outBuf.length;
            final int minGrowth = minCapacity - oldCapacity;
            if (minGrowth > 0) {
                outBuf = Arrays.copyOf(outBuf, newLength(oldCapacity, minGrowth));
            }
        }

        private static int newLength(int oldLength, int minGrowth) {
            final int prefLength = oldLength + Math.max(minGrowth, oldLength);
            if (prefLength > 0 && prefLength <= SOFT_MAX_ARRAY_LENGTH) {
                return prefLength;
            }

            final int minLength = oldLength + minGrowth;
            if (minLength < 0) {
                throw new OutOfMemoryError("Required array length is too large");
            }
            return Math.max(minLength, SOFT_MAX_ARRAY_LENGTH);
        }

        void destroy() {
            deflater.end();
        }
    }

    private GzipUtils() {
        //empty
    }
}
