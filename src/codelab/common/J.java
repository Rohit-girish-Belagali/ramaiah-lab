package codelab.common;

import java.util.*;

/** Read-only, null-safe view of a JSON object. Missing values come back as empty defaults. */
public final class J {
    private final Map<String, Object> map;

    private J(Map<String, Object> map) { this.map = map; }

    @SuppressWarnings("unchecked")
    public static J of(Object o) {
        if (o instanceof J j) return j;
        return new J(o instanceof Map<?, ?> m ? (Map<String, Object>) m : new LinkedHashMap<>());
    }

    public static J parse(String text) { return of(Json.parse(text)); }

    public Map<String, Object> raw() { return map; }
    public boolean has(String key) { return map.get(key) != null; }
    public Object get(String key) { return map.get(key); }

    public String str(String key) {
        Object v = map.get(key);
        return v == null ? "" : v.toString();
    }

    public long num(String key) {
        return map.get(key) instanceof Number n ? n.longValue() : 0;
    }

    public int integer(String key) { return (int) num(key); }

    public boolean bool(String key) { return Boolean.TRUE.equals(map.get(key)); }

    public J obj(String key) { return of(map.get(key)); }

    public List<J> list(String key) {
        List<J> out = new ArrayList<>();
        if (map.get(key) instanceof List<?> l) for (Object o : l) out.add(of(o));
        return out;
    }

    public List<String> strings(String key) {
        List<String> out = new ArrayList<>();
        if (map.get(key) instanceof List<?> l) for (Object o : l) out.add(String.valueOf(o));
        return out;
    }
}
