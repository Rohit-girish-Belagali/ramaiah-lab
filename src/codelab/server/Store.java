package codelab.server;

import codelab.common.J;
import codelab.common.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.stream.Collectors;

/**
 * All server data, kept in memory and saved to one JSON file. The file is replaced atomically,
 * so a crash cannot leave it half written. Every method is synchronised because many
 * requests and judge workers use the store at once.
 */
public final class Store {
    private static final int HISTORY_PER_STUDENT = 15;

    private final Path dir;
    private final Map<String, Classroom> classrooms = new LinkedHashMap<>();
    private final Map<String, User> users = new LinkedHashMap<>();
    private final Map<String, Assignment> assignments = new LinkedHashMap<>();
    private final Map<String, Submission> submissions = new LinkedHashMap<>();

    public Store(Path dir) throws IOException {
        this.dir = dir;
        Files.createDirectories(dir.resolve("drafts"));
        Files.createDirectories(dir.resolve("snippets"));
        restrict(dir, "rwx------");
        Path file = dir.resolve("data.json");
        if (Files.exists(file)) {
            J data = J.parse(Files.readString(file, StandardCharsets.UTF_8));
            data.list("classrooms").stream().map(Classroom::fromStored).forEach(c -> classrooms.put(c.id, c));
            data.list("users").stream().map(User::fromStored).forEach(u -> users.put(u.id, u));
            data.list("assignments").stream().map(Assignment::fromStored).forEach(a -> assignments.put(a.id, a));
            data.list("submissions").stream().map(Submission::fromStored).forEach(s -> submissions.put(s.id, s));
        }
    }

    public Path directory() { return dir; }

    static String newId() { return UUID.randomUUID().toString().replace("-", "").substring(0, 16); }

    public synchronized void save() {
        String json = Json.write(Json.map(
                "classrooms", classrooms.values().stream().map(Classroom::toMap).toList(),
                "users", users.values().stream().map(User::toStored).toList(),
                "assignments", assignments.values().stream().map(a -> a.toMap(true)).toList(),
                "submissions", submissions.values().stream().map(Submission::toStored).toList()));
        writeAtomically(dir.resolve("data.json"), json);
    }

