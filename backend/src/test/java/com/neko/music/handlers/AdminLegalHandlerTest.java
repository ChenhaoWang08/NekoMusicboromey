package com.neko.music.handlers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neko.music.model.LegalDocument;
import com.neko.music.util.LegalDocumentHash;
import com.neko.music.util.OperationAudit;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminLegalHandlerTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void validatesIsoDates() {
        assertEquals("2026-12-21", AdminLegalHandler.normalizeDate(" 2026-12-21 "));
        assertEquals("", AdminLegalHandler.normalizeDate(""));
        assertNull(AdminLegalHandler.normalizeDate("2026/12/21"));
        assertNull(AdminLegalHandler.normalizeDate("2026-02-30"));
    }

    @Test
    void parsesDocumentPayload() throws Exception {
        var root = JSON.readTree("""
                {
                  "type": "privacy_policy",
                  "publishedAt": "2026-06-20",
                  "updatedAt": "2026-12-21",
                  "effectiveAt": "2026-12-21",
                  "translations": {
                    "zh-CN": {
                      "title": "隐私政策",
                      "summary": "摘要",
                      "content": "## 一、示例\\n\\n正文"
                    }
                  }
                }
                """);
        AdminLegalHandler.ParseResult result = AdminLegalHandler.parseDocument(root);
        assertNull(result.error());
        assertEquals(1, result.documents().size());
        LegalDocument doc = result.documents().get(0);
        assertEquals(LegalDocument.TYPE_PRIVACY_POLICY, doc.type());
        assertEquals("zh-CN", doc.locale());
        assertEquals("隐私政策", doc.title());
        assertEquals(LegalDocumentHash.contentHash(doc.content()), doc.contentHash());
    }

    @Test
    void rejectsUnsupportedLocaleAndMissingContent() throws Exception {
        var unsupported = JSON.readTree("""
                {
                  "type": "privacy_policy",
                  "translations": {"fr-FR": {"title": "t", "content": "c"}}
                }
                """);
        assertEquals("admin.legal.locale_unsupported", AdminLegalHandler.parseDocument(unsupported).error());

        var empty = JSON.readTree("""
                {
                  "type": "privacy_policy",
                  "translations": {"zh-CN": {"title": "t", "content": "   "}}
                }
                """);
        assertEquals("admin.legal.content_required", AdminLegalHandler.parseDocument(empty).error());
    }

    @Test
    void auditLogsHashesAndTitlesWithoutFullContent() throws Exception {
        LegalDocument before = new LegalDocument(
                LegalDocument.TYPE_PRIVACY_POLICY, "zh-CN", "旧标题", "旧摘要",
                "2026-06-20", "2026-11-08", "2026-11-08",
                "旧正文", LegalDocumentHash.contentHash("旧正文"), "");
        LegalDocument after = new LegalDocument(
                LegalDocument.TYPE_PRIVACY_POLICY, "zh-CN", "新标题", "旧摘要",
                "2026-06-20", "2026-12-21", "2026-12-21",
                "新正文内容", LegalDocumentHash.contentHash("新正文内容"), "");

        RecordingRequest recording = new RecordingRequest();
        AdminLegalHandler.recordChanges(recording.proxy(), List.of(before), List.of(after));
        String detail = OperationAudit.describe(recording.proxy());

        assertNotNull(detail);
        assertTrue(detail.contains("隐私政策（zh-CN）标题：旧标题 → 新标题"), detail);
        assertTrue(detail.contains("更新日期：2026-11-08 → 2026-12-21"), detail);
        assertTrue(detail.contains("正文："), detail);
        assertTrue(!detail.contains("新正文内容"), detail);
    }

    /** 极简 ServletRequest 替身：只保存 setAttribute。 */
    private static final class RecordingRequest {
        private final Map<String, Object> attrs = new HashMap<>();

        jakarta.servlet.ServletRequest proxy() {
            return (jakarta.servlet.ServletRequest) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{jakarta.servlet.ServletRequest.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getAttribute" -> attrs.get((String) args[0]);
                        case "setAttribute" -> {
                            attrs.put((String) args[0], args[1]);
                            yield null;
                        }
                        default -> null;
                    });
        }
    }
}
