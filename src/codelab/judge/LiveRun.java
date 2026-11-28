package codelab.judge;

import codelab.common.Json;
import codelab.common.Lang;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * One interactive run. Output is collected as it is printed, and what the user types is recorded
 * in between, so the transcript reads like a real terminal: question, answer, next line.
 */
public final class LiveRun implements Runnable {
    private static final int WALL_SECONDS = 180;
    private static final int IDLE_SECONDS = 90;
    private static final int ABANDONED_SECONDS = 25;
    private static final int CPU_SECONDS = 15;
    private static final int OUTPUT_LIMIT = 100_000;
    private static final int INPUT_LIMIT = 20_000;

    /** @param kind "out", "err", "in" (typed by the user) or "info" (from CodeLab) */
    public record Event(String kind, String text) {}

    private final Sandbox sandbox;
    private final Lang lang;
    private final String code;
    private final Semaphore compilers;
    private final List<Event> events = new ArrayList<>();

    private volatile String state = "WAITING";
    private volatile String verdict = "";
    private volatile long millis;
    private volatile boolean stopRequested;
    private volatile long lastPolled = System.nanoTime();
    private volatile long lastActivity = System.nanoTime();
    private OutputStream stdin;
    private int outputSize;
    private int inputSize;

    public LiveRun(Sandbox sandbox, Lang lang, String code, Semaphore compilers) {
        this.sandbox = sandbox;
        this.lang = lang;
        this.code = code;
        this.compilers = compilers;
    }

    public boolean finished() { return state.equals("DONE"); }

    public void stop() { stopRequested = true; }

    private synchronized void add(String kind, String text) { events.add(new Event(kind, text)); }

    /** Everything new since position {@code from}, plus the current state. */
    public Map<String, Object> read(int from) {
        lastPolled = System.nanoTime();
        // The state is read first, so "DONE" is never reported before the last output has been collected.
        String now = state;
        synchronized (this) {
            int start = Math.max(0, Math.min(from, events.size()));
            return Json.map("state", now, "verdict", verdict, "millis", millis, "next", events.size(),
                    "events", events.subList(start, events.size()).stream()
                            .map(e -> Json.map("kind", e.kind(), "text", e.text())).toList());
        }
    }

    /** Sends one line to the program. Returns false if the program is not accepting input. */
    public synchronized boolean type(String line) {
        if (stdin == null || !state.equals("RUNNING") || inputSize + line.length() > INPUT_LIMIT) return false;
        inputSize += line.length() + 1;
        lastActivity = System.nanoTime();
        // Recorded before it is sent, so the echo always comes before the program's reply.
        add("in", line + "\n");
        try {
            stdin.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            stdin.flush();
            return true;
        } catch (IOException closed) {
            return false;
        }
    }

    /** Tells the program that no more input is coming (like Ctrl+D). */
    public synchronized void endInput() {
        if (stdin == null) return;
        try {
            stdin.close();
            add("info", "End of input\n");
        } catch (IOException ignored) {
            // The program has already finished.
        }
        stdin = null;
    }

    @Override public void run() {
        Path dir = null;
        try {
            LanguageRunner runner = LanguageRunner.of(lang);
            dir = Files.createTempDirectory("codelab-live-").toRealPath();
            String file = runner.sourceFile(code);
            Files.writeString(dir.resolve(file), code, StandardCharsets.UTF_8);
            for (Map.Entry<String, String> support : runner.liveSupportFiles().entrySet())
                Files.writeString(dir.resolve(support.getKey()), support.getValue(), StandardCharsets.UTF_8);

            compilers.acquire();
            RunResult compiled;
            try {
                state = "COMPILING";
                compiled = sandbox.execute(lang, Phase.COMPILE, runner.liveCompileCommand(sandbox, file),
                        dir, "", Limits.forCompile());
            } finally {
                compilers.release();
            }
            if (!compiled.ok()) {
                String message = Judge.tidy(compiled.stderr() + compiled.stdout(), dir).strip();
                add("err", (message.isEmpty() ? "The code could not be compiled." : message) + "\n");
                verdict = "COMPILE_ERROR";
                return;
            }
            if (!compiled.stderr().isBlank()) add("info", Judge.tidy(compiled.stderr(), dir).strip() + "\n");
            if (!stopRequested) execute(runner, dir, file);
            else verdict = "STOPPED";
        } catch (IOException e) {
            add("err", "The server could not run this program.\n");
            verdict = "SYSTEM_ERROR";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            verdict = "STOPPED";
        } finally {
            Judge.delete(dir);
            state = "DONE";
        }
    }

