package com.neko.music.util;

import com.neko.music.util.EmbeddedCoverReader.Cover;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * APEv2 标签读写（APE / WavPack / 部分无损容器）。
 *
 * <p>APEv2 标签位于文件末尾，可与任意音频负载共存；封面保存在二进制项
 * {@code Cover Art (Front)} 中（文件名 + NUL + 图片字节）。这里只处理标签尾部，
 * 不把整首音频读入内存，并保留所有未修改的字段。</p>
 */
public final class ApeTag {
    private static final byte[] MAGIC = "APETAGEX".getBytes(StandardCharsets.US_ASCII);
    private static final int FOOTER_SIZE = 32;
    private static final int VERSION = 2000;
    private static final int FLAG_HAS_HEADER = 0x80000000;
    private static final int FLAG_IS_HEADER = 0x20000000;
    private static final int MAX_TAG_BYTES = 256 * 1024 * 1024;

    private ApeTag() {
    }

    /** 单个标签项；flags 原样保留，文本按 UTF-8 写入。 */
    public record Item(int flags, byte[] value) {
    }

    /** 保留原始键顺序和未知字段的标签集合，键查找不区分大小写。 */
    public static final class Tag {
        private final LinkedHashMap<String, Item> items = new LinkedHashMap<>();

        public String getFirst(String key) {
            Item item = item(key);
            return item == null ? null : new String(item.value(), StandardCharsets.UTF_8);
        }

        public byte[] getBinary(String key) {
            Item item = item(key);
            return item == null ? null : item.value();
        }

        public void setText(String key, String value) {
            set(key, value);
        }

        public void set(String key, String value) {
            if (value == null) {
                return;
            }
            put(key, new Item(0, value.getBytes(StandardCharsets.UTF_8)));
        }

        public void setBinary(String key, byte[] value) {
            if (value == null) {
                return;
            }
            put(key, new Item(0, value));
        }

        public void remove(String key) {
            items.keySet().removeIf(existing -> existing.equalsIgnoreCase(key));
        }

        public boolean isEmpty() {
            return items.isEmpty();
        }

        private Item item(String key) {
            if (key == null) {
                return null;
            }
            for (Map.Entry<String, Item> entry : items.entrySet()) {
                if (entry.getKey().equalsIgnoreCase(key)) {
                    return entry.getValue();
                }
            }
            return null;
        }

        private void put(String key, Item item) {
            if (key == null || key.isBlank()) {
                return;
            }
            String existingKey = null;
            for (String candidate : items.keySet()) {
                if (candidate.equalsIgnoreCase(key)) {
                    existingKey = candidate;
                    break;
                }
            }
            if (existingKey != null) {
                items.put(existingKey, item);
            } else {
                items.put(key, item);
            }
        }

        private List<Map.Entry<String, Item>> entries() {
            return new ArrayList<>(items.entrySet());
        }

        private void putRaw(String key, Item item) {
            items.put(key, item);
        }
    }

