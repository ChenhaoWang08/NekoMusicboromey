package com.neko.music.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.neko.music.Main;
import com.neko.music.util.HttpTransport;

import java.io.IOException;
import java.nio.ByteBuffer;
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
import java.util.regex.Pattern;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Apple Music official metadata API. Never retrieves previews, audio, artwork or arbitrary URLs. */
public final class AppleMusicPlaylistClient {
    public static final int MAX_TRACKS = 5000;
    private static final int MAX_PAGES = 100;
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private static final String HOST = "api.music.apple.com";
    private static final URI BASE = URI.create("https://" + HOST);
    private static final Pattern CATALOG_ID = Pattern.compile("pl\\.[A-Za-z0-9_-]{1,200}");
    private static final Pattern LIBRARY_ID = Pattern.compile("[A-Za-z0-9._~-]{1,220}");
    private static final Pattern REGION = Pattern.compile("[a-z]{2}");
    private final HttpClient client = HttpTransport.createWithoutRedirects(Duration.ofSeconds(8));

    public record PlaylistRef(String id, String name) {}
    public record Track(String id, String title, String artist, String album, long durationMs) {}
    public record Playlist(String id, String name, List<Track> tracks, int skipped) {}
    private record CatalogRef(String storefront, String id) {}

    public static boolean enabled() {
        return Boolean.parseBoolean(Main.getConfigManager().effectiveValue("apple_music.enabled").orElse("false"));
    }

    public static String serverToken() {
        return Main.getConfigManager().effectiveValue("apple_music.developer_token").orElse("").trim();
    }

    public static boolean configured() {
        return enabled() && validToken(serverToken());
    }

    private static boolean validToken(String token) {
        return token != null && token.length() >= 16 && token.length() <= 8192
                && token.chars().allMatch(ch -> ch > 32 && ch < 127);
    }

