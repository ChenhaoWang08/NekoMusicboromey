package com.neko.music.handlers;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.neko.music.service.ExternalImportService.Track;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** 仅接收用户选中的歌曲清单，不接收原始资料库或 Apple 账户凭据。 */
record AppleLocalImport(Integer targetId, String targetName, List<Track> tracks) {
    private static final int MAX_BYTES = 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    static AppleLocalImport read(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("每批歌曲数据不能超过 1 MiB");
        JsonNode root = JSON.readTree(bytes);
        if (root == null || !root.isObject() || root.size() != 2 ||
                root.has("targetPlaylistId") == root.has("targetPlaylistName")) {
            throw new IllegalArgumentException("请指定一个目标歌单");
        }
        Integer id = null;
        String name = null;
        if (root.has("targetPlaylistId")) {
            JsonNode value = root.get("targetPlaylistId");
            if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= 0)
                throw new IllegalArgumentException("目标歌单 ID 无效");
            id = value.intValue();
        } else {
            name = field(root, "targetPlaylistName", 255);
        }
        JsonNode items = root.path("tracks");
        if (!items.isArray() || items.isEmpty() || items.size() > 500)
            throw new IllegalArgumentException("每批请提交 1 至 500 首歌曲");
        List<Track> tracks = new ArrayList<>(items.size());
        for (JsonNode item : items) {
            if (!item.isObject() || item.size() != 2) throw new IllegalArgumentException("请仅提交歌名和歌手");
            tracks.add(new Track("", field(item, "title", 255), field(item, "artist", 255)));
        }
        return new AppleLocalImport(id, name, List.copyOf(tracks));
    }

    private static String field(JsonNode node, String key, int limit) {
        String value = node.path(key).textValue();
        if (value == null || value.isBlank() || value.strip().length() > limit ||
                value.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("歌名、歌手及歌单名称须为 1 至 " + limit + " 个有效字符");
        }
        return value.strip();
    }
}
