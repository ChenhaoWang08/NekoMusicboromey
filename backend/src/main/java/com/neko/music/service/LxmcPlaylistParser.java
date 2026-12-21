package com.neko.music.service;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 落雪音乐（LX Music）导出的 {@code .lxmc} 歌单文件解析器。
 *
 * <p>兼容落雪音乐各代标准导出结构：
 * <ul>
 *   <li>{@code playList_v2} / {@code playList}：{@code data} 为歌单数组；</li>
 *   <li>{@code playListPart_v2} / {@code playListPart} / {@code defautlList}：{@code data} 为单个歌单；</li>
 *   <li>{@code allData_v2} / {@code allData}：歌单位于 {@code playList} 或旧版 {@code defaultList}。</li>
 * </ul>
 * 曲目同时兼容新结构（{@code meta.songId}、{@code meta.hash} 等）与旧结构
 * （{@code songmid}、{@code hash}、{@code songId} 等）。这里只提取站内导入需要的歌名、歌手、
 * 原始音源与来源 ID，不接受文件中的封面、歌词等大字段作为业务输入。</p>
 *
 * <p>解析采用流式读取，不构建完整 JSON 树；压缩前后大小、gzip 成员数量、歌单数、曲目数、
 * JSON 嵌套深度与 token 数量均有上限，避免 gzip 炸弹和超大 JSON 造成内存或 CPU 耗尽。</p>
 */
public final class LxmcPlaylistParser {
    public static final int MAX_COMPRESSED_BYTES = 4 * 1024 * 1024;
    public static final int MAX_DECOMPRESSED_BYTES = 16 * 1024 * 1024;

    private static final int MAX_PLAYLISTS = 100;
    private static final int MAX_TRACKS = 20_000;
    private static final int MAX_JSON_NESTING_DEPTH = 64;
    private static final int MAX_JSON_NAME_LENGTH = 512;
    private static final long MAX_JSON_TOKEN_COUNT = 4_000_000L;

    private final JsonFactory jsonFactory;

    public LxmcPlaylistParser() {
        this(new ObjectMapper());
    }

    LxmcPlaylistParser(ObjectMapper objectMapper) {
        StreamReadConstraints constraints = StreamReadConstraints.builder()
                .maxNestingDepth(MAX_JSON_NESTING_DEPTH)
                .maxNameLength(MAX_JSON_NAME_LENGTH)
                .maxStringLength(MAX_DECOMPRESSED_BYTES)
                .maxTokenCount(MAX_JSON_TOKEN_COUNT)
                .build();
        this.jsonFactory = objectMapper.getFactory().rebuild()
                .streamReadConstraints(constraints)
                .build();
    }

    public record Track(String source, String sourceId, String title, String artist) {
    }

    public record Playlist(String id, String name, List<Track> tracks, Map<String, Integer> sourceCounts) {
        public Playlist {
            tracks = List.copyOf(tracks);
            sourceCounts = Collections.unmodifiableMap(new LinkedHashMap<>(sourceCounts));
        }
    }

    public record Document(List<Playlist> playlists, int totalTrackCount) {
        public Document {
            playlists = List.copyOf(playlists);
        }
    }

    public static class LxmcFormatException extends Exception {
        public LxmcFormatException(String message) {
            super(message);
        }

        public LxmcFormatException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static final class LxmcTooLargeException extends LxmcFormatException {
        public LxmcTooLargeException(String message) {
            super(message);
        }
    }

    public Document parse(InputStream uploaded) throws IOException, LxmcFormatException {
        if (uploaded == null) {
            throw new LxmcFormatException("缺少上传文件");
        }

        InputStream bounded = new LimitedInputStream(uploaded, MAX_COMPRESSED_BYTES, true);
        PushbackInputStream probe = new PushbackInputStream(bounded, 2);
        int first;
        int second;
        try {
            first = probe.read();
            second = probe.read();
            if (second != -1) {
                probe.unread(second);
            }
            if (first != -1) {
                probe.unread(first);
            }
        } catch (IOException e) {
            closeQuietly(probe);
            throw e;
        }

        boolean gzip = first == 0x1f && second == 0x8b;
        InputStream content;
        try {
            content = gzip ? new BoundedGzipInputStream(probe) : probe;
        } catch (IOException e) {
            closeQuietly(probe);
            throw translateInputException(e, gzip);
        }

        try (InputStream decompressed = new LimitedInputStream(content, MAX_DECOMPRESSED_BYTES, false)) {
            return parseJsonStream(decompressed);
        } catch (IOException e) {
            throw translateInputException(e, gzip);
        }
    }

