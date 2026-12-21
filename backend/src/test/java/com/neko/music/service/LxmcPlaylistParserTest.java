package com.neko.music.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LxmcPlaylistParserTest {
    private final LxmcPlaylistParser parser = new LxmcPlaylistParser();

    @Test
    void parsesGzippedLxmcPlaylistsAndSources() throws Exception {
        String json = """
                {
                  "type": "playList_v2",
                  "data": [
                    {
                      "id": "default",
                      "name": "试听列表",
                      "list": [
                        {
                          "id": "wy_123",
                          "name": "第一首",
                          "singer": "歌手甲",
                          "source": "wy",
                          "meta": { "songId": 123 }
                        },
                        {
                          "id": "kg_ABC",
                          "name": "第二首",
                          "singer": "歌手乙 / 歌手丙",
                          "source": "kg",
                          "meta": { "hash": "ABC" }
                        }
                      ]
                    },
                    {
                      "id": "favorite",
                      "name": "我的收藏",
                      "list": [
                        {
                          "id": "tx_001",
                          "title": "第三首",
                          "artists": [{ "name": "歌手丁" }, { "name": "歌手戊" }],
                          "source": "tx",
                          "meta": { "songId": "001" }
                        }
                      ]
                    }
                  ]
                }
                """;

        LxmcPlaylistParser.Document document = parser.parse(
                new ByteArrayInputStream(gzip(json)));

        assertEquals(2, document.playlists().size());
        assertEquals(3, document.totalTrackCount());
        assertEquals("试听列表", document.playlists().get(0).name());
        assertEquals(2, document.playlists().get(0).tracks().size());
        assertEquals(1, document.playlists().get(0).sourceCounts().get("wy"));
        assertEquals(1, document.playlists().get(0).sourceCounts().get("kg"));

        LxmcPlaylistParser.Track first = document.playlists().get(0).tracks().get(0);
        assertEquals("wy", first.source());
        assertEquals("123", first.sourceId());
        assertEquals("第一首", first.title());
        assertEquals("歌手甲", first.artist());

        LxmcPlaylistParser.Track third = document.playlists().get(1).tracks().get(0);
        assertEquals("tx", third.source());
        assertEquals("001", third.sourceId());
        assertEquals("歌手丁 / 歌手戊", third.artist());
    }

    @Test
    void parsesPlaylistPartV2ObjectPayload() throws Exception {
        String json = """
                {
                  "type": "playListPart_v2",
                  "data": {
                    "name": "666",
                    "id": "userlist_1797853996482",
                    "locationUpdateTime": null,
                    "list": [
                      {
                        "id": "wy_439121233",
                        "name": "Dancin (Krono Remix)",
                        "singer": "Aaron Smith、Luvli、Krono",
                        "source": "wy",
                        "interval": "03:17",
                        "meta": {
                          "songId": 439121233,
                          "albumName": "Dancin (Krono Remix)"
                        }
                      }
                    ]
                  }
                }
                """;

        LxmcPlaylistParser.Document document = parser.parse(
                new ByteArrayInputStream(gzip(json)));

        assertEquals(1, document.playlists().size());
        assertEquals(1, document.totalTrackCount());
        LxmcPlaylistParser.Playlist playlist = document.playlists().get(0);
        assertEquals("userlist_1797853996482", playlist.id());
        assertEquals("666", playlist.name());
        LxmcPlaylistParser.Track track = playlist.tracks().get(0);
        assertEquals("wy", track.source());
        assertEquals("439121233", track.sourceId());
        assertEquals("Dancin (Krono Remix)", track.title());
        assertEquals("Aaron Smith、Luvli、Krono", track.artist());
    }

    @Test
    void parsesLegacyPlayListArrayWithOldMusicFields() throws Exception {
        String json = """
                {
                  "type": "playList",
                  "data": [
                    {
                      "id": "default",
                      "name": "试听列表",
                      "list": [
                        {
                          "source": "kg",
                          "name": "酷狗曲目",
                          "singer": "歌手甲",
                          "songmid": 123,
                          "hash": "ABC"
                        },
                        {
                          "source": "tx",
                          "name": "QQ 曲目",
                          "singer": "歌手乙",
                          "songmid": "MID",
                          "songId": 456
                        },
                        {
                          "source": "mg",
                          "name": "咪咕曲目",
                          "singer": "歌手丙",
                          "songmid": "MGID",
                          "copyrightId": "CID"
                        }
                      ]
                    }
                  ]
                }
                """;

        LxmcPlaylistParser.Document document = parser.parse(
                new ByteArrayInputStream(gzip(json)));

        assertEquals(1, document.playlists().size());
        assertEquals(3, document.totalTrackCount());
        LxmcPlaylistParser.Playlist playlist = document.playlists().get(0);
        assertEquals("123", playlist.tracks().get(0).sourceId());
        assertEquals("MID", playlist.tracks().get(1).sourceId());
        assertEquals("MGID", playlist.tracks().get(2).sourceId());
        assertEquals(1, playlist.sourceCounts().get("kg"));
        assertEquals(1, playlist.sourceCounts().get("tx"));
        assertEquals(1, playlist.sourceCounts().get("mg"));
    }

    @Test
    void parsesLegacyPlaylistPartAndDefaultListObjectPayloads() throws Exception {
        String playlistPart = """
                {
                  "type": "playListPart",
                  "data": {
                    "id": "favorite",
                    "name": "我的收藏",
                    "list": [
                      {"source": "wy", "name": "老歌", "singer": "歌手", "songmid": 987}
                    ]
                  }
                }
                """;
        String defaultList = """
                {
                  "type": "defautlList",
                  "data": {
                    "name": "试听列表",
                    "list": [
                      {"source": "kw", "name": "旧版试听", "singer": "歌手", "songmid": "KW1"}
                    ]
                  }
                }
                """;

        LxmcPlaylistParser.Document part =
                parser.parse(new ByteArrayInputStream(playlistPart.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, part.playlists().size());
        assertEquals("favorite", part.playlists().get(0).id());
        assertEquals("987", part.playlists().get(0).tracks().get(0).sourceId());

        LxmcPlaylistParser.Document legacy =
                parser.parse(new ByteArrayInputStream(defaultList.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, legacy.playlists().size());
        assertEquals("lxmc-playlist-1", legacy.playlists().get(0).id());
        assertEquals("试听列表", legacy.playlists().get(0).name());
        assertEquals("KW1", legacy.playlists().get(0).tracks().get(0).sourceId());
    }

    @Test
    void parsesAllDataAndAllDataV2Backups() throws Exception {
        String allDataV2 = """
                {
                  "type": "allData_v2",
                  "setting": {"common.lang": "zh_cn"},
                  "playList": [
                    {
                      "id": "default",
                      "name": "试听列表",
                      "list": [
                        {
                          "id": "tx_mid_001",
                          "source": "tx",
                          "name": "新结构曲目",
                          "singer": "歌手甲",
                          "meta": {"songId": "mid_001", "id": 1001}
                        }
                      ]
                    }
                  ]
                }
                """;
        String allData = """
                {
                  "type": "allData",
                  "setting": {},
                  "playList": [
                    {
                      "id": "default",
                      "name": "试听列表",
                      "list": [
                        {"source": "wy", "name": "旧结构曲目", "singer": "歌手乙", "songmid": 2002}
                      ]
                    }
                  ]
                }
                """;
        String legacyAllData = """
                {
                  "type": "allData",
                  "setting": {},
                  "defaultList": {
                    "name": "试听列表",
                    "list": [
                      {"source": "wy", "name": "更旧结构曲目", "singer": "歌手丙", "songmid": 3003}
                    ]
                  }
                }
                """;

        LxmcPlaylistParser.Document v2 =
                parser.parse(new ByteArrayInputStream(gzip(allDataV2)));
        assertEquals(1, v2.playlists().size());
        assertEquals("mid_001", v2.playlists().get(0).tracks().get(0).sourceId());

        LxmcPlaylistParser.Document v1 =
                parser.parse(new ByteArrayInputStream(allData.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, v1.playlists().size());
        assertEquals("试听列表", v1.playlists().get(0).name());
        assertEquals("2002", v1.playlists().get(0).tracks().get(0).sourceId());

        LxmcPlaylistParser.Document legacy =
                parser.parse(new ByteArrayInputStream(legacyAllData.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, legacy.playlists().size());
        assertEquals("3003", legacy.playlists().get(0).tracks().get(0).sourceId());
    }

    @Test
    void acceptsPlainJsonAsWellAsGzip() throws Exception {
        String json = """
                {"type":"playList_v2","data":[{"id":"one","name":"单曲单","list":[]}]}
                """;

        LxmcPlaylistParser.Document document = parser.parse(
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));

        assertEquals(1, document.playlists().size());
        assertEquals(0, document.totalTrackCount());
    }

    @Test
    void acceptsDoubleSerializedJsonFromLegacyExport() throws Exception {
        String nested = """
                {"type":"playListPart_v2","data":{"id":"one","name":"单曲单","list":[]}}
                """;
        String doubleSerialized = new ObjectMapper().writeValueAsString(nested);

        LxmcPlaylistParser.Document document = parser.parse(
                new ByteArrayInputStream(gzip(doubleSerialized)));

        assertEquals(1, document.playlists().size());
        assertEquals("one", document.playlists().get(0).id());
    }

    @Test
    void rejectsMalformedGzipAndMissingPlaylistPayload() {
        assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(new byte[]{0x1f, (byte) 0x8b, 0, 1, 2})));
        assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream("{\"type\":\"playList_v2\"}"
                        .getBytes(StandardCharsets.UTF_8))));
        assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(
                        "{\"type\":\"setting_v2\",\"data\":{\"common.lang\":\"zh_cn\"}}"
                                .getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void rejectsDecompressedPayloadOverLimit() throws Exception {
        byte[] oversized = gzip(" ".repeat(LxmcPlaylistParser.MAX_DECOMPRESSED_BYTES + 1));
        assertThrows(LxmcPlaylistParser.LxmcTooLargeException.class,
                () -> parser.parse(new ByteArrayInputStream(oversized)));
    }

    @Test
    void rejectsHighRatioGzipBombQuickly() throws Exception {
        int uncompressedBytes = 128 * 1024 * 1024;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] spaces = new byte[64 * 1024];
        Arrays.fill(spaces, (byte) ' ');
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            for (int remaining = uncompressedBytes; remaining > 0; remaining -= spaces.length) {
                gzip.write(spaces, 0, Math.min(spaces.length, remaining));
            }
        }
        byte[] bomb = output.toByteArray();
        assertTrue(bomb.length < 512 * 1024, "样本应为高压缩比 gzip 炸弹");

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThrows(LxmcPlaylistParser.LxmcTooLargeException.class,
                        () -> parser.parse(new ByteArrayInputStream(bomb))));
    }

    @Test
    void rejectsConcatenatedGzipMembersOverDecompressedLimit() throws Exception {
        byte[] first = gzipSpaces(10 * 1024 * 1024);
        byte[] second = gzipSpaces(10 * 1024 * 1024);
        ByteArrayOutputStream combined = new ByteArrayOutputStream(first.length + second.length);
        combined.write(first);
        combined.write(second);

        assertThrows(LxmcPlaylistParser.LxmcTooLargeException.class,
                () -> parser.parse(new ByteArrayInputStream(combined.toByteArray())));
    }

    @Test
    void acceptsConcatenatedGzipMembersWithinLimit() throws Exception {
        byte[] json = "{\"type\":\"playList_v2\",\"data\":[{\"id\":\"x\",\"name\":\"x\",\"list\":[]}]}"
                .getBytes(StandardCharsets.UTF_8);
        int middle = json.length / 2;
        ByteArrayOutputStream combined = new ByteArrayOutputStream();
        combined.write(gzipBytes(Arrays.copyOfRange(json, 0, middle)));
        combined.write(gzipBytes(Arrays.copyOfRange(json, middle, json.length)));

        LxmcPlaylistParser.Document document =
                parser.parse(new ByteArrayInputStream(combined.toByteArray()));
        assertEquals(1, document.playlists().size());
        assertEquals("x", document.playlists().get(0).id());
    }

    @Test
    void rejectsManyEmptyGzipMembersWithoutStackOverflow() throws Exception {
        byte[] emptyMember = gzipBytes(new byte[0]);
        ByteArrayOutputStream output = new ByteArrayOutputStream(emptyMember.length * 10_000);
        for (int i = 0; i < 10_000; i++) {
            output.write(emptyMember);
        }
        byte[] members = output.toByteArray();

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                        () -> parser.parse(new ByteArrayInputStream(members))));
    }

    @Test
    void rejectsValidJsonPrefixFollowedByTrailingDecompressionBomb() throws Exception {
        byte[] json = "{\"type\":\"playList_v2\",\"data\":[]}".getBytes(StandardCharsets.UTF_8);
        byte[] trailingSpaces = new byte[LxmcPlaylistParser.MAX_DECOMPRESSED_BYTES];
        Arrays.fill(trailingSpaces, (byte) ' ');
        ByteArrayOutputStream raw = new ByteArrayOutputStream(json.length + trailingSpaces.length);
        raw.write(json);
        raw.write(trailingSpaces);
        byte[] bomb = gzipBytes(raw.toByteArray());

        assertThrows(LxmcPlaylistParser.LxmcTooLargeException.class,
                () -> parser.parse(new ByteArrayInputStream(bomb)));
    }

    @Test
    void rejectsTruncatedAndCorruptedGzip() throws Exception {
        byte[] valid = gzip("{\"type\":\"playList_v2\",\"data\":[]}");
        byte[] truncated = Arrays.copyOf(valid, valid.length - 4);
        byte[] corrupted = valid.clone();
        corrupted[corrupted.length - 1] ^= 0x7f;

        assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(truncated)));
        assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(corrupted)));
    }

    @Test
    void rejectsNestedGzipPayload() throws Exception {
        byte[] inner = gzip("{\"type\":\"playList_v2\",\"data\":[]}");

        assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(gzipBytes(inner))));
    }

    @Test
    void rejectsCompressedInputOverLimit() {
        byte[] tooLarge = new byte[LxmcPlaylistParser.MAX_COMPRESSED_BYTES + 1];
        Arrays.fill(tooLarge, (byte) ' ');

        assertThrows(LxmcPlaylistParser.LxmcTooLargeException.class,
                () -> parser.parse(new ByteArrayInputStream(tooLarge)));
    }

    @Test
    void rejectsDeeplyNestedJsonWithoutStackOverflow() {
        String json = "{\"type\":\"playList_v2\",\"data\":[{\"id\":\"x\",\"list\":"
                + "[".repeat(2_000)
                + "]".repeat(2_000)
                + "}]}";

        LxmcPlaylistParser.LxmcFormatException error = assertThrows(
                LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
        assertEquals("JSON 解析失败", error.getMessage());
    }

    @Test
    void rejectsOversizedJsonNumberLiteral() {
        String json = "{\"type\":\"playList_v2\",\"data\":[{\"id\":\"x\",\"list\":["
                + "{\"source\":\"wy\",\"meta\":{\"songId\":" + "9".repeat(2_000) + "}}"
                + "]}]}";

        LxmcPlaylistParser.LxmcFormatException error = assertThrows(
                LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
        assertEquals("JSON 解析失败", error.getMessage());
    }

    @Test
    void rejectsJsonWithExcessiveTokenCount() {
        String json = "{\"type\":\"playList_v2\",\"data\":[{\"id\":\"x\",\"list\":[]}],\"junk\":["
                + "0,".repeat(4_100_001)
                + "0]}";

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThrows(LxmcPlaylistParser.LxmcFormatException.class,
                        () -> parser.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)))));
    }

    @Test
    void rejectsTooManyPlaylists() {
        String json = "{\"type\":\"playList_v2\",\"data\":["
                + "{\"id\":\"p\",\"list\":[]},".repeat(101)
                + "{\"id\":\"last\",\"list\":[]}]}";

        LxmcPlaylistParser.LxmcFormatException error = assertThrows(
                LxmcPlaylistParser.LxmcFormatException.class,
                () -> parser.parse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))));
        assertEquals("歌单数量超过限制", error.getMessage());
    }

    @Test
    void rejectsLargeTrackArrayBeforeMaterializingTree() throws Exception {
        String json = "{\"type\":\"playList_v2\",\"data\":[{\"id\":\"x\",\"name\":\"x\",\"list\":["
                + "{},".repeat(1_000_000)
                + "{}]}]}";
        byte[] compressed = gzip(json);
        assertTrue(compressed.length < 32 * 1024, "样本应为高压缩比曲目数组");

        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThrows(LxmcPlaylistParser.LxmcTooLargeException.class,
                        () -> parser.parse(new ByteArrayInputStream(compressed))));
    }

    @Test
    void acceptsMaximumPlaylistAndTrackCounts() throws Exception {
        StringBuilder json = new StringBuilder("{\"type\":\"playList_v2\",\"data\":[");
        for (int playlist = 0; playlist < 100; playlist++) {
            if (playlist > 0) {
                json.append(',');
            }
            json.append("{\"id\":\"p").append(playlist).append("\",\"list\":[");
            for (int track = 0; track < 200; track++) {
                if (track > 0) {
                    json.append(',');
                }
                json.append("{}");
            }
            json.append("]}");
        }
        json.append("]}");

        LxmcPlaylistParser.Document document = parser.parse(
                new ByteArrayInputStream(gzip(json.toString())));

        assertEquals(100, document.playlists().size());
        assertEquals(20_000, document.totalTrackCount());
    }

    private static byte[] gzip(String value) throws Exception {
        return gzipBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] gzipSpaces(int bytes) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] spaces = new byte[64 * 1024];
        Arrays.fill(spaces, (byte) ' ');
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            for (int remaining = bytes; remaining > 0; remaining -= spaces.length) {
                gzip.write(spaces, 0, Math.min(spaces.length, remaining));
            }
        }
        return output.toByteArray();
    }

    private static byte[] gzipBytes(byte[] value) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(output)) {
            gzip.write(value);
        }
        return output.toByteArray();
    }
}
