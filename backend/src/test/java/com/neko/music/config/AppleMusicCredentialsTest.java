package com.neko.music.config;

import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AppleMusicCredentialsTest {
    @Test
    void persistsOnlySealedKeyAndRestrictsWebToken(@TempDir Path directory) throws Exception {
        var pair = Jwts.SIG.ES256.keyPair().build();
        String body = Base64.getMimeEncoder().encodeToString(pair.getPrivate().getEncoded());
        String pem = "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----";
        var store = new AppleMusicKeyStore(directory);
        String sealed = store.seal(pem);
        assertFalse(sealed.contains(body));
        assertNotEquals(sealed, store.seal(pem));
        assertThrows(IOException.class, () -> new AppleMusicKeyStore(directory.resolve("missing")).open(sealed));
        var key = new AppleMusicKeyStore(directory).open(sealed);
        assertArrayEquals(pair.getPrivate().getEncoded(), key.getEncoded());

        String origin = "https://music.example.com";
        var credentials = new AppleMusicCredentials("ABCDE12345", "12345ABCDE", origin, key);
        var parser = Jwts.parser().verifyWith(pair.getPublic()).build();
        var web = parser.parseSignedClaims(credentials.forWeb(origin));
        assertEquals("ES256", web.getHeader().getAlgorithm());
        assertEquals("12345ABCDE", web.getHeader().getKeyId());
        assertEquals("ABCDE12345", web.getPayload().getIssuer());
        assertEquals(List.of(origin), web.getPayload().get("origin"));
        assertEquals(AppleMusicCredentials.LIFETIME_SECONDS * 1000L,
                web.getPayload().getExpiration().getTime() - web.getPayload().getIssuedAt().getTime());
        assertFalse(parser.parseSignedClaims(credentials.forServer()).getPayload().containsKey("origin"));
        assertThrows(IllegalArgumentException.class, () -> credentials.forWeb(null));
        assertThrows(IllegalArgumentException.class, () -> credentials.forWeb(origin + ".invalid"));
        assertThrows(IllegalArgumentException.class, () -> credentials.forWeb("http://music.example.com"));
        assertThrows(IllegalArgumentException.class, () ->
                new AppleMusicCredentials("ABCDE12345", "12345ABCDE", "", key).forWeb(""));
    }

    @Test
    void rejectsInvalidKey(@TempDir Path directory) {
        var store = new AppleMusicKeyStore(directory);
        assertThrows(IllegalArgumentException.class, () -> store.seal("not a key"));
        assertThrows(GeneralSecurityException.class, () ->
                store.seal("-----BEGIN PRIVATE KEY-----\nYWJj\n-----END PRIVATE KEY-----"));
    }
}