    /** 读取尾部 APEv2/APEv1 标签；没有标签返回空集合。 */
    public static Tag read(Path path) throws IOException {
        Tag tag = new Tag();
        if (path == null || !Files.isRegularFile(path)) {
            return tag;
        }
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            Footer footer = readFooter(channel);
            if (footer == null) {
                return tag;
            }
            byte[] body = readFully(channel, footer.itemsStart(), footer.itemsLength());
            parseItems(body, footer.itemCount(), tag);
        }
        return tag;
    }

    /**
     * 写入标签：先保留原标签全部字段，再写入新集合；空标签会移除旧标签。
     * 只截断/追加文件尾部，不复制音频主体。
     */
    public static void write(Path path, Tag tag) throws IOException {
        if (path == null) {
            throw new IOException("音频路径为空");
        }
        try (FileChannel channel = FileChannel.open(path,
                StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            Footer existing = readFooter(channel);
            long audioEnd = existing == null ? channel.size() : existing.start();
            if (tag == null || tag.isEmpty()) {
                channel.truncate(audioEnd);
                channel.force(true);
                return;
            }
            byte[] items = serializeItems(tag);
            byte[] tagBytes = wrapWithHeaderAndFooter(items, tag.items.size());
            channel.truncate(audioEnd);
            channel.position(audioEnd);
            writeFully(channel, ByteBuffer.wrap(tagBytes));
            channel.force(true);
        }
    }

    /** 读取 APEv2 封面（Cover Art (Front) 优先，其次 Cover Art (Back)）。 */
    public static Optional<Cover> readCover(Path path) {
        try {
            Tag tag = read(path);
            Cover cover = coverFrom(tag, "Cover Art (Front)");
            if (cover == null) {
                cover = coverFrom(tag, "Cover Art (Back)");
            }
            return Optional.ofNullable(cover);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** 写入正封面：APEv2 规范为“文件名\0图片字节”。 */
    public static void setCover(Tag tag, byte[] imageData, String mime) {
        if (tag == null || imageData == null || imageData.length == 0) {
            return;
        }
        String extension = switch (mime == null ? "" : mime.toLowerCase(Locale.ROOT)) {
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/bmp" -> ".bmp";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
        byte[] filename = ("cover" + extension).getBytes(StandardCharsets.UTF_8);
        byte[] value = new byte[filename.length + 1 + imageData.length];
        System.arraycopy(filename, 0, value, 0, filename.length);
        value[filename.length] = 0;
        System.arraycopy(imageData, 0, value, filename.length + 1, imageData.length);
        tag.setBinary("Cover Art (Front)", value);
    }

    private static Cover coverFrom(Tag tag, String key) {
        byte[] value = tag.getBinary(key);
        if (value == null || value.length == 0) {
            return null;
        }
        int zero = -1;
        for (int i = 0; i < Math.min(value.length, 512); i++) {
            if (value[i] == 0) {
                zero = i;
                break;
            }
        }
        byte[] image = new byte[value.length - (zero + 1)];
        if (image.length < 16) {
            return null;
        }
        System.arraycopy(value, zero + 1, image, 0, image.length);
        String mime = EmbeddedCoverReader.sniffMime(image);
        if (mime == null) {
            return null;
        }
        return new Cover(image, mime);
    }

    private record Footer(long start, long itemsStart, int itemsLength, int itemCount) {
    }

    private static Footer readFooter(FileChannel channel) throws IOException {
        long fileSize = channel.size();
        if (fileSize < FOOTER_SIZE) {
            return null;
        }
        byte[] footer = readFully(channel, fileSize - FOOTER_SIZE, FOOTER_SIZE);
        if (!matchesMagic(footer, 0)) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.wrap(footer).order(ByteOrder.LITTLE_ENDIAN);
        int version = buf.getInt(8);
        long size = buf.getInt(12) & 0xffffffffL;
        int count = buf.getInt(16);
        int flags = buf.getInt(20);
        if ((version != 1000 && version != VERSION)
                || size < FOOTER_SIZE || size > MAX_TAG_BYTES || count < 0 || count > 100_000) {
            return null;
        }
        long itemsStart = fileSize - size;
        if (itemsStart < 0) {
            return null;
        }
        long start = itemsStart;
        if ((flags & FLAG_HAS_HEADER) != 0 && itemsStart >= FOOTER_SIZE) {
            byte[] header = readFully(channel, itemsStart - FOOTER_SIZE, FOOTER_SIZE);
            if (matchesMagic(header, 0) && (header[23] & 0x20) != 0) {
                start = itemsStart - FOOTER_SIZE;
            }
        }
        return new Footer(start, itemsStart, (int) (size - FOOTER_SIZE), count);
    }

    private static void parseItems(byte[] body, int count, Tag tag) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < count; i++) {
            if (buf.remaining() < 8) {
                throw new IOException("APEv2 标签项头不完整");
            }
            int valueSize = buf.getInt();
            int flags = buf.getInt();
            if (valueSize < 0) {
                throw new IOException("APEv2 标签项长度非法");
            }
            int keyStart = buf.position();
            int keyEnd = keyStart;
            while (keyEnd < buf.limit() && buf.get(keyEnd) != 0) {
                keyEnd++;
            }
            if (keyEnd >= buf.limit() || keyEnd - keyStart > 1024) {
                throw new IOException("APEv2 标签项键名非法");
            }
            String key = new String(body, keyStart, keyEnd - keyStart, StandardCharsets.UTF_8);
            buf.position(keyEnd + 1);
            if (buf.remaining() < valueSize) {
                throw new IOException("APEv2 标签项内容不完整");
            }
            byte[] value = new byte[valueSize];
            buf.get(value);
            tag.putRaw(key, new Item(flags, value));
        }
    }

    private static byte[] serializeItems(Tag tag) {
        ByteArrayOutputStreamOut out = new ByteArrayOutputStreamOut();
        for (Map.Entry<String, Item> entry : tag.entries()) {
            byte[] key = entry.getKey().getBytes(StandardCharsets.UTF_8);
            byte[] value = entry.getValue().value();
            out.writeLeInt(value.length);
            out.writeLeInt(entry.getValue().flags());
            out.write(key);
            out.write(0);
            out.write(value);
        }
        return out.toByteArray();
    }

    private static byte[] wrapWithHeaderAndFooter(byte[] items, int count) {
        int size = items.length + FOOTER_SIZE;
        ByteBuffer buf = ByteBuffer.allocate(FOOTER_SIZE + items.length + FOOTER_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        writeRecord(buf, size, count, FLAG_HAS_HEADER | FLAG_IS_HEADER);
        buf.put(items);
        writeRecord(buf, size, count, FLAG_HAS_HEADER);
        return buf.array();
    }

    private static void writeRecord(ByteBuffer buf, int size, int count, int flags) {
        buf.put(MAGIC);
        buf.putInt(VERSION);
        buf.putInt(size);
        buf.putInt(count);
        buf.putInt(flags);
        buf.putLong(0L);
    }

    private static boolean matchesMagic(byte[] data, int offset) {
        if (data == null || offset < 0 || offset + MAGIC.length > data.length) {
            return false;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[offset + i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] readFully(FileChannel channel, long position, int length) throws IOException {
        if (length <= 0) {
            return new byte[0];
        }
        ByteBuffer buf = ByteBuffer.allocate(length);
        long pos = position;
        while (buf.hasRemaining()) {
            int read = channel.read(buf, pos);
            if (read < 0) {
                break;
            }
            pos += read;
        }
        if (buf.position() != length) {
            throw new IOException("读取 APEv2 标签时文件提前结束");
        }
        return buf.array();
    }

    private static void writeFully(FileChannel channel, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    /** 仅为了避免引入额外依赖的小型字节缓冲。 */
    private static final class ByteArrayOutputStreamOut {
        private final java.io.ByteArrayOutputStream delegate = new java.io.ByteArrayOutputStream();

        void write(byte[] bytes) {
            delegate.writeBytes(bytes);
        }

        void write(int value) {
            delegate.write(value);
        }

        void writeLeInt(int value) {
            delegate.write(value);
            delegate.write(value >>> 8);
            delegate.write(value >>> 16);
            delegate.write(value >>> 24);
        }

        byte[] toByteArray() {
            return delegate.toByteArray();
        }
    }
}
