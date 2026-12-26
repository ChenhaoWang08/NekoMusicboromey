package com.neko.music.util;

import jakarta.servlet.AsyncContext;

import java.io.PrintWriter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 长连接 SSE 的周期注释帧心跳。
 *
 * <p>Jetty 默认连接空闲超时为 30 秒；外部导入、人声伴奏分离等流程可能长时间没有业务事件，
 * 若不发送任何字节，容器会在 30 秒空闲后触发 {@code Idle timeout expired}。
 * 心跳帧以 {@code :} 开头，不是 SSE 事件，不会污染客户端事件处理。</p>
 */
public final class SseHeartbeat implements AutoCloseable {
    public static final long DEFAULT_INTERVAL_MS = 15_000L;

    private static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(4,
            runnable -> {
                Thread thread = new Thread(runnable, "sse-heartbeat");
                thread.setDaemon(true);
                return thread;
            });

    private final Object writeLock = new Object();
    private final AsyncContext asyncContext;
    private final PrintWriter writer;
    private final ScheduledFuture<?> task;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private SseHeartbeat(AsyncContext asyncContext, PrintWriter writer, long intervalMs) {
        this.asyncContext = asyncContext;
        this.writer = writer;
        long interval = Math.max(1_000L, intervalMs);
        this.task = SCHEDULER.scheduleAtFixedRate(
                this::beat, interval, interval, TimeUnit.MILLISECONDS);
    }

    public static SseHeartbeat start(AsyncContext asyncContext, PrintWriter writer) {
        return start(asyncContext, writer, DEFAULT_INTERVAL_MS);
    }

    public static SseHeartbeat start(AsyncContext asyncContext, PrintWriter writer, long intervalMs) {
        return new SseHeartbeat(asyncContext, writer, intervalMs);
    }

    /** 所有对同一个 PrintWriter 的写入都必须持有这把锁，避免与心跳线程并发。 */
    public Object writeLock() {
        return writeLock;
    }

    public boolean isClosed() {
        return closed.get();
    }

    private void beat() {
        if (closed.get()) {
            return;
        }
        synchronized (writeLock) {
            if (closed.get()) {
                return;
            }
            try {
                writer.print(": keep-alive\n\n");
                writer.flush();
                if (writer.checkError()) {
                    finishLocked();
                }
            } catch (RuntimeException e) {
                finishLocked();
            }
        }
    }

    private void finishLocked() {
        if (closed.compareAndSet(false, true)) {
            task.cancel(false);
            completeQuietly();
        }
    }

    private void completeQuietly() {
        if (asyncContext == null) {
            return;
        }
        try {
            asyncContext.complete();
        } catch (IllegalStateException ignored) {
            // 连接已结束或已被容器回收
        }
    }

    /** 结束心跳；调用方负责在锁内写完收尾帧后再调用。 */
    @Override
    public void close() {
        closed.set(true);
        task.cancel(false);
    }
}
