package codelab.judge;

import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

/**
 * Everything needed to start one sandboxed process.
 *
 * @param memoryProbe reports resident memory in KB, or null when the sandbox enforces memory itself
 * @param onKill      extra clean-up when the process has to be stopped, or null
 */
public record Launch(List<String> command, Map<String, String> environment,
                     ToLongFunction<Process> memoryProbe, Runnable onKill) {}
