package codelab.judge;

import codelab.common.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class JavaScriptRunner extends LanguageRunner {
    @Override public Lang lang() { return Lang.JAVASCRIPT; }

    @Override public String sourceFile(String code) { return "main.js"; }

    @Override public List<String> compileCommand(Sandbox sandbox, String file) {
        return List.of(sandbox.tool("node"), "--check", file);
    }

    @Override public List<String> runCommand(Sandbox sandbox, String file, int memoryMb) {
        return List.of(sandbox.tool("node"), "--max-old-space-size=" + memoryMb, file);
    }

    /**
     * In a real terminal a program exits after closing readline, but with piped input Node keeps
     * waiting. This preloaded file gives live runs the behaviour students expect.
     */
    private static final String LIVE = """
            const readline = require('readline');
            const create = readline.createInterface;
            readline.createInterface = function (...args) {
                if (process.stdin.ref) process.stdin.ref();
                const reader = create.apply(this, args);
                reader.once('close', () => { if (process.stdin.unref) process.stdin.unref(); });
                return reader;
            };
            """;

    @Override public Map<String, String> liveSupportFiles() { return Map.of("codelab_live.js", LIVE); }

    @Override public List<String> liveRunCommand(Sandbox sandbox, String file, int memoryMb) {
        List<String> command = new ArrayList<>(runCommand(sandbox, file, memoryMb));
        command.addAll(command.size() - 1, List.of("-r", "./codelab_live.js"));
        return command;
    }

    @Override public int runtimeOverheadMb() { return 96; }
}
