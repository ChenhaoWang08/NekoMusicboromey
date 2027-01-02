package com.neko.music.plugin.api;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * 宿主提供的曲库入库能力。
 *
 * <p>插件只负责取得音频、封面与歌词文件；校验、去重、文件落盘、数据库写入与检索索引刷新由宿主完成。</p>
 */
public interface PluginMusicIngest {

    /** 入库时允许的歌曲语种。 */
    List<String> LANGUAGES = List.of(
            "中文", "粤语", "上海语", "闽南语", "英文", "日语", "韩语", "法语", "德语", "俄语", "西班牙语", "葡萄牙语", "意大利语", "纯音乐");

    /** 入库请求。路径必须指向插件可读的普通文件，language 必须取自 {@link #LANGUAGES}。 */
    record Request(
            Path audioFile,
            Path coverFile,
            String title,
            String artist,
            String album,
            String language,
            String tags,
            int durationSeconds,
            Integer uploadUserId,
            boolean exactTitleOnly,
            String lyricsContent,
            String lyricsFormat) {
    }

    /** 入库结果。 */
    record Result(
            int musicId,
            String title,
            String artist,
            String album,
            int durationSeconds,
            String createdAt,
            boolean alreadyExisted) {
    }

    /**
     * 入库一首曲目。
     *
     * @return 新入库或站内已存在曲目；语种无效、被内容规则拒绝或无法入库时返回空
     */
    Optional<Result> ingest(Request request) throws Exception;

    /** 当前运行目录是否满足音乐写入的最低剩余空间要求。 */
    boolean hasCapacity();
}
