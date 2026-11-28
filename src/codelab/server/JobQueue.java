package codelab.server;

import codelab.common.Json;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * A fixed number of workers take judging jobs in order, so sixty students pressing Submit
 * together wait in line instead of overloading the server.
 */
public final class JobQueue {
    private static final long KEEP_MILLIS = 10 * 60_000;

    public static final class Job {
        public final String id = Store.newId();
        public final String userId;
        final String slot;
        final long order;
        volatile String state = "QUEUED";
        volatile Map<String, Object> result;
        volatile long finishedAt;

        private Job(String userId, String slot, long order) {
            this.userId = userId;
            this.slot = slot;
            this.order = order;
        }
    }

    private final ThreadPoolExecutor pool;
    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final Set<String> busySlots = ConcurrentHashMap.newKeySet();
    private final AtomicLong counter = new AtomicLong();

    public JobQueue(int workers, int capacity) {
        pool = new ThreadPoolExecutor(workers, workers, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(capacity),
                task -> {
                    Thread t = new Thread(task, "judge-worker");
                    t.setDaemon(true);
                    return t;
                });
    }

    public int workers() { return pool.getCorePoolSize(); }

    /**
     * @param slot jobs sharing a slot cannot be queued twice; null for jobs without that limit
     */
    public Job submit(String userId, String slot, Supplier<Map<String, Object>> work) {
        prune();
        if (slot != null && !busySlots.add(slot))
            throw new ApiException(429, "Your last request is still running. Please wait for it to finish.");
        Job job = new Job(userId, slot, counter.incrementAndGet());
        jobs.put(job.id, job);
        try {
            pool.execute(() -> run(job, work));
        } catch (RejectedExecutionException full) {
            jobs.remove(job.id);
            if (slot != null) busySlots.remove(slot);
            throw new ApiException(503, "The server is very busy. Try again in a minute.");
        }
        return job;
    }

    private void run(Job job, Supplier<Map<String, Object>> work) {
        job.state = "RUNNING";
        try {
            job.result = work.get();
        } catch (RuntimeException e) {
            e.printStackTrace();
            job.result = Json.map("verdict", "SYSTEM_ERROR", "compileOutput", "The server could not finish this job.");
        } finally {
            job.finishedAt = System.currentTimeMillis();
            if (job.slot != null) busySlots.remove(job.slot);
            job.state = "DONE";
        }
    }

    public Map<String, Object> status(String jobId, String userId) {
        Job job = jobs.get(jobId);
        if (job == null || !job.userId.equals(userId)) throw ApiException.missing("The job");
        String state = job.state;
        long ahead = state.equals("QUEUED")
                ? jobs.values().stream().filter(j -> j.state.equals("QUEUED") && j.order < job.order).count() : 0;
        return Json.map("state", state, "ahead", ahead, "result", state.equals("DONE") ? job.result : null);
    }

    public void shutdown() { pool.shutdownNow(); }

    private void prune() {
        long old = System.currentTimeMillis() - KEEP_MILLIS;
        jobs.values().removeIf(j -> j.state.equals("DONE") && j.finishedAt < old);
    }
}
