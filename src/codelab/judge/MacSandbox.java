package codelab.judge;

import codelab.common.Lang;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Sandbox for developing and demonstrating on a Mac, using macOS Seatbelt (sandbox-exec).
 * The profile denies everything, then allows only what the toolchain needs.
 */
public final class MacSandbox implements Sandbox {
    private final Map<String, String> tools = new HashMap<>();
    private final Map<Lang, List<String>> toolRoots = new EnumMap<>(Lang.class);
    private String sdk = "";

    public MacSandbox() {
        if (!Files.isExecutable(Path.of("/usr/bin/sandbox-exec")))
            throw new IllegalStateException("sandbox-exec is not available on this computer.");

        Path javaHome = realPath(Path.of(System.getProperty("java.home")));
        tools.put("java", javaHome.resolve("bin/java").toString());
        tools.put("javac", javaHome.resolve("bin/javac").toString());
        if (Files.isExecutable(javaHome.resolve("bin/javac")))
            toolRoots.put(Lang.JAVA, List.of(javaHome.toString()));

        String developer = ask("/usr/bin/xcode-select", "-p");
        if (!developer.isEmpty()) {
            String python = ask("/usr/bin/python3", "-c",
                    "import sys,os;print(os.path.realpath(sys.executable));print(sys.base_prefix)");
            String[] lines = python.split("\n");
            if (lines.length == 2) {
                // The framework's bin/python re-launches this app binary, so call it directly.
                Path app = Path.of(lines[1], "Resources/Python.app/Contents/MacOS/Python");
                tools.put("python3", Files.isExecutable(app) ? app.toString() : lines[0]);
                toolRoots.put(Lang.PYTHON, List.of(lines[1]));
            }
            String clang = ask("/usr/bin/xcrun", "-f", "clang");
            String clangxx = ask("/usr/bin/xcrun", "-f", "clang++");
            sdk = ask("/usr/bin/xcrun", "--show-sdk-path");
            if (!clang.isEmpty() && !clangxx.isEmpty() && !sdk.isEmpty()) {
                tools.put("gcc", clang);
                tools.put("g++", clangxx);
                String root = realPath(Path.of(developer)).toString();
                toolRoots.put(Lang.C, List.of(root));
                toolRoots.put(Lang.CPP, List.of(root));
            }
        }
        findNode().ifPresent(node -> {
            tools.put("node", node.toString());
            toolRoots.put(Lang.JAVASCRIPT, List.of(node.getParent().getParent().toString()));
        });
    }

    private static Optional<Path> findNode() {
        String path = System.getenv().getOrDefault("PATH", "");
        return Arrays.stream((path + ":/opt/homebrew/bin:/usr/local/bin").split(":"))
                .map(dir -> Path.of(dir, "node"))
                .filter(Files::isExecutable)
                .map(MacSandbox::realPath)
                .findFirst();
    }

    private static Path realPath(Path p) {
        try {
            return p.toRealPath();
        } catch (IOException e) {
            return p;
        }
    }

    private static String ask(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            return p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0 ? out : "";
        } catch (IOException e) {
            return "";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        }
    }

    @Override public String name() { return "macOS sandbox"; }

    @Override public boolean supports(Lang lang) { return toolRoots.containsKey(lang); }

    @Override public String tool(String name) { return tools.getOrDefault(name, name); }

    @Override public List<String> nativeFlags() { return List.of("-isysroot", sdk); }

    private String profile(Lang lang, Phase phase) {
        StringBuilder reads = new StringBuilder();
        StringBuilder execs = new StringBuilder();
        for (String root : toolRoots.get(lang)) {
            reads.append(" (subpath ").append(quote(root)).append(')');
            execs.append(" (subpath ").append(quote(root)).append(')');
        }
        String base = """
                (version 1)
                (deny default)
                (allow sysctl-read)
                (allow file-read-metadata)
                (allow file-map-executable)
                (allow signal (target self))
                (allow process-info* (target self))
                (allow file-read*
                  (literal "/") (subpath "/usr/lib") (subpath "/usr/share") (subpath "/System/Library")
                  (subpath "/System/Volumes/Preboot") (subpath "/private/var/db/dyld")
                  (literal "/dev/null") (literal "/dev/urandom") (literal "/dev/random") (literal "/dev/zero")
                  (literal "/private/etc/localtime") (subpath "/private/var/db/timezone")
                  (subpath (param "WORK"))%s)
                (allow file-write-data (literal "/dev/null"))
                (allow process-exec (subpath (param "WORK"))%s)
                """.formatted(reads, execs);
        if (phase == Phase.COMPILE) {
            base += """
                    (allow process-fork)
                    (allow file-write* (subpath (param "WORK")))
                    (allow file-read* (subpath "/private/var/db/xcode_select_link")
                      (subpath "/Library/Developer") (subpath "/usr/bin") (subpath "/bin"))
                    (allow process-exec (subpath "/usr/bin") (subpath "/bin"))
                    """;
        }
        return base;
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @Override public Launch prepare(Lang lang, Phase phase, List<String> command, Path workDir,
                                    int cpuSeconds, int memoryMb) throws IOException {
        Path work = workDir.toRealPath();
        int fileBlocks = phase == Phase.COMPILE ? 131_072 : 0;
        // The shell only sets kernel limits. All real arguments are passed as "$@", never as script text.
        List<String> full = new ArrayList<>(List.of("/bin/sh", "-c",
                "ulimit -t \"$1\"; ulimit -f \"$2\"; ulimit -c 0; ulimit -n 256; shift 2; exec \"$@\"",
                "codelab", Integer.toString(cpuSeconds), Integer.toString(fileBlocks),
                "/usr/bin/sandbox-exec", "-D", "WORK=" + work, "-p", profile(lang, phase)));
        full.addAll(command);
        Map<String, String> env = Map.of("PATH", "/usr/bin:/bin", "HOME", work.toString(),
                "TMPDIR", work.toString(), "LANG", "en_US.UTF-8");
        return new Launch(full, env, MacSandbox::residentKb, null);
    }

    @Override public RunResult execute(Lang lang, Phase phase, List<String> command, Path workDir,
                                       String stdin, Limits limits) throws IOException, InterruptedException {
        int cpuSeconds = (int) (limits.wallMillis() / 1000 + 2);
        Launch launch = prepare(lang, phase, command, workDir, cpuSeconds, limits.memoryMb());
        return ProcessRunner.run(launch, workDir.toRealPath(), stdin, limits);
    }

    private static long residentKb(Process process) {
        String out = ask("/bin/ps", "-o", "rss=", "-p", Long.toString(process.pid()));
        try {
            return out.isEmpty() ? 0 : Long.parseLong(out.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
