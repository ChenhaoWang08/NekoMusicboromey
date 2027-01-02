package com.neko.music.util;

import com.neko.music.plugin.api.SongLanguageInferer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SongLanguageTest {
    @Test
    void validatesExactOptionsAndDatabaseEnum() {
        List<String> options = List.of("中文", "粤语", "上海语", "闽南语", "英文", "日语", "韩语",
                "法语", "德语", "俄语", "西班牙语", "葡萄牙语", "意大利语", "纯音乐");
        options.forEach(value -> assertTrue(SongLanguage.isValid(value), value));
        assertEquals("ENUM('" + String.join("','", options) + "') NOT NULL CHECK (language <> '')",
                SongLanguage.COLUMN_TYPE);
        assertFalse(SongLanguage.isValid(null));
        for (String value : List.of("", "未知语言", "其他", "其他语种", "中文喵", "zh", "1", "中文 ", "英文,日语")) {
            assertFalse(SongLanguage.isValid(value), value);
        }
    }

    @Test
    void uploadCodesMapToStoredNamesOnly() {
        List<String> codes = List.of("zh", "yue", "wuu", "nan", "en", "ja", "ko",
                "fr", "de", "ru", "es", "pt", "it", "zxx");
        List<String> names = codes.stream().map(SongLanguage::fromUploadCode).toList();
        assertEquals(List.of("中文", "粤语", "上海语", "闽南语", "英文", "日语", "韩语",
                "法语", "德语", "俄语", "西班牙语", "葡萄牙语", "意大利语", "纯音乐"), names);
        for (String name : names) {
            assertTrue(SongLanguage.isValid(name));
            assertNull(SongLanguage.fromUploadCode(name));
        }
        assertNull(SongLanguage.fromUploadCode(null));
        for (String invalid : List.of("", "YUE", "nan ", " zh", "zh-CN", "instrumental", "1", "other")) {
            assertNull(SongLanguage.fromUploadCode(invalid), invalid);
        }
    }

    @Test
    void infersFromDialectLabelsAndShortLyrics() {
        assertEquals("闽南语", SongLanguageInferer.infer("故乡（闽南语版）", "", "", ""));
        assertEquals("纯音乐", SongLanguageInferer.infer("Rain", "", "", "纯音乐，请欣赏"));
        assertEquals("日语", SongLanguageInferer.infer("Rain", "", "", "[00:01.00]きみのこと"));
        assertEquals("英文", SongLanguageInferer.infer("Instinct", "Renée", "", ""));
        assertEquals("法语", SongLanguageInferer.infer("", "", "", "je suis dans une rue"));
        assertEquals("西班牙语", SongLanguageInferer.infer("", "", "", "yo quiero una casa"));
        assertEquals("意大利语", SongLanguageInferer.infer("", "", "", "io sono nel mio mondo"));
        assertEquals("葡萄牙语", SongLanguageInferer.infer("", "", "", "eu não estou com você"));
        assertEquals("德语", SongLanguageInferer.infer("", "", "", "ich bin hier und du bist dort"));
    }
}