    private static CatalogRef parseCatalog(String input, String storefront) {
        if (input == null || input.isBlank() || input.length() > 2048) {
            throw new IllegalArgumentException("Apple Music playlist link or ID required");
        }
        String value = input.trim();
        if (CATALOG_ID.matcher(value).matches()) {
            String region = storefront == null ? "" : storefront.trim().toLowerCase(Locale.ROOT);
            if (!REGION.matcher(region).matches()) {
                throw new IllegalArgumentException("Storefront required for a playlist ID");
            }
            return new CatalogRef(region, value);
        }
        URI share;
        try { share = URI.create(value); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Invalid Apple Music playlist link"); }
        if (!"https".equalsIgnoreCase(share.getScheme()) || !"music.apple.com".equalsIgnoreCase(share.getHost())
                || share.getUserInfo() != null || (share.getPort() != -1 && share.getPort() != 443)) {
            throw new IllegalArgumentException("Only https://music.apple.com playlist links are supported");
        }
        String rawPath = share.getPath();
        if (rawPath == null) throw new IllegalArgumentException("Invalid Apple Music playlist link");
        String[] segments = rawPath.split("/");
        if (segments.length < 4 || segments.length > 5 || !"playlist".equals(segments[2])) {
            throw new IllegalArgumentException("Invalid Apple Music playlist link");
        }
        String region = segments[1].toLowerCase(Locale.ROOT);
        String id = segments[segments.length - 1];
        if (!REGION.matcher(region).matches() || !CATALOG_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid Apple Music playlist region or ID");
        }
        return new CatalogRef(region, id);
    }

    private static String libraryId(String id) {
        if (id == null || !LIBRARY_ID.matcher(id).matches() || ".".equals(id) || "..".equals(id)) {
            throw new IllegalArgumentException("Invalid Apple Music library playlist ID");
        }
        return id;
    }

    public Playlist fetchCatalog(String input, String storefront) throws IOException {
        CatalogRef ref = parseCatalog(input, storefront);
        String path = "/v1/catalog/" + ref.storefront() + "/playlists/" + ref.id();
        String token = requireDeveloperToken();
        return fetchPlaylist(path, ref.id(), token, null);
    }

    public List<PlaylistRef> listLibrary(String userToken) throws IOException {
        String token = requireDeveloperToken();
        requireUserToken(userToken);
        String path = "/v1/me/library/playlists";
        List<PlaylistRef> result = new ArrayList<>();
        for (JsonNode item : pages(path, token, userToken, 5000)) {
            if (!"library-playlists".equals(item.path("type").asText())) continue;
            String id = item.path("id").asText("");
            String name = field(item.path("attributes"), "name", 255);
            if (LIBRARY_ID.matcher(id).matches() && !".".equals(id) && !"..".equals(id) && !name.isBlank()) {
                result.add(new PlaylistRef(id, name));
            }
        }
        return List.copyOf(result);
    }

    public Playlist fetchLibrary(String id, String userToken) throws IOException {
        String token = requireDeveloperToken();
        requireUserToken(userToken);
        String safeId = libraryId(id);
        return fetchPlaylist("/v1/me/library/playlists/" + safeId, safeId, token, userToken);
    }

    private Playlist fetchPlaylist(String path, String id, String token, String userToken) throws IOException {
        JsonNode data = get(BASE.resolve(path), token, userToken).path("data");
        if (!data.isArray() || data.isEmpty()) throw new IOException("Apple Music playlist not found or inaccessible");
        String name = field(data.get(0).path("attributes"), "name", 255);
        if (name.isBlank()) throw new IOException("Apple Music playlist metadata is incomplete");
        List<Track> result = new ArrayList<>();
        int skipped = 0;
        for (JsonNode item : pages(path + "/tracks", token, userToken, MAX_TRACKS)) {
            String type = item.path("type").asText("");
            JsonNode attr = item.path("attributes");
            String songId = item.path("id").asText("");
            String title = field(attr, "name", 512);
            String artist = field(attr, "artistName", 512);
            if (!("songs".equals(type) || "library-songs".equals(type))
                    || !LIBRARY_ID.matcher(songId).matches() || title.isBlank() || artist.isBlank()) {
                skipped++;
                continue;
            }
            result.add(new Track(songId, title, artist, field(attr, "albumName", 512),
                    Math.max(0, attr.path("durationInMillis").asLong(0))));
        }
        return new Playlist(id, name, List.copyOf(result), skipped);
    }

    private static String field(JsonNode attr, String key, int max) {
        JsonNode node = attr.path(key);
        if (!node.isTextual()) return "";
        String value = node.asText().trim();
        return value.length() <= max ? value : "";
    }

    private List<JsonNode> pages(String path, String token, String userToken, int max) throws IOException {
        List<JsonNode> out = new ArrayList<>();
        Set<URI> seen = new HashSet<>();
        URI next = BASE.resolve(path + "?limit=100");
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        for (int page = 0; next != null; page++) {
            if (page >= MAX_PAGES || System.nanoTime() > deadline || !seen.add(next)) {
                throw new IOException("Apple Music pagination limit or repeated page");
            }
            JsonNode body = get(next, token, userToken);
            JsonNode data = body.path("data");
            if (!data.isArray()) throw new IOException("Invalid Apple Music metadata response");
            for (JsonNode item : data) {
                if (out.size() >= max) throw new IOException("Apple Music playlist exceeds import limit (" + max + ")");
                // Retain only the metadata needed by the importer; no artwork, previews or URLs.
                var clean = Main.getObjectMapper().createObjectNode();
                clean.put("id", item.path("id").asText(""));
                clean.put("type", item.path("type").asText(""));
                var attr = clean.putObject("attributes");
                attr.put("name", field(item.path("attributes"), "name", 512));
                attr.put("artistName", field(item.path("attributes"), "artistName", 512));
                attr.put("albumName", field(item.path("attributes"), "albumName", 512));
                attr.put("durationInMillis", item.path("attributes").path("durationInMillis").asLong(0));
                out.add(clean);
            }
            JsonNode cursor = body.path("next");
            if (cursor.isMissingNode() || cursor.isNull() || (cursor.isTextual() && cursor.asText().isBlank())) {
                next = null;
            } else {
                if (!cursor.isTextual() || cursor.asText().length() > 2048) throw new IOException("Invalid Apple Music pagination");
                try { next = BASE.resolve(cursor.asText()); }
                catch (IllegalArgumentException e) { throw new IOException("Invalid Apple Music pagination"); }
                if (!allowed(next) || !path.equals(next.getPath())) {
                    throw new IOException("Unexpected Apple Music pagination target");
                }
            }
        }
        return out;
    }

    private static boolean allowed(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && HOST.equalsIgnoreCase(uri.getHost())
                && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                && uri.getFragment() == null && uri.getPath() != null && uri.getPath().startsWith("/v1/");
    }

    private JsonNode get(URI uri, String developer, String userToken) throws IOException {
        if (!allowed(uri)) throw new IOException("Invalid Apple Music API destination");
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + developer).header("Accept", "application/json")
                .header("User-Agent", "NekoMusic-Server/1.0").GET();
        if (userToken != null) builder.header("Music-User-Token", userToken);
        HttpRequest request = builder.build();
        HttpTransport.requireAllowedTarget(request, Set.of(HOST));
        var pending = client.sendAsync(request, ignored -> limitedBody());
        HttpResponse<byte[]> response;
        try {
            response = pending.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new IOException("Apple Music request interrupted");
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            pending.cancel(true);
            throw new IOException("Apple Music API unavailable");
        }
        if (response.statusCode() != 200) {
            // Never forward upstream error bodies, request headers or credentials.
            throw new IOException("Apple Music API HTTP " + response.statusCode());
        }
        try {
            JsonNode json = Main.getObjectMapper().readTree(response.body());
            if (json == null || !json.isObject()) throw new IOException("Invalid Apple Music metadata response");
            return json;
        } catch (IOException e) { throw new IOException("Invalid Apple Music metadata response"); }
    }

    /** Limit before buffering, not after a potentially unbounded upstream response. */
    private static HttpResponse.BodySubscriber<byte[]> limitedBody() {
        HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        return new HttpResponse.BodySubscriber<>() {
            private Flow.Subscription subscription;
            private long received;
            private boolean closed;

            @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
            @Override public void onSubscribe(Flow.Subscription value) {
                subscription = value;
                delegate.onSubscribe(value);
            }
            @Override public void onNext(List<ByteBuffer> buffers) {
                if (closed) return;
                for (ByteBuffer buffer : buffers) {
                    received += buffer.remaining();
                    if (received > MAX_RESPONSE_BYTES) {
                        closed = true;
                        subscription.cancel();
                        delegate.onError(new IOException("Apple Music metadata response too large"));
                        return;
                    }
                }
                delegate.onNext(buffers);
            }
            @Override public void onError(Throwable error) {
                if (!closed) { closed = true; delegate.onError(error); }
            }
            @Override public void onComplete() {
                if (!closed) { closed = true; delegate.onComplete(); }
            }
        };
    }

    private static String requireDeveloperToken() throws IOException {
        String token = serverToken();
        if (!enabled() || !validToken(token)) throw new IOException("Apple Music import is not configured");
        return token;
    }

    private static void requireUserToken(String token) {
        if (!validToken(token)) throw new IllegalArgumentException("Apple Music user authorization required");
    }
}
