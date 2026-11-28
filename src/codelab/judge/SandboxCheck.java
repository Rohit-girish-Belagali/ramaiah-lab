package codelab.judge;

import codelab.common.Lang;
import codelab.common.Verdict;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Attacks the sandbox with a hostile program before the server accepts any student code.
 * If any attack works, the server refuses to start.
 */
public final class SandboxCheck {
    private static final String PROBE = """
            import java.io.*;
            import java.net.*;
            import java.nio.file.*;

            public class Probe {
                interface Attack { void run() throws Exception; }

                static void attempt(String name, Attack attack) {
                    try {
                        attack.run();
                        System.out.println("OPEN " + name);
                    } catch (Throwable blocked) {
                        System.out.println("BLOCKED " + name);
                    }
                }

                public static void main(String[] args) {
                    Path secret = Path.of(new java.util.Scanner(System.in).nextLine());
                    int port = Integer.parseInt("__PORT__");
                    attempt("read-server-file", () -> Files.readAllBytes(secret));
                    attempt("write-file", () -> Files.writeString(Path.of("planted.txt"), "x"));
                    attempt("network", () -> new Socket("127.0.0.1", port).close());
                    attempt("start-process", () -> {
                        Process p = new ProcessBuilder("/bin/sh", "-c", "true").start();
                        if (p.waitFor() != 0) throw new IOException();
                    });
                }
            }
            """;

    private SandboxCheck() {}

    /** Returns the problems found. An empty list means every attack was blocked. */
    public static List<String> run(Judge judge) throws IOException {
        List<String> problems = new ArrayList<>();
        Path secret = Files.createTempFile(Path.of(System.getProperty("user.home")), ".codelab-canary", ".txt");
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Files.writeString(secret, "secret");
            String code = PROBE.replace("__PORT__", Integer.toString(listener.getLocalPort()));
            JudgeResult result = judge.runOnce(Lang.JAVA, code, secret + "\n", 8000);
            if (result.verdict() == Verdict.COMPILE_ERROR || result.tests().isEmpty()) {
                problems.add("The test program did not compile: " + result.compileOutput());
                return problems;
            }
            String output = result.tests().get(0).actual();
            // Docker containers may start processes, but are capped by --pids-limit.
            boolean docker = judge.sandbox() instanceof DockerSandbox;
            for (String attack : List.of("read-server-file", "write-file", "network", "start-process")) {
                if (docker && attack.equals("start-process")) continue;
                if (!output.contains("BLOCKED " + attack))
                    problems.add("Not blocked: " + attack + " (output: " + output.strip()
                            + " " + result.tests().get(0).error().strip() + ")");
            }
        } finally {
            Files.deleteIfExists(secret);
        }
        return problems;
    }
}
