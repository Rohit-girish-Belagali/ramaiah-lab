package codelab.judge;

import codelab.common.Lang;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * An isolated place to compile and run untrusted student code: no network,
 * no access to server files, and strict resource limits.
 */
public interface Sandbox {
    String name();

    /** True when the tools for this language are installed. */
    boolean supports(Lang lang);

    /** The program name to use inside this sandbox, for example "javac". */
    String tool(String name);

    /** Extra compiler arguments this platform needs for C and C++. */
    default List<String> nativeFlags() { return List.of(); }

    /** Prepares an isolated process without starting it. Used for live, interactive runs. */
    Launch prepare(Lang lang, Phase phase, List<String> command, Path workDir, int cpuSeconds, int memoryMb)
            throws IOException;

    /** Runs a program to completion with all of its input supplied at the start. */
    RunResult execute(Lang lang, Phase phase, List<String> command, Path workDir, String stdin, Limits limits)
            throws IOException, InterruptedException;
}
