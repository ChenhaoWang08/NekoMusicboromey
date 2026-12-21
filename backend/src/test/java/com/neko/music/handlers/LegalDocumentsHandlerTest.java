package com.neko.music.handlers;

import com.neko.music.model.LegalDocument;
import com.neko.music.util.HttpResourceCache;
import com.neko.music.util.LegalDocumentHash;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegalDocumentsHandlerTest {

    @Test
    void rendersBothDocumentsWithAllLocalesAndStableRevision() throws Exception {
        List<LegalDocument> docs = sampleDocs("隐私政策正文", "Privacy policy body");
        LegalDocumentsHandler.Rendered rendered = LegalDocumentsHandler.render(docs);

        assertTrue(rendered.json().contains("\"schema\":\"" + LegalDocumentsHandler.SCHEMA + "\""));
        assertTrue(rendered.json().contains("\"privacyPolicy\""));
        assertTrue(rendered.json().contains("\"userAgreement\""));
        assertTrue(rendered.json().contains("\"zh-CN\""));
        assertTrue(rendered.json().contains("\"en\""));
        assertTrue(rendered.json().contains("隐私政策正文"));
        assertTrue(rendered.json().contains("Privacy policy body"));
        assertEquals("\"legal-" + rendered.revision() + "\"", rendered.etag());

        LegalDocumentsHandler.Rendered changed = LegalDocumentsHandler.render(
                sampleDocs("更新后的隐私政策正文", "Privacy policy body"));
        assertFalse(rendered.revision().equals(changed.revision()));
        assertFalse(rendered.etag().equals(changed.etag()));
    }

    @Test
    void publicEndpointIsCdnCacheableAndQueryAgnostic() throws Exception {
        List<LegalDocument> docs = sampleDocs("隐私政策正文", "Privacy policy body");
        ResponseStub response = new ResponseStub();
        HttpServletRequest request = request(null);

        new LegalDocumentsHandler(() -> docs).service(request, response.proxy());
        response.writer.flush();

        assertEquals(HttpResourceCache.CACHE_CONTROL_PUBLIC_ONE_MINUTE, response.headers.get("cache-control"));
        assertTrue(response.headers.get("etag").startsWith("\"legal-"));
        assertTrue(response.body.toString().contains("\"success\":true"));
        assertTrue(response.body.toString().contains("\"revision\""));
    }

    @Test
    void supportsIfNoneMatch304() throws Exception {
        List<LegalDocument> docs = sampleDocs("隐私政策正文", "Privacy policy body");
        LegalDocumentsHandler.Rendered rendered = LegalDocumentsHandler.render(docs);
        ResponseStub response = new ResponseStub();
        HttpServletRequest request = request(rendered.etag());
        new LegalDocumentsHandler(() -> docs).service(request, response.proxy());
        response.writer.flush();

        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.status);
        assertEquals(HttpResourceCache.CACHE_CONTROL_PUBLIC_ONE_MINUTE, response.headers.get("cache-control"));
        assertEquals(rendered.etag(), response.headers.get("etag"));
        assertTrue(response.body.toString().isEmpty());
    }

    @Test
    void returns503WithNoStoreWhenNoDocuments() throws Exception {
        ResponseStub response = new ResponseStub();
        new LegalDocumentsHandler(List::of).service(request(null), response.proxy());
        response.writer.flush();

        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, response.status);
        assertEquals(HttpResourceCache.CACHE_CONTROL_NO_STORE, response.headers.get("cache-control"));
        assertTrue(response.body.toString().contains("\"success\":false"));
    }

    private static List<LegalDocument> sampleDocs(String zhContent, String enContent) {
        return List.of(
                new LegalDocument(LegalDocument.TYPE_PRIVACY_POLICY, "zh-CN", "隐私政策", "摘要",
                        "2026-06-20", "2026-11-08", "2026-11-08", zhContent, LegalDocumentHash.contentHash(zhContent), ""),
                new LegalDocument(LegalDocument.TYPE_PRIVACY_POLICY, "en", "Privacy Policy", "Summary",
                        "2026-06-20", "2026-11-08", "2026-11-08", enContent, LegalDocumentHash.contentHash(enContent), ""),
                new LegalDocument(LegalDocument.TYPE_USER_AGREEMENT, "zh-CN", "用户协议", "摘要",
                        "2026-09-29", "2026-09-29", "2026-09-29", "用户协议正文", LegalDocumentHash.contentHash("用户协议正文"), ""),
                new LegalDocument(LegalDocument.TYPE_USER_AGREEMENT, "en", "User Agreement", "Summary",
                        "2026-09-29", "2026-09-29", "2026-09-29", "Agreement body", LegalDocumentHash.contentHash("Agreement body"), "")
        );
    }

    private static HttpServletRequest request(String ifNoneMatch) {
        return (HttpServletRequest) Proxy.newProxyInstance(
                LegalDocumentsHandlerTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMethod" -> "GET";
                    case "getHeader" -> "If-None-Match".equalsIgnoreCase((String) args[0]) ? ifNoneMatch : null;
                    case "getParameter", "getParameterValues", "getParameterMap", "getParameterNames",
                         "getQueryString" -> throw new AssertionError(
                            "公开缓存接口不应读取查询参数：" + method.getName());
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static final class ResponseStub {
        final Map<String, String> headers = new HashMap<>();
        final StringWriter body = new StringWriter();
        final PrintWriter writer = new PrintWriter(body);
        int status = 200;

        HttpServletResponse proxy() {
            return (HttpServletResponse) Proxy.newProxyInstance(
                    LegalDocumentsHandlerTest.class.getClassLoader(),
                    new Class<?>[]{HttpServletResponse.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "getWriter" -> {
                                return writer;
                            }
                            case "setHeader" -> {
                                headers.put(((String) args[0]).toLowerCase(Locale.ROOT), (String) args[1]);
                                return null;
                            }
                            case "setStatus" -> {
                                status = (int) args[0];
                                return null;
                            }
                            case "getStatus" -> {
                                return status;
                            }
                            case "setCharacterEncoding", "setContentType" -> {
                                return null;
                            }
                            default -> {
                            }
                        }
                        return defaultValue(method.getReturnType());
                    });
        }
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == void.class) {
            return null;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0d;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == char.class) {
            return (char) 0;
        }
        return 0;
    }
}
