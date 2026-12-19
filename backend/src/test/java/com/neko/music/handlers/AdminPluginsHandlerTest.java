package com.neko.music.handlers;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 插件后台页面令牌 Cookie：管理凭据必须始终带 Secure，不得因明文 HTTP 回源而降低安全性。
 */
class AdminPluginsHandlerTest {

    @Test
    @DisplayName("明文 HTTP 请求下发的插件页面令牌 Cookie 仍强制 Secure")
    void uiTokenCookieIsAlwaysSecure() throws Exception {
        AtomicReference<Cookie> added = new AtomicReference<>();
        HttpServletRequest request = request("Bearer admin-token", false);
        HttpServletResponse response = response(added);

        rememberUiToken(request, response, "demo");

        Cookie cookie = added.get();
        assertNotNull(cookie);
        assertEquals("neko_plugin_ui_token", cookie.getName());
        assertEquals("admin-token", cookie.getValue());
        assertTrue(cookie.getSecure());
        assertTrue(cookie.isHttpOnly());
        assertEquals("/api/admin/plugins/demo/ui/", cookie.getPath());
        assertEquals(300, cookie.getMaxAge());
        assertEquals("Strict", cookie.getAttribute("SameSite"));
    }

    @Test
    @DisplayName("缺少令牌时不写入插件页面 Cookie")
    void uiTokenCookieSkippedWithoutToken() throws Exception {
        AtomicReference<Cookie> added = new AtomicReference<>();
        HttpServletRequest request = request(null, false);
        HttpServletResponse response = response(added);

        rememberUiToken(request, response, "demo");

        assertNull(added.get());
    }

    private static void rememberUiToken(HttpServletRequest request, HttpServletResponse response, String pluginId)
            throws Exception {
        Method method = AdminPluginsHandler.class.getDeclaredMethod(
                "rememberUiToken", HttpServletRequest.class, HttpServletResponse.class, String.class);
        method.setAccessible(true);
        method.invoke(null, request, response, pluginId);
    }

    private static HttpServletRequest request(String authorization, boolean secure) {
        return (HttpServletRequest) Proxy.newProxyInstance(
                AdminPluginsHandlerTest.class.getClassLoader(),
                new Class<?>[]{HttpServletRequest.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeader" -> "Authorization".equalsIgnoreCase((String) args[0]) ? authorization : null;
                    case "isSecure" -> secure;
                    case "getContextPath" -> "";
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    private static HttpServletResponse response(AtomicReference<Cookie> added) {
        return (HttpServletResponse) Proxy.newProxyInstance(
                AdminPluginsHandlerTest.class.getClassLoader(),
                new Class<?>[]{HttpServletResponse.class},
                (proxy, method, args) -> {
                    if ("addCookie".equals(method.getName()) && args[0] instanceof Cookie cookie) {
                        added.set(cookie);
                    }
                    return method.getReturnType() == boolean.class ? false : null;
                });
    }
}
