package com.neko.music.service;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import java.util.zip.ZipException;

/**
 * 有界 gzip 输入流。
 *
 * <p>JDK 的 {@code GZIPInputStream} 会在每个串联 gzip 成员之间递归调用 read，
 * 大量空成员可触发 {@link StackOverflowError}。这里改为迭代解析成员，并限制成员数量，
 * 同时校验 CRC32 与 ISIZE。</p>
 */
final class BoundedGzipInputStream extends InputStream {
    static final int MAX_MEMBERS = 64;

    private static final int INPUT_BUFFER_SIZE = 8 * 1024;
    private static final int OUTPUT_BUFFER_SIZE = 8 * 1024;
    private static final int FLAG_FHCRC = 0x02;
    private static final int FLAG_FEXTRA = 0x04;
    private static final int FLAG_FNAME = 0x08;
    private static final int FLAG_FCOMMENT = 0x10;
    private static final int FLAG_RESERVED = 0xE0;

    private final PushbackInputStream in;
    private final Inflater inflater = new Inflater(true);
    private final CRC32 crc = new CRC32();
    private final byte[] inputBuffer = new byte[INPUT_BUFFER_SIZE];
    private final byte[] outputBuffer = new byte[OUTPUT_BUFFER_SIZE];
    private final byte[] singleByte = new byte[1];

    private int inputPos;
    private int inputLimit;
    private int outputPos;
    private int outputLimit;
    private int memberCount;
    private long memberSize;
    private boolean inputEof;
    private boolean eof;
    private boolean closed;

    BoundedGzipInputStream(PushbackInputStream in) throws IOException {
        this.in = in;
        try {
            readHeader(false);
            memberCount = 1;
        } catch (IOException | RuntimeException e) {
            inflater.end();
            throw e;
        }
    }

    @Override
    public int read() throws IOException {
        int read = read(singleByte, 0, 1);
        return read == -1 ? -1 : singleByte[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (closed) {
            throw new IOException("Stream closed");
        }
        if (length == 0) {
            return 0;
        }
        if (eof && outputPos >= outputLimit) {
            return -1;
        }

        int total = 0;
        while (total < length) {
            if (outputPos < outputLimit) {
                int copy = Math.min(length - total, outputLimit - outputPos);
                System.arraycopy(outputBuffer, outputPos, buffer, offset + total, copy);
                outputPos += copy;
                total += copy;
                continue;
            }
            if (eof) {
                break;
            }
            fillOutput();
        }
        return total == 0 && eof ? -1 : total;
    }

    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        try {
            inflater.end();
        } finally {
            in.close();
        }
    }

    private void fillOutput() throws IOException {
        outputPos = 0;
        outputLimit = 0;
        while (!eof) {
            if (inflater.finished()) {
                finishMember();
                continue;
            }
            if (inflater.needsInput()) {
                if (!ensureInput()) {
                    throw new EOFException("gzip 数据不完整");
                }
                inflater.setInput(inputBuffer, inputPos, inputLimit - inputPos);
            }

            int produced;
            try {
                produced = inflater.inflate(outputBuffer, 0, outputBuffer.length);
            } catch (DataFormatException e) {
                throw new ZipException("gzip 压缩流损坏");
            }
            inputPos = inputLimit - inflater.getRemaining();
            if (produced > 0) {
                crc.update(outputBuffer, 0, produced);
                memberSize += produced;
                outputLimit = produced;
                return;
            }
            if (inflater.finished()) {
                continue;
            }
            if (inflater.needsDictionary()) {
                throw new ZipException("gzip 压缩流需要字典");
            }
            if (!inflater.needsInput()) {
                throw new ZipException("gzip 压缩流状态异常");
            }
        }
    }

    private void finishMember() throws IOException {
        byte[] trailer = new byte[8];
        readFully(trailer, 0, trailer.length);
        long expectedCrc = readUint32LE(trailer, 0);
        long expectedSize = readUint32LE(trailer, 4);
        if (expectedCrc != crc.getValue() || expectedSize != (memberSize & 0xffffffffL)) {
            throw new ZipException("gzip 校验失败");
        }

        int first = readInputByte();
        if (first == -1) {
            eof = true;
            return;
        }
        int second = requireInputByte();
        if (first != 0x1f || second != 0x8b) {
            throw new ZipException("gzip 成员后存在非法数据");
        }
        if (memberCount >= MAX_MEMBERS) {
            throw new ZipException("gzip 成员数量超过限制");
        }
        memberCount++;
        readHeader(true);
    }

    private void readHeader(boolean magicConsumed) throws IOException {
        if (!magicConsumed) {
            int first = requireInputByte();
            int second = requireInputByte();
            if (first != 0x1f || second != 0x8b) {
                throw new ZipException("不是有效的 gzip 文件");
            }
        }
        int method = requireInputByte();
        if (method != 8) {
            throw new ZipException("不支持的 gzip 压缩方式");
        }
        int flags = requireInputByte();
        if ((flags & FLAG_RESERVED) != 0) {
            throw new ZipException("gzip 头部标志无效");
        }
        skipFully(6);
        if ((flags & FLAG_FEXTRA) != 0) {
            int low = requireInputByte();
            int high = requireInputByte();
            skipFully((low | (high << 8)) & 0xffffL);
        }
        if ((flags & FLAG_FNAME) != 0) {
            skipZeroTerminated();
        }
        if ((flags & FLAG_FCOMMENT) != 0) {
            skipZeroTerminated();
        }
        if ((flags & FLAG_FHCRC) != 0) {
            skipFully(2);
        }

        inflater.reset();
        crc.reset();
        memberSize = 0;
    }

    private void skipZeroTerminated() throws IOException {
        while (true) {
            int value = readInputByte();
            if (value == -1) {
                throw new EOFException("gzip 头部不完整");
            }
            if (value == 0) {
                return;
            }
        }
    }

    private int requireInputByte() throws IOException {
        int value = readInputByte();
        if (value == -1) {
            throw new EOFException("gzip 数据不完整");
        }
        return value;
    }

    private int readInputByte() throws IOException {
        if (!ensureInput()) {
            return -1;
        }
        return inputBuffer[inputPos++] & 0xff;
    }

    private boolean ensureInput() throws IOException {
        if (inputPos < inputLimit) {
            return true;
        }
        if (inputEof) {
            return false;
        }
        while (true) {
            inputPos = 0;
            inputLimit = in.read(inputBuffer);
            if (inputLimit == -1) {
                inputEof = true;
                inputLimit = 0;
                return false;
            }
            if (inputLimit > 0) {
                return true;
            }
        }
    }

    private void readFully(byte[] target, int offset, int length) throws IOException {
        int remaining = length;
        int position = offset;
        while (remaining > 0) {
            if (!ensureInput()) {
                throw new EOFException("gzip 数据不完整");
            }
            int copy = Math.min(remaining, inputLimit - inputPos);
            System.arraycopy(inputBuffer, inputPos, target, position, copy);
            inputPos += copy;
            position += copy;
            remaining -= copy;
        }
    }

    private void skipFully(long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            if (!ensureInput()) {
                throw new EOFException("gzip 数据不完整");
            }
            int available = inputLimit - inputPos;
            int skip = (int) Math.min(available, remaining);
            inputPos += skip;
            remaining -= skip;
        }
    }

    private static long readUint32LE(byte[] data, int offset) {
        return (data[offset] & 0xffL)
                | ((data[offset + 1] & 0xffL) << 8)
                | ((data[offset + 2] & 0xffL) << 16)
                | ((data[offset + 3] & 0xffL) << 24);
    }
}
