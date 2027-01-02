package com.neko.music.service;

import java.io.IOException;

/** 文件和工作进程测试使用独立曲目，无需连接曲库。 */
public final class SeparationFixture {
    public static MusicSeparationService.Job submit(int musicId) throws IOException {
        return MusicSeparationService.submit(musicId, true, id -> "中文");
    }

    public static MusicSeparationService.Result separate(int musicId) throws IOException {
        return MusicSeparationService.submit(musicId, false, id -> "中文").awaitResult();
    }
}
