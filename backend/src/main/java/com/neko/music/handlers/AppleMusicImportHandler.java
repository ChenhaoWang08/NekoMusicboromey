package com.neko.music.handlers;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.neko.music.Main;
import com.neko.music.config.AppleMusicCredentials;
import com.neko.music.model.Playlist;
import com.neko.music.service.AppleMusicPlaylistClient;
import com.neko.music.service.ExternalImportService;
import com.neko.music.util.HttpResourceCache;
import com.neko.music.util.PermissionHelper;
import com.neko.music.util.RequestAuthUtil;
import com.neko.music.util.SensitiveWordUtil;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Semaphore;

/** Apple Music 歌单元数据与导入接口；沿用现有用户鉴权和站内匹配，不持有 Apple 用户凭据。 */
public final class AppleMusicImportHandler extends ApiServlet {
    private static final AppleMusicPlaylistClient APPLE = new AppleMusicPlaylistClient();
    // 独立限额，避免外部 Apple 服务耗尽其它导入与 HTTP 工作线程。
    private static final Semaphore METADATA_SLOTS = new Semaphore(2, true);

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
        Integer userId = RequestAuthUtil.authenticate(request);
        if (userId == null) {
            sendErrorResponse(response, 401, "请先登录 NekoMusic");
            return;
        }

        if ("/loser/apple/pull".equals(request.getServletPath()) && request.getContentType() != null
                && "application/json".equalsIgnoreCase(request.getContentType().split(";", 2)[0].trim())) {
            if (request.getQueryString() != null) {
                sendErrorResponse(response, 400, "请在 JSON 正文中提交歌曲清单");
                return;
            }
            AppleLocalImport selected;
            try {
                selected = AppleLocalImport.read(request.getInputStream());
            } catch (IllegalArgumentException e) {
                sendErrorResponse(response, 400, e.getMessage());
                return;
            } catch (IOException e) {
                sendErrorResponse(response, 400, "歌曲清单格式错误");
                return;
            }
            if (selected.targetId() == null && !validTargetName(selected.targetName())) {
                sendErrorResponse(response, 400, "目标歌单名称无效");
                return;
            }
            startImport(request, response, userId, selected.targetId(), selected.targetName(), selected.tracks(), true);
            return;
        }

