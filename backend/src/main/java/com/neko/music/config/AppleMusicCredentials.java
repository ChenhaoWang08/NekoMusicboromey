package com.neko.music.config;

import com.fasterxml.jackson.databind.JsonNode;
import io.jsonwebtoken.Jwts;

import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 站点设置的不可变快照。服务端与网页分别签发令牌，网页令牌只对管理员指定的来源有效。 */
public final class AppleMusicCredentials {
    public static final int LIFETIME_SECONDS = 900;
    private final String teamId;
    private final String keyId;
    private final String origin;
    private final PrivateKey privateKey;

    AppleMusicCredentials(String teamId, String keyId, String origin, PrivateKey privateKey) {
        this.teamId = teamId;
        this.keyId = keyId;
        this.origin = origin;
        this.privateKey = privateKey;
    }

    static AppleMusicCredentials load(JsonNode settings) throws GeneralSecurityException, IOException {
        String team = settings.path("team_id").asText("").trim();
        String kid = settings.path("key_id").asText("").trim();
        String key = settings.path("private_key").asText("");
        if (team.isEmpty() || kid.isEmpty() || key.isBlank()) return null;
        return new AppleMusicCredentials(team, kid, settings.path("web_origin").asText(""),
                AppleMusicKeyStore.INSTANCE.open(key));
    }

    public static String normalizeOrigin(String value) {
        if (value.isBlank()) return "";
        URI uri = URI.create(value.trim());
        String host = uri.getHost();
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        boolean local = "http".equalsIgnoreCase(uri.getScheme()) &&
                ("localhost".equals(host) || "127.0.0.1".equals(host) || "[::1]".equals(host));
        int port = uri.getPort();
        if ((!https && !local) || host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !List.of("", "/").contains(uri.getRawPath())
                || port > 65535 || port == 0) {
            throw new IllegalArgumentException("无效的网页来源");
        }
        return (https ? "https://" : "http://") + host.toLowerCase(Locale.ROOT)
                + (port < 0 || port == (https ? 443 : 80) ? "" : ":" + port);
    }

    public boolean webEnabled() {
        return !origin.isBlank();
    }

    public String forWeb(String requestOrigin) {
        if (!webEnabled() || !origin.equals(requestOrigin)) {
            throw new IllegalArgumentException("当前网页地址未获准使用 Apple Music 授权");
        }
        return issue(true);
    }

    public String forServer() {
        return issue(false);
    }

    private String issue(boolean web) {
        Instant now = Instant.now();
        var builder = Jwts.builder().header().keyId(keyId).and()
                .issuer(teamId).issuedAt(Date.from(now)).expiration(Date.from(now.plusSeconds(LIFETIME_SECONDS)));
        if (web) builder.claim("origin", List.of(origin));
        return builder.signWith(privateKey, Jwts.SIG.ES256).compact();
    }
}
