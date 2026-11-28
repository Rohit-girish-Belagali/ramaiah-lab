package codelab.judge;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ToLongFunction;

/** Starts a process and enforces the wall clock, memory and output limits from outside. */
final class ProcessRunner {
    private ProcessRunner() {}

    static Process start(Launch launch, Path dir) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(launch.command()).directory(dir.toFile());
        builder.environment().clear();
        builder.environment().putAll(launch.environment());
        return builder.start();
    }

    static RunResult run(Launch launch, Path dir, String stdin, Limits limits)
            throws IOException, InterruptedException {
        ToLongFunction<Process> probe = launch.memoryProbe();
        long start = System.nanoTime();
        Process process = start(launch, dir);
        AtomicBoolean tooMuchOutput = new AtomicBoolean();
        Capture out = new Capture(process.getInputStream(), limits.outputBytes(), tooMuchOutput);
        Capture err = new Capture(process.getErrorStream(), limits.outputBytes(), tooMuchOutput);
        Thread outThread = daemon(out);
        Thread errThread = daemon(err);
        daemon(() -> {
            try (OutputStream in = process.getOutputStream()) {
                in.write(stdin.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // The program may exit without reading all of its input.
            }
        });

        boolean timedOut = false;
        boolean overMemory = false;
        long peakKb = 0;
        long nextProbe = 0;
        while (!process.waitFor(10, TimeUnit.MILLISECONDS)) {
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            if (elapsed > limits.wallMillis()) {
                timedOut = true;
            } else if (probe != null && elapsed >= nextProbe) {
                long kb = probe.applyAsLong(process);
                peakKb = Math.max(peakKb, kb);
                overMemory = kb > limits.memoryMb() * 1024L;
                nextProbe = elapsed + 60;
            }
            if (timedOut || overMemory || tooMuchOutput.get()) {
                kill(process, launch.onKill());
                break;
            }
        }
        process.waitFor(5, TimeUnit.SECONDS);
        long millis = (System.nanoTime() - start) / 1_000_000;
        outThread.join(2000);
        errThread.join(2000);
        int exit = process.isAlive() ? -1 : process.exitValue();
        return new RunResult(exit, out.text(), err.text(), millis, peakKb, timedOut, overMemory, tooMuchOutput.get());
    }

    static void kill(Process process, Runnable onKill) {
        if (onKill != null) onKill.run();
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    static Thread daemon(Runnable task) {
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
        return t;
    }

    /** Collects a stream up to a size limit, then keeps draining so the process never blocks. */
    private static final class Capture implements Runnable {
        private final InputStream in;
        private final int limit;
        private final AtomicBoolean overflow;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        Capture(InputStream in, int limit, AtomicBoolean overflow) {
            this.in = in;
            this.limit = limit;
            this.overflow = overflow;
        }

        @Override public void run() {
            byte[] buffer = new byte[8192];
            try {
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    synchronized (bytes) {
                        int room = limit - bytes.size();
                        if (room > 0) bytes.write(buffer, 0, Math.min(n, room));
                        if (n > room) overflow.set(true);
                    }
                }
            } catch (IOException ignored) {
                // The stream closes when the process is killed.
            }
        }

        String text() {
            synchronized (bytes) {
                return bytes.toString(StandardCharsets.UTF_8);
            }
        }
    }
}
