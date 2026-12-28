package com.neko.music.config;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.Set;

/** 数据库仅保存加密后的 MusicKit 私钥，解密密钥与站点数据一同持久化。 */
public final class AppleMusicKeyStore {
    public static final AppleMusicKeyStore INSTANCE = new AppleMusicKeyStore(Path.of(".neko-secrets"));
    private final Path directory;
    private final SecureRandom random = new SecureRandom();

    AppleMusicKeyStore(Path directory) {
        this.directory = directory;
    }

    public String seal(String pem) throws IOException, GeneralSecurityException {
        String text = pem.trim();
        String begin = "-----BEGIN PRIVATE KEY-----";
        String end = "-----END PRIVATE KEY-----";
        if (text.length() > 8192 || !text.startsWith(begin) || !text.endsWith(end)) {
            throw new IllegalArgumentException("需要 Apple MusicKit 的 .p8 文件");
        }
        byte[] der = Base64.getDecoder().decode(text.substring(begin.length(), text.length() - end.length())
                .replaceAll("\\s", ""));
        parse(der);
        byte[] nonce = new byte[12];
        random.nextBytes(nonce);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(true), new GCMParameterSpec(128, nonce));
        byte[] ciphertext = cipher.doFinal(der);
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + ciphertext.length)
                .put(nonce).put(ciphertext).array());
    }

    PrivateKey open(String sealed) throws GeneralSecurityException, IOException {
        byte[] bytes = Base64.getDecoder().decode(sealed);
        if (bytes.length < 28) throw new GeneralSecurityException("私钥数据不完整");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(false), new GCMParameterSpec(128, bytes, 0, 12));
        return parse(cipher.doFinal(bytes, 12, bytes.length - 12));
    }

    private static PrivateKey parse(byte[] der) throws GeneralSecurityException {
        PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
        if (!(key instanceof ECPrivateKey ec) || ec.getParams().getOrder().bitLength() != 256) {
            throw new GeneralSecurityException("需要 P-256 私钥");
        }
        return key;
    }

    private synchronized SecretKeySpec wrappingKey(boolean create) throws IOException {
        Path file = directory.resolve("apple-music.key");
        if (create && Files.notExists(file)) {
            var permissions = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
            Files.createDirectories(directory,
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            byte[] key = new byte[32];
            random.nextBytes(key);
            try (var out = FileChannel.open(file,
                    Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), permissions)) {
                ByteBuffer bytes = ByteBuffer.wrap(key);
                while (bytes.hasRemaining()) out.write(bytes);
                out.force(true);
            }
        }
        byte[] key = Files.readAllBytes(file);
        if (key.length != 32) throw new IOException("无法读取本机密钥");
        return new SecretKeySpec(key, "AES");
    }
}
