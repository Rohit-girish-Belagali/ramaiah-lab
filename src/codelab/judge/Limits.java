package codelab.judge;

/** Resource limits for one sandboxed process. */
public record Limits(long wallMillis, int memoryMb, int outputBytes) {
    public static Limits forCompile() { return new Limits(25_000, 768, 64 * 1024); }
}
