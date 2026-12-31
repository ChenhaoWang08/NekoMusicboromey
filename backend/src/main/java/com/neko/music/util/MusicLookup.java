package com.neko.music.util;

import com.neko.music.Main;
import com.neko.music.service.ListenTogetherService.Track;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 音乐行查询辅助。
 *
 * <p>原先 {@code MusicCoverHandler} 与 {@code MusicFileHandler} 各复制了一份
 * {@code musicRowExists(int)}，收敛到这里。
 */
public final class MusicLookup {

    private static final Logger logger = LoggerFactory.getLogger(MusicLookup.class);

    private MusicLookup() {
    }

    /** 判断 music 表中是否存在指定 id 的记录。 */
    public static boolean musicRowExists(int musicId) {
        try (Connection conn = Main.getDatabaseManager().getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT 1 FROM music WHERE id = ? LIMIT 1")) {
            stmt.setInt(1, musicId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            logger.error("校验音乐记录时出错，音乐ID: {}", musicId, e);
            return false;
        }
    }

    /** 查询曲目最高音质（standard/hq/sq/hires/dolby）；不存在或未探测过返回 null。 */
    public static String findMaxQuality(int musicId) {
        try (Connection conn = Main.getDatabaseManager().getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT max_quality FROM music WHERE id = ?")) {
            stmt.setInt(1, musicId);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getString("max_quality") : null;
            }
        } catch (Exception e) {
            logger.error("查询音乐音质时出错，音乐ID: {}", musicId, e);
            return null;
        }
    }

    /** 一起听批量查询复用同一连接，结果由调用方按请求顺序组装。 */
    public static Map<Integer, Track> findListenTracks(List<Integer> ids) {
        Map<Integer, Track> tracks = new HashMap<>();
        int batchSize = 1000;
        try (Connection conn = Main.getDatabaseManager().getConnection()) {
            for (int offset = 0; offset < ids.size(); offset += batchSize) {
                List<Integer> batch = ids.subList(offset, Math.min(offset + batchSize, ids.size()));
                String params = String.join(",", Collections.nCopies(batch.size(), "?"));
                String sql = "SELECT id, title, artist, album, duration, max_quality FROM music WHERE id IN ("
                        + params + ")";
                try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                    for (int i = 0; i < batch.size(); i++) {
                        stmt.setInt(i + 1, batch.get(i));
                    }
                    try (ResultSet rs = stmt.executeQuery()) {
                        while (rs.next()) {
                            int id = rs.getInt("id");
                            tracks.put(id, new Track(id,
                                    rs.getString("title") == null ? "" : rs.getString("title"),
                                    rs.getString("artist") == null ? "" : rs.getString("artist"),
                                    rs.getString("album") == null ? "" : rs.getString("album"),
                                    Math.max(0, rs.getInt("duration")), rs.getString("max_quality")));
                        }
                    }
                }
            }
            return tracks;
        } catch (Exception e) {
            logger.error("查询一起听曲目信息失败，曲目数: {}", ids.size(), e);
            return Map.of();
        }
    }
}
