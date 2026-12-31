package com.neko.music.service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 每个房间一个带绝对过期时间的哈希，播放进度和成员变更无需重写整个歌单。 */
public final class RedisListenTogetherStore implements ListenTogetherService.Store {
    private static final String PREFIX = "listen:room:";
    private static final String SAVE = """
            if ARGV[3] ~= '' then
                redis.call('HSET', KEYS[1], 'playlist', ARGV[3])
            elseif redis.call('HEXISTS', KEYS[1], 'playlist') == 0 then
                return 0
            end
            redis.call('HSET', KEYS[1], 'state', ARGV[1])
            return redis.call('PEXPIREAT', KEYS[1], ARGV[2])
            """;
    private final RedisService redis;

    public RedisListenTogetherStore(RedisService redis) {
        this.redis = redis;
    }

    @Override
    public boolean putIfAbsent(String key, String value, int ttlSeconds) {
        return redis.setIfAbsentWithExpiry(key, value, ttlSeconds);
    }

    @Override
    public String take(String key) {
        return redis.getDel(key);
    }

    @Override
    public Set<String> roomTokens() {
        return redis.scanKeys(PREFIX + "*").stream()
                .map(key -> key.substring(PREFIX.length()))
                .collect(Collectors.toSet());
    }

    @Override
    public ListenTogetherService.StoredRoom readRoom(String token) {
        List<Object> fields = redis.evalMulti("""
                if redis.call('TYPE', KEYS[1]).ok ~= 'hash' then return {} end
                return redis.call('HMGET', KEYS[1], 'state', 'playlist')
                """, new String[]{PREFIX + token}, new String[0]);
        if (fields == null) {
            throw new IllegalStateException("读取一起听房间失败");
        }
        if (fields.size() != 2 || fields.get(0) == null || fields.get(1) == null) {
            return null;
        }
        return new ListenTogetherService.StoredRoom((String) fields.get(0), (String) fields.get(1));
    }

    @Override
    public boolean saveRoom(String token, String state, String playlist, long expiresAt) {
        Object result = redis.eval(SAVE, new String[]{PREFIX + token},
                new String[]{state, Long.toString(expiresAt), playlist == null ? "" : playlist});
        if (result == null) {
            throw new IllegalStateException("写入一起听房间失败");
        }
        return Long.valueOf(1).equals(result);
    }

    @Override
    public boolean deleteRoom(String token) {
        return redis.eval("return redis.call('DEL', KEYS[1])",
                new String[]{PREFIX + token}, new String[0]) != null;
    }
}
