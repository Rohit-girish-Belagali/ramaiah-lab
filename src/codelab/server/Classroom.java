package codelab.server;

import codelab.common.J;
import codelab.common.Json;
import java.util.Map;

/** A class the teacher manages. Students and assignments belong to classrooms. */
public final class Classroom {
    public final String id;
    public volatile String name;
    public final long createdAt;

    public Classroom(String id, String name, long createdAt) {
        this.id = id;
        this.name = name;
        this.createdAt = createdAt;
    }

    Map<String, Object> toMap() { return Json.map("id", id, "name", name, "createdAt", createdAt); }

    static Classroom fromStored(J j) { return new Classroom(j.str("id"), j.str("name"), j.num("createdAt")); }
}
