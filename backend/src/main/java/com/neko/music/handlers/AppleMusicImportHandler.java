package com.neko.music.handlers;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.neko.music.Main;
import com.neko.music.model.Playlist;
import com.neko.music.service.AppleMusicPlaylistClient;
import com.neko.music.service.ExternalImportService;
import com.neko.music.util.HttpResourceCache;
import com.neko.music.util.PermissionHelper;
import com.neko.music.util.RequestAuthUtil;
import com.neko.music.util.SensitiveWordUtil;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;

/** Apple Music 歌单元数据与导入接口；沿用现有用户鉴权和站内匹配，不持有 Apple 用户凭据。 */
public final class AppleMusicImportHandler extends HttpServlet {
    private static final AppleMusicPlaylistClient APPLE = new AppleMusicPlaylistClient();
    // 独立限额，避免外部 Apple 服务耗尽其它导入与 HTTP 工作线程。
    private static final Semaphore METADATA_SLOTS = new Semaphore(2, true);

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
        Integer userId = RequestAuthUtil.authenticate(request);
        if (userId == null) {
            error(response, 401, "请先登录 NekoMusic");
            return;
        }

        String developerToken = Main.getConfigManager().getAppleImportDeveloperToken();
        if (developerToken == null || developerToken.isBlank()) {
            error(response, 503, "管理员尚未配置 Apple Music 歌单导入");
            return;
        }

        if (request.getQueryString() != null || request.getContentLengthLong() > 16_384) {
            error(response, 400, "请使用 POST 表单请求，不要在 URL 中携带参数或授权令牌");
            return;
        }
        String type = request.getContentType();
        if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/x-www-form-urlencoded")) {
            error(response, 415, "需要 application/x-www-form-urlencoded");
            return;
        }
        request.setCharacterEncoding("UTF-8");
        boolean list = "/loser/apple/library".equals(request.getServletPath());
        String mode = request.getParameter("mode");
        String userToken = request.getParameter("musicUserToken");
        Integer existing = null;
        String targetName = null;
        if (!list) {
            if (!"catalog".equals(mode) && !"library".equals(mode)) {
                error(response, 400, "请选择分享链接或私人资料库歌单");
                return;
            }
            String targetId = request.getParameter("targetPlaylistId");
            if (targetId != null && !targetId.isBlank()) {
                try { existing = Integer.valueOf(targetId); }
                catch (NumberFormatException e) {
                    error(response, 400, "目标歌单 ID 无效");
                    return;
                }
                if (existing <= 0 || !Main.getPlaylistService().isPlaylistOwner(existing, userId)) {
                    error(response, 403, "无权修改目标歌单");
                    return;
                }
            } else {
                targetName = request.getParameter("targetPlaylistName");
                targetName = targetName == null ? "" : targetName.trim();
                if (targetName.isEmpty() || targetName.length() > 255 || SensitiveWordUtil.contains(targetName)) {
                    error(response, 400, "目标歌单名称无效");
                    return;
                }
            }
        }

        if (!METADATA_SLOTS.tryAcquire()) {
            error(response, 429, "Apple Music 元数据服务繁忙，请稍后重试");
            return;
        }
        List<ExternalImportService.Track> tracks;
        try {
            if (list) {
                var rows = APPLE.listLibrary(developerToken, userToken);
                ObjectNode root = Main.getObjectMapper().createObjectNode().put("success", true);
                var result = root.putObject("data").putArray("playlists");
                for (var item : rows) result.addObject().put("id", item.id()).put("name", item.name());
                json(response, 200, root);
                return;
            }
            tracks = "catalog".equals(mode)
                    ? APPLE.catalogTracks(request.getParameter("playlistUrl"), developerToken)
                    : APPLE.libraryTracks(request.getParameter("playlistId"), developerToken, userToken);
        } catch (IllegalArgumentException e) {
            error(response, 400, e.getMessage());
            return;
        } catch (IOException e) {
            // 外部错误统一脱敏；不得把 Apple 响应或凭据写进日志/响应。
            error(response, 502, "Apple Music 歌单读取失败，请检查链接、授权或稍后重试");
            return;
        } finally {
            METADATA_SLOTS.release();
        }
        if (tracks.isEmpty()) {
            error(response, 400, "Apple Music 歌单没有可导入的歌曲");
            return;
        }

        // 读取、解析完成后再次确认发起者身份；失败时不创建空歌单。
        if (!userId.equals(RequestAuthUtil.authenticate(request))) {
            error(response, 401, "登录状态已失效");
            return;
        }
        int playlistId;
        boolean created = false;
        if (existing != null) {
            if (!Main.getPlaylistService().isPlaylistOwner(existing, userId)) {
                error(response, 403, "无权修改目标歌单");
                return;
            }
            playlistId = existing;
        } else {
            Optional<Playlist> result = Main.getPlaylistService()
                    .createPlaylist(userId, targetName, "由 Apple Music 歌单导入创建");
            if (result.isEmpty()) {
                error(response, 500, "创建目标歌单失败");
                return;
            }
            playlistId = result.get().id();
            targetName = result.get().name();
            created = true;
        }

        AsyncContext async;
        try { async = request.startAsync(); }
        catch (IllegalStateException e) {
            error(response, 500, "无法启动导入进度流");
            return;
        }
        async.setTimeout(0);
        response.setStatus(200);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
        response.setHeader("X-Accel-Buffering", "no");
        PrintWriter writer;
        try {
            writer = response.getWriter();
            writer.print(": connected\n\n");
            writer.flush();
        } catch (IOException | IllegalStateException e) {
            try { async.complete(); } catch (IllegalStateException ignored) {}
            return;
        }

        var target = new ExternalImportService.ImportTarget(userId, playlistId, targetName, created,
                PermissionHelper.canBypassPlayability(request));
        // 只传经过清理的曲目元数据，Apple 用户授权信息不会传递给插件。
        Main.getExternalImportService().startAppleImport(tracks, target, new ExternalImportSseListener(async, writer));
    }

    private static void error(HttpServletResponse response, int status, String message) throws IOException {
        json(response, status, Main.getObjectMapper().createObjectNode().put("success", false).put("message", message));
    }

    private static void json(HttpServletResponse response, int status, ObjectNode data) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        Main.getObjectMapper().writeValue(response.getWriter(), data);
    }
}
