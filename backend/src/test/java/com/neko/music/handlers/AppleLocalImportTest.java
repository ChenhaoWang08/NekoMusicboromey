package com.neko.music.handlers;

import com.neko.music.service.AdminMusicIngestService;
import com.neko.music.service.ExternalImportService;
import com.neko.music.service.PlaylistService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AppleLocalImportTest {
    private static AppleLocalImport parse(String s) throws IOException {
        return AppleLocalImport.read(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void validatesOnlySelectedMusicAndOneDestination() throws Exception {
        String row = """
                {"title":" 星光 ","artist":"甲"}
                """.strip();
        var request = parse("{\"targetPlaylistName\":\" 夜晚 \",\"tracks\":[" + row + "]}");
        assertEquals("夜晚", request.targetName());
        assertEquals(new ExternalImportService.Track("", "星光", "甲"), request.tracks().getFirst());
        for (String bad : List.of("{}", "null", "[]", "{\"targetPlaylistId\":0,\"tracks\":[]}",
                "{\"targetPlaylistId\":7,\"targetPlaylistName\":\"a\",\"tracks\":[" + row + "]}",
                "{\"targetPlaylistId\":7,\"tracks\":[" + row + "],\"musicUserToken\":\"irrelevant\"}",
                "{\"targetPlaylistId\":7,\"tracks\":[{\"title\":\"t\",\"artist\":\" \"}]}",
                "{\"targetPlaylistId\":7,\"tracks\":[{\"title\":\"t\",\"artist\":\"a\",\"url\":\"x\"}]}",
                "{\"targetPlaylistId\":7,\"tracks\":[" + String.join(",", Collections.nCopies(501, row)) + "]}",
                " ".repeat(1024 * 1024 + 1))) {
            assertThrows(IllegalArgumentException.class, () -> parse(bad));
        }
        assertThrows(IOException.class, () -> parse("{}{}"));
    }

    @Test
    void matchesLocallyAndAppendsInOrderWithMissingAndDuplicateSongs() throws Exception {
        var request = parse("""
            {"targetPlaylistId":7,"tracks":[
               {"title":"B","artist":"甲"},{"title":"缺失","artist":"乙"},
               {"title":"A","artist":"丙"},{"title":"B","artist":"甲"}]}
            """);
        var added = new ArrayList<Integer>();
        var playlists = new PlaylistService(null) {
            @Override public AppendMusicResult appendMusicToPlaylistDetailed(int playlist, int music, boolean exempt) {
                if (playlist != 7 || exempt) return AppendMusicResult.FAILED;
                if (added.contains(music)) return AppendMusicResult.ALREADY_EXISTS;
                added.add(music);
                return AppendMusicResult.ADDED;
            }
        };
        var catalog = new AdminMusicIngestService() {
            @Override public Optional<IngestedMusic> findSameTitleDuplicate(String title, String artist, String album) {
                if (title.equals("缺失")) return Optional.empty();
                return Optional.of(new IngestedMusic(title.equals("B") ? 2 : 1, title, artist, "", 0, 1, "", null));
            }
            @Override public Optional<IngestedMusic> findBestLocalMatchForBatchItem(String title, String artist) {
                return Optional.empty();
            }
        };
        var service = new ExternalImportService(null, catalog, playlists, null, null, null, null);
        var done = new CompletableFuture<ExternalImportService.Summary>();
        var results = new ArrayList<ExternalImportService.TrackResult>();
        try {
            service.startAppleLocalImport(request.tracks(),
                    new ExternalImportService.ImportTarget(1, request.targetId(), "测试", false, false),
                    new ExternalImportService.Listener() {
                        public void onStart(String source, int total, int id, boolean created) {}
                        public void onTrackStarted(ExternalImportService.TrackResult track) {}
                        public void onTrackProgress(int i, int total, String id, long read, long bytes) {}
                        public void onTrackFinished(ExternalImportService.TrackResult track) { results.add(track); }
                        public void onComplete(ExternalImportService.Summary summary) { done.complete(summary); }
                        public void onError(String message) { done.completeExceptionally(new Exception(message)); }
                    });
            assertEquals(new ExternalImportService.Summary(4, 0, 3, 1), done.get(5, TimeUnit.SECONDS));
            assertEquals(List.of(2, 1), added);
            assertEquals("站内未匹配到歌曲", results.get(1).message());
            assertFalse(results.getLast().playlistAdded());
        } finally {
            service.shutdown();
        }
    }
}
