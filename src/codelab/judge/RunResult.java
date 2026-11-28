package codelab.judge;

/** What happened when a sandboxed process ran. */
public record RunResult(int exitCode, String stdout, String stderr, long millis, long peakKb,
                        boolean timedOut, boolean memoryExceeded, boolean outputExceeded) {
    public boolean ok() {
        return exitCode == 0 && !timedOut && !memoryExceeded && !outputExceeded;
    }

    RunResult with(String newStderr, long newMillis, boolean newTimedOut, boolean newMemory) {
        return new RunResult(exitCode, stdout, newStderr, newMillis, peakKb, newTimedOut, newMemory, outputExceeded);
    }
}
