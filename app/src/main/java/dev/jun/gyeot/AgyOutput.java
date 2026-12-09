package dev.jun.gyeot;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The worker waits interruptibly. Only the reader owns stdout, including when a turn is stopped. */
final class AgyOutput implements AutoCloseable {
    private record Line(String value, IOException failure) {}
    private final ArrayBlockingQueue<Line> lines = new ArrayBlockingQueue<>(16);
    private final Thread reader;
    private final long timeoutNanos;
    private final boolean idleTimeout;
    private long activity = System.nanoTime();

    AgyOutput(InputStream stream, long timeoutMs, boolean idleTimeout) {
        this.idleTimeout = idleTimeout;
        timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        reader = new Thread(() -> read(stream), "agy-output");
        reader.setDaemon(true);
        reader.start();
    }

    private void read(InputStream stream) {
        try {
            try (BufferedReader input = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                for (String line; (line = input.readLine()) != null; ) lines.put(new Line(line, null));
            } catch (IOException failure) {
                lines.put(new Line(null, failure));
                return;
            }
            lines.put(new Line(null, null));
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    void progress() { if (idleTimeout) activity = System.nanoTime(); }

    String next(AgyRunner.Bridge bridge) throws IOException, InterruptedException {
        for (;;) {
            long last = activity;
            if (idleTimeout && bridge != null) last = Math.max(last, bridge.activity);
            long left = timeoutNanos - (System.nanoTime() - last);
            if (left <= 0) {
                // The tool owns its own network/process deadlines. Allow it to finish and hand back its receipt.
                if (idleTimeout && bridge != null && bridge.busy) left = timeoutNanos;
                else throw new SocketTimeoutException("Antigravity에서 다음 응답을 받지 못했어요.");
            }
            Line line = lines.poll(left, TimeUnit.NANOSECONDS);
            if (line == null) continue;
            if (line.failure != null) throw line.failure;
            return line.value;
        }
    }

    @Override public void close() { reader.interrupt(); }
}
