/*
 * NekoMusic
 * Copyright (C) 2026 NekoMusic contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.neko.music.database;

import com.neko.music.model.LegalDocument;
import com.neko.music.util.LegalDocumentHash;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全端统一法律文档存储（主库 MySQL）。
 *
 * <ul>
 *   <li>{@code legal_documents}：文档级元信息（隐私政策 / 用户协议）</li>
 *   <li>{@code legal_document_translations}：各语言标题、摘要与 Markdown 正文</li>
 * </ul>
 */
public class LegalDocumentDatabaseManager {

    private static final Logger logger = LoggerFactory.getLogger(LegalDocumentDatabaseManager.class);
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final DatabaseManager databaseManager;

    public LegalDocumentDatabaseManager(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    /** 读取全部文档译文，按文档类型与语言稳定排序。 */
    public List<LegalDocument> listAll() {
        Map<String, DocMeta> docs = new LinkedHashMap<>();
        List<LegalDocument> result = new ArrayList<>();
        String metaSql = """
            SELECT doc_type, published_date, updated_date, effective_date, modified_at
            FROM legal_documents
            """;
        String translationSql = """
            SELECT doc_type, locale, title, summary, content, content_hash, updated_at
            FROM legal_document_translations
            ORDER BY doc_type ASC, locale ASC
            """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement metaPs = conn.prepareStatement(metaSql);
             PreparedStatement transPs = conn.prepareStatement(translationSql);
             ResultSet metaRs = metaPs.executeQuery();
             ResultSet transRs = transPs.executeQuery()) {
            while (metaRs.next()) {
                String type = metaRs.getString("doc_type");
                docs.put(type, new DocMeta(
                        value(metaRs.getString("published_date")),
                        value(metaRs.getString("updated_date")),
                        value(metaRs.getString("effective_date")),
                        formatTimestamp(metaRs.getTimestamp("modified_at"))
                ));
            }
            while (transRs.next()) {
                String type = transRs.getString("doc_type");
                DocMeta meta = docs.get(type);
                if (meta == null) {
                    continue;
                }
                String content = value(transRs.getString("content"));
                String hash = value(transRs.getString("content_hash"));
                if (hash.isEmpty()) {
                    hash = LegalDocumentHash.contentHash(content);
                }
                result.add(new LegalDocument(
                        type,
                        value(transRs.getString("locale")),
                        value(transRs.getString("title")),
                        value(transRs.getString("summary")),
                        meta.publishedAt(),
                        meta.updatedAt(),
                        meta.effectiveAt(),
                        content,
                        hash,
                        formatTimestamp(transRs.getTimestamp("updated_at"))
                ));
            }
        } catch (SQLException e) {
            logger.error("读取法律文档失败", e);
            return List.of();
        }
        result.sort(Comparator
                .comparingInt((LegalDocument d) -> typeOrder(d.type()))
                .thenComparingInt(d -> localeOrder(d.locale()))
                .thenComparing(LegalDocument::locale));
        return result;
    }

    /** 查询单篇文档的指定语言译文；不存在时返回空。 */
    public LegalDocument find(String type, String locale) {
        if (!LegalDocument.isSupportedType(type) || locale == null || locale.isBlank()) {
            return null;
        }
        for (LegalDocument doc : listAll()) {
            if (doc.type().equals(type) && doc.locale().equals(locale)) {
                return doc;
            }
        }
        return null;
    }

