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

    public static boolean isValid(String value) {
        return value != null && PluginMusicIngest.LANGUAGES.contains(value);
    }
}
