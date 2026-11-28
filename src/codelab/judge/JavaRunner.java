package codelab.judge;

import codelab.analysis.CodeText;
import codelab.common.Lang;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class JavaRunner extends LanguageRunner {
    private static final Pattern PUBLIC_TYPE = Pattern.compile(
            "\\bpublic\\s+(?:(?:final|abstract)\\s+)*(?:class|record|enum|interface)\\s+([A-Za-z_$][\\w$]*)");
    private static final Pattern ANY_CLASS = Pattern.compile("\\bclass\\s+([A-Za-z_$][\\w$]*)");
    private static final Pattern MAIN = Pattern.compile("\\bstatic\\s+(?:final\\s+)?void\\s+main\\s*\\(");

    @Override public Lang lang() { return Lang.JAVA; }

    @Override public String sourceFile(String code) { return className(code) + ".java"; }

    /** The public type if there is one, otherwise the class that declares main. */
    static String className(String code) {
        String clean = CodeText.blankCommentsAndStrings(code, Lang.JAVA);
        Matcher open = PUBLIC_TYPE.matcher(clean);
        if (open.find()) return open.group(1);
        Matcher main = MAIN.matcher(clean);
        int limit = main.find() ? main.start() : clean.length();
        Matcher type = ANY_CLASS.matcher(clean);
        String name = "Main";
        while (type.find() && type.start() < limit) name = type.group(1);
        return name;
    }

    @Override public List<String> compileCommand(Sandbox sandbox, String file) {
        return List.of(sandbox.tool("javac"), "-J-XX:-UsePerfData", "-J-Xmx384m", "-J-XX:+UseSerialGC",
                "-proc:none", "-encoding", "UTF-8", "-d", "out", file);
    }

    @Override public List<String> runCommand(Sandbox sandbox, String file, int memoryMb) {
        return List.of(sandbox.tool("java"), "-XX:-UsePerfData", "-XX:+UseSerialGC", "-Xmx" + memoryMb + "m",
                "-Xss16m", "-Djava.awt.headless=true", "-cp", "out", file.substring(0, file.length() - 5));
    }

    /**
     * Java holds printed text in a buffer when it is not writing to a real terminal, so a prompt such as
     * "Enter a number:" would appear too late. This small launcher turns buffering off, then calls main.
     */
    private static final String LAUNCHER = """
            import java.io.*;
            import java.lang.reflect.*;

            public class CodeLabLive {
                public static void main(String[] args) throws Throwable {
                    System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8"));
                    System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, "UTF-8"));
                    Method main = Class.forName(args[0]).getDeclaredMethod("main", String[].class);
                    main.setAccessible(true);
                    try {
                        main.invoke(null, (Object) new String[0]);
                    } catch (InvocationTargetException wrapped) {
                        Throwable cause = wrapped.getCause();
                        StackTraceElement[] trace = cause.getStackTrace();
                        int end = trace.length;
                        while (end > 0 && (trace[end - 1].getClassName().startsWith("jdk.internal.reflect")
                                || trace[end - 1].getClassName().startsWith("java.lang.reflect")
                                || trace[end - 1].getClassName().equals("CodeLabLive"))) end--;
                        cause.setStackTrace(java.util.Arrays.copyOf(trace, end));
                        throw cause;
                    }
                }
            }
            """;

    @Override public Map<String, String> liveSupportFiles() { return Map.of("CodeLabLive.java", LAUNCHER); }

    @Override public List<String> liveCompileCommand(Sandbox sandbox, String file) {
        List<String> command = new ArrayList<>(compileCommand(sandbox, file));
        command.add("CodeLabLive.java");
        return command;
    }

    @Override public List<String> liveRunCommand(Sandbox sandbox, String file, int memoryMb) {
        List<String> command = new ArrayList<>(runCommand(sandbox, file, memoryMb));
        command.add(command.size() - 1, "CodeLabLive");
        return command;
    }

    @Override public int runtimeOverheadMb() { return 160; }
}
