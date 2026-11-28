package codelab.judge;

import codelab.common.Lang;
import codelab.common.Verdict;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Compiles a program once inside the sandbox, then runs it against each test case. */
public final class Judge {
    public static final int PROGRAM_MEMORY_MB = 192;
    private static final int OUTPUT_LIMIT = 64 * 1024;
    private static final int SHOWN = 4000;

    private final Sandbox sandbox;

    public Judge(Sandbox sandbox) { this.sandbox = sandbox; }

    public Sandbox sandbox() { return sandbox; }

    /** Compiles only. Used for GUI (Swing) assignments, which the teacher reviews by hand. */
    public JudgeResult compileOnly(Lang lang, String code) {
        return withWorkspace(lang, code, (runner, dir, file) -> {
            RunResult compiled = compile(runner, dir, file);
            return compiled.ok()
                    ? new JudgeResult(Verdict.COMPILED, clip(compiled.stderr()), List.of())
                    : compileFailure(compiled);
        });
    }

    public JudgeResult judge(Lang lang, String code, List<TestCase> tests, int timeLimitMillis) {
        return withWorkspace(lang, code, (runner, dir, file) -> {
            RunResult compiled = compile(runner, dir, file);
            if (!compiled.ok()) return compileFailure(compiled);
            List<TestResult> results = new ArrayList<>();
            for (int i = 0; i < tests.size(); i++) {
                results.add(runTest(runner, dir, file, i + 1, tests.get(i), timeLimitMillis));
            }
            Verdict overall = results.stream().map(TestResult::verdict)
                    .filter(v -> v != Verdict.ACCEPTED).findFirst().orElse(Verdict.ACCEPTED);
            return new JudgeResult(overall, clip(compiled.stderr()), results);
        });
    }

    /** Runs a program with the student's own input and returns whatever it prints. */
    public JudgeResult runOnce(Lang lang, String code, String input, int timeLimitMillis) {
        return withWorkspace(lang, code, (runner, dir, file) -> {
            RunResult compiled = compile(runner, dir, file);
            if (!compiled.ok()) return compileFailure(compiled);
            RunResult run = execute(runner, dir, file, input, timeLimitMillis);
            Verdict verdict = verdictOf(run).orElse(Verdict.ACCEPTED);
            TestResult result = new TestResult(1, false, verdict, run.millis(), run.peakKb(),
                    input, "", clip(run.stdout()), clip(run.stderr()));
            return new JudgeResult(verdict, clip(compiled.stderr()), List.of(result));
        });
    }

    private interface Task {
        JudgeResult apply(LanguageRunner runner, Path dir, String file) throws IOException, InterruptedException;
    }

    private JudgeResult withWorkspace(Lang lang, String code, Task task) {
        if (!sandbox.supports(lang))
            return new JudgeResult(Verdict.SYSTEM_ERROR, lang.label + " is not installed on the server.", List.of());
        LanguageRunner runner = LanguageRunner.of(lang);
        Path dir = null;
        try {
            dir = Files.createTempDirectory("codelab-run-").toRealPath();
            String file = runner.sourceFile(code);
            Files.writeString(dir.resolve(file), code, StandardCharsets.UTF_8);
            return task.apply(runner, dir, file);
        } catch (IOException e) {
            return new JudgeResult(Verdict.SYSTEM_ERROR, "The server could not run this code. Try again.", List.of());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new JudgeResult(Verdict.SYSTEM_ERROR, "The server stopped while running this code.", List.of());
        } finally {
            delete(dir);
        }
    }

    private RunResult compile(LanguageRunner runner, Path dir, String file) throws IOException, InterruptedException {
        RunResult r = sandbox.execute(runner.lang(), Phase.COMPILE, runner.compileCommand(sandbox, file),
                dir, "", Limits.forCompile());
        return r.with(tidy(r.stderr(), dir), r.millis(), r.timedOut(), r.memoryExceeded());
    }

    private RunResult execute(LanguageRunner runner, Path dir, String file, String input, int timeLimit)
            throws IOException, InterruptedException {
        Limits limits = new Limits(timeLimit, PROGRAM_MEMORY_MB + runner.runtimeOverheadMb(), OUTPUT_LIMIT);
        RunResult r = sandbox.execute(runner.lang(), Phase.RUN,
                runner.runCommand(sandbox, file, PROGRAM_MEMORY_MB), dir, input, limits);
        return r.with(tidy(r.stderr(), dir), r.millis(), r.timedOut(), r.memoryExceeded());
    }

    private TestResult runTest(LanguageRunner runner, Path dir, String file, int number, TestCase test, int timeLimit)
            throws IOException, InterruptedException {
        RunResult run = execute(runner, dir, file, test.input(), timeLimit);
        Verdict verdict = verdictOf(run).orElseGet(() ->
                normalize(run.stdout()).equals(normalize(test.expected())) ? Verdict.ACCEPTED : Verdict.WRONG_ANSWER);
        return new TestResult(number, test.hidden(), verdict, run.millis(), run.peakKb(),
                clip(test.input()), clip(test.expected()), clip(run.stdout()), clip(run.stderr()));
    }

    private static Optional<Verdict> verdictOf(RunResult run) {
        if (run.outputExceeded()) return Optional.of(Verdict.OUTPUT_LIMIT);
        if (run.memoryExceeded() || run.stderr().contains("java.lang.OutOfMemoryError")
                || run.stderr().contains("heap out of memory")) return Optional.of(Verdict.MEMORY_LIMIT);
        if (run.timedOut()) return Optional.of(Verdict.TIME_LIMIT);
        if (run.exitCode() != 0) return Optional.of(Verdict.RUNTIME_ERROR);
        return Optional.empty();
    }

    private static JudgeResult compileFailure(RunResult r) {
        String message = (r.stderr() + r.stdout()).strip();
        if (r.timedOut()) message = "Compiling took too long.\n" + message;
        else if (message.isEmpty()) message = "The compiler stopped without a message (exit " + r.exitCode() + ").";
        return new JudgeResult(Verdict.COMPILE_ERROR, clip(message), List.of());
    }

    /** Ignores trailing spaces and trailing blank lines, which students rarely control on purpose. */
    static String normalize(String text) {
        List<String> lines = text.replace("\r\n", "\n").lines().map(String::stripTrailing)
                .collect(Collectors.toCollection(ArrayList::new));
        int end = IntStream.range(0, lines.size()).filter(i -> !lines.get(i).isEmpty()).max().orElse(-1) + 1;
        return String.join("\n", lines.subList(0, end));
    }

    /** Replaces the server's temporary folder in messages, so students just see their file name. */
    static String tidy(String text, Path dir) {
        return text.replace(dir + "/", "").replace("/work/", "");
    }

    private static String clip(String s) {
        return s.length() <= SHOWN ? s : s.substring(0, SHOWN) + "\n… (shortened)";
    }

    static void delete(Path dir) {
        if (dir == null) return;
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // A leftover temporary folder is harmless.
        }
    }
}