    private static void closeQuietly(InputStream input) {
        try {
            input.close();
        } catch (IOException ignored) {
            // 关闭失败不覆盖原始解析错误
        }
    }

    private Document parseJsonStream(InputStream content) throws IOException, LxmcFormatException {
        try (JsonParser parser = jsonFactory.createParser(content)) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.VALUE_STRING) {
                // 兼容 LX Music v1.14.0 导出时 JSON 被序列化两次的 .lxmc 文件。
                String nested = parser.getText();
                drain(content);
                if (nested == null || nested.isBlank()) {
                    throw new LxmcFormatException("文件根节点不是 JSON 对象");
                }
                return parseNestedJson(nested, 1);
            }
            if (token == null || token != JsonToken.START_OBJECT) {
                throw new LxmcFormatException("文件根节点不是 JSON 对象");
            }
            Document document = parseRootObject(parser);
            drain(content);
            return document;
        } catch (JsonProcessingException e) {
            throw translateJsonException(e);
        }
    }

    private static void drain(InputStream input) throws IOException {
        byte[] buffer = new byte[8 * 1024];
        while (input.read(buffer) != -1) {
            // 读取到流末尾，确保 gzip 尾部校验与解压大小上限都会生效。
        }
    }

    private Document parseNestedJson(String json, int depth) throws IOException, LxmcFormatException {
        if (depth > 2) {
            throw new LxmcFormatException("文件根节点不是 JSON 对象");
        }
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_DECOMPRESSED_BYTES) {
            throw new LxmcTooLargeException("解压后的文件超过限制");
        }
        try (JsonParser parser = jsonFactory.createParser(bytes)) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.VALUE_STRING) {
                String nested = parser.getText();
                if (nested == null || nested.isBlank()) {
                    throw new LxmcFormatException("文件根节点不是 JSON 对象");
                }
                return parseNestedJson(nested, depth + 1);
            }
            if (token == null || token != JsonToken.START_OBJECT) {
                throw new LxmcFormatException("文件根节点不是 JSON 对象");
            }
            return parseRootObject(parser);
        } catch (JsonProcessingException e) {
            throw new LxmcFormatException("JSON 解析失败", e);
        }
    }

    private Document parseRootObject(JsonParser parser) throws IOException, LxmcFormatException {
        ParseState state = new ParseState();
        String type = "";
        boolean hasData = false;
        List<Playlist> dataPlaylists = null;
        boolean hasPlayList = false;
        List<Playlist> playListPlaylists = null;
        boolean hasDefaultList = false;
        List<Playlist> defaultListPlaylists = null;

        while (true) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.END_OBJECT) {
                break;
            }
            String field = parser.currentName();
            token = parser.nextToken();
            switch (field) {
                case "type" -> type = readScalarText(parser, token);
                case "data" -> {
                    if (token == JsonToken.VALUE_NULL) {
                        hasData = false;
                        dataPlaylists = null;
                    } else if (token == JsonToken.START_ARRAY || token == JsonToken.START_OBJECT) {
                        hasData = true;
                        dataPlaylists = parsePlaylistPayload(parser, token, state);
                    } else {
                        hasData = true;
                        dataPlaylists = null;
                        parser.skipChildren();
                    }
                }
                case "playList" -> {
                    if (token == JsonToken.VALUE_NULL) {
                        hasPlayList = false;
                        playListPlaylists = null;
                    } else if (token == JsonToken.START_ARRAY || token == JsonToken.START_OBJECT) {
                        hasPlayList = true;
                        playListPlaylists = parsePlaylistPayload(parser, token, state);
                    } else {
                        hasPlayList = true;
                        playListPlaylists = null;
                        parser.skipChildren();
                    }
                }
                case "defaultList" -> {
                    if (token == JsonToken.VALUE_NULL) {
                        hasDefaultList = false;
                        defaultListPlaylists = null;
                    } else if (token == JsonToken.START_ARRAY || token == JsonToken.START_OBJECT) {
                        hasDefaultList = true;
                        defaultListPlaylists = parsePlaylistPayload(parser, token, state);
                    } else {
                        hasDefaultList = true;
                        defaultListPlaylists = null;
                        parser.skipChildren();
                    }
                }
                default -> parser.skipChildren();
            }
        }

        if ("setting".equals(type) || "setting_v2".equals(type)) {
            throw new LxmcFormatException("文件不包含歌单数据");
        }

        List<Playlist> playlists;
        if (hasData) {
            playlists = dataPlaylists;
        } else if (hasPlayList) {
            playlists = playListPlaylists;
        } else if (hasDefaultList) {
            playlists = defaultListPlaylists;
        } else {
            throw new LxmcFormatException("文件缺少歌单数据");
        }
        if (playlists == null) {
            throw new LxmcFormatException("文件缺少歌单数据");
        }

        int totalTracks = 0;
        for (Playlist playlist : playlists) {
            totalTracks += playlist.tracks().size();
        }
        return new Document(playlists, totalTracks);
    }

    private List<Playlist> parsePlaylistPayload(JsonParser parser, JsonToken token, ParseState state)
            throws IOException, LxmcFormatException {
        if (token == JsonToken.START_OBJECT) {
            state.nextPlaylist();
            return List.of(parsePlaylist(parser, state));
        }
        if (token != JsonToken.START_ARRAY) {
            throw new LxmcFormatException("文件缺少歌单数据");
        }

        List<Playlist> playlists = new ArrayList<>();
        while (true) {
            JsonToken element = parser.nextToken();
            if (element == JsonToken.END_ARRAY) {
                break;
            }
            state.nextPlaylist();
            if (element == JsonToken.START_OBJECT) {
                playlists.add(parsePlaylist(parser, state));
            } else {
                parser.skipChildren();
            }
        }
        return playlists;
    }

    private Playlist parsePlaylist(JsonParser parser, ParseState state) throws IOException, LxmcFormatException {
        PlaylistBuilder builder = new PlaylistBuilder();
        while (true) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.END_OBJECT) {
                break;
            }
            String field = parser.currentName();
            token = parser.nextToken();
            if ("id".equals(field)) {
                builder.id = readScalarText(parser, token);
            } else if ("name".equals(field)) {
                builder.name = readScalarText(parser, token);
            } else if (isEntriesField(field)
                    && token == JsonToken.START_ARRAY
                    && !builder.entriesParsed) {
                builder.entriesParsed = true;
                parseTrackArray(parser, builder, state);
            } else {
                parser.skipChildren();
            }
        }

        String id = builder.id.isEmpty() ? "lxmc-playlist-" + state.playlistIndex : builder.id;
        return new Playlist(id, builder.name, builder.tracks, builder.sourceCounts);
    }

    private static boolean isEntriesField(String field) {
        return "list".equals(field)
                || "songs".equals(field)
                || "tracks".equals(field)
                || "musicList".equals(field);
    }

    private void parseTrackArray(JsonParser parser, PlaylistBuilder playlist, ParseState state)
            throws IOException, LxmcFormatException {
        while (true) {
            JsonToken element = parser.nextToken();
            if (element == JsonToken.END_ARRAY) {
                break;
            }
            state.nextTrackElement();
            if (element == JsonToken.START_OBJECT) {
                Track track = parseTrack(parser);
                playlist.tracks.add(track);
                playlist.sourceCounts.merge(track.source(), 1, Integer::sum);
            } else {
                parser.skipChildren();
            }
        }
    }

    private static Track parseTrack(JsonParser parser) throws IOException {
        TrackFields fields = new TrackFields();
        while (true) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.END_OBJECT) {
                break;
            }
            String field = parser.currentName();
            token = parser.nextToken();
            switch (field) {
                case "source" -> fields.source = readScalarText(parser, token);
                case "id" -> fields.id = readScalarText(parser, token);
                case "songmid" -> fields.songmid = readScalarText(parser, token);
                case "hash" -> fields.hash = readScalarText(parser, token);
                case "songId" -> fields.songId = readScalarText(parser, token);
                case "copyrightId" -> fields.copyrightId = readScalarText(parser, token);
                case "filePath" -> fields.filePath = readScalarText(parser, token);
                case "name" -> fields.name = readScalarText(parser, token);
                case "title" -> fields.title = readScalarText(parser, token);
                case "songName" -> fields.songName = readScalarText(parser, token);
                case "singer" -> fields.singer = readScalarText(parser, token);
                case "artist" -> fields.artist = readScalarText(parser, token);
                case "singerName" -> fields.singerName = readScalarText(parser, token);
                case "artists" -> {
                    if (token == JsonToken.START_ARRAY) {
                        fields.artists = parseArtists(parser);
                    } else {
                        parser.skipChildren();
                    }
                }
                case "meta" -> {
                    if (token == JsonToken.START_OBJECT) {
                        parseTrackMeta(parser, fields);
                    } else {
                        parser.skipChildren();
                    }
                }
                default -> parser.skipChildren();
            }
        }

        String rawId = firstNonEmpty(fields.id, fields.songmid);
        String source = normalizeSource(fields.source, rawId);
        String sourceId = firstNonEmpty(
                fields.metaSongId,
                fields.songmid,
                fields.metaHash,
                fields.metaId,
                fields.metaCopyrightId,
                fields.hash,
                fields.songId,
                fields.copyrightId,
                fields.id,
                fields.metaFilePath,
                fields.filePath);
        String title = firstNonEmpty(fields.name, fields.title, fields.songName);
        String artist = firstNonEmpty(fields.singer, fields.artist, fields.singerName);
        if (artist.isEmpty()) {
            artist = fields.artists;
        }
        return new Track(source, sourceId, title, artist);
    }

    private static void parseTrackMeta(JsonParser parser, TrackFields fields) throws IOException {
        while (true) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.END_OBJECT) {
                break;
            }
            String field = parser.currentName();
            token = parser.nextToken();
            switch (field) {
                case "songId" -> fields.metaSongId = readScalarText(parser, token);
                case "hash" -> fields.metaHash = readScalarText(parser, token);
                case "id" -> fields.metaId = readScalarText(parser, token);
                case "copyrightId" -> fields.metaCopyrightId = readScalarText(parser, token);
                case "filePath" -> fields.metaFilePath = readScalarText(parser, token);
                default -> parser.skipChildren();
            }
        }
    }

    private static String parseArtists(JsonParser parser) throws IOException {
        List<String> names = new ArrayList<>();
        while (true) {
            JsonToken token = parser.nextToken();
            if (token == JsonToken.END_ARRAY) {
                break;
            }
            if (token == JsonToken.START_OBJECT) {
                String name = "";
                String title = "";
                while (true) {
                    JsonToken inner = parser.nextToken();
                    if (inner == JsonToken.END_OBJECT) {
                        break;
                    }
                    String field = parser.currentName();
                    inner = parser.nextToken();
                    if ("name".equals(field)) {
                        name = readScalarText(parser, inner);
                    } else if ("title".equals(field)) {
                        title = readScalarText(parser, inner);
                    } else {
                        parser.skipChildren();
                    }
                }
                String artistName = firstNonEmpty(name, title);
                if (!artistName.isEmpty()) {
                    names.add(artistName);
                }
            } else {
                String artistName = readScalarText(parser, token);
                if (!artistName.isEmpty()) {
                    names.add(artistName);
                }
            }
        }
        return String.join(" / ", names);
    }

    private static String readScalarText(JsonParser parser, JsonToken token) throws IOException {
        if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
            parser.skipChildren();
            return "";
        }
        if (token == JsonToken.VALUE_NULL || token == JsonToken.VALUE_EMBEDDED_OBJECT) {
            return "";
        }
        String value = parser.getValueAsString();
        return value == null ? "" : value.trim();
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static LxmcFormatException translateInputException(IOException e, boolean gzip)
            throws IOException {
        LimitedInputException limit = findLimitedInputException(e);
        if (limit != null) {
            return limit.tooLargeException();
        }
        if (gzip) {
            return new LxmcFormatException("gzip 压缩包损坏或不是有效的 .lxmc 文件", e);
        }
        throw e;
    }

    private static LxmcFormatException translateJsonException(JsonProcessingException e) {
        LimitedInputException limit = findLimitedInputException(e);
        if (limit != null) {
            return limit.tooLargeException();
        }
        return new LxmcFormatException("JSON 解析失败", e);
    }

    private static LimitedInputException findLimitedInputException(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof LimitedInputException limit) {
                return limit;
            }
            current = current.getCause();
        }
        return null;
    }

    private static String normalizeSource(String rawSource, String rawId) {
        String source = rawSource == null ? "" : rawSource.trim().toLowerCase(Locale.ROOT);
        if (!source.matches("[a-z0-9_-]{1,32}")) {
            int separator = rawId == null ? -1 : rawId.indexOf('_');
            source = separator > 0 ? rawId.substring(0, separator).toLowerCase(Locale.ROOT) : "";
        }
        if (!source.matches("[a-z0-9_-]{1,32}")) {
            return "unknown";
        }
        return source;
    }

    private static final class ParseState {
        private int playlistIndex;
        private long trackCount;

        private void nextPlaylist() throws LxmcFormatException {
            playlistIndex++;
            if (playlistIndex > MAX_PLAYLISTS) {
                throw new LxmcFormatException("歌单数量超过限制");
            }
        }

        private void nextTrackElement() throws LxmcTooLargeException {
            trackCount++;
            if (trackCount > MAX_TRACKS) {
                throw new LxmcTooLargeException("曲目数量超过限制");
            }
        }
    }

    private static final class PlaylistBuilder {
        private String id = "";
        private String name = "";
        private boolean entriesParsed;
        private final List<Track> tracks = new ArrayList<>();
        private final Map<String, Integer> sourceCounts = new TreeMap<>();
    }

    private static final class TrackFields {
        private String source = "";
        private String metaSongId = "";
        private String songmid = "";
        private String metaHash = "";
        private String metaId = "";
        private String metaCopyrightId = "";
        private String hash = "";
        private String songId = "";
        private String copyrightId = "";
        private String id = "";
        private String metaFilePath = "";
        private String filePath = "";
        private String name = "";
        private String title = "";
        private String songName = "";
        private String singer = "";
        private String artist = "";
        private String singerName = "";
        private String artists = "";
    }

    private static final class LimitedInputStream extends FilterInputStream {
        private long remaining;
        private final boolean compressed;

        private LimitedInputStream(InputStream in, long maxBytes, boolean compressed) {
            super(in);
            this.remaining = maxBytes;
            this.compressed = compressed;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) {
                consume(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            int maxRead = (int) Math.min(length, remaining + 1);
            int read = super.read(buffer, offset, maxRead);
            if (read > 0) {
                consume(read);
            }
            return read;
        }

        private void consume(long count) throws LimitedInputException {
            if (count > remaining) {
                remaining = 0;
                throw new LimitedInputException(compressed);
            }
            remaining -= count;
        }
    }

    private static final class LimitedInputException extends IOException {
        private final boolean compressed;

        private LimitedInputException(boolean compressed) {
            this.compressed = compressed;
        }

        private LxmcTooLargeException tooLargeException() {
            return new LxmcTooLargeException(compressed ? "压缩文件超过限制" : "解压后的文件超过限制");
        }
    }
}
