package codelab.common;

public enum Verdict {
    ACCEPTED("Passed"),
    WRONG_ANSWER("Wrong answer"),
    TIME_LIMIT("Too slow"),
    MEMORY_LIMIT("Memory limit"),
    OUTPUT_LIMIT("Too much output"),
    RUNTIME_ERROR("Runtime error"),
    COMPILE_ERROR("Compile error"),
    COMPILED("Compiled"),
    SYSTEM_ERROR("System error");

    public final String label;

    Verdict(String label) { this.label = label; }

    public static String labelOf(String id) {
        for (Verdict v : values()) if (v.name().equals(id)) return v.label;
        return id;
    }
}