    /**
     * 事务内写入文档元信息与译文（存在即更新）。
     *
     * @param rows    待写入译文；同一类型的所有行共享文档级元信息
     * @param adminId 操作管理员本地用户 ID，可为 null（种子初始化）
     * @return 实际写入的译文条数
     */
    public int upsertAll(List<LegalDocument> rows, Integer adminId) throws SQLException {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        String upsertDoc = """
            INSERT INTO legal_documents (doc_type, published_date, updated_date, effective_date, updated_by)
            VALUES (?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                published_date = VALUES(published_date),
                updated_date = VALUES(updated_date),
                effective_date = VALUES(effective_date),
                updated_by = VALUES(updated_by)
            """;
        String upsertTranslation = """
            INSERT INTO legal_document_translations
                (doc_type, locale, title, summary, content, content_hash, updated_by)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                title = VALUES(title),
                summary = VALUES(summary),
                content = VALUES(content),
                content_hash = VALUES(content_hash),
                updated_by = VALUES(updated_by)
            """;
        int written = 0;
        try (Connection conn = databaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement docPs = conn.prepareStatement(upsertDoc);
                 PreparedStatement transPs = conn.prepareStatement(upsertTranslation)) {
                Map<String, LegalDocument> uniqueDocs = new LinkedHashMap<>();
                for (LegalDocument row : rows) {
                    if (!LegalDocument.isSupportedType(row.type())
                            || row.locale() == null || row.locale().isBlank()) {
                        continue;
                    }
                    uniqueDocs.putIfAbsent(row.type(), row);
                }
                for (LegalDocument row : uniqueDocs.values()) {
                    docPs.setString(1, row.type());
                    docPs.setString(2, value(row.publishedAt()));
                    docPs.setString(3, value(row.updatedAt()));
                    docPs.setString(4, value(row.effectiveAt()));
                    bindAdmin(docPs, 5, adminId);
                    docPs.executeUpdate();
                }
                for (LegalDocument row : rows) {
                    if (!LegalDocument.isSupportedType(row.type())
                            || row.locale() == null || row.locale().isBlank()) {
                        continue;
                    }
                    String content = value(row.content());
                    String hash = value(row.contentHash());
                    if (hash.isEmpty()) {
                        hash = LegalDocumentHash.contentHash(content);
                    }
                    transPs.setString(1, row.type());
                    transPs.setString(2, row.locale());
                    transPs.setString(3, value(row.title()));
                    transPs.setString(4, value(row.summary()));
                    transPs.setString(5, content);
                    transPs.setString(6, hash);
                    bindAdmin(transPs, 7, adminId);
                    transPs.executeUpdate();
                    written++;
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
        return written;
    }

    /**
     * 计算公开接口的稳定版本与 ETag 源：所有文档元信息 + 译文内容摘要参与计算。
     * 任一语言或日期变化都会得到新的 revision。
     */
    public static String revision(List<LegalDocument> docs) {
        List<LegalDocument> sorted = new ArrayList<>(docs == null ? List.of() : docs);
        sorted.sort(Comparator
                .comparingInt((LegalDocument d) -> typeOrder(d.type()))
                .thenComparingInt(d -> localeOrder(d.locale()))
                .thenComparing(LegalDocument::locale));
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (LegalDocument d : sorted) {
                String row = String.join("\u001f",
                        value(d.type()),
                        value(d.locale()),
                        value(d.title()),
                        value(d.summary()),
                        value(d.publishedAt()),
                        value(d.updatedAt()),
                        value(d.effectiveAt()),
                        value(d.content()));
                digest.update(row.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '\n');
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public static int typeOrder(String type) {
        if (LegalDocument.TYPE_PRIVACY_POLICY.equals(type)) {
            return 0;
        }
        if (LegalDocument.TYPE_USER_AGREEMENT.equals(type)) {
            return 1;
        }
        return 99;
    }

    private static int localeOrder(String locale) {
        return switch (value(locale)) {
            case "zh-CN" -> 0;
            case "zh-TW" -> 1;
            case "zh-HK" -> 2;
            case "en" -> 3;
            case "ja" -> 4;
            case "ko" -> 5;
            default -> 50;
        };
    }

    private static void bindAdmin(PreparedStatement ps, int index, Integer adminId) throws SQLException {
        if (adminId == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, adminId);
        }
    }

    private static String formatTimestamp(Timestamp timestamp) {
        return timestamp == null
                ? ""
                : timestamp.toInstant().atZone(ZONE).format(TS_FMT);
    }

    private static String value(String raw) {
        return raw == null ? "" : raw;
    }

    private record DocMeta(String publishedAt, String updatedAt, String effectiveAt, String modifiedAt) {
    }
}
