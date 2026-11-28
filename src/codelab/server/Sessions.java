package codelab.server;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Login tokens, plus a brake on password guessing. */
final class Sessions {
    private static final long LIFETIME = 12 * 3_600_000L;
    private static final int ALLOWED_FAILURES = 8;
    private static final long LOCK = 5 * 60_000L;

    private record Session(String userId, long expiresAt) {}
    private record Failures(int count, long since) {}

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Failures> failures = new ConcurrentHashMap<>();

    String open(String userId) {
        String token = Passwords.token();
        sessions.put(token, new Session(userId, System.currentTimeMillis() + LIFETIME));
        return token;
    }

    String userId(String token) {
        Session s = token == null ? null : sessions.get(token);
        if (s == null || s.expiresAt() < System.currentTimeMillis())
            throw new ApiException(401, "Please sign in again.");
        return s.userId();
    }

    void close(String token) { if (token != null) sessions.remove(token); }

    void closeAllFor(String userId, String keep) {
        sessions.entrySet().removeIf(e -> e.getValue().userId().equals(userId) && !e.getKey().equals(keep));
    }

    void checkNotLocked(String key) {
        Failures f = failures.get(key);
        if (f != null && f.count() >= ALLOWED_FAILURES && System.currentTimeMillis() - f.since() < LOCK)
            throw new ApiException(429, "Too many wrong passwords. Wait five minutes and try again.");
    }

    void recordFailure(String key) {
        long now = System.currentTimeMillis();
        failures.merge(key, new Failures(1, now), (old, one) ->
                now - old.since() >= LOCK ? one : new Failures(old.count() + 1, old.since()));
        if (failures.size() > 5000) failures.entrySet().removeIf(e -> now - e.getValue().since() >= LOCK);
    }

    void recordSuccess(String key) { failures.remove(key); }
}
