package com.neko.music.util;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.exceptions.CannotReadException;
import org.jaudiotagger.audio.exceptions.InvalidAudioFrameException;
import org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture;
import org.jaudiotagger.audio.mp4.Mp4TagReader;
import org.jaudiotagger.audio.mp4.Mp4TagWriter;
import org.jaudiotagger.audio.wav.WavOptions;
import org.jaudiotagger.audio.wav.WavSaveOptions;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.TagOptionSingleton;
import org.jaudiotagger.tag.TagException;
import org.jaudiotagger.tag.flac.FlacTag;
import org.jaudiotagger.tag.images.Artwork;
import org.jaudiotagger.tag.images.ArtworkFactory;
import org.jaudiotagger.tag.id3.AbstractID3v2Tag;
import org.jaudiotagger.tag.id3.AbstractID3v2Frame;
import org.jaudiotagger.tag.id3.ID3v22Tag;
import org.jaudiotagger.tag.id3.ID3v23Frame;
import org.jaudiotagger.tag.id3.ID3v23Tag;
import org.jaudiotagger.tag.id3.ID3v24Frame;
import org.jaudiotagger.tag.id3.ID3v24Frames;
import org.jaudiotagger.tag.id3.ID3v24Tag;
import org.jaudiotagger.tag.id3.Id3SupportingTag;
import org.jaudiotagger.tag.id3.framebody.FrameBodyCOMM;
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX;
import org.jaudiotagger.tag.id3.framebody.FrameBodyTPUB;
import org.jaudiotagger.tag.id3.framebody.FrameBodyUSLT;
import org.jaudiotagger.tag.mp4.Mp4FieldKey;
import org.jaudiotagger.tag.mp4.Mp4Tag;
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag;
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTagField;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 曲库音频标签写入：平台广告元数据 + 曲库元数据（标题/艺术家/专辑/歌词/封面）。
 *
 * <p>覆盖上传入口接受的所有音频容器：MP3 / FLAC / WAV / M4A（含 AC-3、E-AC-3 等
 * 非 AAC 音轨）/ AAC / OGG / Opus / WMA / AIFF / APE / WavPack / MKA / WebM / CAF。
 * 对没有标准嵌入标签的裸码流（AC-3、E-AC-3、DTS、TrueHD、MLP）直接跳过，
 * 由曲库元数据和独立封面兜底，不把无法写入当作错误。</p>
 * <ul>
 * <li>评论 / 发行方 / 出版者：删除旧值后写入平台文案（整段替换，不拼接）</li>
 * <li>内嵌歌词：在已有歌词正文最上方插入 LRC 横幅；无内嵌歌词则仅写入横幅；已含同首行则跳过</li>
 * <li>{@link #syncLibraryMetadata(Path, LibraryMetadata)}：按曲库数据重写标题/艺术家/专辑/歌词/封面，
 * 同时重新写入上述广告元数据，因此广告字段不会因重写而丢失</li>
 * </ul>
 */
public final class MusicAdMetadataPatcher {

    private static final Logger logger = LoggerFactory.getLogger(MusicAdMetadataPatcher.class);
    private static final Object WAV_TAG_OPTIONS_LOCK = new Object();
    private static final long FFMPEG_METADATA_TIMEOUT_SECONDS = 120L;

    public static final String COMMENT
            = "更多免费无损音乐就来Neko歌姬计划 https://music.nekocore.cn "
            + "For more free lossless music, visit Neko Cloud Music: https://music.nekocore.cn";

    public static final String ORGANIZATION = "Neko Music";
    public static final String PUBLISHER = "music.nekocore.cn";

    public static final String LYRICS_BANNER_FIRST
            = "[00:00.00]资源来自Neko歌姬计划 Resources from Neko Cloud Music";

    public static final String LYRICS_BANNER_SECOND
            = "[00:00.00]获取更多无损音乐https://music.nekocore.cn/ Get more lossless music at https://music.nekocore.cn/";

    public static final String LYRICS_BANNER = LYRICS_BANNER_FIRST + "\n" + LYRICS_BANNER_SECOND;

    private MusicAdMetadataPatcher() {
    }

    public static void patchQuietly(Path audioPath) {
        if (audioPath == null || !Files.isRegularFile(audioPath)) {
            return;
        }
        try {
            patch(audioPath);
            logger.info("已写入曲库广告元数据: {}", audioPath);
        } catch (Exception e) {
            logger.warn("写入曲库广告元数据失败 path={}: {}", audioPath, e.toString());
        }
    }

    public static void patch(Path audioPath) throws Exception {
        ensureUserWritable(audioPath);

        String format = formatOf(audioPath);
        switch (format) {
            case "wav" -> patchWav(audioPath);
            case "mp3" -> {
                try {
                    patchMp3(audioPath);
                } catch (CannotReadException | InvalidAudioFrameException e) {
                    patchMp4(audioPath);
                }
            }
            case "flac" -> {
                try {
                    patchFlac(audioPath);
                } catch (CannotReadException e) {
                    patchMp4(audioPath);
                }
            }
            case "m4a" -> patchMp4(audioPath);
            case "aiff", "wma" -> patchWithJTag(audioPath);
            case "aac" -> patchAac(audioPath);
            case "ape", "wv" -> patchApe(audioPath);
            case "ogg", "opus", "mka", "webm", "caf" ->
                    logger.debug("该格式由同步阶段统一写入元数据，跳过预写入: {}", audioPath);
            case "ac3", "eac3", "dts", "thd", "mlp" ->
                    logger.debug("裸音频码流不支持内嵌标签，使用曲库元数据与独立封面: {}", audioPath);
            default -> logger.debug("音频格式不支持内嵌广告元数据: {}", audioPath);
        }
    }

    /** 曲库元数据快照；封面源仅为即将嵌入音频的临时文件，字段为空时保留音频内已有封面。 */
    public record LibraryMetadata(String title, String artist, String album, String lyrics, Path coverFile) {

    }

    /**
     * 写入标题 / 艺术家 / 专辑 / 内嵌歌词 / 内嵌封面，并保持广告元数据（评论、发行方、出版者、歌词横幅）。
     * 内嵌歌词整段以曲库正文为准重写，横幅始终位于最上方且不重复。
     */
    public static void syncLibraryMetadata(Path audioPath, LibraryMetadata metadata) throws Exception {
        ensureUserWritable(audioPath);

        String format = formatOf(audioPath);
        switch (format) {
            case "wav" -> withWavId3TagOptions(() -> {
                syncTaggedAudio(audioPath, metadata, false);
                return null;
            });
            case "flac" -> syncTaggedAudio(audioPath, metadata, true);
            case "mp3", "aiff", "wma" -> syncTaggedAudio(audioPath, metadata, false);
            case "m4a" -> syncMp4Audio(audioPath, metadata);
            case "aac" -> syncAacAudio(audioPath, metadata);
            case "ape", "wv" -> syncApeAudio(audioPath, metadata);
            case "ogg", "opus" -> syncOggAudio(audioPath, metadata);
            case "mka" -> syncMatroskaAudio(audioPath, metadata);
            case "webm", "caf" -> syncFfmpegMetadataOnly(audioPath, metadata);
            case "ac3", "eac3", "dts", "thd", "mlp" ->
                    logger.debug("裸音频码流不支持内嵌标签，保留曲库元数据与独立封面: {}", audioPath);
            default -> logger.debug("音频格式不支持内嵌标签，保留曲库元数据与独立封面: {}", audioPath);
        }
    }

    /**
     * @param flacLyrics true 时按 FLAC 约定写入 {@code lyrics}
     * 字段（deleteField(FieldKey.LYRICS) 在部分实现上不生效）
     */
    private static void syncTaggedAudio(Path path, LibraryMetadata metadata, boolean flacLyrics) throws Exception {
        AudioFile audio = AudioFileIO.read(path.toFile());
        Tag tag = audio.getTagOrCreateAndSetDefault();
        applyAdTags(tag);
        if (tag instanceof FlacTag flac && flacLyrics) {
            replaceFlacEmbeddedLyrics(flac, metadata.lyrics());
        } else {
            replaceEmbeddedLyrics(tag, metadata.lyrics());
        }
        setCoreTags(tag, metadata);
        setCoverArt(tag, metadata.coverFile());
        AudioFileIO.write(audio);
    }

    /**
     * 写入广告字段：评论、发行方、出版者。各格式自行选择字段，不触碰其他标签。
     */
    private static void applyAdTags(Tag tag) throws TagException {
        replaceComment(tag);
        AbstractID3v2Tag id3 = unwrapId3(tag);
        if (id3 != null) {
            replaceId3OrganizationAndPublisher(id3);
        } else if (tag instanceof FlacTag flac) {
            flac.setField("ORGANIZATION", ORGANIZATION);
            flac.setField("PUBLISHER", PUBLISHER);
        } else if (tag instanceof Mp4Tag mp4) {
            mp4.setField(Mp4FieldKey.LABEL, ORGANIZATION);
            mp4.setField(Mp4FieldKey.MM_PUBLISHER, PUBLISHER);
        } else if (tag instanceof VorbisCommentTag vorbis) {
            setCustomVorbisField(vorbis, "ORGANIZATION", ORGANIZATION);
            setCustomVorbisField(vorbis, "PUBLISHER", PUBLISHER);
        }
    }

    /** 仅替换音频内嵌封面，供审核事务在删除待审源图片前调用。 */
    public static void embedCoverOnly(Path audioPath, Path coverFile) throws Exception {
        if (audioPath == null || !Files.isRegularFile(audioPath)
                || coverFile == null || !Files.isRegularFile(coverFile)) {
            throw new IOException("音频或封面文件不存在");
        }
        ensureUserWritable(audioPath);
        String format = formatOf(audioPath);
        switch (format) {
            case "wav" -> withWavId3TagOptions(() -> {
                AudioFile audio = AudioFileIO.read(audioPath.toFile());
                setCoverArt(audio.getTagOrCreateAndSetDefault(), coverFile);
                AudioFileIO.write(audio);
                return null;
            });
            case "mp3", "flac", "aiff", "wma" -> {
                AudioFile audio = AudioFileIO.read(audioPath.toFile());
                setCoverArt(audio.getTagOrCreateAndSetDefault(), coverFile);
                AudioFileIO.write(audio);
            }
            case "m4a" -> {
                Mp4Tag tag = new Mp4TagReader().read(audioPath);
                setCoverArt(tag, coverFile);
                new Mp4TagWriter(audioPath.toString()).write(tag, audioPath);
            }
            case "aac" -> updateAacId3Tag(audioPath, null, coverFile, false);
            case "ape", "wv" -> updateApeCover(audioPath, coverFile);
            case "ogg", "opus" -> updateOggCover(audioPath, coverFile);
            case "mka" -> embedMatroskaCover(audioPath, coverFile);
            case "webm", "caf", "ac3", "eac3", "dts", "thd", "mlp" ->
                    logger.debug("容器不支持内嵌封面，保留独立封面: {}", audioPath);
            default -> logger.debug("音频格式不支持内嵌封面，保留独立封面: {}", audioPath);
        }
    }

    private static boolean isWav(Path path) {
        return "wav".equals(formatOf(path));
    }

    @FunctionalInterface
    private interface WavTagOperation<T> {
        T run() throws Exception;
    }

    /**
     * WAV 的封面/歌词保存在 ID3 chunk；临时切换 JAudiotagger 全局选项并串行执行，避免 INFO tag
     * 对 COVER_ART / LYRICS 的不支持导致同步失败，完成后恢复进程原设置。
     */
    private static <T> T withWavId3TagOptions(WavTagOperation<T> operation) throws Exception {
        synchronized (WAV_TAG_OPTIONS_LOCK) {
            TagOptionSingleton options = TagOptionSingleton.getInstance();
            WavOptions previousRead = options.getWavOptions();
            WavSaveOptions previousSave = options.getWavSaveOptions();
            try {
                options.setWavOptions(WavOptions.READ_ID3_ONLY);
                options.setWavSaveOptions(WavSaveOptions.SAVE_EXISTING_AND_ACTIVE);
                return operation.run();
            } finally {
                options.setWavOptions(previousRead);
                options.setWavSaveOptions(previousSave);
            }
        }
    }

    /**
     * 内嵌歌词整段替换为「横幅 + 曲库正文」。
     */
    private static void replaceEmbeddedLyrics(Tag tag, String lyricsBody) throws TagException {
        tag.deleteField(FieldKey.LYRICS);
        tag.setField(FieldKey.LYRICS, mergeLyricsWithBanner(stripBannerLines(lyricsBody)));
    }

    private static void replaceFlacEmbeddedLyrics(FlacTag flac, String lyricsBody) throws TagException {
        flac.deleteField("lyrics");
        flac.deleteField("LYRICS");
        flac.deleteField(FieldKey.LYRICS);
        flac.setField("lyrics", mergeLyricsWithBanner(stripBannerLines(lyricsBody)));
    }

    private static void setCoreTags(Tag tag, LibraryMetadata metadata) {
        setFieldIfPresent(tag, FieldKey.TITLE, metadata.title());
        setFieldIfPresent(tag, FieldKey.ARTIST, metadata.artist());
        setFieldIfPresent(tag, FieldKey.ALBUM, metadata.album());
    }

    private static void setFieldIfPresent(Tag tag, FieldKey key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        try {
            tag.setField(key, value.trim());
        } catch (Exception e) {
            logger.debug("写入标签失败 key={}: {}", key, e.toString());
        }
    }

    /** 内嵌封面：成功读取新图后再替换旧图，失败时向入库流程报告，禁止静默丢封面。 */
    private static void setCoverArt(Tag tag, Path coverFile) throws Exception {
        if (coverFile == null) {
            return;
        }
        if (!Files.isRegularFile(coverFile)) {
            throw new IOException("封面文件不存在: " + coverFile);
        }
        byte[] imageData = Files.readAllBytes(coverFile);
        String mime = EmbeddedCoverReader.sniffMime(imageData);
        if ("image/webp".equals(mime)) {
            if (tag instanceof FlacTag flac) {
                flac.deleteArtworkField();
                flac.setField(new MetadataBlockDataPicture(imageData, 3, mime, "", 0, 0, 0, 0));
            } else {
                // MP4/ASF/ID3 的封面字段不支持 WebP 时保留独立封面，不让整次元数据同步失败。
                logger.debug("当前容器不支持内嵌 WebP 封面，保留独立封面: {}", coverFile);
            }
            return;
        }
        if (mime == null) {
            logger.debug("无法识别封面格式，跳过内嵌封面: {}", coverFile);
            return;
        }
        Artwork artwork = ArtworkFactory.createArtworkFromFile(coverFile.toFile());
        tag.deleteArtworkField();
        tag.setField(artwork);
    }

    private static void patchWithJTag(Path path) throws Exception {
        AudioFile audio = AudioFileIO.read(path.toFile());
        Tag tag = audio.getTagOrCreateAndSetDefault();
        applyId3AdMetadata(tag);
        AudioFileIO.write(audio);
    }

    private static void patchAac(Path path) throws Exception {
        updateAacId3Tag(path, null, null, true);
    }

    private static void patchApe(Path path) throws Exception {
        ApeTag.Tag tag = ApeTag.read(path);
        applyApeAdMetadata(tag);
        ApeTag.write(path, tag);
    }

    private static void applyApeAdMetadata(ApeTag.Tag tag) {
        tag.set("Comment", COMMENT);
        tag.set("Organization", ORGANIZATION);
        tag.set("Publisher", PUBLISHER);
        String existing = tag.getFirst("Lyrics");
        if (!hasBannerFirstLine(existing)) {
            tag.set("Lyrics", mergeLyricsWithBanner(existing));
        }
    }

    private static void syncApeAudio(Path path, LibraryMetadata metadata) throws Exception {
        ApeTag.Tag tag = ApeTag.read(path);
        applyApeAdMetadata(tag);
        tag.set("Lyrics", mergeLyricsWithBanner(stripBannerLines(metadata.lyrics())));
        setApeTextIfPresent(tag, "Title", metadata.title());
        setApeTextIfPresent(tag, "Artist", metadata.artist());
        setApeTextIfPresent(tag, "Album", metadata.album());
        if (metadata.coverFile() != null) {
            byte[] imageData = readCoverBytes(metadata.coverFile());
            ApeTag.setCover(tag, imageData, EmbeddedCoverReader.sniffMime(imageData));
        }
        ApeTag.write(path, tag);
    }

    private static void setApeTextIfPresent(ApeTag.Tag tag, String key, String value) {
        if (value != null && !value.isBlank()) {
            tag.set(key, value.trim());
        }
    }

    private static void updateApeCover(Path path, Path coverFile) throws IOException {
        byte[] imageData = readCoverBytes(coverFile);
        ApeTag.Tag tag = ApeTag.read(path);
        ApeTag.setCover(tag, imageData, EmbeddedCoverReader.sniffMime(imageData));
        ApeTag.write(path, tag);
    }

    private static void patchMp3(Path path) throws Exception {
        AudioFile audio = AudioFileIO.read(path.toFile());
        Tag tag = audio.getTagOrCreateAndSetDefault();
        applyId3AdMetadata(tag);
        AudioFileIO.write(audio);
    }

    private static void patchFlac(Path path) throws Exception {
        AudioFile audio = AudioFileIO.read(path.toFile());
        Tag tag = audio.getTagOrCreateAndSetDefault();
        replaceComment(tag);
        if (tag instanceof FlacTag flacTag) {
            flacTag.setField("ORGANIZATION", ORGANIZATION);
            flacTag.setField("PUBLISHER", PUBLISHER);
            prependFlacEmbeddedLyrics(flacTag);
        } else {
            prependEmbeddedLyrics(tag);
        }
        AudioFileIO.write(audio);
    }

    private static void patchMp4(Path path) throws Exception {
        Mp4Tag mp4 = new Mp4TagReader().read(path);
        replaceComment(mp4);
        mp4.setField(Mp4FieldKey.LABEL, ORGANIZATION);
        mp4.setField(Mp4FieldKey.MM_PUBLISHER, PUBLISHER);
        prependMp4Lyrics(mp4);
        new Mp4TagWriter(path.toString()).write(mp4, path);
    }

    private static void syncMp4Audio(Path path, LibraryMetadata metadata) throws Exception {
        Mp4Tag mp4 = new Mp4TagReader().read(path);
        applyAdTags(mp4);
        replaceEmbeddedLyrics(mp4, metadata.lyrics());
        setCoreTags(mp4, metadata);
        setCoverArt(mp4, metadata.coverFile());
        new Mp4TagWriter(path.toString()).write(mp4, path);
    }

    private static void patchWav(Path path) throws Exception {
        String ffmpeg = findFfmpeg();
        if (ffmpeg != null) {
            try {
                patchWavWithFfmpeg(path, ffmpeg);
                return;
            } catch (Exception e) {
                logger.debug("WAV ffmpeg 元数据写入失败，回退 ID3: {}", e.toString());
            }
        }
        patchWavId3Only(path);
    }

    private static void patchWavId3Only(Path path) throws Exception {
        AudioFile audio = AudioFileIO.read(path.toFile());
        Tag tag = audio.getTagOrCreateAndSetDefault();
        try {
            applyId3AdMetadata(tag);
            AudioFileIO.write(audio);
        } catch (Exception e) {
            if (isPermissionIssue(e)) {
                patchWavId3ViaTemp(path);
            } else {
                throw e;
            }
        }
    }

    private static void patchWavId3ViaTemp(Path path) throws Exception {
        Path tmp = path.getParent().resolve("." + path.getFileName() + ".ad." + ProcessHandle.current().pid() + ".wav");
        try {
            Files.copy(path, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            AudioFile audio = AudioFileIO.read(tmp.toFile());
            applyId3AdMetadata(audio.getTagOrCreateAndSetDefault());
            AudioFileIO.write(audio);
            Files.move(tmp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void patchWavWithFfmpeg(Path path, String ffmpeg) throws Exception {
        Path tmp = path.getParent().resolve("." + path.getFileName() + ".ff." + ProcessHandle.current().pid() + ".wav");
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    ffmpeg, "-y", "-hide_banner", "-loglevel", "error",
                    "-i", path.toString(),
                    "-c:a", "copy",
                    "-metadata", "comment=" + COMMENT,
                    tmp.toString());
            Process p = pb.start();
            int code = p.waitFor();
            if (code != 0) {
                String err = new String(p.getErrorStream().readAllBytes());
                throw new IOException("ffmpeg 退出码 " + code + (err.isBlank() ? "" : ": " + err.trim()));
            }
            patchWavId3Only(tmp);
            Files.move(tmp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static void applyId3AdMetadata(Tag tag) throws TagException {
        replaceComment(tag);
        AbstractID3v2Tag id3 = unwrapId3(tag);
        if (id3 != null) {
            replaceId3OrganizationAndPublisher(id3);
            prependId3Lyrics(id3);
        } else {
            prependEmbeddedLyrics(tag);
        }
    }

    /**
     * 评论：删除全部旧 COMM/comment 后写入平台文案（不追加到旧评论后）。
     */
    private static void replaceComment(Tag tag) throws TagException {
        tag.deleteField(FieldKey.COMMENT);
        AbstractID3v2Tag id3 = unwrapId3(tag);
        if (id3 != null) {
            stripId3Frames(id3, ID3v24Frames.FRAME_ID_COMMENT);
            AbstractID3v2Frame comm = newId3Frame(id3, ID3v24Frames.FRAME_ID_COMMENT);
            comm.setBody(new FrameBodyCOMM((byte) 3, "zho", "", COMMENT));
            id3.setFrame(comm);
        } else if (tag instanceof FlacTag flacTag) {
            flacTag.setField(FieldKey.COMMENT, COMMENT);
        } else if (tag instanceof VorbisCommentTag vorbis) {
            setCustomVorbisField(vorbis, "COMMENT", COMMENT);
        } else {
            tag.setField(FieldKey.COMMENT, COMMENT);
        }
    }

    private static void replaceId3OrganizationAndPublisher(AbstractID3v2Tag id3) {
        stripId3TxxxOrganization(id3);
        stripId3Frames(id3, ID3v24Frames.FRAME_ID_PUBLISHER);

        AbstractID3v2Frame tpub = newId3Frame(id3, ID3v24Frames.FRAME_ID_PUBLISHER);
        tpub.setBody(new FrameBodyTPUB((byte) 3, PUBLISHER));
        id3.setFrame(tpub);

        AbstractID3v2Frame org = newId3Frame(id3, ID3v24Frames.FRAME_ID_USER_DEFINED_INFO);
        org.setBody(new FrameBodyTXXX((byte) 3, "ORGANIZATION", ORGANIZATION));
        id3.setFrame(org);
    }

    /**
     * ID3v2.3 与 v2.4 的帧头长度和大小编码不同。v2.3 文件必须使用 v2.3 帧，
     * 否则 JAudiotagger 会把后续帧写进前一帧的声明范围内，导致封面等标签整体损坏。
     */
    private static AbstractID3v2Frame newId3Frame(AbstractID3v2Tag id3, String frameId) {
        if (id3 instanceof ID3v23Tag) {
            return new ID3v23Frame(frameId);
        }
        return new ID3v24Frame(frameId);
    }

    private static void stripId3Frames(AbstractID3v2Tag id3, String frameId) {
        while (id3.hasFrame(frameId)) {
            id3.removeFrame(frameId);
        }
    }

    private static void stripId3TxxxOrganization(AbstractID3v2Tag id3) {
        boolean removed;
        do {
            removed = false;
            List<org.jaudiotagger.tag.TagField> frames
                    = id3.getFrame(ID3v24Frames.FRAME_ID_USER_DEFINED_INFO);
            if (frames == null) {
                break;
            }
            for (org.jaudiotagger.tag.TagField f : frames) {
                if (f instanceof org.jaudiotagger.tag.id3.AbstractID3v2Frame frame
                        && frame.getBody() instanceof FrameBodyTXXX body
                        && "ORGANIZATION".equals(body.getDescription())) {
                    id3.removeFrame(frame.getIdentifier());
                    removed = true;
                    break;
                }
            }
        } while (removed);
    }

    /**
     * 内嵌歌词：在已有正文最前插入横幅（不删除原歌词正文）。
     */
    private static void prependId3Lyrics(AbstractID3v2Tag id3) {
        String existing = collectId3Lyrics(id3);
        if (hasBannerFirstLine(existing)) {
            return;
        }
        stripId3Frames(id3, ID3v24Frames.FRAME_ID_UNSYNC_LYRICS);
        String text = mergeLyricsWithBanner(existing);
        AbstractID3v2Frame uslt = newId3Frame(id3, ID3v24Frames.FRAME_ID_UNSYNC_LYRICS);
        uslt.setBody(new FrameBodyUSLT((byte) 3, "zho", "", text));
        id3.setFrame(uslt);
    }

    private static String collectId3Lyrics(AbstractID3v2Tag id3) {
        List<org.jaudiotagger.tag.TagField> frames
                = id3.getFrame(ID3v24Frames.FRAME_ID_UNSYNC_LYRICS);
        if (frames == null || frames.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (org.jaudiotagger.tag.TagField f : frames) {
            if (!(f instanceof org.jaudiotagger.tag.id3.AbstractID3v2Frame frame)) {
                continue;
            }
            if (frame.getBody() instanceof FrameBodyUSLT body) {
                String lyric = body.getLyric();
                if (lyric != null && !lyric.isBlank()) {
                    if (!sb.isEmpty()) {
                        sb.append("\n\n");
                    }
                    sb.append(lyric);
                }
            }
        }
        return sb.toString();
    }

    private static void prependEmbeddedLyrics(Tag tag) throws TagException {
        String existing = safeFirst(tag, FieldKey.LYRICS);
        if (hasBannerFirstLine(existing)) {
            return;
        }
        tag.deleteField(FieldKey.LYRICS);
        tag.setField(FieldKey.LYRICS, mergeLyricsWithBanner(existing));
    }

    private static void prependFlacEmbeddedLyrics(FlacTag flac) throws TagException {
        String existing = collectFlacLyrics(flac);
        if (hasBannerFirstLine(existing)) {
            return;
        }
        flac.deleteField("lyrics");
        flac.deleteField("LYRICS");
        flac.deleteField(FieldKey.LYRICS);
        flac.setField("lyrics", mergeLyricsWithBanner(existing));
    }

    private static String collectFlacLyrics(FlacTag flac) {
        String fromLyrics = flac.getFirst("lyrics");
        if (fromLyrics != null && !fromLyrics.isBlank()) {
            return fromLyrics;
        }
        String fromUpper = flac.getFirst("LYRICS");
        return fromUpper != null ? fromUpper : "";
    }

    private static void prependMp4Lyrics(Mp4Tag mp4) throws TagException {
        String existing = "";
        try {
            existing = mp4.getFirst(Mp4FieldKey.LYRICS);
        } catch (Exception ignored) {
            // no lyrics
        }
        if (hasBannerFirstLine(existing)) {
            return;
        }
        mp4.deleteField(Mp4FieldKey.LYRICS);
        mp4.setField(Mp4FieldKey.LYRICS, mergeLyricsWithBanner(existing));
    }

    // ------------------------------------------------------------------ AAC / ID3v2

    /**
     * 原始 AAC（ADTS）没有容器级标签，通用做法是在文件头写入 ID3v2；这里直接重写前缀标签，
     * 避免 JAudiotagger 因不支持 {@code .aac} 扩展名而失败，同时支持封面 APIC。
     */
    private static void syncAacAudio(Path path, LibraryMetadata metadata) throws Exception {
        updateAacId3Tag(path, metadata, metadata.coverFile(), false);
    }

    /**
     * @param metadata 非空时写入曲库完整元数据；为空且 {@code adOnly=true} 时只写广告字段；
     *                 两者都为空时只替换封面
     */
    private static void updateAacId3Tag(Path path, LibraryMetadata metadata, Path coverFile,
                                        boolean adOnly) throws Exception {
        int oldTagSize = 0;
        ID3v24Tag existing = null;
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            byte[] header = readBytes(channel, 0, 10);
            if (isId3Header(header)) {
                int major = header[3] & 0xff;
                int declared = syncSafe32(header, 6);
                int footer = major == 4 && (header[5] & 0x10) != 0 ? 10 : 0;
                long total = 10L + declared + footer;
                if (declared > 0 && total <= channel.size() && total <= 64L * 1024 * 1024) {
                    byte[] raw = readBytes(channel, 0, (int) total);
                    AbstractID3v2Tag parsed = switch (major) {
                        case 4 -> new ID3v24Tag(ByteBuffer.wrap(raw), path.toString());
                        case 3 -> new ID3v23Tag(ByteBuffer.wrap(raw), path.toString());
                        case 2 -> new ID3v22Tag(ByteBuffer.wrap(raw), path.toString());
                        default -> null;
                    };
                    if (parsed != null) {
                        existing = parsed instanceof ID3v24Tag v24 ? v24 : new ID3v24Tag(parsed);
                        oldTagSize = (int) total;
                    }
                }
            }
        } catch (Exception e) {
            // 已有 ID3v2 头损坏时按无标签处理，重新写一个干净的标签头
            logger.debug("读取 AAC 已有 ID3v2 失败，将重建标签: {}", e.toString());
            existing = null;
            oldTagSize = 0;
        }

        ID3v24Tag tag = existing != null ? existing : new ID3v24Tag();
        if (metadata != null) {
            applyAdTags(tag);
            replaceEmbeddedLyrics(tag, metadata.lyrics());
            setCoreTags(tag, metadata);
            setCoverArt(tag, coverFile);
        } else if (adOnly) {
            applyId3AdMetadata(tag);
        } else {
            setCoverArt(tag, coverFile);
        }

        ByteArrayOutputStream tagBytesOut = new ByteArrayOutputStream();
        tag.write(tagBytesOut, oldTagSize);
        byte[] tagBytes = tagBytesOut.toByteArray();

        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        Path temp = Files.createTempFile(parent, "." + path.getFileName() + ".aac-", ".tmp");
        try {
            try (FileChannel input = FileChannel.open(absolute, StandardOpenOption.READ);
                 FileChannel output = FileChannel.open(temp, StandardOpenOption.WRITE,
                         StandardOpenOption.TRUNCATE_EXISTING)) {
                writeFully(output, ByteBuffer.wrap(tagBytes));
                long size = input.size();
                long pos = oldTagSize;
                while (pos < size) {
                    long transferred = input.transferTo(pos, Math.min(1 << 20, size - pos), output);
                    if (transferred <= 0) {
                        break;
                    }
                    pos += transferred;
                }
            }
            moveAtomic(temp, absolute);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // ------------------------------------------------------------------ OGG / Opus

    private static void syncOggAudio(Path path, LibraryMetadata metadata) throws Exception {
        OggComment.Comments comments;
        try {
            comments = OggComment.read(path);
        } catch (IOException e) {
            logger.debug("读取 Ogg 注释失败，将重建注释: {}", e.toString());
            comments = OggComment.Comments.empty();
        }
        comments.set("COMMENT", COMMENT);
        comments.set("ORGANIZATION", ORGANIZATION);
        comments.set("PUBLISHER", PUBLISHER);
        setOggTextIfPresent(comments, "TITLE", metadata.title());
        setOggTextIfPresent(comments, "ARTIST", metadata.artist());
        setOggTextIfPresent(comments, "ALBUM", metadata.album());
        comments.set("LYRICS", mergeLyricsWithBanner(stripBannerLines(metadata.lyrics())));
        if (metadata.coverFile() != null) {
            replaceOggPicture(comments, readCoverBytes(metadata.coverFile()));
        }
        writeOggCommentsWithFfmpeg(path, comments);
    }

    private static void updateOggCover(Path path, Path coverFile) throws Exception {
        OggComment.Comments comments;
        try {
            comments = OggComment.read(path);
        } catch (IOException e) {
            comments = OggComment.Comments.empty();
        }
        replaceOggPicture(comments, readCoverBytes(coverFile));
        writeOggCommentsWithFfmpeg(path, comments);
    }

    private static void replaceOggPicture(OggComment.Comments comments, byte[] imageData) throws IOException {
        String mime = EmbeddedCoverReader.sniffMime(imageData);
        if (mime == null) {
            logger.debug("无法识别 Ogg 封面格式，保留原有标签");
            return;
        }
        String encoded = OggComment.encodePictureBlock(imageData, mime);
        comments.remove("METADATA_BLOCK_PICTURE");
        comments.remove("COVERART");
        comments.remove("COVERARTMIME");
        if (encoded != null) {
            comments.add("METADATA_BLOCK_PICTURE", encoded);
        }
    }

    private static void setOggTextIfPresent(OggComment.Comments comments, String key, String value) {
        if (value != null && !value.isBlank()) {
            comments.set(key, value.trim());
        }
    }

    private static void writeOggCommentsWithFfmpeg(Path path, OggComment.Comments comments) throws Exception {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        Path metadataFile = Files.createTempFile(parent, ".neko-ogg-meta-", ".txt");
        Path output = Files.createTempFile(parent, "." + path.getFileName() + ".ogg-",
                suffixOf(path));
        try {
            StringBuilder meta = new StringBuilder(";FFMETADATA1\n");
            for (OggComment.Entry entry : comments.entries()) {
                if (entry.key().isBlank()) {
                    continue;
                }
                meta.append(entry.key()).append('=')
                        .append(escapeFfMetadataValue(entry.value())).append('\n');
            }
            Files.writeString(metadataFile, meta.toString(), StandardCharsets.UTF_8);
            runFfmpeg(List.of(
                    requireFfmpeg(),
                    "-y", "-hide_banner", "-loglevel", "error",
                    "-i", absolute.toString(),
                    "-i", metadataFile.toString(),
                    "-map", "0:a:0",
                    "-map_metadata:s:a:0", "1",
                    "-c:a", "copy",
                    output.toString()));
            moveAtomic(output, absolute);
        } finally {
            Files.deleteIfExists(metadataFile);
            Files.deleteIfExists(output);
        }
    }

    // ------------------------------------------------------------------ Matroska / WebM / CAF

    private static void syncMatroskaAudio(Path path, LibraryMetadata metadata) throws Exception {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        Path output = Files.createTempFile(parent, "." + path.getFileName() + ".mka-", suffixOf(path));
        Path existingCoverTemp = null;
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(requireFfmpeg());
            cmd.addAll(List.of("-y", "-hide_banner", "-loglevel", "error", "-i", absolute.toString()));
            Path coverFile = metadata.coverFile();
            if (coverFile == null) {
                // Matroska 附件在重封装时不会保持 attached_pic 语义；先读出已有封面，
                // 再通过 -attach 重新挂回，避免只改歌词时丢失封面或把它变成普通视频轨。
                var existingCover = MatroskaAttachment.readCover(absolute);
                if (existingCover.isPresent()) {
                    existingCoverTemp = Files.createTempFile(parent, ".neko-mka-cover-", ".img");
                    Files.write(existingCoverTemp, existingCover.get().data());
                    coverFile = existingCoverTemp;
                }
            }
            if (coverFile != null) {
                byte[] imageData = readCoverBytes(coverFile);
                String mime = EmbeddedCoverReader.sniffMime(imageData);
                String extension = switch (mime == null ? "" : mime) {
                    case "image/png" -> ".png";
                    case "image/gif" -> ".gif";
                    case "image/bmp" -> ".bmp";
                    case "image/webp" -> ".webp";
                    default -> ".jpg";
                };
                cmd.addAll(List.of(
                        "-map", "0:a",
                        "-map_metadata", "0",
                        "-c", "copy",
                        "-attach", coverFile.toAbsolutePath().toString(),
                        "-metadata:s:t", "mimetype=" + (mime == null ? "image/jpeg" : mime),
                        "-metadata:s:t", "filename=cover" + extension));
            } else {
                cmd.addAll(List.of(
                        "-map", "0:a",
                        "-map_metadata", "0",
                        "-c", "copy"));
            }
            addCliMetadata(cmd, metadata);
            cmd.add(output.toString());
            runFfmpeg(cmd);
            moveAtomic(output, absolute);
        } finally {
            if (existingCoverTemp != null) {
                Files.deleteIfExists(existingCoverTemp);
            }
            Files.deleteIfExists(output);
        }
    }

    private static void embedMatroskaCover(Path path, Path coverFile) throws Exception {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        Path output = Files.createTempFile(parent, "." + path.getFileName() + ".mka-", suffixOf(path));
        try {
            byte[] imageData = readCoverBytes(coverFile);
            String mime = EmbeddedCoverReader.sniffMime(imageData);
            String extension = switch (mime == null ? "" : mime) {
                case "image/png" -> ".png";
                case "image/gif" -> ".gif";
                case "image/bmp" -> ".bmp";
                case "image/webp" -> ".webp";
                default -> ".jpg";
            };
            runFfmpeg(List.of(
                    requireFfmpeg(),
                    "-y", "-hide_banner", "-loglevel", "error",
                    "-i", absolute.toString(),
                    "-map", "0:a",
                    "-map_metadata", "0",
                    "-c", "copy",
                    "-attach", coverFile.toAbsolutePath().toString(),
                    "-metadata:s:t", "mimetype=" + (mime == null ? "image/jpeg" : mime),
                    "-metadata:s:t", "filename=cover" + extension,
                    output.toString()));
            moveAtomic(output, absolute);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private static void syncFfmpegMetadataOnly(Path path, LibraryMetadata metadata) throws Exception {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        Path output = Files.createTempFile(parent, "." + path.getFileName() + ".meta-", suffixOf(path));
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(requireFfmpeg());
            cmd.addAll(List.of(
                    "-y", "-hide_banner", "-loglevel", "error",
                    "-i", absolute.toString(),
                    "-map", "0:a",
                    "-map_metadata", "0",
                    "-c", "copy"));
            addCliMetadata(cmd, metadata);
            cmd.add(output.toString());
            runFfmpeg(cmd);
            moveAtomic(output, absolute);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private static void addCliMetadata(List<String> cmd, LibraryMetadata metadata) {
        addCliMetadataIfPresent(cmd, "title", metadata.title());
        addCliMetadataIfPresent(cmd, "artist", metadata.artist());
        addCliMetadataIfPresent(cmd, "album", metadata.album());
        cmd.addAll(List.of(
                "-metadata", "comment=" + COMMENT,
                "-metadata", "organization=" + ORGANIZATION,
                "-metadata", "publisher=" + PUBLISHER,
                "-metadata", "lyrics=" + mergeLyricsWithBanner(stripBannerLines(metadata.lyrics()))));
    }

    private static void addCliMetadataIfPresent(List<String> cmd, String key, String value) {
        if (value != null && !value.isBlank()) {
            cmd.add("-metadata");
            cmd.add(key + "=" + value.trim());
        }
    }

    // ------------------------------------------------------------------ 通用 FFmpeg / 文件辅助

    private static void runFfmpeg(List<String> command) throws IOException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thread reader = Thread.ofVirtual().start(() -> {
            try (InputStream in = process.getInputStream()) {
                in.transferTo(output);
            } catch (IOException ignored) {
                // 进程被终止时管道会关闭，退出码和错误由下方统一处理。
            }
        });
        try {
            if (!process.waitFor(FFMPEG_METADATA_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IOException("FFmpeg 元数据写入超时");
            }
            reader.join(1_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IOException("FFmpeg 元数据写入被中断", e);
        }
        if (process.exitValue() != 0) {
            String detail = output.toString(StandardCharsets.UTF_8).trim();
            throw new IOException("FFmpeg 元数据写入失败（退出码 " + process.exitValue() + "）"
                    + (detail.isBlank() ? "" : ": " + detail));
        }
    }

    private static String requireFfmpeg() throws IOException {
        return AudioMediaProbe.resolveFfmpeg();
    }

    private static byte[] readCoverBytes(Path coverFile) throws IOException {
        if (coverFile == null || !Files.isRegularFile(coverFile)) {
            throw new IOException("封面文件不存在: " + coverFile);
        }
        return Files.readAllBytes(coverFile);
    }

    private static String escapeFfMetadataValue(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '=' -> out.append("\\=");
                case ';' -> out.append("\\;");
                case '#' -> out.append("\\#");
                case '\r' -> {
                    // 统一规范为 \n
                }
                case '\n' -> out.append("\\\n");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    private static String suffixOf(Path path) {
        String ext = extension(path);
        return ext.isEmpty() ? ".tmp" : ext;
    }

    private static void moveAtomic(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static byte[] readBytes(FileChannel channel, long position, int length) throws IOException {
        if (length <= 0) {
            return new byte[0];
        }
        ByteBuffer buffer = ByteBuffer.allocate(length);
        long pos = position;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, pos);
            if (read < 0) {
                break;
            }
            pos += read;
        }
        return buffer.position() == length ? buffer.array()
                : java.util.Arrays.copyOf(buffer.array(), buffer.position());
    }

    private static void writeFully(FileChannel channel, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    private static boolean isId3Header(byte[] header) {
        return header != null && header.length >= 10
                && header[0] == 'I' && header[1] == 'D' && header[2] == '3'
                && (header[3] & 0xff) >= 2 && (header[3] & 0xff) <= 4;
    }

    private static int syncSafe32(byte[] data, int offset) {
        return ((data[offset] & 0x7f) << 21)
                | ((data[offset + 1] & 0x7f) << 14)
                | ((data[offset + 2] & 0x7f) << 7)
                | (data[offset + 3] & 0x7f);
    }

    private static AbstractID3v2Tag unwrapId3(Tag tag) {
        if (tag instanceof AbstractID3v2Tag id3) {
            return id3;
        }
        if (tag instanceof Id3SupportingTag supporting) {
            return supporting.getID3Tag();
        }
        return null;
    }

    private static void setCustomVorbisField(VorbisCommentTag tag, String key, String value) {
        try {
            tag.deleteField(key);
            tag.deleteField(key.toUpperCase(Locale.ROOT));
            tag.setField(new VorbisCommentTagField(key, value));
        } catch (Exception e) {
            logger.debug("写入 Vorbis 字段失败 key={}: {}", key, e.toString());
        }
    }

    private static String formatOf(Path path) {
        String ext = extension(path);
        return switch (ext) {
            case ".wave" -> "wav";
            case ".mp4", ".m4b", ".m4p", ".m4a", ".alac" -> "m4a";
            case ".ogg", ".oga" -> "ogg";
            case ".aif", ".aiff", ".aifc" -> "aiff";
            case ".wma", ".asf" -> "wma";
            case ".mka", ".mkv" -> "mka";
            case ".ec3" -> "eac3";
            case ".truehd" -> "thd";
            default -> ext.startsWith(".") ? ext.substring(1) : ext;
        };
    }

    /**
     * 无旧歌词 → 仅横幅；有旧歌词 → 横幅 + 原正文（原样保留）。
     */
    static String mergeLyricsWithBanner(String existingBody) {
        if (existingBody == null || existingBody.isBlank()) {
            return LYRICS_BANNER.trim();
        }
        return (LYRICS_BANNER + "\n" + existingBody).trim();
    }

    /**
     * 去掉正文中已存在的横幅行（管理员可能直接粘贴带横幅的歌词），避免重写后横幅叠加。
     */
    static String stripBannerLines(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String first = LYRICS_BANNER_FIRST.trim();
        String second = LYRICS_BANNER_SECOND.trim();
        return body.lines()
                .filter(line -> {
                    String trimmed = line.trim();
                    return !first.equals(trimmed) && !second.equals(trimmed);
                })
                .collect(java.util.stream.Collectors.joining("\n"))
                .strip();
    }

    private static String safeFirst(Tag tag, FieldKey key) {
        try {
            String v = tag.getFirst(key);
            return v != null ? v : "";
        } catch (Exception e) {
            return "";
        }
    }

    static boolean hasBannerFirstLine(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        String first = body.replace("\uFEFF", "").lines().findFirst().orElse("").trim();
        return first.equals(LYRICS_BANNER_FIRST.trim());
    }

    private static void ensureUserWritable(Path path) {
        try {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(path);
            perms = EnumSet.copyOf(perms);
            perms.add(PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(path, perms);
        } catch (Exception ignored) {
            path.toFile().setWritable(true);
        }
    }

    private static boolean isPermissionIssue(Exception e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof IOException io && io.getMessage() != null
                    && io.getMessage().toLowerCase(Locale.ROOT).contains("permission")) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    private static String extension(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot) : "";
    }

    private static String findFfmpeg() {
        String configured = System.getenv("FFMPEG_PATH");
        if (configured != null && !configured.isBlank() && Files.isExecutable(Path.of(configured))) {
            return configured;
        }
        try {
            return AudioMediaProbe.resolveFfmpeg();
        } catch (Exception ignored) {
            // 继续尝试系统常见路径
        }
        for (String name : List.of("ffmpeg", "/usr/bin/ffmpeg", "/usr/local/bin/ffmpeg")) {
            Path p = Path.of(name);
            if (Files.isExecutable(p)) {
                return p.toString();
            }
        }
        return null;
    }
}
