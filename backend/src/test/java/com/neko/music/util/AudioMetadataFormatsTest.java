package com.neko.music.util;

import com.neko.music.util.EmbeddedCoverReader.Cover;
import org.jaudiotagger.audio.mp4.Mp4TagReader;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.mp4.Mp4FieldKey;
import org.jaudiotagger.tag.mp4.Mp4Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 覆盖上传入口支持的全部音频容器的元数据写入回归。
 */
class AudioMetadataFormatsTest {

    @TempDir
    Path tempDir;

    @Test
    void syncLibraryMetadata_supportsAllAudioFormats() throws Exception {
        assumeTrue(hasFfmpeg(), "需要 ffmpeg");
        Path cover = writeCover();
        MusicAdMetadataPatcher.LibraryMetadata metadata = new MusicAdMetadataPatcher.LibraryMetadata(
                "统一标题", "统一歌手", "统一专辑", "[00:02.00]统一歌词", cover);

        List<Case> cases = List.of(
                new Case("sample.mp3", "libmp3lame", "mp3", true),
                new Case("sample.flac", "flac", "flac", true),
                new Case("sample.wav", "pcm_s16le", "wav", true),
                new Case("sample.m4a", "aac", "mp4", true),
                new Case("sample-eac3.m4a", "eac3", "mp4", true),
                new Case("sample-alac.m4a", "alac", "mp4", true),
                new Case("sample.aac", "aac", "adts", true),
                new Case("sample.ogg", "libvorbis", "ogg", true),
                new Case("sample.opus", "libopus", "ogg", true),
                new Case("sample.wma", "wmav2", "asf", true),
                new Case("sample.aiff", "pcm_s16be", "aiff", true),
                new Case("sample.wv", "wavpack", "wv", true),
                new Case("sample.caf", "pcm_s16be", "caf", false),
                new Case("sample.mka", "flac", "matroska", true),
                new Case("sample.webm", "libopus", "webm", false),
                new Case("sample.ac3", "ac3", "ac3", false),
                new Case("sample.eac3", "eac3", "eac3", false),
                // 裸码流 AC-3 升级版作为 E-AC-3 规范扩展名
                new Case("sample.ec3", "eac3", "eac3", false));

        int checked = 0;
        for (Case testCase : cases) {
            if (!createAudio(tempDir.resolve(testCase.fileName()), testCase.codec(), testCase.muxer())) {
                continue;
            }
            checked++;
            Path file = tempDir.resolve(testCase.fileName());
            MusicAdMetadataPatcher.patch(file);
            MusicAdMetadataPatcher.syncLibraryMetadata(file, metadata);

            AudioMediaProbe.Result probe = AudioMediaProbe.detectAndValidate(
                    file, extension(testCase.fileName()));
            assertTrue(probe.valid(), testCase.fileName() + ": " + probe.errorMessage());
            assertTrue(decodes(file), testCase.fileName() + " 解码失败");

            if (testCase.embeddedCover()) {
                Cover embedded = EmbeddedCoverReader.read(file).orElse(null);
                assertNotNull(embedded, testCase.fileName() + " 未读到内嵌封面");
                assertEquals("image/png", embedded.mime(), testCase.fileName());
            }
        }
        assertTrue(checked >= 10, "ffmpeg 可用格式过少: " + checked);

        assertMp4Tags(tempDir.resolve("sample-eac3.m4a"));
        assertOggTags(tempDir.resolve("sample.opus"));
        assertApeTags(tempDir.resolve("sample.wv"));
    }

    @Test
    void patch_m4a_writesAdTagsWithoutParsingAudioHeader(@TempDir Path dir) throws Exception {
        assumeTrue(hasFfmpeg(), "需要 ffmpeg");
        Path file = dir.resolve("patch-eac3.m4a");
        assumeTrue(createAudio(file, "eac3", "mp4"));

        Mp4Tag seed = new Mp4Tag();
        seed.setField(FieldKey.TITLE, "原始标题");
        new org.jaudiotagger.audio.mp4.Mp4TagWriter(file.toString()).write(seed, file);

        MusicAdMetadataPatcher.patch(file);

        Mp4Tag tag = new Mp4TagReader().read(file);
        assertEquals("原始标题", tag.getFirst(FieldKey.TITLE));
        assertEquals(MusicAdMetadataPatcher.COMMENT, tag.getFirst(FieldKey.COMMENT));
        assertEquals(MusicAdMetadataPatcher.ORGANIZATION, tag.getFirst(Mp4FieldKey.LABEL));
        assertEquals(MusicAdMetadataPatcher.PUBLISHER, tag.getFirst(Mp4FieldKey.MM_PUBLISHER));
        assertTrue(MusicAdMetadataPatcher.hasBannerFirstLine(tag.getFirst(FieldKey.LYRICS)));
    }

