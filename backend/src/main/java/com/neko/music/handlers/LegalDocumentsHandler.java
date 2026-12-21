/*
 * NekoMusic
 * Copyright (C) 2026 NekoMusic contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.neko.music.handlers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.neko.music.Main;
import com.neko.music.database.LegalDocumentDatabaseManager;
import com.neko.music.model.LegalDocument;
import com.neko.music.util.HttpResourceCache;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 全端统一法律文档公开接口：一次返回隐私政策与用户协议的全部语言版本。
 *
 * <p>响应与请求头、查询参数无关，允许多级缓存（CDN）按同一个缓存键缓存。
 * 文档或日期任一变化都会改变 {@code revision} / {@code ETag}，客户端与 CDN 可通过
 * {@code If-None-Match} 拿到 304。</p>
 */
public class LegalDocumentsHandler extends ApiServlet {

    public static final String PATH = "/api/legal/documents";
    public static final String SCHEMA = "nekomusic-legal/v1";
    public static final String CACHE_KEY = "legal-documents";

    private final Supplier<List<LegalDocument>> loader;

    public LegalDocumentsHandler() {
        this(() -> {
            LegalDocumentDatabaseManager manager = Main.getLegalDocumentDatabaseManager();
            return manager == null ? List.of() : manager.listAll();
        });
    }

    LegalDocumentsHandler(Supplier<List<LegalDocument>> loader) {
        this.loader = loader;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        List<LegalDocument> docs = loader.get();
        if (docs == null || docs.isEmpty()) {
            response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
            sendErrorResponse(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "legal.unavailable");
            return;
        }

        Rendered rendered = render(docs);
        if (request != null && HttpResourceCache.ifNoneMatchEquals(request, rendered.etag())) {
            response.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
            response.setHeader("ETag", rendered.etag());
            response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_PUBLIC_ONE_MINUTE);
            return;
        }

        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=utf-8");
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_PUBLIC_ONE_MINUTE);
        response.setHeader("ETag", rendered.etag());
        response.getWriter().write(rendered.json());
    }

    /** 纯函数渲染，便于单测直接断言 JSON 与 ETag。 */
    static Rendered render(List<LegalDocument> docs) throws JsonProcessingException {
        String revision = LegalDocumentDatabaseManager.revision(docs);
        Map<String, List<LegalDocument>> grouped = new LinkedHashMap<>();
        for (String type : List.of(LegalDocument.TYPE_PRIVACY_POLICY, LegalDocument.TYPE_USER_AGREEMENT)) {
            grouped.put(type, new ArrayList<>());
        }
        for (LegalDocument doc : docs) {
            grouped.computeIfAbsent(doc.type(), ignored -> new ArrayList<>()).add(doc);
        }

        ObjectNode root = MAPPER.createObjectNode();
        root.put("success", true);
        ObjectNode data = root.putObject("data");
        data.put("schema", SCHEMA);
        data.put("revision", revision);
        data.set("privacyPolicy",
                documentNode(LegalDocument.TYPE_PRIVACY_POLICY, grouped.get(LegalDocument.TYPE_PRIVACY_POLICY)));
        data.set("userAgreement",
                documentNode(LegalDocument.TYPE_USER_AGREEMENT, grouped.get(LegalDocument.TYPE_USER_AGREEMENT)));

        String json = MAPPER.writeValueAsString(root);
        return new Rendered(json, revision, "\"legal-" + revision + "\"");
    }

    private static ObjectNode documentNode(String type, List<LegalDocument> docs) {
        ObjectNode node = MAPPER.createObjectNode();
        LegalDocument first = docs == null || docs.isEmpty() ? null : docs.get(0);
        node.put("type", type);
        node.put("publishedAt", first == null ? "" : first.publishedAt());
        node.put("updatedAt", first == null ? "" : first.updatedAt());
        node.put("effectiveAt", first == null ? "" : first.effectiveAt());
        ObjectNode translations = node.putObject("translations");
        if (docs != null) {
            for (LegalDocument doc : docs) {
                ObjectNode translation = translations.putObject(doc.locale());
                translation.put("title", doc.title());
                translation.put("summary", doc.summary());
                translation.put("content", doc.content());
                translation.put("contentHash", doc.contentHash());
            }
        }
        return node;
    }

    record Rendered(String json, String revision, String etag) {
    }
}
