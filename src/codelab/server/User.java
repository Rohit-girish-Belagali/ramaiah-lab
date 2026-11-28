package codelab.server;

import codelab.common.J;
import codelab.common.Json;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class User {
    public final String id;
    public final String username;
    public final String name;
    public final boolean teacher;
    public String passwordHash;
    public boolean mustChangePassword;
    public volatile String email = "";
    /** Ids of the classrooms a student belongs to. Always replaced, never edited in place. */
    public volatile Set<String> classrooms = Set.of();

    public User(String id, String username, String name, boolean teacher, String passwordHash, boolean mustChange) {
        this.id = id;
        this.username = username;
        this.name = name;
        this.teacher = teacher;
        this.passwordHash = passwordHash;
        this.mustChangePassword = mustChange;
    }

    /** Safe to send to a client: never contains the password hash. */
    public Map<String, Object> publicView() {
        return Json.map("id", id, "username", username, "name", name, "teacher", teacher,
                "mustChangePassword", mustChangePassword, "email", email, "classrooms", List.copyOf(classrooms));
    }

    Map<String, Object> toStored() {
        Map<String, Object> m = publicView();
        m.put("passwordHash", passwordHash);
        return m;
    }

    static User fromStored(J j) {
        User u = new User(j.str("id"), j.str("username"), j.str("name"), j.bool("teacher"),
                j.str("passwordHash"), j.bool("mustChangePassword"));
        u.email = j.str("email");
        u.classrooms = Set.copyOf(j.strings("classrooms"));
        return u;
    }
}