    @Test
    void embedCoverOnly_supportsM4aEac3AacWavPackAndMatroska(@TempDir Path dir) throws Exception {
        assumeTrue(hasFfmpeg(), "需要 ffmpeg");
        Path cover = writeCover();
        List<Case> cases = List.of(
                new Case("cover-eac3.m4a", "eac3", "mp4", true),
                new Case("cover.aac", "aac", "adts", true),
                new Case("cover.wv", "wavpack", "wv", true),
                new Case("cover.mka", "flac", "matroska", true));
        for (Case testCase : cases) {
            Path file = dir.resolve(testCase.fileName());
            assumeTrue(createAudio(file, testCase.codec(), testCase.muxer()),
                    "ffmpeg 无法生成 " + testCase.fileName());
            MusicAdMetadataPatcher.embedCoverOnly(file, cover);
            assertNotNull(EmbeddedCoverReader.read(file).orElse(null),
                    testCase.fileName() + " 未读到封面");
            assertTrue(AudioMediaProbe.detectAndValidate(
                    file, extension(testCase.fileName())).valid(),
                    testCase.fileName() + " 写入封面后被误判为视频");
        }
    }

    private static void assertMp4Tags(Path file) throws Exception {
        Mp4Tag tag = new Mp4TagReader().read(file);
        assertEquals("统一标题", tag.getFirst(FieldKey.TITLE));
        assertEquals("统一歌手", tag.getFirst(FieldKey.ARTIST));
        assertEquals("统一专辑", tag.getFirst(FieldKey.ALBUM));
        assertTrue(MusicAdMetadataPatcher.hasBannerFirstLine(tag.getFirst(FieldKey.LYRICS)));
        assertTrue(tag.getFirst(FieldKey.LYRICS).contains("[00:02.00]统一歌词"));
        assertNotNull(tag.getFirstArtwork());
    }

    private static void assertOggTags(Path file) throws Exception {
        OggComment.Comments comments = OggComment.read(file);
        assertEquals("统一标题", comments.getFirst("TITLE"));
        assertEquals("统一歌手", comments.getFirst("ARTIST"));
        assertEquals("统一专辑", comments.getFirst("ALBUM"));
        assertTrue(MusicAdMetadataPatcher.hasBannerFirstLine(comments.getFirst("LYRICS")));
        assertTrue(comments.getFirst("LYRICS").contains("[00:02.00]统一歌词"));
        String comment = comments.getFirst("COMMENT");
        if (comment == null) {
            // FFmpeg 的 Ogg/Opus muxer 会把 Vorbis COMMENT 写成 DESCRIPTION。
            comment = comments.getFirst("DESCRIPTION");
        }
        assertNotNull(comment);
        assertFalse(comment.isBlank());
    }

    private static void assertApeTags(Path file) throws Exception {
        ApeTag.Tag tag = ApeTag.read(file);
        assertEquals("统一标题", tag.getFirst("Title"));
        assertEquals("统一歌手", tag.getFirst("Artist"));
        assertEquals("统一专辑", tag.getFirst("Album"));
        assertEquals(MusicAdMetadataPatcher.COMMENT, tag.getFirst("Comment"));
        assertNotNull(tag.getBinary("Cover Art (Front)"));
    }

    private Path writeCover() throws Exception {
        Path cover = tempDir.resolve("cover.png");
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), "png", cover.toFile());
        return cover;
    }

    private static boolean createAudio(Path file, String codec, String muxer) {
        try {
            Process process = new ProcessBuilder(
                    "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
                    "-f", "lavfi", "-i", "sine=frequency=440:duration=0.2",
                    "-c:a", codec, "-f", muxer, file.toString())
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return false;
            }
            return Files.size(file) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean decodes(Path file) throws Exception {
        Process process = new ProcessBuilder(
                "ffmpeg", "-v", "error", "-i", file.toString(), "-f", "null", "-")
                .redirectErrorStream(true)
                .start();
        return process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0;
    }

    private static String extension(String fileName) {
        return fileName.substring(fileName.lastIndexOf('.') + 1);
    }

    private static boolean hasFfmpeg() {
        try {
            Process process = new ProcessBuilder("ffmpeg", "-version").start();
            return process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private record Case(String fileName, String codec, String muxer, boolean embeddedCover) {
    }
}
