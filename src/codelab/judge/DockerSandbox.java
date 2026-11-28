package codelab.judge;

import codelab.common.Lang;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Production sandbox (used on AWS): every process gets a throwaway container with no network,
 * a read-only file system, no Linux capabilities, and kernel-enforced memory and process limits.
 */
public final class DockerSandbox implements Sandbox {
    public static final String IMAGE = "codelab-runner:1";
    /** Time allowed for the container itself to start, on top of the program's limit. */
    private static final long STARTUP_GRACE_MS = 12_000;
    private static final Pattern TIMING = Pattern.compile("\\n?__CODELAB__ (\\d+) (\\d+)\\n?$");
    private static final String TIMER = """
            limit="$1"; shift
            start=$(date +%s%N)
            timeout -s KILL "$limit" "$@"
            code=$?
            end=$(date +%s%N)
            printf '\\n__CODELAB__ %d %d\\n' $(( (end - start) / 1000000 )) "$code" >&2
            exit "$code"
            """;

    private final String user;

    public DockerSandbox() {
        if (!succeeds("docker", "image", "inspect", IMAGE))
            throw new IllegalStateException("Docker image " + IMAGE + " is missing or Docker is not running. "
                    + "Build it with: docker build -t " + IMAGE + " deploy/runner");
        String uid = output("id", "-u");
        String gid = output("id", "-g");
        user = uid.isEmpty() || uid.equals("0") ? "65534:65534" : uid + ":" + gid;
    }

    private static boolean succeeds(String... command) {
        try {
            Process p = new ProcessBuilder(command)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            return p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static String output(String... command) {
        try {
            Process p = new ProcessBuilder(command).start();
            return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    @Override public String name() { return "Docker sandbox"; }

    @Override public boolean supports(Lang lang) { return true; }

    @Override public String tool(String name) { return name; }

    @Override public Launch prepare(Lang lang, Phase phase, List<String> command, Path workDir,
                                    int cpuSeconds, int memoryMb) throws IOException {
        Path work = workDir.toRealPath();
        String container = "codelab-" + UUID.randomUUID();
        String memory = memoryMb + "m";
        boolean compiling = phase == Phase.COMPILE;
        List<String> full = new ArrayList<>(List.of(
                "docker", "run", "--rm", "-i", "--name", container,
                "--network", "none", "--read-only", "--cap-drop", "ALL",
                "--security-opt", "no-new-privileges",
                "--pids-limit", compiling ? "128" : "64",
                "--memory", memory, "--memory-swap", memory, "--cpus", "1",
                "--ulimit", "core=0", "--ulimit", "nofile=256:256", "--ulimit", "cpu=" + cpuSeconds,
                "--ulimit", "fsize=" + (compiling ? 67_108_864 : 0),
                "--user", user, "--tmpfs", "/tmp:rw,size=64m",
                "-e", "HOME=/tmp", "-v", work + ":/work" + (compiling ? "" : ":ro"), "-w", "/work",
                // --init forwards signals, so a stopped program really stops.
                "--init", IMAGE));
        full.addAll(command);
        Map<String, String> env = new HashMap<>();
        for (String key : List.of("PATH", "HOME", "DOCKER_HOST")) {
            String value = System.getenv(key);
            if (value != null) env.put(key, value);
        }
        return new Launch(full, env, null, () -> succeeds("docker", "kill", container));
    }

    @Override public RunResult execute(Lang lang, Phase phase, List<String> command, Path workDir,
                                       String stdin, Limits limits) throws IOException, InterruptedException {
        List<String> timed = new ArrayList<>(List.of("bash", "-c", TIMER, "codelab",
                String.format(Locale.ROOT, "%.3f", limits.wallMillis() / 1000.0)));
        timed.addAll(command);
        Launch launch = prepare(lang, phase, timed, workDir, (int) (limits.wallMillis() / 1000 + 2), limits.memoryMb());
        Limits outer = new Limits(limits.wallMillis() + STARTUP_GRACE_MS, limits.memoryMb(), limits.outputBytes());
        return interpret(ProcessRunner.run(launch, workDir.toRealPath(), stdin, outer), limits);
    }

    /** Reads the timing line the wrapper script prints last, after the student's program has ended. */
    private static RunResult interpret(RunResult r, Limits limits) {
        Matcher m = TIMING.matcher(r.stderr());
        if (!m.find()) {
            boolean killed = r.exitCode() == 137 && !r.timedOut();
            return r.with(r.stderr(), r.millis(), r.timedOut(), killed);
        }
        long millis = Long.parseLong(m.group(1));
        int code = Integer.parseInt(m.group(2));
        boolean timedOut = millis >= limits.wallMillis() && code != 0;
        boolean outOfMemory = code == 137 && !timedOut;
        return r.with(r.stderr().substring(0, m.start()), millis, timedOut, outOfMemory);
    }
}
