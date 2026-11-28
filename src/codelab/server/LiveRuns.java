package codelab.server;

import codelab.common.Lang;
import codelab.judge.LiveRun;
import codelab.judge.Sandbox;
import java.util.Map;
import java.util.concurrent.*;

/** Keeps track of interactive runs: one per person, with a limit on how many the server runs at once. */
final class LiveRuns {
    private record Entry(String userId, LiveRun run, long createdAt) {}

    private final Sandbox sandbox;
    private final int limit;
    private final Semaphore compilers;
    private final Map<String, Entry> runs = new ConcurrentHashMap<>();
    private final ExecutorService threads = Executors.newCachedThreadPool(task -> {
        Thread t = new Thread(task, "live-run");
        t.setDaemon(true);
        return t;
    });

    LiveRuns(Sandbox sandbox, int limit, int compilersAtOnce) {
        this.sandbox = sandbox;
        this.limit = limit;
        this.compilers = new Semaphore(compilersAtOnce, true);
    }

    synchronized String start(String userId, Lang lang, String code) {
        long old = System.currentTimeMillis() - 10 * 60_000;
        runs.values().removeIf(e -> e.run().finished() && e.createdAt() < old);
        // Starting again replaces the person's previous run.
        runs.values().stream().filter(e -> e.userId().equals(userId)).forEach(e -> e.run().stop());
        long busy = runs.values().stream().filter(e -> !e.run().finished() && !e.userId().equals(userId)).count();
        if (busy >= limit)
            throw new ApiException(503, "All live terminals are in use right now. Try again in a minute.");
        runs.values().removeIf(e -> e.userId().equals(userId) && e.run().finished());
        String id = Store.newId();
        LiveRun run = new LiveRun(sandbox, lang, code, compilers);
        runs.put(id, new Entry(userId, run, System.currentTimeMillis()));
        threads.execute(run);
        return id;
    }

    LiveRun get(String id, String userId) {
        Entry e = runs.get(id);
        if (e == null || !e.userId().equals(userId)) throw ApiException.missing("That run");
        return e.run();
    }

    void shutdown() {
        runs.values().forEach(e -> e.run().stop());
        threads.shutdown();
        try {
            threads.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
