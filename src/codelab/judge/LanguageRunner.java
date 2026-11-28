package codelab.judge;

import codelab.common.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Knows how to compile and run one language. Adding a new language means adding one subclass
 * and registering it in {@link #of(Lang)}; the judge itself never changes.
 */
public abstract class LanguageRunner {
    public abstract Lang lang();

    /** The file name the source code must be saved as. */
    public abstract String sourceFile(String code);

    /** The command that compiles or syntax-checks the source. */
    public abstract List<String> compileCommand(Sandbox sandbox, String file);

    /** The command that runs the compiled program. */
    public abstract List<String> runCommand(Sandbox sandbox, String file, int memoryMb);

    /** Extra source files a live run needs, so that prompts appear the moment they are printed. */
    public Map<String, String> liveSupportFiles() { return Map.of(); }

    public List<String> liveCompileCommand(Sandbox sandbox, String file) { return compileCommand(sandbox, file); }

    public List<String> liveRunCommand(Sandbox sandbox, String file, int memoryMb) {
        return runCommand(sandbox, file, memoryMb);
    }

    /** Extra memory the language runtime itself needs on top of the program's allowance. */
    public int runtimeOverheadMb() { return 32; }

    public static LanguageRunner of(Lang lang) {
        return switch (lang) {
            case JAVA -> new JavaRunner();
            case PYTHON -> new PythonRunner();
            case C, CPP -> new NativeRunner(lang);
            case JAVASCRIPT -> new JavaScriptRunner();
        };
    }
}
