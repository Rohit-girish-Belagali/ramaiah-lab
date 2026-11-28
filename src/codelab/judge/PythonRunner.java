package codelab.judge;

import codelab.common.Lang;
import java.util.List;

final class PythonRunner extends LanguageRunner {
    private static final String SYNTAX_CHECK =
            "import sys\nsrc=open(sys.argv[1],encoding='utf-8').read()\ncompile(src,sys.argv[1],'exec')";

    @Override public Lang lang() { return Lang.PYTHON; }

    @Override public String sourceFile(String code) { return "main.py"; }

    @Override public List<String> compileCommand(Sandbox sandbox, String file) {
        return List.of(sandbox.tool("python3"), "-I", "-B", "-c", SYNTAX_CHECK, file);
    }

    @Override public List<String> runCommand(Sandbox sandbox, String file, int memoryMb) {
        return List.of(sandbox.tool("python3"), "-I", "-B", file);
    }

    @Override public List<String> liveRunCommand(Sandbox sandbox, String file, int memoryMb) {
        return List.of(sandbox.tool("python3"), "-I", "-B", "-u", file);
    }
}