        if (request.getQueryString() != null || request.getContentLengthLong() > 16_384) {
            sendErrorResponse(response, 400, "请使用 POST 表单请求，不要在 URL 中携带参数或授权令牌");
            return;
        }
        AppleMusicCredentials credentials = Main.getConfigManager().getAppleMusicCredentials();
        if (credentials == null) {
            sendErrorResponse(response, 503, "本站尚未启用 Apple Music 导入");
            return;
        }
        if ("/loser/apple/web-token".equals(request.getServletPath())) {
            sendWebToken(request, response, credentials);
            return;
        }
        String type = request.getContentType();
        if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/x-www-form-urlencoded")) {
            sendErrorResponse(response, 415, "需要 application/x-www-form-urlencoded");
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
                sendErrorResponse(response, 400, "请选择分享链接或私人资料库歌单");
                return;
            }
            String targetId = request.getParameter("targetPlaylistId");
            if (targetId != null && !targetId.isBlank()) {
                try { existing = Integer.valueOf(targetId); }
                catch (NumberFormatException e) {
                    sendErrorResponse(response, 400, "目标歌单 ID 无效");
                    return;
                }
                if (existing <= 0 || !Main.getPlaylistService().isPlaylistOwner(existing, userId)) {
                    sendErrorResponse(response, 403, "无权修改目标歌单");
                    return;
                }
            } else {
                targetName = request.getParameter("targetPlaylistName");
                targetName = targetName == null ? "" : targetName.trim();
                if (!validTargetName(targetName)) {
                    sendErrorResponse(response, 400, "目标歌单名称无效");
                    return;
                }
            }
        }

        if (!METADATA_SLOTS.tryAcquire()) {
            sendErrorResponse(response, 429, "Apple Music 元数据服务繁忙，请稍后重试");
            return;
        }
        List<ExternalImportService.Track> tracks;
        try {
            String developerToken = credentials.forServer();
            if (list) {
                var rows = APPLE.listLibrary(developerToken, userToken);
                ObjectNode root = Main.getObjectMapper().createObjectNode().put("success", true);
                var result = root.putObject("data").putArray("playlists");
                for (var item : rows) result.addObject().put("id", item.id()).put("name", item.name());
                writeJson(response, 200, root.toString());
                return;
            }
            tracks = "catalog".equals(mode)
                    ? APPLE.catalogTracks(request.getParameter("playlistUrl"), developerToken)
                    : APPLE.libraryTracks(request.getParameter("playlistId"), developerToken, userToken);
        } catch (AppleMusicPlaylistClient.AuthorizationRequiredException e) {
            writeJson(response, 403, MAPPER.createObjectNode().put("success", false)
                    .put("code", "APPLE_AUTH_REQUIRED")
                    .put("message", "Apple Music 授权已失效，请重新连接").toString());
            return;
        } catch (io.jsonwebtoken.JwtException e) {
            sendErrorResponse(response, 503, "本站暂时无法连接 Apple Music");
            return;
        } catch (IllegalArgumentException e) {
            sendErrorResponse(response, 400, e.getMessage());
            return;
        } catch (IOException e) {
            // 外部错误统一脱敏；不得把 Apple 响应或凭据写进日志/响应。
            sendErrorResponse(response, 502, "Apple Music 歌单读取失败，请检查链接、授权或稍后重试");
            return;
        } finally {
            METADATA_SLOTS.release();
        }
        startImport(request, response, userId, existing, targetName, tracks, false);
    }

    private static boolean validTargetName(String name) {
        return name != null && !name.isBlank() && name.length() <= 255 && !SensitiveWordUtil.contains(name);
    }

    private void startImport(HttpServletRequest request, HttpServletResponse response, Integer userId,
                             Integer existing, String targetName, List<ExternalImportService.Track> tracks,
                             boolean localOnly) throws IOException {
        if (tracks.isEmpty()) {
            sendErrorResponse(response, 400, "Apple Music 歌单没有可导入的歌曲");
            return;
        }

        // 读取、解析完成后再次确认发起者身份；失败时不创建空歌单。
        if (!userId.equals(RequestAuthUtil.authenticate(request))) {
            sendErrorResponse(response, 401, "登录状态已失效");
            return;
        }
        int playlistId;
        boolean created = false;
        if (existing != null) {
            if (!Main.getPlaylistService().isPlaylistOwner(existing, userId)) {
                sendErrorResponse(response, 403, "无权修改目标歌单");
                return;
            }
            playlistId = existing;
        } else {
            Optional<Playlist> result = Main.getPlaylistService()
                    .createPlaylist(userId, targetName, "由 Apple Music 歌单导入创建");
            if (result.isEmpty()) {
                sendErrorResponse(response, 500, "创建目标歌单失败");
                return;
            }
            playlistId = result.get().id();
            targetName = result.get().name();
            created = true;
        }

        AsyncContext async;
        try { async = request.startAsync(); }
        catch (IllegalStateException e) {
            sendErrorResponse(response, 500, "无法启动导入进度流");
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
        var listener = new ExternalImportSseListener(async, writer);
        if (localOnly) Main.getExternalImportService().startAppleLocalImport(tracks, target, listener);
        else Main.getExternalImportService().startAppleImport(tracks, target, listener);
    }

    private void sendWebToken(HttpServletRequest request, HttpServletResponse response, AppleMusicCredentials credentials)
            throws IOException {
        if (!credentials.webEnabled()) {
            sendErrorResponse(response, 503, "本站尚未启用 Apple Music 网页授权");
            return;
        }
        try {
            String token = credentials.forWeb(request.getHeader("Origin"));
            sendJson(response, 200, true, "ok", Map.of("developerToken", token,
                    "expiresIn", AppleMusicCredentials.LIFETIME_SECONDS));
        } catch (IllegalArgumentException e) {
            sendErrorResponse(response, 403, "当前网页地址未获准使用 Apple Music 授权");
        } catch (io.jsonwebtoken.JwtException e) {
            sendErrorResponse(response, 503, "本站暂时无法连接 Apple Music");
        }
    }
}
