package com.neko.music.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.ExecutionException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Apple Music 官方元数据 API；不负责取音频、下载、账号登录或入库。 */
public final class AppleMusicPlaylistClient {
    private static final String API = "https://api.music.apple.com";
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_PAGES = 100;
    private static final int MAX_ITEMS = 2_000;
    private static final int MAX_BODY = 4 * 1024 * 1024;
    private static final int MAX_TOTAL_BODY = 16 * 1024 * 1024;
    /** 资料库授权失效时，客户端应重新连接 Apple Music。 */
    public static final class AuthorizationRequiredException extends IOException {}

    public record Playlist(String id, String name) {}
    public record CatalogPlaylist(String storefront, String id) {}

    public static CatalogPlaylist parseShareLink(String value) {
        if (value == null || value.length() > 2048) throw new IllegalArgumentException("无效的 Apple Music 歌单链接");
        URI uri;
        try { uri = URI.create(value.trim()); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("无效的 Apple Music 歌单链接"); }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !"music.apple.com".equalsIgnoreCase(uri.getHost())
                || uri.getUserInfo() != null || uri.getPort() != -1 || uri.getRawPath() == null) {
            throw new IllegalArgumentException("请填写 music.apple.com 的 HTTPS 歌单分享链接");
        }
        // 路径：/{storefront}/playlist/{slug}/{pl.id}，不访问用户传入的 URL。
        String[] parts = uri.getRawPath().split("/");
        if (parts.length < 4 || parts.length > 5 || !parts[1].matches("[A-Za-z]{2}")
                || !"playlist".equals(parts[2]) || !parts[parts.length - 1].matches("pl\\.[A-Za-z0-9._-]{1,160}")) {
            throw new IllegalArgumentException("无法识别 Apple Music 歌单 ID");
        }
        return new CatalogPlaylist(parts[1].toLowerCase(Locale.ROOT), parts[parts.length - 1]);
    }

    public List<Playlist> listLibrary(String developerToken, String userToken) throws IOException {
        requireUserToken(userToken);
        List<Playlist> playlists = new ArrayList<>();
        for (JsonNode row : all("/v1/me/library/playlists", developerToken, userToken)) {
            String id = row.path("id").asText("");
            String name = row.path("attributes").path("name").asText("");
            if (id.matches("[A-Za-z0-9._-]{1,200}") && !name.isBlank()) {
                playlists.add(new Playlist(id, name));
            }
        }
        return List.copyOf(playlists);
    }

    public List<ExternalImportService.Track> catalogTracks(String link, String developerToken) throws IOException {
        CatalogPlaylist playlist = parseShareLink(link);
        return tracks(all("/v1/catalog/" + playlist.storefront() + "/playlists/" + playlist.id() + "/tracks",
                developerToken, null));
    }

    public List<ExternalImportService.Track> libraryTracks(String id, String developerToken, String userToken)
            throws IOException {
        requireUserToken(userToken);
        if (id == null || !id.matches("[A-Za-z0-9._-]{1,200}")) {
            throw new IllegalArgumentException("无效的 Apple Music 资料库歌单 ID");
        }
        return tracks(all("/v1/me/library/playlists/" + id + "/tracks", developerToken, userToken));
    }

    private static List<ExternalImportService.Track> tracks(List<JsonNode> rows) throws IOException {
        List<ExternalImportService.Track> result = new ArrayList<>();
        for (JsonNode row : rows) {
            String type = row.path("type").asText("");
            if (!"songs".equals(type) && !"library-songs".equals(type)) continue;
            JsonNode a = row.path("attributes");
            String title = a.path("name").asText("").trim();
            String artist = a.path("artistName").asText("").trim();
            if (title.isBlank() || artist.isBlank() || title.length() > 1024 || artist.length() > 1024) {
                throw new IOException("Apple Music 返回不完整或过长的歌曲元数据");
            }
            // library-song 的 i.* 是用户资料库 ID，不得冒充全局目录歌曲 ID。
            String id = "songs".equals(type) ? row.path("id").asText("")
                    : a.path("playParams").path("catalogId").asText("");
            if (!id.matches("[0-9]{1,18}")) id = "";
            String album = a.path("albumName").asText("");
            if (album.length() > 1024) throw new IOException("Apple Music 专辑元数据过长");
            int durationMs = Math.max(0, a.path("durationInMillis").asInt(0));
            result.add(new ExternalImportService.Track(id, title, artist, album, durationMs));
        }
        return List.copyOf(result);
    }

    private static void requireUserToken(String token) {
        if (token == null || token.isBlank()) throw new IllegalArgumentException("私人歌单需要用户授权的 Music User Token");
    }

    private static boolean validToken(String token) {
        return token != null && !token.isBlank() && token.length() <= 8192
                && token.chars().allMatch(c -> c >= 33 && c <= 126);
    }

    private static List<JsonNode> all(String path, String developerToken, String userToken) throws IOException {
        if (!validToken(developerToken)) throw new IOException("Apple Music 导入尚未配置有效开发者令牌");
        if (userToken != null && !validToken(userToken)) throw new IllegalArgumentException("无效的 Music User Token");
        String next = path;
        Set<String> visited = new HashSet<>();
        List<JsonNode> rows = new ArrayList<>();
        int bytesRead = 0;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        for (int page = 0; page < MAX_PAGES; page++) {
            // 只接受 Apple 返回的同一资源分页路径，永远不向外部主机发送凭据。
            URI uri;
            try { uri = URI.create(next); }
            catch (IllegalArgumentException e) { throw new IOException("Apple Music 分页无效"); }
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawFragment() != null
                    || !path.equals(uri.getRawPath()) || !visited.add(next)) {
                throw new IOException("Apple Music 分页无效");
            }
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(API + next))
                    .timeout(Duration.ofSeconds(15)).header("Accept", "application/json")
                    .header("User-Agent", "NekoMusic-AppleImport/1.0")
                    .header("Authorization", "Bearer " + developerToken);
            if (userToken != null) builder.header("Music-User-Token", userToken);
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new IOException("Apple Music 列表读取超时");
            var future = HTTP.sendAsync(builder.GET().build(), info -> new BoundedBodySubscriber());
            HttpResponse<byte[]> response;
            try {
                response = future.get(Math.min(remaining, TimeUnit.SECONDS.toNanos(15)), TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new IOException("Apple Music 请求已中断");
            } catch (TimeoutException | ExecutionException e) {
                future.cancel(true);
                throw new IOException("Apple Music 请求失败或超时");
            }
            if (userToken != null && (response.statusCode() == 401 || response.statusCode() == 403)) {
                throw new AuthorizationRequiredException();
            }
            if (response.statusCode() != 200) {
                throw new IOException(switch (response.statusCode()) {
                    case 401, 403 -> "Apple Music 授权无效或权限不足";
                    case 404 -> "Apple Music 歌单不存在或不可访问";
                    case 429 -> "Apple Music 请求过于频繁，请稍后重试";
                    default -> "Apple Music 元数据服务暂不可用";
                });
            }
            byte[] bytes = response.body();
            bytesRead += bytes.length;
            if (bytesRead > MAX_TOTAL_BODY) throw new IOException("Apple Music 列表响应过大");
            JsonNode json;
            try { json = JSON.readTree(bytes); }
            catch (IOException e) { throw new IOException("Apple Music 元数据格式无效"); }
            if (json == null || !json.path("data").isArray()) throw new IOException("Apple Music 元数据格式无效");
            for (JsonNode row : json.path("data")) {
                if (rows.size() >= MAX_ITEMS) throw new IOException("Apple Music 列表过大，请分批导入");
                rows.add(row);
            }
            next = json.path("next").asText("");
            if (next.isBlank()) return List.copyOf(rows);
        }
        throw new IOException("Apple Music 分页超出限制，请分批导入");
    }

    /** 对完整响应体限额，不让慢响应或异常分页长期占用导入线程。 */
    private static final class BoundedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;

        @Override public CompletionStage<byte[]> getBody() { return result; }
        @Override public void onSubscribe(Flow.Subscription value) {
            if (subscription != null) { value.cancel(); return; }
            subscription = value;
            subscription.request(1);
        }
        @Override public void onNext(List<ByteBuffer> buffers) {
            if (result.isDone()) return;
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > MAX_BODY - bytes.size()) {
                    subscription.cancel();
                    result.completeExceptionally(new IOException("Apple Music 响应过大"));
                    return;
                }
                byte[] chunk = new byte[buffer.remaining()];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }
        @Override public void onError(Throwable error) { result.completeExceptionally(error); }
        @Override public void onComplete() { result.complete(bytes.toByteArray()); }
    }
}
