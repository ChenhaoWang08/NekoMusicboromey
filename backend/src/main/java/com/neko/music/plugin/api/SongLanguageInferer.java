package com.neko.music.plugin.api;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 从歌曲元数据文本推断语种（网易云 API 不提供 language 字段）。
 * 返回 {@link PluginMusicIngest#LANGUAGES} 中的一个值，结果仅为估计。
 */
public final class SongLanguageInferer {

    private static final Pattern INSTRUMENTAL_HINT = Pattern.compile(
            "(?i)(instrumental|\\binst\\b\\.?|off\\s*vocal|伴奏|纯音乐|器乐|钢琴曲|交响曲|symphony|sonata|no\\s*vocal)");
    private static final Pattern CANTONESE_HINT = Pattern.compile(
            "(粤语|广东话|cantonese)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHANGHAINESE_HINT = Pattern.compile(
            "(上海话|上海语|沪语|shanghainese)", Pattern.CASE_INSENSITIVE);

    private static final Pattern HOKKIEN_HINT = Pattern.compile(
            "(闽南语|閩南語|台语版|台語版|hokkien)", Pattern.CASE_INSENSITIVE);
    private static final Pattern LRC_TIME = Pattern.compile("^(?:\\[[0-9:.]+\\]|<[0-9:.]+)++");

    private static final Map<String, Set<String>> LANGUAGE_HINTS = Map.of(
            "法语", Set.of("je", "une", "les", "des", "pas", "pour", "dans", "est", "avec", "mon", "nous", "vous", "suis"),
            "德语", Set.of("ich", "du", "und", "nicht", "der", "das", "ist", "ein", "eine", "mich", "dich", "wir", "mein", "mit"),
            "西班牙语", Set.of("yo", "eres", "una", "las", "los", "ella", "por", "para", "quiero", "con", "del", "pero", "estoy"),
            "葡萄牙语", Set.of("eu", "você", "uma", "não", "meu", "minha", "com", "quero", "ela", "estou", "seu", "pra", "são"),
            "意大利语", Set.of("io", "sei", "sono", "della", "gli", "che", "mio", "mia", "anche", "voglio", "per", "più", "nel"));

    private SongLanguageInferer() {
    }

    public static String infer(String title, String artist, String album, String lrcSample) {
        String combined = joinNonBlank(title, artist, album);
        String lrc = lrcSample == null ? "" : lrcSample;

        if (INSTRUMENTAL_HINT.matcher(combined).find() || lrc.contains("纯音乐,请")
                || lrc.contains("纯音乐，请") || lrc.contains("没有填词的纯音乐")) {
            return "纯音乐";
        }
        if (CANTONESE_HINT.matcher(combined).find()) {
            return "粤语";
        }
        if (SHANGHAINESE_HINT.matcher(combined).find()) {
            return "上海语";
        }

        if (HOKKIEN_HINT.matcher(combined).find()) {
            return "闽南语";
        }

        String body = stripLrcMeta(lrc);
        ScriptStats stats = analyzeScripts(combined + "\n" + body);
        if (stats.totalLetters == 0) {
            return "中文";
        }

        double hangul = ratio(stats.hangul, stats.totalLetters);
        double kana = ratio(stats.kana, stats.totalLetters);
        double cyrillic = ratio(stats.cyrillic, stats.totalLetters);
        double cjk = ratio(stats.cjk, stats.totalLetters);
        double latin = ratio(stats.latin, stats.totalLetters);

        if (hangul >= 0.25) {
            return "韩语";
        }
        if (kana >= 0.12) {
            return "日语";
        }
        if (cyrillic >= 0.25) {
            return "俄语";
        }
        if (cjk >= 0.2) {
            return "中文";
        }
        if (latin >= 0.35) {
            String sample = body.isBlank() ? combined : body;
            String[] words = sample.toLowerCase(Locale.ROOT).split("[^\\p{IsLatin}]+");
            String best = "英文";
            int highest = 2;
            for (var hint : LANGUAGE_HINTS.entrySet()) {
                int score = 0;
                for (String word : words) {
                    if (hint.getValue().contains(word)) score++;
                }
                if (score > highest) {
                    best = hint.getKey();
                    highest = score;
                } else if (score == highest) {
                    best = "英文";
                }
            }
            return best;
        }
        if (cjk > latin) {
            return "中文";
        }
        if (latin > 0.1) {
            return "英文";
        }
        return "中文";
    }

    private static String stripLrcMeta(String lrc) {
        if (lrc == null || lrc.isBlank()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String line : lrc.split("\n")) {
            String t = line.trim();
            if (t.startsWith("[ti:") || t.startsWith("[ar:") || t.startsWith("[al:")
                    || t.startsWith("[by:") || t.startsWith("[offset:")) {
                continue;
            }
            if (!t.startsWith("{")) {
                sb.append(LRC_TIME.matcher(t).replaceFirst("")).append('\n');
            }
        }
        return sb.toString();
    }

    private static ScriptStats analyzeScripts(String text) {
        ScriptStats s = new ScriptStats();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isLetter(cp)) {
                s.totalLetters++;
                if (isHangul(cp)) {
                    s.hangul++;
                } else if (isKana(cp)) {
                    s.kana++;
                } else if (isCyrillic(cp)) {
                    s.cyrillic++;
                } else if (isCjk(cp)) {
                    s.cjk++;
                } else if (isLatin(cp)) {
                    s.latin++;
                }
            }
            i += Character.charCount(cp);
        }
        return s;
    }

    private static double ratio(int part, int total) {
        return total == 0 ? 0 : (double) part / total;
    }

    private static String joinNonBlank(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(p.trim());
            }
        }
        return sb.toString();
    }

    private static boolean isHangul(int cp) {
        return cp >= 0xAC00 && cp <= 0xD7AF || cp >= 0x1100 && cp <= 0x11FF;
    }

    private static boolean isKana(int cp) {
        return cp >= 0x3040 && cp <= 0x30FF || cp >= 0x31F0 && cp <= 0x31FF;
    }

    private static boolean isCyrillic(int cp) {
        return cp >= 0x0400 && cp <= 0x04FF;
    }

    private static boolean isCjk(int cp) {
        Character.UnicodeScript script = Character.UnicodeScript.of(cp);
        return script == Character.UnicodeScript.HAN
                || script == Character.UnicodeScript.BOPOMOFO;
    }

    private static boolean isLatin(int cp) {
        return Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN;
    }

    private static final class ScriptStats {
        int totalLetters;
        int hangul;
        int kana;
        int cyrillic;
        int cjk;
        int latin;
    }
}