    private void execute(LanguageRunner runner, Path dir, String file) throws IOException, InterruptedException {
        int memoryMb = Judge.PROGRAM_MEMORY_MB + runner.runtimeOverheadMb();
        Launch launch = sandbox.prepare(lang, Phase.RUN,
                runner.liveRunCommand(sandbox, file, Judge.PROGRAM_MEMORY_MB), dir, CPU_SECONDS, memoryMb);
        long start = System.nanoTime();
        lastActivity = start;
        Process process = ProcessRunner.start(launch, dir);
        synchronized (this) {
            stdin = process.getOutputStream();
            state = "RUNNING";
        }
        Thread out = ProcessRunner.daemon(() -> pump(process.getInputStream(), "out", dir));
        Thread err = ProcessRunner.daemon(() -> pump(process.getErrorStream(), "err", dir));

        String reason = null;
        String stopped = null;
        long nextProbe = 0;
        try {
            while (!process.waitFor(30, TimeUnit.MILLISECONDS)) {
                long now = System.nanoTime();
                long elapsed = (now - start) / 1_000_000;
                if (stopRequested) {
                    reason = "Stopped by you.";
                    stopped = "STOPPED";
                } else if (outputSize > OUTPUT_LIMIT) {
                    reason = "Stopped: the program printed too much. Check for an endless loop.";
                    stopped = "OUTPUT_LIMIT";
                } else if (elapsed > WALL_SECONDS * 1000L) {
                    reason = "Stopped: a live run can last " + WALL_SECONDS / 60 + " minutes at most.";
                    stopped = "TIME_LIMIT";
                } else if (now - lastActivity > IDLE_SECONDS * 1_000_000_000L) {
                    reason = "Stopped: nothing happened for " + IDLE_SECONDS + " seconds.";
                    stopped = "TIME_LIMIT";
                } else if (now - lastPolled > ABANDONED_SECONDS * 1_000_000_000L) {
                    reason = "Stopped: the app stopped watching this run.";
                    stopped = "STOPPED";
                } else if (launch.memoryProbe() != null && elapsed >= nextProbe) {
                    nextProbe = elapsed + 150;
                    if (launch.memoryProbe().applyAsLong(process) > memoryMb * 1024L) {
                        reason = "Stopped: the program used too much memory.";
                        stopped = "MEMORY_LIMIT";
                    }
                }
                if (stopped != null) break;
            }
        } finally {
            if (process.isAlive()) ProcessRunner.kill(process, launch.onKill());
        }
        process.waitFor(5, TimeUnit.SECONDS);
        out.join(2000);
        err.join(2000);
        synchronized (this) {
            stdin = null;
        }
        millis = (System.nanoTime() - start) / 1_000_000;
        if (stopped != null) {
            verdict = stopped;
            add("info", reason + "\n");
            return;
        }
        int exit = process.isAlive() ? -1 : process.exitValue();
        verdict = exit == 0 ? "ACCEPTED" : "RUNTIME_ERROR";
        if (exit == 139 || exit == 138) add("err", "Segmentation fault: the program used memory it does not own.\n");
        else if (exit == 152 || exit == 158) add("info", "Stopped: the program used too much processor time.\n");
        else if (exit == 137) {
            verdict = "MEMORY_LIMIT";
            add("info", "Stopped: the program ran out of memory or processor time.\n");
        }
        add("info", "Finished with exit code " + exit + "\n");
    }

    private void pump(InputStream in, String kind, Path dir) {
        char[] buffer = new char[4096];
        // A reader keeps multi-byte characters whole even when they arrive in two pieces.
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            int n;
            while ((n = reader.read(buffer)) >= 0) {
                synchronized (this) {
                    int room = OUTPUT_LIMIT - outputSize;
                    if (room > 0) {
                        String text = new String(buffer, 0, Math.min(n, room));
                        events.add(new Event(kind, kind.equals("err") ? Judge.tidy(text, dir) : text));
                    }
                    outputSize += n;
                }
                lastActivity = System.nanoTime();
            }
        } catch (IOException ignored) {
            // The stream closes when the program is stopped.
        }
    }
}
