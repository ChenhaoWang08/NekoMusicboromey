package com.neko.music.handlers;

import com.neko.music.Main;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/** Apple Music 歌单元数据读取及站内导入；不含音频下载实现。 */
public final class AppleMusicImportHandler extends ApiServlet {
    private static final AppleMusicPlaylistClient CLIENT = new AppleMusicPlaylistClient();
    private static final Semaphore METADATA_SLOTS = new Semaphore(4);
    private static final Semaphore IMPORT_SLOTS = new Semaphore(2);
    private static final Set<Integer> ACTIVE_USERS = ConcurrentHashMap.newKeySet();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
        String path = request.getServletPath();
        if (path.endsWith("/pull")) {
            response.setHeader("Allow", "POST");
            sendErrorResponse(response, 405, "Use POST to import a playlist");
            return;
        }
        if (RequestAuthUtil.authenticate(request) == null) {
            sendErrorResponse(response, 401, "auth.login_required");
            return;
        }
        if (!checkConfigured(response)) return;
        if (!METADATA_SLOTS.tryAcquire()) {
            sendTooManyRequests(response, "Apple Music metadata service is busy");
            return;
        }
        try {
            if (path.endsWith("/library")) {
                sendResponse(response, true, "ok", Map.of("playlists",
                        CLIENT.listLibrary(request.getHeader("Music-User-Token"))));
            } else if (path.endsWith("/getSongListDetail")) {
                sendResponse(response, true, "ok", readPlaylist(request));
            } else {
                sendErrorResponse(response, 404, "Unknown Apple Music operation");
            }
        } catch (IllegalArgumentException e) {
            sendErrorResponse(response, 400, e.getMessage());
        } catch (IOException e) {
            // 不返回上游错误正文、鉴权头、请求地址或异常堆栈。
            sendErrorResponse(response, 502, safeUpstreamMessage(e));
        } finally {
            METADATA_SLOTS.release();
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
        if (!request.getServletPath().endsWith("/pull")) {
            response.setHeader("Allow", "GET");
            sendErrorResponse(response, 405, "Use GET for playlist metadata");
            return;
        }
        Integer userId = RequestAuthUtil.authenticate(request);
        if (userId == null) {
            sendErrorResponse(response, 401, "auth.login_required");
            return;
        }
        if (!checkConfigured(response)) return;
        if (!ACTIVE_USERS.add(userId)) {
            sendTooManyRequests(response, "An Apple Music import is already running");
            return;
        }
        if (!IMPORT_SLOTS.tryAcquire()) {
            ACTIVE_USERS.remove(userId);
            sendTooManyRequests(response, "Apple Music import service is busy");
            return;
        }
        AtomicBoolean released = new AtomicBoolean();
        Runnable release = () -> {
            if (released.compareAndSet(false, true)) {
                ACTIVE_USERS.remove(userId);
                IMPORT_SLOTS.release();
            }
        };
        boolean handedOff = false;
        try {
            String rawId = trim(request.getParameter("targetPlaylistId"));
            String targetName = trim(request.getParameter("targetPlaylistName"));
            Integer existing = null;
            if (rawId != null) {
                try { existing = Integer.valueOf(rawId); }
                catch (NumberFormatException e) {
                    sendErrorResponse(response, 400, "external.target_playlist_id_not_number");
                    return;
                }
                if (existing <= 0 || !Main.getPlaylistService().isPlaylistOwner(existing, userId)) {
                    sendErrorResponse(response, 403, "playlist.no_permission_update");
                    return;
                }
                if (targetName != null) {
                    sendErrorResponse(response, 400, "Choose exactly one target playlist");
                    return;
                }
            } else if (targetName == null || targetName.length() > 255 || SensitiveWordUtil.contains(targetName)) {
                sendErrorResponse(response, 400, "A valid target playlist name is required");
                return;
            }

            // 源歌单完整读取且目标合法之后才创建歌单，不因无效链接而产生空歌单。
            AppleMusicPlaylistClient.Playlist source;
            if (!METADATA_SLOTS.tryAcquire()) {
                sendTooManyRequests(response, "Apple Music metadata service is busy");
                return;
            }
            try { source = readPlaylist(request); }
            catch (IllegalArgumentException e) {
                sendErrorResponse(response, 400, e.getMessage());
                return;
            } catch (IOException e) {
                sendErrorResponse(response, 502, safeUpstreamMessage(e));
                return;
            } finally { METADATA_SLOTS.release(); }
            if (source.tracks().isEmpty()) {
                sendErrorResponse(response, 400, "Apple Music playlist contains no importable songs");
                return;
            }
            List<ExternalImportService.Track> tracks = source.tracks().stream()
                    .map(t -> new ExternalImportService.Track(t.id(), t.title(), t.artist()))
                    .toList();
            boolean created = existing == null;
            int targetId;
            if (created) {
                var result = Main.getPlaylistService().createPlaylist(userId, targetName, "由 Apple Music 歌单导入创建");
                if (result.isEmpty()) {
                    sendErrorResponse(response, 500, "external.playlist_create_failed");
                    return;
                }
                Playlist playlist = result.get();
                targetId = playlist.id();
                targetName = playlist.name();
            } else {
                if (!Main.getPlaylistService().isPlaylistOwner(existing, userId)) {
                    sendErrorResponse(response, 403, "playlist.no_permission_update");
                    return;
                }
                targetId = existing;
            }

            AsyncContext async;
            try { async = request.startAsync(); }
            catch (IllegalStateException e) {
                sendErrorResponse(response, 500, "qr.sse_unsupported");
                return;
            }
            async.setTimeout(0);
            response.setStatus(200);
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Cache-Control", HttpResourceCache.CACHE_CONTROL_NO_STORE);
            response.setHeader("Connection", "keep-alive");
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

            ExternalImportService.Listener delegate = new ExternalImportSseListener(async, writer);
            ExternalImportService.Listener listener = new ExternalImportService.Listener() {
                @Override public void onStart(String platform, int total, int id, boolean newPlaylist) {
                    delegate.onStart(platform, total, id, newPlaylist);
                }
                @Override public void onTrackStarted(ExternalImportService.TrackResult result) {
                    delegate.onTrackStarted(result);
                }
                @Override public void onTrackProgress(int index, int total, String id, long bytes, long totalBytes) {
                    delegate.onTrackProgress(index, total, id, bytes, totalBytes);
                }
                @Override public void onTrackFinished(ExternalImportService.TrackResult result) {
                    delegate.onTrackFinished(result);
                }
                @Override public void onComplete(ExternalImportService.Summary summary) {
                    try { delegate.onComplete(summary); } finally { release.run(); }
                }
                @Override public void onError(String message) {
                    try { delegate.onError(message); } finally { release.run(); }
                }
            };
            boolean fetchUnmatched = Boolean.parseBoolean(Main.getConfigManager()
                    .effectiveValue("apple_music.fetch_unmatched").orElse("false"));
            var target = new ExternalImportService.ImportTarget(userId, targetId, targetName, created,
                    PermissionHelper.canBypassPlayability(request));
            try {
                Main.getExternalImportService().startAppleMusicImport(tracks, target, listener, fetchUnmatched);
                handedOff = true;
            } catch (RuntimeException e) {
                listener.onError("Apple Music import could not start");
            }
        } finally {
            if (!handedOff) release.run();
        }
    }

