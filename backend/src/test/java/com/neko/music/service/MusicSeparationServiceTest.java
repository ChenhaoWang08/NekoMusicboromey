package com.neko.music.service;

import com.neko.music.util.MusicAssetLocator;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MusicSeparationServiceTest {

    @Test
    void rejectsInstrumentalBeforeSourceLookupOrCacheCreation() {
        int id = ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000);
        for (boolean stream : List.of(true, false)) {
            assertThrows(MusicSeparationService.InstrumentalException.class,
                    () -> MusicSeparationService.submit(id, stream, ignored -> " 纯音乐 "));
        }
        assertFalse(Files.exists(MusicAssetLocator.derivedDir(id)));
    }

    @Test
    void rejectsStaleV4Output() throws Exception {
        Path root = Files.createTempDirectory("harmony-v4-test");
        try {
            Path source = Files.write(root.resolve("track.wav"), new byte[100]);
            Path vocals = Files.write(root.resolve("vocals-v4.wav"), new byte[100]);
            Path other = Files.write(root.resolve("accompaniment-v4.wav"), new byte[100]);
            assertFalse(MusicSeparationService.validV4Cache(source, vocals, other));
            MusicSeparationService.writeV4Marker(MusicSeparationService.sourceStamp(source), vocals, other);
            assertTrue(MusicSeparationService.validV4Cache(source, vocals, other));
            var time = Files.getLastModifiedTime(source);
            Path fresh = Files.write(root.resolve("replacement"), new byte[100]);
            Files.setLastModifiedTime(fresh, time);
            Files.move(fresh, source, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            assertFalse(MusicSeparationService.validV4Cache(source, vocals, other));
            MusicSeparationService.writeV4Marker(MusicSeparationService.sourceStamp(source), vocals, other);
            Files.write(other, new byte[50]);
            assertFalse(MusicSeparationService.validV4Cache(source, vocals, other));
        } finally {
            deleteTree(root);
        }
    }

    @Test
    void replaysCompletePairsWithExactTailAndFallsBackWithoutPartialEvents() throws Exception {
        int musicId = ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000);
        Path source = MusicAssetLocator.audioDir().resolve(musicId + ".mp3");
        Path dir = MusicAssetLocator.derivedDir(musicId);
        Path vocals = dir.resolve(MusicSeparationService.VOCALS_FILE);
        Path other = dir.resolve(MusicSeparationService.ACCOMPANIMENT_FILE);
        int chunk = 45 * 44100;
        int tail = 288120;
        try {
            writeShortWav(source);
            Files.createDirectories(dir);
            for (String stem : List.of("vocals", "accompaniment")) {
                writeFloatWav(dir.resolve(stem + "-v4.wav"), chunk * 6 + tail);
                for (int i = 0; i < 7; i++) {
                    writeFloatWav(dir.resolve("%s-v4-%03d.wav".formatted(stem, i)), i == 6 ? tail : chunk);
                }
            }
            MusicSeparationService.writeV4Marker(MusicSeparationService.sourceStamp(source), vocals, other);
            List<MusicSeparationService.Event> events = collectEvents(SeparationFixture.submit(musicId));
            assertEquals(9, events.size());
            assertEquals("meta", events.getFirst().name());
            assertEquals("cache", events.getFirst().data().get("device"));
            assertEquals(7, events.getFirst().data().get("totalChunks"));
            for (int i = 0; i < 7; i++) {
                var event = events.get(i + 1);
                assertEquals("chunk", event.name());
                assertEquals(i, event.data().get("index"));
                assertEquals(7, event.data().get("totalChunks"));
                assertEquals(i * 45.0, event.data().get("startSec"));
                assertEquals(i == 6 ? 270 + tail / 44100.0 : (i + 1) * 45.0, event.data().get("endSec"));
                assertEquals("vocals-v4-%03d.wav".formatted(i), event.data().get("vocalsFile"));
                assertEquals("accompaniment-v4-%03d.wav".formatted(i), event.data().get("accompanimentFile"));
            }
            assertEquals("done", events.getLast().name());
            assertThrows(MusicSeparationService.InstrumentalException.class,
                    () -> MusicSeparationService.submit(musicId, true, ignored -> "纯音乐"));
            assertEquals(events, collectEvents(SeparationFixture.submit(musicId)));
            assertEquals(new MusicSeparationService.Result(vocals, other), SeparationFixture.separate(musicId));

            Path last = dir.resolve("accompaniment-v4-006.wav");
            Files.delete(last);
            assertEquals(List.of(events.getLast()), collectEvents(SeparationFixture.submit(musicId)));
            writeFloatWav(last, tail - 1);
            writeFloatWav(dir.resolve("vocals-v4-006.wav"), tail - 1);
            assertEquals(List.of(events.getLast()), collectEvents(SeparationFixture.submit(musicId)));
        } finally {
            cleanup(List.of(musicId));
        }
    }

    // 以稀疏文件模拟实际双声道浮点 WAV，无需生成或读入整首音频。
    private static void writeFloatWav(Path file, int frames) throws Exception {
        int bytes = frames * 8;
        ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        header.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + bytes)
                .put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16)
                .putShort((short) 3).putShort((short) 2).putInt(44100).putInt(44100 * 8)
                .putShort((short) 8).putShort((short) 32)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(bytes);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            channel.write(header.flip());
            channel.position(43L + bytes).write(ByteBuffer.allocate(1));
        }
    }

    @Test
    void startsTasksInParallelWithoutQueueWhenMemoryAllows() throws Exception {
        MemoryBudget previousBudget = MusicSeparationService.memoryBudget;
        Path fakeWorker = Files.createTempFile("fake-separation-worker-", ".py");
        List<Integer> musicIds = new ArrayList<>();
        Path pidFile = Files.createTempFile("separation-worker-pids-", ".txt");
        String previousPython = System.getProperty("neko.separation.python");
        String previousWorker = System.getProperty("neko.separation.worker");
        try {
            MusicSeparationService.memoryBudget = new MemoryBudget(
                    () -> Long.MAX_VALUE / 4, MemoryBudget.DEFAULT_JOB_BYTES);
            writeFakeWorker(fakeWorker, 0.25, pidFile);
            System.setProperty("neko.separation.python", "python3");
            System.setProperty("neko.separation.worker", fakeWorker.toString());

            List<MusicSeparationService.Job> jobs = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                int musicId = ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000);
                musicIds.add(musicId);
                writeShortWav(MusicAssetLocator.audioDir().resolve(musicId + ".mp3"));
                jobs.add(SeparationFixture.submit(musicId));
            }
            for (MusicSeparationService.Job job : jobs) {
                List<MusicSeparationService.Event> events = collectEvents(job);
                assertEquals("start", events.get(0).name(), "内存充足时不应排队");
                assertTrue(events.stream().anyMatch(event -> "done".equals(event.name())));
            }
            Set<String> pids = new HashSet<>(Files.readAllLines(pidFile));
            pids.removeIf(String::isBlank);
            assertEquals(jobs.size(), pids.size(), "每个并行任务应使用独立 worker 进程");
        } finally {
            MusicSeparationService.memoryBudget = previousBudget;
            restore("neko.separation.python", previousPython);
            restore("neko.separation.worker", previousWorker);
            cleanup(musicIds);
            Files.deleteIfExists(fakeWorker);
            Files.deleteIfExists(pidFile);
        }
    }

    @Test
    void languageEditCancelsQueuedAndRunningJobs() throws Exception {
        int id = ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000);
        MemoryBudget previousBudget = MusicSeparationService.memoryBudget;
        Path worker = Files.createTempFile("instrumental-worker-", ".py");
        Path pid = Files.createTempFile("instrumental-worker-", ".pid");
        String previousPython = System.getProperty("neko.separation.python");
        String previousWorker = System.getProperty("neko.separation.worker");
        try {
            writeFakeWorker(worker, 20, pid);
            System.setProperty("neko.separation.python", "python3");
            System.setProperty("neko.separation.worker", worker.toString());
            writeShortWav(MusicAssetLocator.audioDir().resolve(id + ".mp3"));
            MusicSeparationService.memoryBudget = new MemoryBudget(() -> 0L, MemoryBudget.DEFAULT_JOB_BYTES);
            var queued = SeparationFixture.submit(id);
            assertEquals("queued", queued.awaitEvent(0).name());
            MusicSeparationService.onLanguageChanged(id, "纯音乐");
            assertThrows(MusicSeparationService.InstrumentalException.class, queued::awaitResult);
            assertFalse(Files.exists(MusicAssetLocator.derivedDir(id)));

            MusicSeparationService.memoryBudget = new MemoryBudget(
                    () -> Long.MAX_VALUE / 4, MemoryBudget.DEFAULT_JOB_BYTES);
            var running = SeparationFixture.submit(id);
            for (int i = 0; i < 250 && Files.size(pid) == 0; i++) Thread.sleep(20);
            var process = ProcessHandle.of(Long.parseLong(Files.readString(pid).trim())).orElseThrow();
            MusicSeparationService.onLanguageChanged(id, "纯音乐");
            assertThrows(MusicSeparationService.InstrumentalException.class, running::awaitResult);
            process.onExit().get(3, TimeUnit.SECONDS);
            try (var files = Files.list(MusicAssetLocator.derivedDir(id))) {
                assertEquals(0, files.count());
            }
        } finally {
            MusicSeparationService.memoryBudget = previousBudget;
            restore("neko.separation.python", previousPython);
            restore("neko.separation.worker", previousWorker);
            cleanup(List.of(id));
            Files.deleteIfExists(worker);
            Files.deleteIfExists(pid);
        }
    }

    @Test
    void queuesOnlyWhileMemoryIsTightThenStartsAutomatically() throws Exception {
        MemoryBudget previousBudget = MusicSeparationService.memoryBudget;
        Path fakeWorker = Files.createTempFile("fake-separation-worker-", ".py");
        int musicId = ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000);
        String previousPython = System.getProperty("neko.separation.python");
        String previousWorker = System.getProperty("neko.separation.worker");
        try {
            writeFakeWorker(fakeWorker, 0, null);
            System.setProperty("neko.separation.python", "python3");
            System.setProperty("neko.separation.worker", fakeWorker.toString());
            writeShortWav(MusicAssetLocator.audioDir().resolve(musicId + ".mp3"));

            MusicSeparationService.memoryBudget = new MemoryBudget(
                    () -> 0L, MemoryBudget.DEFAULT_JOB_BYTES);
            MusicSeparationService.Job job = SeparationFixture.submit(musicId);
            MusicSeparationService.Event queued = job.awaitEvent(0);
            assertEquals("queued", queued.name());
            assertEquals(0L, queued.data().get("queuePosition"));

            MusicSeparationService.memoryBudget = new MemoryBudget(
                    () -> Long.MAX_VALUE / 4, MemoryBudget.DEFAULT_JOB_BYTES);
            MusicSeparationService.dispatchPending();
            List<MusicSeparationService.Event> events = collectEvents(job);
            List<String> names = events.stream().map(MusicSeparationService.Event::name).toList();
            assertTrue(names.indexOf("start") > names.indexOf("queued"));
            assertTrue(names.contains("done"));
        } finally {
            MusicSeparationService.memoryBudget = previousBudget;
            restore("neko.separation.python", previousPython);
            restore("neko.separation.worker", previousWorker);
            cleanup(List.of(musicId));
            Files.deleteIfExists(fakeWorker);
        }
    }

    @Test
    void publishesV4ChunksAndFullMediaThenReusesTheCache() throws Exception {
        int musicId = ThreadLocalRandom.current().nextInt(1_000_000_000, 2_000_000_000);
        Path source = MusicAssetLocator.audioDir().resolve(musicId + ".mp3");
        Path derivedDir = MusicAssetLocator.derivedDir(musicId);
        Path fakeWorker = Files.createTempFile("fake-separation-worker-", ".py");
        String previousPython = System.getProperty("neko.separation.python");
        String previousWorker = System.getProperty("neko.separation.worker");
        MemoryBudget previousBudget = MusicSeparationService.memoryBudget;
        try {
            MusicSeparationService.memoryBudget = new MemoryBudget(
                    () -> Long.MAX_VALUE / 4, MemoryBudget.DEFAULT_JOB_BYTES);
            writeShortWav(source);
            writeFakeWorker(fakeWorker, 0, null);
            System.setProperty("neko.separation.python", "python3");
            System.setProperty("neko.separation.worker", fakeWorker.toString());

            MusicSeparationService.Job job = SeparationFixture.submit(musicId);
            List<MusicSeparationService.Event> events = collectEvents(job);
            MusicSeparationService.Event chunk = events.stream()
                    .filter(event -> "chunk".equals(event.name()))
                    .findFirst()
                    .orElseThrow();
            assertEquals("vocals-v4-000.wav", chunk.data().get("vocalsFile"));
            assertEquals("accompaniment-v4-000.wav", chunk.data().get("accompanimentFile"));
            MusicSeparationService.Event meta = events.stream()
                    .filter(event -> "meta".equals(event.name()))
                    .findFirst()
                    .orElseThrow();
            assertEquals("cpu", meta.data().get("device"));
            assertEquals(45.0, meta.data().get("chunkSeconds"));

            MusicSeparationService.Result first = SeparationFixture.separate(musicId);
            assertEquals("full-vocals".repeat(12), Files.readString(first.vocals()));
            assertEquals("full-accomp".repeat(12), Files.readString(first.accompaniment()));
            assertEquals(derivedDir.resolve(MusicSeparationService.VOCALS_FILE).toAbsolutePath().normalize(),
                    first.vocals());
            assertEquals(derivedDir.resolve(MusicSeparationService.ACCOMPANIMENT_FILE).toAbsolutePath().normalize(),
                    first.accompaniment());
            assertTrue(Files.isRegularFile(derivedDir.resolve("harmony-v4.ready")));

            Files.writeString(fakeWorker, "#!/bin/sh\nexit 99\n", StandardCharsets.UTF_8);
            MusicSeparationService.Result cached = SeparationFixture.separate(musicId);
            assertEquals(first, cached);
        } finally {
            MusicSeparationService.memoryBudget = previousBudget;
            restore("neko.separation.python", previousPython);
            restore("neko.separation.worker", previousWorker);
            Files.deleteIfExists(source);
            deleteTree(derivedDir);
            Files.deleteIfExists(fakeWorker);
        }
    }

    private static List<MusicSeparationService.Event> collectEvents(MusicSeparationService.Job job)
            throws InterruptedException {
        List<MusicSeparationService.Event> events = new ArrayList<>();
        int index = 0;
        MusicSeparationService.Event event;
        while ((event = job.awaitEvent(index++)) != null) {
            events.add(event);
        }
        return events;
    }

    private static void cleanup(List<Integer> musicIds) throws Exception {
        for (int musicId : musicIds) {
            Files.deleteIfExists(MusicAssetLocator.audioDir().resolve(musicId + ".mp3"));
            deleteTree(MusicAssetLocator.derivedDir(musicId));
        }
    }

    private static void restore(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
    }

    private static void writeFakeWorker(Path path, double sleepSeconds, Path pidFile) throws Exception {
        String sleepBlock = sleepSeconds > 0
                ? "    time.sleep(" + sleepSeconds + ")\n"
                : "";
        String pidBlock = pidFile == null
                ? ""
                : "    with open(" + pyString(pidFile.toString()) + ", 'a') as f:\n"
                + "        f.write(str(os.getpid()) + '\\n')\n";
        Files.writeString(path, """
                import json
                import os
                import sys
                import time
                for line in sys.stdin:
                    command = json.loads(line)
                    if command.get("action") == "shutdown":
                        break
                    out = command["outputDir"]
                    os.makedirs(out, exist_ok=True)
                %s%s
                    with open(os.path.join(out, "vocals-000.wav"), "w") as file:
                        file.write("chunk-vocals")
                    with open(os.path.join(out, "accompaniment-000.wav"), "w") as file:
                        file.write("chunk-accompaniment")
                    with open(os.path.join(out, "vocals.wav"), "w") as file:
                        file.write("full-vocals" * 12)
                    with open(os.path.join(out, "accompaniment.wav"), "w") as file:
                        file.write("full-accomp" * 12)
                    chunk_seconds = command["chunkSeconds"]
                    print(json.dumps({
                        "event": "start",
                        "totalChunks": 1,
                        "sampleRate": 44100,
                        "device": "cpu",
                        "chunkSeconds": chunk_seconds,
                        "revision": "harmony-v4-r2"
                    }), flush=True)
                    print(json.dumps({
                        "event": "chunk",
                        "index": 0,
                        "totalChunks": 1,
                        "startSec": 0.0,
                        "endSec": 0.3,
                        "vocals": "vocals-000.wav",
                        "accompaniment": "accompaniment-000.wav"
                    }), flush=True)
                    print(json.dumps({
                        "event": "done",
                        "totalChunks": 1,
                        "degraded": False
                    }), flush=True)
                """.formatted(pidBlock, sleepBlock),
                StandardCharsets.UTF_8);
    }

    private static String pyString(String value) {
        return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private static void writeShortWav(Path target) throws Exception {
        AudioFormat format = new AudioFormat(44100, 16, 2, true, false);
        byte[] silence = new byte[44100 * 2 * 2 / 10];
        try (AudioInputStream input = new AudioInputStream(
                new ByteArrayInputStream(silence), format, silence.length / format.getFrameSize())) {
            Files.createDirectories(target.getParent());
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, target.toFile());
        }
    }

    private static void deleteTree(Path root) throws Exception {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
