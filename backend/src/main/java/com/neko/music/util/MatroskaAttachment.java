package com.neko.music.util;

import com.neko.music.util.EmbeddedCoverReader.Cover;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

/**
 * 从 Matroska（MKA/MKV）附件中读取图片封面。
 *
 * <p>只遍历 EBML 元素头并跳过音频数据（Cluster），不把整首音频读入内存。
 * 由 ffmpeg {@code -attach} 写入的封面位于 Segment/Attachments/AttachedFile 下。</p>
 */
public final class MatroskaAttachment {
    private static final int ID_EBML = 0x1A45DFA3;
    private static final int ID_SEGMENT = 0x18538067;
    private static final int ID_ATTACHMENTS = 0x1941A469;
    private static final int ID_ATTACHED_FILE = 0x61A7;
    private static final int ID_FILE_NAME = 0x466E;
    private static final int ID_FILE_MIME = 0x4660;
    private static final int ID_FILE_DATA = 0x465C;
    private static final long UNKNOWN_SIZE = -1L;
    private static final int MAX_ATTACHMENT_BYTES = 12 * 1024 * 1024;
    private static final long MAX_ATTACHMENTS_BODY = 64L * 1024 * 1024;

    private MatroskaAttachment() {
    }

    public static Optional<Cover> readCover(Path path) {
        if (path == null) {
            return Optional.empty();
        }
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            return readCover(channel);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static Optional<Cover> readCover(FileChannel channel) throws IOException {
        long size = channel.size();
        Element root = readElement(channel, 0);
        if (root == null || root.id != ID_EBML) {
            return Optional.empty();
        }
        long pos = root.end();
        while (pos < size) {
            Element element = readElement(channel, pos);
            if (element == null) {
                return Optional.empty();
            }
            if (element.id == ID_SEGMENT) {
                return scanSegment(channel, element);
            }
            if (element.size == UNKNOWN_SIZE) {
                return Optional.empty();
            }
            pos = element.end();
        }
        return Optional.empty();
    }

    private static Optional<Cover> scanSegment(FileChannel channel, Element segment) throws IOException {
        long fileSize = channel.size();
        long end = segment.size == UNKNOWN_SIZE ? fileSize : Math.min(fileSize, segment.end());
        long pos = segment.dataStart;
        while (pos < end) {
            Element element = readElement(channel, pos);
            if (element == null) {
                return Optional.empty();
            }
            if (element.id == ID_ATTACHMENTS) {
                if (element.size <= 0 || element.size > MAX_ATTACHMENTS_BODY) {
                    return Optional.empty();
                }
                byte[] body = new byte[(int) element.size];
                readFully(channel, element.dataStart, ByteBuffer.wrap(body));
                Optional<Cover> cover = findImageAttachment(body);
                if (cover.isPresent()) {
                    return cover;
                }
            }
            if (element.size == UNKNOWN_SIZE) {
                return Optional.empty();
            }
            pos = element.end();
        }
        return Optional.empty();
    }

    private static Optional<Cover> findImageAttachment(byte[] attachments) {
        int pos = 0;
        while (pos + 2 <= attachments.length) {
            Element element = readElement(attachments, pos, attachments.length);
            if (element == null) {
                break;
            }
            if (element.id == ID_ATTACHED_FILE && element.size > 0 && element.end() <= attachments.length) {
                Optional<Cover> cover = parseAttachedFile(
                        attachments, (int) element.dataStart, (int) element.end());
                if (cover.isPresent()) {
                    return cover;
                }
            }
            if (element.size == UNKNOWN_SIZE || element.end() <= pos) {
                break;
            }
            pos = (int) element.end();
        }
        return Optional.empty();
    }

    private static Optional<Cover> parseAttachedFile(byte[] data, int start, int end) {
        String mime = null;
        String filename = null;
        byte[] image = null;
        int pos = start;
        while (pos + 2 <= end) {
            Element element = readElement(data, pos, end);
            if (element == null) {
                break;
            }
            int dataStart = (int) element.dataStart;
            int dataEnd = (int) Math.min(element.end(), end);
            if (element.id == ID_FILE_MIME && dataEnd > dataStart) {
                mime = new String(data, dataStart, dataEnd - dataStart, StandardCharsets.US_ASCII).trim();
            } else if (element.id == ID_FILE_NAME && dataEnd > dataStart) {
                filename = new String(data, dataStart, dataEnd - dataStart, StandardCharsets.UTF_8).trim();
            } else if (element.id == ID_FILE_DATA && dataEnd > dataStart) {
                if (dataEnd - dataStart > MAX_ATTACHMENT_BYTES) {
                    return Optional.empty();
                }
                image = java.util.Arrays.copyOfRange(data, dataStart, dataEnd);
            }
            if (element.size == UNKNOWN_SIZE || element.end() <= pos) {
                break;
            }
            pos = (int) element.end();
        }
        if (image == null || image.length < 16) {
            return Optional.empty();
        }
        String sniffed = EmbeddedCoverReader.sniffMime(image);
        String actualMime = sniffed != null ? sniffed : normalizeMime(mime);
        if (actualMime == null) {
            return Optional.empty();
        }
        return Optional.of(new Cover(image, actualMime));
    }

    private static String normalizeMime(String mime) {
        if (mime == null || mime.isBlank()) {
            return null;
        }
        String lower = mime.toLowerCase();
        if ("image/jpg".equals(lower) || "jpg".equals(lower) || "jpeg".equals(lower)) {
            return "image/jpeg";
        }
        if (!lower.startsWith("image/")) {
            return null;
        }
        return lower;
    }

    private static Element readElement(FileChannel channel, long pos) throws IOException {
        long fileSize = channel.size();
        if (pos < 0 || pos + 2 > fileSize) {
            return null;
        }
        ByteBuffer idBytes = ByteBuffer.allocate(4);
        readUpTo(channel, pos, idBytes);
        int idLength = vintLength(idBytes.array(), 0);
        if (idLength <= 0 || idLength > 4) {
            return null;
        }
        int id = 0;
        for (int i = 0; i < idLength; i++) {
            id = (id << 8) | (idBytes.get(i) & 0xff);
        }
        ByteBuffer sizeBytes = ByteBuffer.allocate(8);
        readUpTo(channel, pos + idLength, sizeBytes);
        Vint size = readVint(sizeBytes.array(), 0);
        if (size == null) {
            return null;
        }
        long dataStart = pos + idLength + size.length;
        long dataSize = size.value;
        long end = dataSize == UNKNOWN_SIZE ? UNKNOWN_SIZE : dataStart + dataSize;
        if (end != UNKNOWN_SIZE && (end < dataStart || end > fileSize)) {
            return null;
        }
        return new Element(id, dataStart, dataSize, end);
    }

    private static Element readElement(byte[] data, int pos, int limit) {
        if (pos < 0 || pos + 2 > limit) {
            return null;
        }
        int idLength = vintLength(data, pos);
        if (idLength <= 0 || idLength > 4 || pos + idLength >= limit) {
            return null;
        }
        int id = 0;
        for (int i = 0; i < idLength; i++) {
            id = (id << 8) | (data[pos + i] & 0xff);
        }
        Vint size = readVint(data, pos + idLength);
        if (size == null) {
            return null;
        }
        long dataStart = pos + idLength + size.length;
        long end = size.value == UNKNOWN_SIZE ? UNKNOWN_SIZE : dataStart + size.value;
        if (end != UNKNOWN_SIZE && (end > limit || end < dataStart)) {
            return null;
        }
        return new Element(id, dataStart, size.value, end);
    }

    private record Vint(long value, int length) {
    }

    private record Element(int id, long dataStart, long size, long end) {
    }

    private static int vintLength(byte[] data, int offset) {
        if (offset < 0 || offset >= data.length) {
            return -1;
        }
        int first = data[offset] & 0xff;
        if (first == 0) {
            return -1;
        }
        int length = 1;
        int mask = 0x80;
        while ((first & mask) == 0) {
            mask >>= 1;
            length++;
            if (length > 8) {
                return -1;
            }
        }
        return length;
    }

    private static Vint readVint(byte[] data, int offset) {
        int length = vintLength(data, offset);
        if (length <= 0 || offset + length > data.length) {
            return null;
        }
        int first = data[offset] & 0xff;
        long value = first & (0xff >> length);
        boolean allOnes = value == (0xff >> length);
        for (int i = 1; i < length; i++) {
            int b = data[offset + i] & 0xff;
            value = (value << 8) | b;
            if (b != 0xff) {
                allOnes = false;
            }
        }
        if (allOnes) {
            return new Vint(UNKNOWN_SIZE, length);
        }
        return new Vint(value, length);
    }

    private static void readUpTo(FileChannel channel, long pos, ByteBuffer target) throws IOException {
        long position = pos;
        while (target.hasRemaining()) {
            int read = channel.read(target, position);
            if (read < 0) {
                break;
            }
            position += read;
        }
    }

    private static void readFully(FileChannel channel, long pos, ByteBuffer target) throws IOException {
        long position = pos;
        while (target.hasRemaining()) {
            int read = channel.read(target, position);
            if (read < 0) {
                throw new IOException("读取 Matroska 附件时文件提前结束");
            }
            position += read;
        }
    }
}
