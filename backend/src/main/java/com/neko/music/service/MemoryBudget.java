package com.neko.music.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * 根据当前可用内存控制 V4 分离任务的并行准入。
 *
 * <p>每个活跃任务按 4 GiB 的峰值工作集预留；正在运行的 worker 已实际占用的 RSS 会从
 * 预留在外扣减，避免同一份内存被重复计算。只有当前可用内存加回活跃 worker RSS 后仍不足
 * 新任务预算时，调用方才需要把任务短暂排队。</p>
 */
final class MemoryBudget {
    static final long DEFAULT_JOB_BYTES = 4L * 1024 * 1024 * 1024;
    private static final long UNLIMITED_LIMIT_THRESHOLD = 1L << 60;
    private static final Path MEMINFO = Path.of("/proc/meminfo");
    private static final Path CGROUP_V2_LIMIT = Path.of("/sys/fs/cgroup/memory.max");
    private static final Path CGROUP_V2_CURRENT = Path.of("/sys/fs/cgroup/memory.current");
    private static final Path CGROUP_V1_LIMIT = Path.of("/sys/fs/cgroup/memory/memory.limit_in_bytes");
    private static final Path CGROUP_V1_CURRENT = Path.of("/sys/fs/cgroup/memory/memory.usage_in_bytes");

    private final LongSupplier availableMemoryBytes;
    private final long jobBytes;

    MemoryBudget(LongSupplier availableMemoryBytes, long jobBytes) {
        this.availableMemoryBytes = availableMemoryBytes;
        this.jobBytes = Math.max(1L, jobBytes);
    }

    static MemoryBudget system() {
        return new MemoryBudget(MemoryBudget::availableSystemMemoryBytes, DEFAULT_JOB_BYTES);
    }

    boolean allows(int runningJobs, long activeWorkerRssBytes) {
        long available = Math.max(0L, availableMemoryBytes.getAsLong());
        long activeRss = Math.max(0L, activeWorkerRssBytes);
        long effectiveAvailable = saturatedAdd(available, activeRss);
        long required = saturatedMultiply(Math.max(0, runningJobs) + 1L, jobBytes);
        return effectiveAvailable >= required;
    }

    static long availableSystemMemoryBytes() {
        long hostAvailable = readMemAvailable();
        long cgroupAvailable = cgroupHeadroom();
        if (hostAvailable < 0) {
            return cgroupAvailable < 0 ? Long.MAX_VALUE : cgroupAvailable;
        }
        if (cgroupAvailable < 0) {
            return hostAvailable;
        }
        return Math.min(hostAvailable, cgroupAvailable);
    }

    private static long readMemAvailable() {
        try {
            List<String> lines = Files.readAllLines(MEMINFO);
            for (String line : lines) {
                if (!line.startsWith("MemAvailable:")) {
                    continue;
                }
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 2) {
                    long kib = Long.parseLong(parts[1]);
                    if (kib >= 0) {
                        return saturatedMultiply(kib, 1024L);
                    }
                }
                return -1L;
            }
        } catch (IOException | NumberFormatException ignored) {
            // 非 Linux 环境没有 /proc；返回未知并允许调用方继续并行。
        }
        return -1L;
    }

    private static long cgroupHeadroom() {
        long v2 = cgroupHeadroom(CGROUP_V2_LIMIT, CGROUP_V2_CURRENT);
        long v1 = cgroupHeadroom(CGROUP_V1_LIMIT, CGROUP_V1_CURRENT);
        if (v2 < 0) {
            return v1;
        }
        if (v1 < 0) {
            return v2;
        }
        return Math.min(v2, v1);
    }

    private static long cgroupHeadroom(Path limitPath, Path currentPath) {
        try {
            if (!Files.isReadable(limitPath) || !Files.isReadable(currentPath)) {
                return -1L;
            }
            String limitText = Files.readString(limitPath).trim();
            if (limitText.isEmpty() || "max".equalsIgnoreCase(limitText)) {
                return -1L;
            }
            long limit = Long.parseLong(limitText);
            if (limit <= 0 || limit >= UNLIMITED_LIMIT_THRESHOLD) {
                return -1L;
            }
            long current = Long.parseLong(Files.readString(currentPath).trim());
            return Math.max(0L, limit - current);
        } catch (IOException | NumberFormatException ignored) {
            return -1L;
        }
    }

    private static long saturatedMultiply(long left, long right) {
        if (left <= 0 || right <= 0) {
            return 0L;
        }
        if (left > Long.MAX_VALUE / right) {
            return Long.MAX_VALUE;
        }
        return left * right;
    }

    private static long saturatedAdd(long left, long right) {
        if (left > Long.MAX_VALUE - right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }
}
