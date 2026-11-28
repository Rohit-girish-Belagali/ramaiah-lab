package codelab.judge;

import codelab.common.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** C and C++ share one runner because they differ only in compiler and language standard. */
final class NativeRunner extends LanguageRunner {
    private final Lang lang;

    NativeRunner(Lang lang) { this.lang = lang; }

    @Override public Lang lang() { return lang; }

    @Override public String sourceFile(String code) { return lang == Lang.C ? "main.c" : "main.cpp"; }

    @Override public List<String> compileCommand(Sandbox sandbox, String file) {
        boolean c = lang == Lang.C;
        List<String> command = new ArrayList<>(List.of(sandbox.tool(c ? "gcc" : "g++"),
                c ? "-std=c17" : "-std=c++17", "-O2", "-Wall", "-Wno-unused-result"));
        command.addAll(sandbox.nativeFlags());
        command.addAll(List.of("-o", "app", file));
        if (c) command.add("-lm");
        return command;
    }

    /** C and C++ also buffer output to pipes. This runs before main and switches buffering off. */
    private static final String UNBUFFER = """
            #include <stdio.h>
            __attribute__((constructor)) static void codelab_unbuffered(void) {
                setvbuf(stdout, NULL, _IONBF, 0);
            }
            """;

    private String supportName() { return lang == Lang.C ? "codelab_live.c" : "codelab_live.cpp"; }

    @Override public Map<String, String> liveSupportFiles() { return Map.of(supportName(), UNBUFFER); }

    @Override public List<String> liveCompileCommand(Sandbox sandbox, String file) {
        List<String> command = new ArrayList<>(compileCommand(sandbox, file));
        command.add(command.indexOf(file) + 1, supportName());
        return command;
    }

    @Override public List<String> runCommand(Sandbox sandbox, String file, int memoryMb) {
        return List.of("./app");
    }
}
