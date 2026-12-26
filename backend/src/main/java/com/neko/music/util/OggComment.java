package com.neko.music.util;

import com.neko.music.util.EmbeddedCoverReader.Cover;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Ogg Vorbis / Opus 注释包读取与内嵌封面解析。
 *
 * <p>只读取到文件开头的注释包为止，不扫描整首音频。写入统一交给 FFmpeg 重封装，
 * 因此这里负责解析已有注释并保留未修改的字段，同时提供
 * {@code METADATA_BLOCK_PICTURE} 的标准编码/解码。</p>
 */
public final class OggComment {
    private static final int MAX_PACKET_BYTES = 32 * 1024 * 1024;
    private static final int MAX_COVER_BYTES = 12 * 1024 * 1024;
    private static final int MAX_COMMENTS = 100_000;
    private static final byte[] OPUS_TAGS = "OpusTags".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] VORBIS_COMMENT = new byte[]{3, 'v', 'o', 'r', 'b', 'i', 's'};

    private OggComment() {
    }

    /** 保留注释键顺序与重复项（如多个封面键）的注释包。 */
    public static final class Comments {
        private final List<Entry> entries;

        private Comments(List<Entry> entries) {
            this.entries = entries;
        }

        public static Comments empty() {
            return new Comments(new ArrayList<>());
        }

        public List<Entry> entries() {
            return List.copyOf(entries);
        }

        public String getFirst(String key) {
            if (key == null) {
                return null;
            }
            for (Entry entry : entries) {
                if (entry.key().equalsIgnoreCase(key)) {
                    return entry.value();
                }
            }
            return null;
        }

        public void set(String key, String value) {
            if (key == null || key.isBlank() || value == null) {
                return;
            }
            entries.removeIf(entry -> entry.key().equalsIgnoreCase(key));
            entries.add(new Entry(key, value));
        }

        public void add(String key, String value) {
            if (key == null || key.isBlank() || value == null) {
                return;
            }
            entries.add(new Entry(key, value));
        }

        public void remove(String key) {
            if (key != null) {
                entries.removeIf(entry -> entry.key().equalsIgnoreCase(key));
            }
        }

        public boolean isEmpty() {
            return entries.isEmpty();
        }
    }

    public record Entry(String key, String value) {
    }

    /** 读取第一个逻辑音频流的 Vorbis Comment / OpusTags 包。 */
    public static Comments read(Path path) throws IOException {
        if (path == null) {
            throw new IOException("音频路径为空");
        }
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            long fileSize = channel.size();
            ByteBuffer pageHeader = ByteBuffer.allocate(27).order(ByteOrder.LITTLE_ENDIAN);
            long pos = 0;
            int selectedSerial = 0;
            boolean hasSerial = false;
            int packetIndex = 0;
            ByteArrayOutputStream packet = new ByteArrayOutputStream();
            while (pos + 27 <= fileSize) {
                pageHeader.clear();
                readFully(channel, pos, pageHeader);
                pageHeader.flip();
                if (pageHeader.get(0) != 'O'
                        || pageHeader.get(1) != 'g'
                        || pageHeader.get(2) != 'g'
                        || pageHeader.get(3) != 'S') {
                    throw new IOException("不是有效的 Ogg 文件");
                }
                int serial = pageHeader.getInt(14);
                int segments = pageHeader.get(26) & 0xff;
                if (!hasSerial) {
                    selectedSerial = serial;
                    hasSerial = true;
                }
                if (pos + 27 + segments > fileSize) {
                    throw new IOException("Ogg 页头越界");
                }
                byte[] segmentTable = new byte[segments];
                readFully(channel, pos + 27, ByteBuffer.wrap(segmentTable));
                int bodyLength = 0;
                for (byte value : segmentTable) {
                    bodyLength += value & 0xff;
                }
                long bodyPos = pos + 27 + segments;
                if (bodyPos + bodyLength > fileSize) {
                    throw new IOException("Ogg 页内容越界");
                }
                if (serial == selectedSerial) {
                    byte[] body = new byte[bodyLength];
                    readFully(channel, bodyPos, ByteBuffer.wrap(body));
                    int offset = 0;
                    for (byte value : segmentTable) {
                        int length = value & 0xff;
                        if (packet.size() + length > MAX_PACKET_BYTES) {
                            throw new IOException("Ogg 注释包过大");
                        }
                        packet.write(body, offset, length);
                        offset += length;
                        if (length < 255) {
                            if (packetIndex == 1) {
                                return parsePacket(packet.toByteArray());
                            }
                            packetIndex++;
                            packet.reset();
                        }
                    }
                }
                pos = bodyPos + bodyLength;
            }
        }
        throw new IOException("Ogg 文件缺少注释包");
    }

    /** 解析 Vorbis Comment / OpusTags 负载；没有注释时返回空集合。 */
    static Comments parsePacket(byte[] packet) throws IOException {
        int offset;
        if (startsWith(packet, OPUS_TAGS)) {
            offset = OPUS_TAGS.length;
        } else if (startsWith(packet, VORBIS_COMMENT)) {
            offset = VORBIS_COMMENT.length;
        } else {
            return Comments.empty();
        }
        if (offset + 4 > packet.length) {
            return Comments.empty();
        }
        ByteBuffer buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        buf.position(offset);
        long vendorLength = buf.getInt() & 0xffffffffL;
        if (vendorLength > buf.remaining()) {
            throw new IOException("Ogg vendor 字段越界");
        }
        buf.position(buf.position() + (int) vendorLength);
        if (buf.remaining() < 4) {
            return Comments.empty();
        }
        long count = buf.getInt() & 0xffffffffL;
        if (count > MAX_COMMENTS) {
            throw new IOException("Ogg 注释数量过多");
        }
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (buf.remaining() < 4) {
                throw new IOException("Ogg 注释长度缺失");
            }
            long length = buf.getInt() & 0xffffffffL;
            if (length > buf.remaining()) {
                throw new IOException("Ogg 注释内容越界");
            }
            String text = new String(packet, buf.position(), (int) length, StandardCharsets.UTF_8);
            buf.position(buf.position() + (int) length);
            int equality = text.indexOf('=');
            if (equality > 0) {
                entries.add(new Entry(text.substring(0, equality), text.substring(equality + 1)));
            }
        }
        return new Comments(entries);
    }

    /** 找到并解码 OGG/Opus 的内嵌封面（METADATA_BLOCK_PICTURE 优先，兼容 COVERART）。 */
    public static Optional<Cover> findCover(Comments comments) {
        if (comments == null) {
            return Optional.empty();
        }
        for (Entry entry : comments.entries()) {
            if (!"METADATA_BLOCK_PICTURE".equalsIgnoreCase(entry.key())) {
                continue;
            }
            try {
                Cover cover = decodePictureBlock(entry.value());
                if (cover != null) {
                    return Optional.of(cover);
                }
            } catch (Exception ignored) {
                // 尝试下一个封面字段
            }
        }
        for (Entry entry : comments.entries()) {
            if (!"COVERART".equalsIgnoreCase(entry.key())) {
                continue;
            }
            try {
                byte[] image = decodeBase64(entry.value());
                String mime = EmbeddedCoverReader.sniffMime(image);
                if (mime == null) {
                    mime = normalizeImageMime(comments.getFirst("COVERARTMIME"));
                }
                if (mime != null && image.length >= 16 && image.length <= MAX_COVER_BYTES) {
                    return Optional.of(new Cover(image, mime));
                }
            } catch (Exception ignored) {
                // 尝试下一个封面字段
            }
        }
        return Optional.empty();
    }

    /** 把 FLAC PICTURE 块编码为 METADATA_BLOCK_PICTURE 的 base64 值。 */
    public static String encodePictureBlock(byte[] imageData, String mime) {
        if (imageData == null || imageData.length == 0) {
            return null;
        }
        String actualMime = mime == null || mime.isBlank() ? EmbeddedCoverReader.sniffMime(imageData) : mime;
        if (actualMime == null) {
            actualMime = "image/jpeg";
        }
        ByteBuffer buf = ByteBuffer.allocate(4 + 4 + actualMime.length() + 4 + 16 + 4 + imageData.length)
                .order(ByteOrder.BIG_ENDIAN);
        buf.putInt(3); // front cover
        buf.putInt(actualMime.length());
        buf.put(actualMime.getBytes(StandardCharsets.US_ASCII));
        buf.putInt(0); // description
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(0);
        buf.putInt(imageData.length);
        buf.put(imageData);
        return Base64.getEncoder().encodeToString(buf.array());
    }

    /** 解析 METADATA_BLOCK_PICTURE 的 base64 值（FLAC PICTURE 结构）。 */
    public static Cover decodePictureBlock(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        byte[] block = decodeBase64(encoded);
        if (block.length < 32) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.wrap(block).order(ByteOrder.BIG_ENDIAN);
        buf.getInt(); // picture type
        int mimeLength = buf.getInt();
        if (mimeLength < 0 || mimeLength > block.length || buf.remaining() < mimeLength) {
            return null;
        }
        String mime = new String(block, buf.position(), mimeLength, StandardCharsets.US_ASCII);
        buf.position(buf.position() + mimeLength);
        if (buf.remaining() < 4) {
            return null;
        }
        int descriptionLength = buf.getInt();
        if (descriptionLength < 0 || buf.remaining() < descriptionLength) {
            return null;
        }
        buf.position(buf.position() + descriptionLength);
        if (buf.remaining() < 20) {
            return null;
        }
        buf.position(buf.position() + 16); // width / height / depth / colors
        int dataLength = buf.getInt();
        if (dataLength <= 0 || dataLength > MAX_COVER_BYTES || buf.remaining() < dataLength) {
            return null;
        }
        byte[] data = new byte[dataLength];
        buf.get(data);
        String sniffed = EmbeddedCoverReader.sniffMime(data);
        String actualMime = sniffed != null ? sniffed : normalizeImageMime(mime);
        if (actualMime == null || data.length < 16) {
            return null;
        }
        return new Cover(data, actualMime);
    }

    private static byte[] decodeBase64(String encoded) {
        try {
            return Base64.getDecoder().decode(encoded.trim());
        } catch (IllegalArgumentException ignored) {
            return Base64.getMimeDecoder().decode(encoded);
        }
    }

    private static String normalizeImageMime(String declared) {
        if (declared == null || declared.isBlank()) {
            return null;
        }
        String mime = declared.trim().toLowerCase();
        if ("jpg".equals(mime) || "jpeg".equals(mime) || "image/jpg".equals(mime)) {
            return "image/jpeg";
        }
        return mime.startsWith("image/") ? mime : null;
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data == null || data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static void readFully(FileChannel channel, long position, ByteBuffer target) throws IOException {
        long pos = position;
        while (target.hasRemaining()) {
            int read = channel.read(target, pos);
            if (read < 0) {
                throw new IOException("读取 Ogg 文件时提前结束");
            }
            pos += read;
        }
    }
}