    private boolean checkConfigured(HttpServletResponse response) throws IOException {
        if (AppleMusicPlaylistClient.configured()) return true;
        sendErrorResponse(response, 503, "Apple Music import has not been configured by the administrator");
        return false;
    }

    private static AppleMusicPlaylistClient.Playlist readPlaylist(HttpServletRequest request) throws IOException {
        String libraryId = trim(request.getParameter("libraryPlaylistId"));
        String url = trim(request.getParameter("url"));
        String id = trim(request.getParameter("playlistId"));
        if (libraryId != null) {
            if (url != null || id != null) throw new IllegalArgumentException("Choose one source playlist");
            return CLIENT.fetchLibrary(libraryId, request.getHeader("Music-User-Token"));
        }
        if (url != null && id != null) throw new IllegalArgumentException("Choose one source playlist");
        return CLIENT.fetchCatalog(url != null ? url : id, request.getParameter("storefront"));
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String safeUpstreamMessage(IOException error) {
        String message = error.getMessage();
        // 仅返回客户端自身生成的固定错误，不透传底层异常可能包含的敏感信息。
        if (message != null && (message.matches("Apple Music API HTTP [0-9]{3}")
                || message.equals("Apple Music playlist not found or inaccessible")
                || message.equals("Apple Music import is not configured")
                || message.equals("Apple Music playlist exceeds import limit (5000)")
                || message.equals("Apple Music pagination limit or repeated page"))) {
            return message;
        }
        return "Apple Music metadata request failed";
    }
}
