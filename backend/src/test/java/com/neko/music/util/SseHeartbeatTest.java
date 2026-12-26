package com.neko.music.util;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SseHeartbeatTest {

    @Test
    void writesCommentHeartbeatToKeepConnectionAlive() throws Exception {
        StringWriter buffer = new StringWriter();
        PrintWriter writer = new PrintWriter(buffer, true);
        AtomicInteger completed = new AtomicInteger();
        AsyncContext asyncContext = new StubAsyncContext(completed);

        SseHeartbeat heartbeat = SseHeartbeat.start(asyncContext, writer, 1_000L);
        try {
            long deadline = System.currentTimeMillis() + 3_500L;
            while (System.currentTimeMillis() < deadline && !buffer.toString().contains(": keep-alive")) {
                Thread.sleep(50L);
            }
            assertTrue(buffer.toString().contains(": keep-alive"));
        } finally {
            heartbeat.close();
        }
    }

    private static final class StubAsyncContext implements AsyncContext {
        private final AtomicInteger completed;

        private StubAsyncContext(AtomicInteger completed) {
            this.completed = completed;
        }

        @Override
        public void complete() {
            completed.incrementAndGet();
        }

        @Override
        public ServletRequest getRequest() {
            return null;
        }

        @Override
        public ServletResponse getResponse() {
            return null;
        }

        @Override
        public boolean hasOriginalRequestAndResponse() {
            return false;
        }

        @Override
        public void dispatch() {
        }

        @Override
        public void dispatch(String path) {
        }

        @Override
        public void dispatch(ServletContext context, String path) {
        }

        @Override
        public void start(Runnable run) {
            run.run();
        }

        @Override
        public void addListener(AsyncListener listener) {
        }

        @Override
        public void addListener(AsyncListener listener, ServletRequest request, ServletResponse response) {
        }

        @Override
        public <T extends AsyncListener> T createListener(Class<T> clazz) throws ServletException {
            return null;
        }

        @Override
        public void setTimeout(long timeout) {
        }

        @Override
        public long getTimeout() {
            return 0;
        }
    }
}
