package com.neko.music.util;

import com.neko.music.plugin.api.PluginMusicIngest;
import java.util.stream.Collectors;

/** 曲库和上传审核共用的歌曲语种，顺序与数据库枚举一致。 */
public final class SongLanguage {
    // 非严格模式下，数据库可能把非法枚举转为空串，用检查约束禁止该值。
    public static final String COLUMN_TYPE = PluginMusicIngest.LANGUAGES.stream()
            .map(value -> "'" + value + "'")
            .collect(Collectors.joining(",", "ENUM(", ") NOT NULL CHECK (language <> '')"));

    private SongLanguage() {}

    /** HTTP 上传只接受精确的小写代码，返回曲库语种名，非法值返回 null。 */
    public static String fromUploadCode(String code) {
        return switch (code) {
            case "zh" -> "中文";
            case "yue" -> "粤语";
            case "wuu" -> "上海语";
            case "nan" -> "闽南语";
            case "en" -> "英文";
            case "ja" -> "日语";
            case "ko" -> "韩语";
            case "fr" -> "法语";
            case "de" -> "德语";
            case "ru" -> "俄语";
            case "es" -> "西班牙语";
            case "pt" -> "葡萄牙语";
            case "it" -> "意大利语";
            case "zxx" -> "纯音乐";
            case null, default -> null;
        };
    }

    public static boolean isValid(String value) {
        return value != null && PluginMusicIngest.LANGUAGES.contains(value);
    }
}
