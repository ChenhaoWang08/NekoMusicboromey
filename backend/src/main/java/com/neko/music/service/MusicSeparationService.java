package com.neko.music.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.neko.music.Main;
import com.neko.music.database.DatabaseManager;
import com.neko.music.util.AtomicFiles;
import com.neko.music.util.MusicAssetLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Harmony V4 人声 / 伴奏分离任务管理器。
 *
 * <p>所有有效 VIP 请求默认立即并行启动独立常驻 worker，不再受固定工作线程数限制。
 * 仅在当前可用内存不足以容纳下一个 4 GiB 工作集时才短暂进入内存队列，并在内存释放后
 * 自动继续。任务完成前通过事件流提供逐片与最终媒体地址，完整结果写入版本化缓存。</p>
 */
public final class MusicSeparationService {
    private static final String CHUNK_VERSION = "v4";
    private static final String REVISION = "harmony-v4-r2";
    private static final String EXTENSION = ".wav";
    private static final String MODEL = "htdemucs";
    private static final int SAMPLE_RATE = 44100;
    private static final double CHUNK_SECONDS = 45.0;
    private static final int CHUNK_FRAMES = (int) (SAMPLE_RATE * CHUNK_SECONDS);
    private static final int MAX_IDLE_WORKERS = 1;
    private static final long PROCESS_TIMEOUT_MINUTES = 30;
    private static final long MEMORY_RETRY_MILLIS = 1000L;

    public static final String VOCALS_FILE = "vocals-" + CHUNK_VERSION + EXTENSION;
    public static final String ACCOMPANIMENT_FILE = "accompaniment-" + CHUNK_VERSION + EXTENSION;

    private static final Logger logger = LoggerFactory.getLogger(MusicSeparationService.class);
    private static final Pattern SOURCE_CHUNK_PATTERN =
            Pattern.compile("(?:vocals|accompaniment)-\\d{3}" + Pattern.quote(EXTENSION));
    private static final Pattern STORED_CHUNK_PATTERN =
            Pattern.compile("(?:vocals|accompaniment)-" + CHUNK_VERSION + "-\\d{3}" + Pattern.quote(EXTENSION));
    private static final List<String> WORKER_RESOURCES = List.of(
            "harmony_v4.py", "engine.py", "models.py", "fusion.py", "gpu_budget.py");
    private static final String SEPARATION_DEVICE = configuredDevice();