    private static void writeAtomically(Path target, String text) {
        try {
            Path temp = Files.createTempFile(target.getParent(), "save", ".tmp");
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            restrict(temp, "rw-------");
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void restrict(Path path, String mode) throws IOException {
        if (path.getFileSystem().supportedFileAttributeViews().contains("posix"))
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(mode));
    }

    // Users

    public synchronized Optional<User> user(String id) { return Optional.ofNullable(users.get(id)); }

    public synchronized Optional<User> userNamed(String username) {
        return users.values().stream().filter(u -> u.username.equalsIgnoreCase(username)).findFirst();
    }

    public synchronized List<User> students() {
        return users.values().stream().filter(u -> !u.teacher)
                .sorted(Comparator.comparing(u -> u.username.toLowerCase(Locale.ROOT))).toList();
    }

    public synchronized boolean hasTeacher() { return users.values().stream().anyMatch(u -> u.teacher); }

    public synchronized User addUser(String username, String name, boolean teacher, String passwordHash, boolean mustChange) {
        if (userNamed(username).isPresent()) throw ApiException.bad("The username " + username + " already exists.");
        User u = new User(newId(), username, name, teacher, passwordHash, mustChange);
        users.put(u.id, u);
        return u;
    }

    public synchronized void removeStudent(String id) {
        users.remove(id);
        submissions.values().removeIf(s -> s.userId.equals(id));
        save();
    }

    public synchronized List<User> studentsIn(String classroomId) {
        return students().stream().filter(u -> u.classrooms.contains(classroomId)).toList();
    }

    public synchronized void join(User student, String classroomId) {
        Set<String> next = new LinkedHashSet<>(student.classrooms);
        next.add(classroomId);
        student.classrooms = Collections.unmodifiableSet(next);
    }

    /** Takes a student out of one class. An account left in no class is deleted with its work. */
    public synchronized boolean leave(User student, String classroomId) {
        Set<String> next = new LinkedHashSet<>(student.classrooms);
        next.remove(classroomId);
        student.classrooms = Collections.unmodifiableSet(next);
        Set<String> inClass = assignments.values().stream().filter(a -> a.classroomId.equals(classroomId))
                .map(a -> a.id).collect(Collectors.toSet());
        submissions.values().removeIf(s -> s.userId.equals(student.id) && inClass.contains(s.assignmentId));
        if (next.isEmpty()) removeStudent(student.id);
        else save();
        return next.isEmpty();
    }

    // Classrooms

    public synchronized List<Classroom> classrooms() { return new ArrayList<>(classrooms.values()); }

    public synchronized Classroom classroom(String id) {
        Classroom c = classrooms.get(id);
        if (c == null) throw ApiException.missing("The classroom");
        return c;
    }

    public synchronized void putClassroom(Classroom c) {
        classrooms.put(c.id, c);
        save();
    }

    /** Deletes the class, its assignments and submissions, and any student who is in no other class. */
    public synchronized List<String> removeClassroom(String id) {
        List<String> removed = new ArrayList<>();
        for (User student : studentsIn(id)) if (leave(student, id)) removed.add(student.id);
        assignments.values().stream().filter(a -> a.classroomId.equals(id)).map(a -> a.id).toList()
                .forEach(this::removeAssignment);
        classrooms.remove(id);
        save();
        return removed;
    }

    // Assignments

    public synchronized List<Assignment> assignments() { return new ArrayList<>(assignments.values()); }

    public synchronized Assignment assignment(String id) {
        Assignment a = assignments.get(id);
        if (a == null) throw ApiException.missing("The assignment");
        return a;
    }

    public synchronized void putAssignment(Assignment a) {
        assignments.put(a.id, a);
        save();
    }

    public synchronized void removeAssignment(String id) {
        assignments.remove(id);
        submissions.values().removeIf(s -> s.assignmentId.equals(id));
        save();
    }

    // Submissions

    public synchronized Submission submission(String id) {
        Submission s = submissions.get(id);
        if (s == null) throw ApiException.missing("The submission");
        return s;
    }

    public synchronized void addSubmission(Submission s) {
        submissions.put(s.id, s);
        List<Submission> mine = history(s.assignmentId, s.userId);
        mine.stream().skip(HISTORY_PER_STUDENT).forEach(old -> submissions.remove(old.id));
        save();
    }

    public synchronized void finishSubmission(String id, Map<String, Object> result, Map<String, Object> quality) {
        Submission s = submissions.get(id);
        if (s == null) return;
        // Quality is set first: readers treat a non-null result as "fully judged".
        s.quality = quality;
        s.result = result;
        save();
    }

    public synchronized void removeSubmission(String id) {
        submissions.remove(id);
        save();
    }

    /** Newest first. */
    public synchronized List<Submission> history(String assignmentId, String userId) {
        List<Submission> list = submissions.values().stream()
                .filter(s -> s.assignmentId.equals(assignmentId) && s.userId.equals(userId))
                .collect(Collectors.toCollection(ArrayList::new));
        Collections.reverse(list);
        return list;
    }

    /** Each student's latest submission, which is the one that counts. */
    public synchronized Map<String, Submission> latest(String assignmentId) {
        return submissions.values().stream()
                .filter(s -> s.assignmentId.equals(assignmentId))
                .collect(Collectors.toMap(s -> s.userId, s -> s, (older, newer) -> newer, LinkedHashMap::new));
    }

    public synchronized List<Submission> unjudged() {
        return submissions.values().stream().filter(s -> !s.judged()).toList();
    }

    // Saved programs: one small file per person.

    private Path snippetFile(String userId) {
        if (!userId.matches("[A-Za-z0-9]+")) throw ApiException.bad("Bad user.");
        return dir.resolve("snippets").resolve(userId + ".json");
    }

    public synchronized List<J> snippets(String userId) {
        Path file = snippetFile(userId);
        try {
            if (!Files.exists(file)) return new ArrayList<>();
            return J.parse(Files.readString(file, StandardCharsets.UTF_8)).list("snippets");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public synchronized void saveSnippets(String userId, List<J> snippets) {
        writeAtomically(snippetFile(userId), Json.write(Json.map("snippets", snippets)));
    }

    // Drafts are separate small files, so autosaving does not rewrite the main data file.

    private Path draftFile(String userId, String assignmentId, String language) {
        String key = userId + "_" + (assignmentId.isEmpty() ? "playground" : assignmentId) + "_" + language;
        if (!key.matches("[A-Za-z0-9_]+")) throw ApiException.bad("Bad draft name.");
        return dir.resolve("drafts").resolve(key + ".txt");
    }

    public synchronized void saveDraft(String userId, String assignmentId, String language, String code) {
        writeAtomically(draftFile(userId, assignmentId, language), code);
    }

    public synchronized Optional<String> draft(String userId, String assignmentId, String language) {
        Path file = draftFile(userId, assignmentId, language);
        try {
            return Files.exists(file) ? Optional.of(Files.readString(file, StandardCharsets.UTF_8)) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
