package com.neko.music.service;

import com.neko.music.Main;
import com.neko.music.config.ConfigManager;
import com.neko.music.util.ChineseConverter;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 后台「系统设置 → 内容过滤 → 内容黑名单」的入库拦截。
 *
 * <p>命中规则：歌名、歌手或专辑任一字段包含黑名单关键词（忽略大小写、全半角与简繁差异）。
 * 用于所有会把曲目写进曲库的入口：外站自动补全、外部歌单导入、用户上传审核与管理员上传。</p>
 */
public final class MusicContentBlacklist {

    /** 关键词归一化结果缓存：配置不变时避免每首曲目都重复做 NFKC / 简繁转换。 */
    private record CachedKeywords(List<String> source, List<String> normalized) {
    }

    private static volatile CachedKeywords cache = new CachedKeywords(List.of(), List.of());

    private MusicContentBlacklist() {
    }

    /** 使用当前运行配置判定；未初始化配置（如独立单测）时视为不拦截。 */
    public static Optional<String> matchCurrent(String title, String artist, String album) {
        return match(Main.getConfigManager(), title, artist, album);
    }

    /** 使用指定配置判定，便于测试与调用方复用已注入的 ConfigManager。 */
    public static Optional<String> match(ConfigManager config, String title, String artist, String album) {
        return match(config == null ? List.of() : config.getContentBlacklistKeywords(),
                title, artist, album);
    }

    /**
     * 纯函数判定：命中时返回命中的关键词（原始配置值），否则返回空。
     * 空关键词与纯空白行在配置读取阶段已被剔除，这里再兜底一次。
     */
    public static Optional<String> match(List<String> keywords, String title, String artist, String album) {
        if (keywords == null || keywords.isEmpty()) {
            return Optional.empty();
        }
        List<String> normalizedKeywords = normalizedKeywords(keywords);
        if (normalizedKeywords.isEmpty()) {
            return Optional.empty();
        }
        String normalizedTitle = normalize(title);
        String normalizedArtist = normalize(artist);
        String normalizedAlbum = normalize(album);
        for (String keyword : normalizedKeywords) {
            if (normalizedTitle.contains(keyword)
                    || normalizedArtist.contains(keyword)
                    || normalizedAlbum.contains(keyword)) {
                return Optional.of(keyword);
            }
        }
        return Optional.empty();
    }

    private static List<String> normalizedKeywords(List<String> keywords) {
        List<String> source = new ArrayList<>(keywords);
        CachedKeywords current = cache;
        if (current.source().equals(source)) {
            return current.normalized();
        }
        List<String> normalized = new ArrayList<>(source.size());
        for (String raw : source) {
            String keyword = normalize(raw);
            if (!keyword.isEmpty()) {
                normalized.add(keyword);
            }
        }
        List<String> immutable = List.copyOf(normalized);
        cache = new CachedKeywords(source, immutable);
        return immutable;
    }

    /** 与站内搜索、非音乐过滤保持一致的归一化：NFKC + 简体 + 小写 + 空白折叠。 */
    static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC);
        normalized = ChineseConverter.toSimplified(normalized);
        return normalized.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
