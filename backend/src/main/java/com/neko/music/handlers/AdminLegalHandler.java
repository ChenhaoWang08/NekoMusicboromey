/*
 * NekoMusic
 * Copyright (C) 2026 NekoMusic contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.neko.music.handlers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.neko.music.Main;
import com.neko.music.database.LegalDocumentDatabaseManager;
import com.neko.music.i18n.ApiMessages;
import com.neko.music.i18n.RequestLocale;
import com.neko.music.model.AuthPrincipal;
import com.neko.music.model.LegalDocument;
import com.neko.music.util.HttpResourceCache;
import com.neko.music.util.LegalDocumentHash;
import com.neko.music.util.OperationAudit;
import com.neko.music.util.PermissionHelper;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 后台「隐私与协议」：管理全端统一获取的隐私政策与用户协议。
 *
 * <ul>
 *   <li>{@code GET /api/admin/legal} —— 读取全部文档与语言译文</li>
 *   <li>{@code PUT /api/admin/legal} —— 保存文档元信息与译文</li>
 * </ul>
 *
 * <p>管理接口不写入公开 API 文档。</p>
 */
public class AdminLegalHandler extends ApiServlet {

    private static final Logger logger = LoggerFactory.getLogger(AdminLegalHandler.class);
    private static final int MAX_TITLE_LENGTH = 255;
    private static final int MAX_SUMMARY_LENGTH = 1000;
    private static final int MAX_CONTENT_LENGTH = 512 * 1024;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final List<String> TYPES = List.of(
            LegalDocument.TYPE_PRIVACY_POLICY, LegalDocument.TYPE_USER_AGREEMENT);

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!PermissionHelper.checkAdmin(request, response)) {
            return;
        }
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
        List<LegalDocument> docs = documents();
        ObjectNode data = MAPPER.createObjectNode();
        ArrayNode documents = data.putArray("documents");
        for (String type : TYPES) {
            documents.add(groupNode(type, filterType(docs, type)));
        }
        ArrayNode locales = data.putArray("locales");
        RequestLocale.supported().forEach(locales::add);
        sendJson(response, HttpServletResponse.SC_OK, true, "ok", data);
    }

    @Override
    protected void doPut(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!PermissionHelper.checkAdmin(request, response)) {
            return;
        }
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);

        JsonNode root;
        try {
            root = MAPPER.readTree(readBody(request));
        } catch (Exception e) {
            sendErrorResponse(response, HttpServletResponse.SC_BAD_REQUEST, "net.invalid_json");
            return;
        }
        JsonNode documentsNode = root == null ? null : root.get("documents");
        if (documentsNode == null || !documentsNode.isArray() || documentsNode.isEmpty()) {
            sendErrorResponse(response, HttpServletResponse.SC_BAD_REQUEST, "admin.legal.documents_required");
            return;
        }

        List<LegalDocument> incoming = new ArrayList<>();
        List<String> seenTypes = new ArrayList<>();
        for (JsonNode docNode : documentsNode) {
            ParseResult parsed = parseDocument(docNode);
            if (parsed.error() != null) {
                sendErrorResponse(response, HttpServletResponse.SC_BAD_REQUEST, parsed.error());
                return;
            }
            if (seenTypes.contains(parsed.documents().get(0).type())) {
                sendErrorResponse(response, HttpServletResponse.SC_BAD_REQUEST, "admin.legal.duplicate_type");
                return;
            }
            seenTypes.add(parsed.documents().get(0).type());
            incoming.addAll(parsed.documents());
        }
        if (incoming.isEmpty()) {
            sendErrorResponse(response, HttpServletResponse.SC_BAD_REQUEST, "admin.legal.translations_required");
            return;
        }

        List<LegalDocument> existing = documents();
        recordChanges(request, existing, incoming);
        AuthPrincipal admin = PermissionHelper.getAdminFromRequest(request);
        try {
            int written = Main.getLegalDocumentDatabaseManager()
                    .upsertAll(incoming, admin == null ? null : admin.userId());
            logger.info("管理员 {} 更新了 {} 条法律文档译文",
                    admin == null ? "?" : admin.username(), written);
            ObjectNode data = MAPPER.createObjectNode();
            data.put("updated", written);
            sendJson(response, HttpServletResponse.SC_OK, true, "admin.legal.saved", data);
        } catch (SQLException e) {
            logger.error("保存法律文档失败", e);
            sendErrorResponse(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "admin.legal.save_failed");
        }
    }

    private static List<LegalDocument> documents() {
        LegalDocumentDatabaseManager manager = Main.getLegalDocumentDatabaseManager();
        return manager == null ? List.of() : manager.listAll();
    }

    private static List<LegalDocument> filterType(List<LegalDocument> docs, String type) {
        return docs.stream().filter(d -> type.equals(d.type())).toList();
    }

    private static ObjectNode groupNode(String type, List<LegalDocument> docs) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("type", type);
        LegalDocument first = docs.isEmpty() ? null : docs.get(0);
        node.put("publishedAt", first == null ? "" : first.publishedAt());
        node.put("updatedAt", first == null ? "" : first.updatedAt());
        node.put("effectiveAt", first == null ? "" : first.effectiveAt());
        node.put("modifiedAt", first == null ? "" : first.modifiedAt());
        ObjectNode translations = node.putObject("translations");
        for (LegalDocument doc : docs) {
            ObjectNode item = translations.putObject(doc.locale());
            item.put("title", doc.title());
            item.put("summary", doc.summary());
            item.put("content", doc.content());
            item.put("contentHash", doc.contentHash());
            item.put("modifiedAt", doc.modifiedAt());
        }
        return node;
    }

    static ParseResult parseDocument(JsonNode node) {
        if (node == null || !node.isObject()) {
            return ParseResult.error("admin.legal.document_invalid");
        }
        String type = text(node, "type");
        if (!LegalDocument.isSupportedType(type)) {
            return ParseResult.error("admin.legal.type_invalid");
        }
        String publishedAt = normalizeDate(text(node, "publishedAt"));
        if (publishedAt == null) {
            return ParseResult.error("admin.legal.date_invalid");
        }
        String updatedAt = normalizeDate(text(node, "updatedAt"));
        if (updatedAt == null) {
            return ParseResult.error("admin.legal.date_invalid");
        }
        if (updatedAt.isEmpty()) {
            updatedAt = LocalDate.now(ZONE).toString();
        }
        String effectiveAt = normalizeDate(text(node, "effectiveAt"));
        if (effectiveAt == null) {
            return ParseResult.error("admin.legal.date_invalid");
        }

        JsonNode translationsNode = node.get("translations");
        if (translationsNode == null || !translationsNode.isObject() || translationsNode.isEmpty()) {
            return ParseResult.error("admin.legal.translations_required");
        }

        List<String> supportedLocales = RequestLocale.supported();
        List<LegalDocument> rows = new ArrayList<>();
        Iterator<Map.Entry<String, JsonNode>> fields = translationsNode.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String locale = field.getKey();
            if (!supportedLocales.contains(locale)) {
                return ParseResult.error("admin.legal.locale_unsupported");
            }
            JsonNode value = field.getValue();
            if (value == null || !value.isObject()) {
                return ParseResult.error("admin.legal.translation_invalid");
            }
            String title = text(value, "title").trim();
            String summary = text(value, "summary").trim();
            String content = text(value, "content");
            if (title.isEmpty() || title.length() > MAX_TITLE_LENGTH) {
                return ParseResult.error("admin.legal.title_invalid");
            }
            if (summary.length() > MAX_SUMMARY_LENGTH) {
                return ParseResult.error("admin.legal.summary_too_long");
            }
            if (content.isBlank()) {
                return ParseResult.error("admin.legal.content_required");
            }
            if (content.length() > MAX_CONTENT_LENGTH) {
                return ParseResult.error("admin.legal.content_too_long");
            }
            rows.add(new LegalDocument(
                    type,
                    locale,
                    title,
                    summary,
                    publishedAt,
                    updatedAt,
                    effectiveAt,
                    content,
                    LegalDocumentHash.contentHash(content),
                    ""
            ));
        }
        if (rows.isEmpty()) {
            return ParseResult.error("admin.legal.translations_required");
        }
        return new ParseResult(rows, null);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isTextual() ? value.asText() : "";
    }

    /** 校验 YYYY-MM-DD；空串表示不填写，非法返回 null。 */
    static String normalizeDate(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return "";
        }
        try {
            LocalDate.parse(value);
            return value;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** 操作日志只记录标题/日期/正文摘要变化，不把整篇正文写进日志库。 */
    static void recordChanges(ServletRequest request, List<LegalDocument> existing,
                              List<LegalDocument> incoming) {
        Map<String, LegalDocument> oldByKey = new LinkedHashMap<>();
        for (LegalDocument doc : existing) {
            oldByKey.put(doc.type() + "|" + doc.locale(), doc);
        }
        Map<String, LegalDocument> oldByType = new LinkedHashMap<>();
        for (LegalDocument doc : existing) {
            oldByType.putIfAbsent(doc.type(), doc);
        }
        Map<String, LegalDocument> newByType = new LinkedHashMap<>();
        for (LegalDocument doc : incoming) {
            newByType.putIfAbsent(doc.type(), doc);
        }

        for (Map.Entry<String, LegalDocument> entry : newByType.entrySet()) {
            LegalDocument before = oldByType.get(entry.getKey());
            LegalDocument after = entry.getValue();
            String label = docLabel(entry.getKey());
            compareDate(request, label + "发布日期", before == null ? "" : before.publishedAt(),
                    after.publishedAt());
            compareDate(request, label + "更新日期", before == null ? "" : before.updatedAt(),
                    after.updatedAt());
            compareDate(request, label + "生效日期", before == null ? "" : before.effectiveAt(),
                    after.effectiveAt());
        }
        for (LegalDocument after : incoming) {
            LegalDocument before = oldByKey.get(after.type() + "|" + after.locale());
            String label = docLabel(after.type()) + "（" + after.locale() + "）";
            if (before == null || !before.title().equals(after.title())) {
                OperationAudit.add(request, label + "标题",
                        before == null ? "" : before.title(), after.title());
            }
            if (before == null || !before.summary().equals(after.summary())) {
                OperationAudit.add(request, label + "摘要",
                        before == null ? "" : before.summary(), after.summary());
            }
            if (before == null || !before.contentHash().equals(after.contentHash())) {
                OperationAudit.add(request, label + "正文",
                        before == null ? "" : shortHash(before.contentHash()),
                        shortHash(after.contentHash()));
            }
        }
    }

    private static void compareDate(ServletRequest request, String label, String before, String after) {
        if (!before.equals(after)) {
            OperationAudit.add(request, label, before, after);
        }
    }

    private static String shortHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return "";
        }
        return hash.length() <= 12 ? hash : hash.substring(0, 12);
    }

    private static String docLabel(String type) {
        return switch (type) {
            case LegalDocument.TYPE_PRIVACY_POLICY -> "隐私政策";
            case LegalDocument.TYPE_USER_AGREEMENT -> "用户协议";
            default -> type;
        };
    }

    record ParseResult(List<LegalDocument> documents, String error) {
        static ParseResult error(String key) {
            return new ParseResult(List.of(), key);
        }
    }
}