    private static final ConcurrentMap<Integer, Job> JOBS = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedDeque<PersistentWorker> IDLE_WORKERS = new ConcurrentLinkedDeque<>();
    private static final ConcurrentMap<String, PersistentWorker> ACTIVE_WORKERS = new ConcurrentHashMap<>();
    private static final Object SCHEDULER_LOCK = new Object();
    private static final Deque<PendingJob> WAITING = new ArrayDeque<>();
    private static final ScheduledExecutorService MEMORY_RETRY_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "music-separation-memory-retry");
                thread.setDaemon(true);
                return thread;
            });

    private static int runningJobs;
    private static boolean retryScheduled;
    private static volatile Path extractedWorkerScript;
    static volatile MemoryBudget memoryBudget = MemoryBudget.system();

    private MusicSeparationService() {
    }

    private static String configuredDevice() {
        String value = System.getProperty("neko.separation.device", "auto").trim();
        return value.isEmpty() ? "auto" : value;
    }

    /** 同步调用只需要整轨地址，命中缓存时无需逐片读取文件头。 */
    public static Result separate(int musicId) throws IOException {
        return submit(musicId, false, MusicSeparationService::readLanguage).awaitResult();
    }

    /**
     * 提交或复用同一歌曲的分离任务。内存充足时立即并行启动，仅在内存紧张时短暂排队。
     */
    public static Job submit(int musicId) throws IOException {
        return submit(musicId, true, MusicSeparationService::readLanguage);
    }

    @FunctionalInterface
    interface LanguageLookup {
        String read(int musicId) throws IOException;
    }

    private static String readLanguage(int musicId) throws IOException {
        try (var connection = Main.getDatabaseManager().getConnection()) {
            return DatabaseManager.findLanguage(connection, musicId);
        } catch (java.sql.SQLException e) {
            throw new IOException("读取歌曲语言失败", e);
        }
    }

    /** 编辑已提交后，立即撤销排队或正在运行的分离任务。 */
    public static void onLanguageChanged(int musicId, String language) {
        if (language == null || !"纯音乐".equals(language.strip())) return;
        synchronized (SCHEDULER_LOCK) {
            Job job = JOBS.get(musicId);
            if (job == null) return;
            if (WAITING.removeIf(pending -> pending.job() == job)) {
                JOBS.remove(musicId, job);
            }
            job.cancelInstrumental();
        }
    }

    public static boolean isStemFile(String name) {
        return VOCALS_FILE.equals(name) || ACCOMPANIMENT_FILE.equals(name)
                || STORED_CHUNK_PATTERN.matcher(name).matches();
    }

    public static void requireSupportedTrack(int musicId) throws IOException {
        requireSupportedTrack(musicId, MusicSeparationService::readLanguage);
    }

    private static void requireSupportedTrack(int musicId, LanguageLookup lookup) throws IOException {
        String language = lookup.read(musicId);
        if (language == null) throw new SourceMissingException();
        if ("纯音乐".equals(language.strip())) throw new InstrumentalException();
    }

    static Job submit(int musicId, boolean replayChunks, LanguageLookup lookup) throws IOException {
        if (musicId <= 0) {
            throw new IOException("music.id_invalid");
        }
        // 必须先校验语言，缓存命中和复用进行中的任务也不能例外。
        requireSupportedTrack(musicId, lookup);
        Path source = MusicAssetLocator.findAudioFile(musicId)
                .orElseThrow(SourceMissingException::new);
        Path derivedDir = MusicAssetLocator.derivedDir(musicId).toAbsolutePath().normalize();
        Path vocals = derivedDir.resolve(VOCALS_FILE);
        Path accompaniment = derivedDir.resolve(ACCOMPANIMENT_FILE);
        if (validV4Cache(source, vocals, accompaniment)) {
            Job cached = new Job(musicId, lookup);
            if (replayChunks) {
                try {
                    replayCachedChunks(cached, vocals, accompaniment);
                } catch (IOException | UnsupportedAudioFileException e) {
                    logger.warn("分离缓存分片不可用，仅返回整轨 musicId={} 原因={}", musicId, e.getMessage());
                }
            }
            cached.succeed(new Result(vocals, accompaniment));
            return cached;
        }

        PendingJob pending = new PendingJob(
                new Job(musicId, lookup), source, derivedDir, vocals, accompaniment);
        Job existing = JOBS.putIfAbsent(musicId, pending.job());
        if (existing != null) {
            return existing;
        }
        synchronized (SCHEDULER_LOCK) {
            if (pending.job().isFinished()) {
                JOBS.remove(musicId, pending.job());
                throw new InstrumentalException();
            }
            if (WAITING.isEmpty() && memoryBudget.allows(runningJobs, activeWorkerRssBytes())) {
                startPendingLocked(pending);
            } else {
                WAITING.addLast(pending);
                long queuePosition = WAITING.size() - 1L;
                pending.job().queued(queuePosition);
                logger.info("Harmony V4 内存紧张，任务进入等待队列 musicId={} ahead={}",
                        musicId, queuePosition);
                scheduleMemoryRetryLocked();
            }
        }
        return pending.job();
    }

    private static void startPendingLocked(PendingJob pending) {
        runningJobs++;
        pending.job().started();
        try {
            Thread.ofVirtual().name("music-separation-job-", 0).start(
                    () -> runJob(pending.job(), pending.source(), pending.derivedDir(),
                            pending.vocals(), pending.accompaniment()));
        } catch (RuntimeException e) {
            runningJobs = Math.max(0, runningJobs - 1);
            JOBS.remove(pending.job().musicId(), pending.job());
            pending.job().fail("music.separation.failed",
                    new IOException("无法启动人声伴奏分离任务", e));
        }
    }

    /** 重新检查内存并分派等待中的任务；包内可见以便验证内存队列行为。 */
    static void dispatchPending() {
        PersistentWorker idleToClose = null;
        synchronized (SCHEDULER_LOCK) {
            if (!WAITING.isEmpty() && !memoryBudget.allows(runningJobs, activeWorkerRssBytes())) {
                idleToClose = IDLE_WORKERS.pollFirst();
            }
            if (idleToClose == null) {
                dispatchAvailableLocked();
                return;
            }
        }
        // 释放闲置模型进程后再尝试；关闭进程不会占用调度锁。
        idleToClose.close();
        dispatchPending();
    }

    private static void dispatchAvailableLocked() {
        while (!WAITING.isEmpty() && memoryBudget.allows(runningJobs, activeWorkerRssBytes())) {
            startPendingLocked(WAITING.pollFirst());
        }
        if (!WAITING.isEmpty()) {
            scheduleMemoryRetryLocked();
        }
    }

    private static void scheduleMemoryRetryLocked() {
        if (retryScheduled) {
            return;
        }
        retryScheduled = true;
        MEMORY_RETRY_EXECUTOR.schedule(() -> {
            synchronized (SCHEDULER_LOCK) {
                retryScheduled = false;
            }
            dispatchPending();
        }, MEMORY_RETRY_MILLIS, TimeUnit.MILLISECONDS);
    }

    private static long activeWorkerRssBytes() {
        long total = 0L;
        for (PersistentWorker worker : ACTIVE_WORKERS.values()) {
            long rss = worker.rssBytes();
            if (rss <= 0) {
                continue;
            }
            if (total > Long.MAX_VALUE - rss) {
                return Long.MAX_VALUE;
            }
            total += rss;
        }
        return total;
    }

    private static void releaseRunningJob() {
        synchronized (SCHEDULER_LOCK) {
            runningJobs = Math.max(0, runningJobs - 1);
        }
        dispatchPending();
    }

    private static void runJob(Job job, Path source, Path derivedDir, Path vocals, Path accompaniment) {
        Path workDir = null;
        try {
            job.checkLanguage();
            Files.createDirectories(derivedDir);
            deleteChunkFiles(derivedDir);
            workDir = Files.createTempDirectory("neko-music-separation-");
            Path decodedInput = workDir.resolve("input.wav");
            Path chunksDir = workDir.resolve("chunks");
            Files.createDirectories(chunksDir);

            String original = sourceStamp(source);
            Files.deleteIfExists(marker(vocals));
            decodeToWav(source, decodedInput);
            job.checkLanguage();
            int totalChunks = runWorker(job, decodedInput, chunksDir, derivedDir);
            List<Path> vocalChunks = chunkFiles(derivedDir, "vocals");
            List<Path> accompanimentChunks = chunkFiles(derivedDir, "accompaniment");
            if (vocalChunks.size() != totalChunks || accompanimentChunks.size() != totalChunks) {
                throw new IOException("人声伴奏分离分片数量不完整");
            }

            Path mergedVocals = chunksDir.resolve("vocals.wav");
            Path mergedAccompaniment = chunksDir.resolve("accompaniment.wav");
            if (!Files.isRegularFile(mergedVocals) || !Files.isRegularFile(mergedAccompaniment)
                    || Files.size(mergedVocals) <= 44
                    || Files.size(mergedVocals) != Files.size(mergedAccompaniment)) {
                throw new IOException("人声伴奏浮点轨不完整");
            }
            if (!original.equals(sourceStamp(source))) {
                throw new IOException("分离期间音源发生变化");
            }
            job.checkLanguage();
            publish(mergedVocals, vocals);
            publish(mergedAccompaniment, accompaniment);
            if (!job.degraded) {
                writeV4Marker(original, vocals, accompaniment);
            } else {
                Files.deleteIfExists(marker(vocals));
            }

            job.succeed(new Result(vocals, accompaniment));
            logger.info("Harmony V4 分离完成 musicId={} chunks={} vocalsBytes={} accompanimentBytes={}",
                    job.musicId, totalChunks, Files.size(vocals), Files.size(accompaniment));
        } catch (InstrumentalException e) {
            job.fail("music.separation.instrumental", e);
        } catch (SourceMissingException e) {
            job.fail("music.file_missing", e);
        } catch (UnavailableException e) {
            logger.error("Harmony V4 分离服务不可用 musicId={}", job.musicId, e);
            job.fail("music.separation.unavailable", e);
        } catch (Exception e) {
            if (job.isFinished()) return;
            logger.error("Harmony V4 分离失败 musicId={}", job.musicId, e);
            job.fail("music.separation.failed", e instanceof IOException io ? io : new IOException(e));
        } finally {
            deleteTree(workDir);
            JOBS.remove(job.musicId, job);
            releaseRunningJob();
        }
    }

    private static int runWorker(Job job, Path input, Path chunksDir, Path derivedDir)
            throws IOException {
        long startedNanos = System.nanoTime();
        int[] counters = {0, 0};
        JsonObject command = new JsonObject();
        command.addProperty("action", "separate");
        command.addProperty("input", input.toString());
        command.addProperty("outputDir", chunksDir.toString());
        command.addProperty("model", MODEL);
        command.addProperty("chunkSeconds", CHUNK_SECONDS);
        command.addProperty("contextSeconds", 2.0);
        executeWorker(job, command, event -> {
            String type = event.has("event") ? event.get("event").getAsString() : "";
            switch (type) {
                case "start" -> {
                    String reportedDevice = event.has("device")
                            ? event.get("device").getAsString() : "";
                    if (counters[0] != 0 || !event.has("revision")
                            || !REVISION.equals(event.get("revision").getAsString())
                            || !("cpu".equals(reportedDevice) || "cuda".equals(reportedDevice))
                            || event.get("sampleRate").getAsInt() != SAMPLE_RATE
                            || event.get("chunkSeconds").getAsDouble() != CHUNK_SECONDS) {
                        throw new IllegalStateException("V4 工作进程版本或参数不符");
                    }
                    counters[0] = event.get("totalChunks").getAsInt();
                    job.meta(counters[0], SAMPLE_RATE, reportedDevice, CHUNK_SECONDS);
                    logger.info("Harmony V4 分离开始 musicId={} device={} chunks={}",
                            job.musicId, reportedDevice, counters[0]);
                }
                case "chunk" -> {
                    int index = event.get("index").getAsInt();
                    if (index != counters[1] || index >= counters[0]) {
                        throw new IllegalStateException("人声伴奏分离分片顺序异常");
                    }
                    try {
                        String vocalsName = safeChunkName(event.get("vocals").getAsString());
                        String accompanimentName = safeChunkName(event.get("accompaniment").getAsString());
                        Path finalVocals = derivedDir.resolve(chunkFileName("vocals", index));
                        Path finalAccompaniment = derivedDir.resolve(chunkFileName("accompaniment", index));
                        if (!vocalsName.equals("vocals-%03d.wav".formatted(index))
                                || !accompanimentName.equals("accompaniment-%03d.wav".formatted(index))) {
                            throw new IOException("V4 分片名称与事件不一致");
                        }
                        job.checkLanguage();
                        publish(chunksDir.resolve(vocalsName), finalVocals);
                        publish(chunksDir.resolve(accompanimentName), finalAccompaniment);
                        job.chunk(
                                index,
                                counters[0],
                                event.get("startSec").getAsDouble(),
                                event.get("endSec").getAsDouble(),
                                finalVocals.getFileName().toString(),
                                finalAccompaniment.getFileName().toString());
                        counters[1]++;
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                }
                case "done" -> {
                    if (event.get("totalChunks").getAsInt() != counters[0]) {
                        throw new IllegalStateException("V4 完成事件分片数不符");
                    }
                    job.degraded = event.get("degraded").getAsBoolean();
                    if (job.degraded) {
                        logger.warn("Harmony V4 已回退，本次结果不复用 musicId={}", job.musicId);
                    }
                }
                default -> logger.debug("忽略未知分离事件 type={}", type);
            }
        });
        int totalChunks = counters[0];
        int completedChunks = counters[1];
        if (totalChunks <= 0 || completedChunks != totalChunks) {
            throw new IOException("人声伴奏分离未完成全部分片");
        }
        logger.info("Harmony V4 分片进程完成 musicId={} chunks={} elapsedMs={}",
                job.musicId, totalChunks, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos));
        return totalChunks;
    }

    private static String safeChunkName(String name) throws IOException {
        if (name == null || !SOURCE_CHUNK_PATTERN.matcher(name).matches()) {
            throw new IOException("人声伴奏分离返回了非法文件名");
        }
        return name;
    }

    private static String chunkFileName(String stem, int index) {
        return "%s-%s-%03d".formatted(stem, CHUNK_VERSION, index) + EXTENSION;
    }

    /** 从整轨帧数确定末片边界。先核对全部双轨，避免中途缺片时客户端误判已收齐。 */
    private static void replayCachedChunks(Job job, Path vocals, Path accompaniment)
            throws IOException, UnsupportedAudioFileException {
        int frames = wavFrames(vocals);
        if (wavFrames(accompaniment) != frames) {
            throw new IOException("整轨帧数不一致");
        }
        int count = Math.ceilDiv(frames, CHUNK_FRAMES);
        for (int i = 0; i < count; i++) {
            int expected = Math.min(CHUNK_FRAMES, frames - i * CHUNK_FRAMES);
            Path voice = vocals.resolveSibling(chunkFileName("vocals", i));
            Path other = accompaniment.resolveSibling(chunkFileName("accompaniment", i));
            if (Files.size(voice) != Files.size(other)
                    || wavFrames(voice) != expected || wavFrames(other) != expected) {
                throw new IOException("分片双轨不完整，序号=" + i);
            }
        }
        job.meta(count, SAMPLE_RATE, "cache", CHUNK_SECONDS);
        for (int i = 0; i < count; i++) {
            double end = i == count - 1 ? frames / (double) SAMPLE_RATE : (i + 1) * CHUNK_SECONDS;
            job.chunk(i, count, i * CHUNK_SECONDS, end,
                    chunkFileName("vocals", i), chunkFileName("accompaniment", i));
        }
    }

    private static int wavFrames(Path file) throws IOException, UnsupportedAudioFileException {
        AudioFileFormat wav = AudioSystem.getAudioFileFormat(file.toFile());
        AudioFormat format = wav.getFormat();
        int frames = wav.getFrameLength();
        if (!AudioFileFormat.Type.WAVE.equals(wav.getType()) || frames <= 0
                || !AudioFormat.Encoding.PCM_FLOAT.equals(format.getEncoding())
                || format.getSampleRate() != SAMPLE_RATE || format.getChannels() != 2
                || format.getSampleSizeInBits() != 32 || Files.size(file) < 44L + frames * 8L) {
            throw new IOException("分离音轨格式或长度异常：" + file.getFileName());
        }
        return frames;
    }

    private static List<Path> chunkFiles(Path derivedDir, String stem) throws IOException {
        String prefix = stem + "-" + CHUNK_VERSION + "-";
        try (Stream<Path> files = Files.list(derivedDir)) {
            return files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().startsWith(prefix))
                    .sorted()
                    .toList();
        }
    }

    private static void deleteChunkFiles(Path derivedDir) throws IOException {
        try (Stream<Path> files = Files.list(derivedDir)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                if (STORED_CHUNK_PATTERN.matcher(path.getFileName().toString()).matches()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void decodeToWav(Path source, Path target) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(
                MusicQualityService.resolveFfmpeg(),
                "-hide_banner",
                "-nostdin",
                "-loglevel", "error",
                "-y",
                "-i", source.toString(),
                "-vn",
                "-ac", "2",
                "-ar", Integer.toString(SAMPLE_RATE),
                "-c:a", "pcm_f32le",
                target.toString());
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process process;
        try {
            process = pb.start();
        } catch (IOException e) {
            throw new UnavailableException("FFmpeg 不可用", e);
        }
        try {
            if (!process.waitFor(5, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                throw new IOException("人声伴奏分离音频解码超时");
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(target) || Files.size(target) == 0) {
                throw new IOException("人声伴奏分离音频解码失败");
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("人声伴奏分离音频解码被中断", e);
        }
    }

    private static void executeWorker(Job job, JsonObject command, Consumer<JsonObject> handler)
            throws IOException {
        PersistentWorker worker = IDLE_WORKERS.pollFirst();
        if (worker == null) {
            worker = new PersistentWorker();
        }
        ACTIVE_WORKERS.put(job.jobId(), worker);
        boolean healthy = false;
        try {
            worker.execute(job, command, handler);
            healthy = true;
        } finally {
            ACTIVE_WORKERS.remove(job.jobId(), worker);
            releaseWorker(worker, healthy);
        }
    }

    private static void releaseWorker(PersistentWorker worker, boolean healthy) {
        // GPU 进程使用 1.7 GiB 级显存且显存可能与同机其他服务共享，任务后立即释放；
        // auto 模式也不保留 CPU 空闲进程，让下个任务重新判断是否可使用 GPU。
        if (!healthy || !"cpu".equals(worker.device) || !"cpu".equals(SEPARATION_DEVICE)) {
            worker.close();
            return;
        }
        boolean retained = false;
        synchronized (IDLE_WORKERS) {
            if (IDLE_WORKERS.size() < MAX_IDLE_WORKERS) {
                IDLE_WORKERS.addFirst(worker);
                retained = true;
            }
        }
        if (!retained) {
            worker.close();
        }
    }

    /** Harmony V4 常驻工作进程；每个并行任务独占一个进程。 */
    private static final class PersistentWorker {
        private Process process;
        private BufferedWriter input;
        private BufferedReader output;
        private TailBuffer stderr;
        private String fingerprint = "";
        private String device = "cpu";

        private synchronized void execute(Job job, JsonObject command, Consumer<JsonObject> handler) throws IOException {
            ensureStarted();
            CompletableFuture<?> killer = CompletableFuture.runAsync(process::destroyForcibly,
                    CompletableFuture.delayedExecutor(PROCESS_TIMEOUT_MINUTES, TimeUnit.MINUTES));
            try {
                job.attachWorker(process);
                input.write(command.toString());
                input.newLine();
                input.flush();
                boolean done = false;
                String line;
                while ((line = output.readLine()) != null) {
                    if (line.isBlank()) {
                        continue;
                    }
                    JsonObject event;
                    try {
                        event = JsonParser.parseString(line).getAsJsonObject();
                    } catch (RuntimeException e) {
                        throw new IOException("无法解析人声伴奏分离输出", e);
                    }
                    String type = event.has("event") ? event.get("event").getAsString() : "";
                    if ("start".equals(type) && event.has("device")) {
                        device = event.get("device").getAsString();
                    }
                    if ("error".equals(type)) {
                        throw new IOException(event.has("message")
                                ? event.get("message").getAsString()
                                : "人声伴奏分离失败");
                    }
                    try {
                        handler.accept(event);
                    } catch (java.io.UncheckedIOException e) {
                        throw e.getCause();
                    } catch (RuntimeException e) {
                        throw new IOException("处理人声伴奏分离事件失败", e);
                    }
                    if ("done".equals(type)) {
                        done = true;
                        break;
                    }
                }
                if (!done) {
                    throw new IOException("人声伴奏分离工作进程提前退出: " + stderrTail());
                }
            } catch (IOException | RuntimeException e) {
                // 中断后输出流可能还有上一首的事件，不允许跨任务消费。
                closeQuietly();
                throw e;
            } finally {
                job.attachWorker(null);
                killer.cancel(false);
                if (process != null && !process.isAlive()) {
                    closeQuietly();
                }
            }
        }

        private void ensureStarted() throws IOException {
            String python = System.getProperty("neko.separation.python", "python3");
            Path script = resolveWorkerScript();
            String weights = System.getProperty("neko.separation.weights", "").trim();
            String wanted = python + "\n" + script + "\n" + weights + "\n" + SEPARATION_DEVICE;
            if (process != null && process.isAlive() && wanted.equals(fingerprint)) {
                return;
            }
            closeQuietly();
            if (!Files.isRegularFile(script)) {
                throw new UnavailableException("人声伴奏分离工作脚本不存在", null);
            }
            List<String> command = new ArrayList<>(List.of(
                    python,
                    script.toString(),
                    "--daemon",
                    "--model", MODEL));
            if (!weights.isEmpty()) {
                command.add("--weights-dir");
                command.add(weights);
            }
            if (!SEPARATION_DEVICE.isEmpty()) {
                command.add("--device");
                command.add(SEPARATION_DEVICE);
            }
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.environment().putIfAbsent("OPENBLAS_NUM_THREADS", "1");
            pb.environment().putIfAbsent("OMP_NUM_THREADS", "8");
            pb.environment().putIfAbsent("MKL_NUM_THREADS", "8");
            pb.environment().putIfAbsent("NEKO_HARMONY_V4_THREADS", "8");
            try {
                process = pb.start();
            } catch (IOException e) {
                throw new UnavailableException("人声伴奏分离引擎不可用", e);
            }
            input = new BufferedWriter(new OutputStreamWriter(
                    process.getOutputStream(), StandardCharsets.UTF_8));
            output = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8));
            stderr = new TailBuffer(64 * 1024);
            InputStream errors = process.getErrorStream();
            TailBuffer buffer = stderr;
            Thread.ofVirtual().start(() -> drain(errors, buffer));
            fingerprint = wanted;
            logger.info("Harmony V4 常驻工作进程已启动 script={}", script);
        }

        private long rssBytes() {
            Process current = process;
            if (current == null || !current.isAlive()) {
                return 0L;
            }
            Path status = Path.of("/proc", Long.toString(current.pid()), "status");
            try {
                for (String line : Files.readAllLines(status)) {
                    if (!line.startsWith("VmRSS:")) {
                        continue;
                    }
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length >= 2) {
                        long kib = Long.parseLong(parts[1]);
                        return kib > 0 && kib <= Long.MAX_VALUE / 1024L ? kib * 1024L : 0L;
                    }
                }
            } catch (IOException | NumberFormatException ignored) {
                // 非 Linux 环境拿不到 VmRSS，按 0 处理；调度仍受剩余预算约束。
            }
            return 0L;
        }

        private String stderrTail() {
            return stderr == null ? "" : tail(stderr.text(StandardCharsets.UTF_8).trim());
        }

        private synchronized void close() {
            if (process != null && process.isAlive()) {
                try {
                    input.write("{\"action\":\"shutdown\"}");
                    input.newLine();
                    input.flush();
                    if (!process.waitFor(2, TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                    }
                } catch (Exception e) {
                    process.destroyForcibly();
                }
            }
            closeQuietly();
        }

        private void closeQuietly() {
            if (process != null) {
                process.destroyForcibly();
            }
            closeStream(input);
            closeStream(output);
            process = null;
            input = null;
            output = null;
            stderr = null;
            fingerprint = "";
            device = "cpu";
        }
    }

    private static void closeStream(AutoCloseable stream) {
        if (stream == null) {
            return;
        }
        try {
            stream.close();
        } catch (Exception ignored) {
            // 进程退出时管道可能已关闭。
        }
    }

    private static Path resolveWorkerScript() throws IOException {
        String configured = System.getProperty("neko.separation.worker");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        Path cached = extractedWorkerScript;
        if (cached != null) {
            return cached;
        }
        synchronized (MusicSeparationService.class) {
            if (extractedWorkerScript != null) {
                return extractedWorkerScript;
            }
            Path dir = Path.of(System.getProperty("java.io.tmpdir"), ".neko", "harmony_v4");
            Files.createDirectories(dir);
            for (String name : WORKER_RESOURCES) {
                try (InputStream in = MusicSeparationService.class.getResourceAsStream(
                        "/python/harmony_v4/" + name)) {
                    if (in == null) {
                        throw new IOException("JAR 内缺少 Harmony V4 工作脚本: " + name);
                    }
                    AtomicFiles.writeAndReplace(in, dir.resolve(name));
                }
            }
            extractedWorkerScript = dir.resolve("harmony_v4.py");
            return extractedWorkerScript;
        }
    }

    private static void drain(InputStream input, OutputStream output) {
        byte[] buffer = new byte[4096];
        try (input) {
            int count;
            while ((count = input.read(buffer)) >= 0) {
                output.write(buffer, 0, count);
            }
        } catch (IOException ignored) {
            // 进程被终止时管道关闭；退出码分支负责给出明确错误。
        }
    }

    /** 只保留进程标准错误末尾，避免常驻 worker 运行数天后无界占用堆内存。 */
    private static final class TailBuffer extends OutputStream {
        private final byte[] buffer;
        private int size;
        private int cursor;

        private TailBuffer(int capacity) {
            this.buffer = new byte[capacity];
        }

        @Override
        public synchronized void write(int value) {
            buffer[cursor] = (byte) value;
            cursor = (cursor + 1) % buffer.length;
            size = Math.min(size + 1, buffer.length);
        }

        @Override
        public synchronized void write(byte[] values, int offset, int length) {
            for (int i = 0; i < length; i++) {
                write(values[offset + i]);
            }
        }

        private synchronized String text(java.nio.charset.Charset charset) {
            byte[] ordered = new byte[size];
            if (size < buffer.length) {
                System.arraycopy(buffer, 0, ordered, 0, size);
            } else {
                int first = buffer.length - cursor;
                System.arraycopy(buffer, cursor, ordered, 0, first);
                System.arraycopy(buffer, 0, ordered, first, cursor);
            }
            return new String(ordered, charset);
        }
    }

    private static String tail(String detail) {
        if (detail.length() <= 4000) {
            return detail;
        }
        return detail.substring(detail.length() - 4000);
    }

    private static void publish(Path source, Path destination) throws IOException {
        AtomicFiles.linkOrCopyAndReplace(source, destination);
    }

    private static Path marker(Path vocals) {
        return vocals.resolveSibling("harmony-v4.ready");
    }

    static String sourceStamp(Path path) throws IOException {
        // Unix 上即使原地替换且保留 mtime，ctime 仍会改变。派生文件硬链接清理会改变
        // ctime，因此只对原始音源使用这一项。
        String stamp = stamp(path);
        return path.getFileSystem().supportedFileAttributeViews().contains("unix")
                ? stamp + "|" + Files.getAttribute(path, "unix:ctime") : stamp;
    }

    private static String stamp(Path path) throws IOException {
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class);
        return a.fileKey() + "|" + a.size() + "|" + a.lastModifiedTime() + "|" + a.creationTime();
    }

    private static String manifest(String source, Path vocals, Path other) throws IOException {
        return String.join("\n", REVISION, source, stamp(vocals), stamp(other));
    }

    static void writeV4Marker(String source, Path vocals, Path other) throws IOException {
        byte[] bytes = manifest(source, vocals, other).getBytes(StandardCharsets.UTF_8);
        AtomicFiles.writeAndReplace(new ByteArrayInputStream(bytes), marker(vocals));
    }

    static boolean validV4Cache(Path source, Path vocals, Path other) {
        try {
            Path ready = marker(vocals);
            return Files.isRegularFile(ready) && Files.size(ready) < 4096
                    && Files.size(vocals) > 44 && Files.size(vocals) == Files.size(other)
                    && Files.readString(ready).equals(manifest(sourceStamp(source), vocals, other));
        } catch (IOException missingOrChanged) {
            return false;
        }
    }

    private static void deleteTree(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    logger.warn("清理人声伴奏分离临时文件失败: {}", path, e);
                }
            });
        } catch (IOException e) {
            logger.warn("遍历人声伴奏分离临时目录失败: {}", root, e);
        }
    }

    private record PendingJob(Job job, Path source, Path derivedDir, Path vocals, Path accompaniment) {
    }

    public record Result(Path vocals, Path accompaniment) {
    }

    public record Event(String name, Map<String, Object> data) {
        public Event {
            data = Map.copyOf(data);
        }
    }

    /** 一个可被多个 SSE 连接订阅、并可供同步接口等待的任务。 */
    public static final class Job {
        private final String jobId = UUID.randomUUID().toString();
        private final int musicId;
        private final List<Event> events = new ArrayList<>();
        private boolean finished;
        private boolean degraded;
        private Result result;
        private IOException failure;
        private String errorKey;

        private final LanguageLookup lookup;

        private Job(int musicId, LanguageLookup lookup) {
            this.musicId = musicId;
            this.lookup = lookup;
        }

        private Process workerProcess;

        private synchronized void attachWorker(Process process) throws InstrumentalException {
            if (process != null && finished) throw new InstrumentalException();
            workerProcess = process;
        }

        private synchronized void cancelInstrumental() {
            if (finished) return;
            fail("music.separation.instrumental", new InstrumentalException());
            // 只停止当前任务独占的进程，归还进程池之前会解除绑定。
            if (workerProcess != null) workerProcess.destroyForcibly();
        }

        private void checkLanguage() throws IOException {
            requireSupportedTrack(musicId, lookup);
            if (isFinished()) throw new InstrumentalException();
        }

        public String jobId() {
            return jobId;
        }

        public int musicId() {
            return musicId;
        }

        /**
         * 读取指定序号之后的事件；返回 null 表示任务终止且已无更多事件。
         */
        public synchronized Event awaitEvent(int index) throws InterruptedException {
            while (index >= events.size() && !finished) {
                wait();
            }
            return index < events.size() ? events.get(index) : null;
        }

        synchronized Result awaitResult() throws IOException {
            while (!finished) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("等待人声伴奏分离被中断", e);
                }
            }
            if (failure != null) {
                if (failure instanceof InstrumentalException instrumental) throw instrumental;
                if (failure instanceof SourceMissingException sourceMissing) {
                    throw sourceMissing;
                }
                if (failure instanceof UnavailableException unavailable) {
                    throw unavailable;
                }
                throw new IOException(failure.getMessage(), failure);
            }
            return result;
        }

        private synchronized void queued(long queuePosition) {
            emit("queued", linkedMap(
                    "jobId", jobId,
                    "musicId", musicId,
                    "state", "queued",
                    "queuePosition", queuePosition));
        }

        private synchronized void started() {
            emit("start", linkedMap(
                    "jobId", jobId,
                    "musicId", musicId,
                    "state", "running"));
        }

        private synchronized void meta(int totalChunks, int sampleRate, String device,
                                       double chunkSeconds) {
            emit("meta", linkedMap(
                    "totalChunks", totalChunks,
                    "sampleRate", sampleRate,
                    "device", device,
                    "chunkSeconds", chunkSeconds));
        }

        private synchronized void chunk(int index, int totalChunks, double startSec, double endSec,
                                        String vocalsFile, String accompanimentFile) {
            emit("chunk", linkedMap(
                    "index", index,
                    "totalChunks", totalChunks,
                    "startSec", startSec,
                    "endSec", endSec,
                    "vocalsFile", vocalsFile,
                    "accompanimentFile", accompanimentFile));
        }

        private synchronized void succeed(Result result) {
            if (finished) return;
            this.result = result;
            emit("done", linkedMap(
                    "vocalsFile", result.vocals().getFileName().toString(),
                    "accompanimentFile", result.accompaniment().getFileName().toString()));
            finished = true;
            notifyAll();
        }

        private synchronized void fail(String errorKey, IOException failure) {
            if (finished) return;
            this.errorKey = errorKey;
            this.failure = failure;
            emit("error", linkedMap("messageKey", errorKey));
            finished = true;
            notifyAll();
        }

        public synchronized boolean isFinished() {
            return finished;
        }

        public synchronized String errorKey() {
            return errorKey;
        }

        private synchronized void emit(String name, Map<String, Object> data) {
            if (finished) return;
            events.add(new Event(name, data));
            notifyAll();
        }
    }

    private static Map<String, Object> linkedMap(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return map;
    }

    public static final class InstrumentalException extends IOException {
        public InstrumentalException() {
            super("music.separation.instrumental");
        }
    }

    /** 曲目或源音频文件缺失。 */
    public static final class SourceMissingException extends IOException {
        public SourceMissingException() {
            super("music.file_missing");
        }
    }

    /** 分离运行时未安装或不可执行。 */
    public static final class UnavailableException extends IOException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
