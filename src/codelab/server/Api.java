package codelab.server;

import codelab.analysis.QualityAnalyzer;
import codelab.analysis.Similarity;
import codelab.common.Brand;
import codelab.common.J;
import codelab.common.Json;
import codelab.common.Lang;
import codelab.judge.Judge;
import codelab.judge.JudgeResult;
import codelab.judge.TestCase;
import codelab.mail.Email;
import codelab.mail.Messages;
import java.util.*;
import java.util.stream.Collectors;

/** Every operation the clients can ask for, with its permission checks. */
public final class Api {
    private static final int MAX_CODE = 40_000;
    private static final int MAX_INPUT = 2_000;
    /** Matches at or above this percentage are flagged for the teacher. */
    public static final int FLAG_AT = 80;

    private enum Access { ANYONE, SIGNED_IN, TEACHER }

    @FunctionalInterface
    private interface Handler { Object handle(User user, J body, String context); }

    private record Route(Access access, Handler handler) {}

    private final Store store;
    private final Judge judge;
    private final JobQueue queue;
    private final LiveRuns live;
    private final MailQueue mail;
    private final String publicUrl;
    private final Sessions sessions = new Sessions();
    private final Map<String, Route> routes = new HashMap<>();
    private final String dummyHash = Passwords.hash("not-a-real-password");

    /** @param publicUrl the address students should type, included in login emails */
    Api(Store store, Judge judge, JobQueue queue, LiveRuns live, MailQueue mail, String publicUrl) {
        this.live = live;
        this.mail = mail;
        this.publicUrl = publicUrl;
        this.store = store;
        this.judge = judge;
        this.queue = queue;

        route("login", Access.ANYONE, this::login);
        route("logout", Access.SIGNED_IN, (u, b, token) -> { sessions.close(token); return Json.map(); });
        route("me", Access.SIGNED_IN, (u, b, t) -> u.publicView());
        route("changePassword", Access.SIGNED_IN, this::changePassword);
        route("languages", Access.SIGNED_IN, (u, b, t) -> languages());
        route("assignments", Access.SIGNED_IN, (u, b, t) -> listAssignments(u, b.str("classroomId")));
        route("assignment", Access.SIGNED_IN, (u, b, t) -> visible(u, b.str("id")).toMap(u.teacher));
        route("draft", Access.SIGNED_IN, (u, b, t) -> draft(u, b));
        route("saveDraft", Access.SIGNED_IN, (u, b, t) -> saveDraft(u, b));
        route("liveStart", Access.SIGNED_IN, (u, b, t) -> liveStart(u, b));
        route("liveRead", Access.SIGNED_IN, (u, b, t) -> live.get(b.str("runId"), u.id).read(b.integer("from")));
        route("liveInput", Access.SIGNED_IN, (u, b, t) -> liveInput(u, b));
        route("liveEnd", Access.SIGNED_IN, (u, b, t) -> { live.get(b.str("runId"), u.id).endInput(); return Json.map(); });
        route("liveStop", Access.SIGNED_IN, (u, b, t) -> { live.get(b.str("runId"), u.id).stop(); return Json.map(); });
        route("snippets", Access.SIGNED_IN, (u, b, t) -> Json.map("snippets", store.snippets(u.id)));
        route("saveSnippet", Access.SIGNED_IN, (u, b, t) -> saveSnippet(u, b));
        route("deleteSnippet", Access.SIGNED_IN, (u, b, t) -> deleteSnippet(u, b));
        route("classrooms", Access.SIGNED_IN, (u, b, t) -> classrooms(u));
        route("check", Access.SIGNED_IN, (u, b, t) -> check(u, b));
        route("submit", Access.SIGNED_IN, (u, b, t) -> submit(u, b));
        route("job", Access.SIGNED_IN, (u, b, t) -> queue.status(b.str("jobId"), u.id));
        route("history", Access.SIGNED_IN, (u, b, t) -> history(u, b));
        route("submission", Access.SIGNED_IN, (u, b, t) -> oneSubmission(u, b));

        route("saveAssignment", Access.TEACHER, (u, b, t) -> saveAssignment(b));
        route("deleteAssignment", Access.TEACHER, (u, b, t) -> { store.removeAssignment(b.str("id")); return Json.map(); });
        route("board", Access.TEACHER, (u, b, t) -> board(store.assignment(b.str("assignmentId"))));
        route("similarity", Access.TEACHER, (u, b, t) -> similarityReport(store.assignment(b.str("assignmentId"))));
        route("grade", Access.TEACHER, (u, b, t) -> grade(b));
        route("saveClassroom", Access.TEACHER, (u, b, t) -> saveClassroom(b));
        route("deleteClassroom", Access.TEACHER, (u, b, t) -> deleteClassroom(b));
        route("students", Access.TEACHER, (u, b, t) -> Json.map("students",
                store.studentsIn(store.classroom(b.str("classroomId")).id).stream().map(User::publicView).toList()));
        route("addStudents", Access.TEACHER, (u, b, t) -> addStudents(b));
        route("mailStatus", Access.TEACHER, (u, b, t) -> Json.map("ready", mail.mailer().ready(),
                "description", mail.mailer().describe()));
        route("deliveries", Access.TEACHER, (u, b, t) -> mail.status(b.str("batchId")));
        route("resetPassword", Access.TEACHER, (u, b, t) -> resetPassword(b));
        route("removeStudent", Access.TEACHER, (u, b, t) -> removeStudent(b));
        route("exportCsv", Access.TEACHER, (u, b, t) -> Json.map("csv", csv(store.assignment(b.str("assignmentId")))));
    }

    private void route(String name, Access access, Handler handler) { routes.put(name, new Route(access, handler)); }

    /** @param token the bearer token, or null; @param address the caller's network address */
    public Object call(String name, J body, String token, String address) {
        Route route = routes.get(name);
        if (route == null) throw ApiException.missing("That operation");
        if (route.access() == Access.ANYONE) return route.handler().handle(null, body, address);
        User user = store.user(sessions.userId(token))
                .orElseThrow(() -> new ApiException(401, "Please sign in again."));
        if (route.access() == Access.TEACHER && !user.teacher) throw ApiException.forbidden();
        if (user.mustChangePassword && !Set.of("changePassword", "me", "logout").contains(name))
            throw new ApiException(403, "Choose a new password first.");
        return route.handler().handle(user, body, token);
    }

    // Accounts

    private Object login(User none, J body, String address) {
        String username = body.str("username").strip();
        String password = body.str("password");
        String key = address + "|" + username.toLowerCase(Locale.ROOT);
        sessions.checkNotLocked(key);
        if (password.length() > 200) throw ApiException.bad("That password is too long.");
        Optional<User> user = store.userNamed(username);
        // Hash even for unknown names, so response time does not reveal which usernames exist.
        boolean correct = Passwords.matches(password, user.map(u -> u.passwordHash).orElse(dummyHash));
        if (user.isEmpty() || !correct) {
            sessions.recordFailure(key);
            throw new ApiException(401, "Wrong username or password.");
        }
        sessions.recordSuccess(key);
        return Json.map("token", sessions.open(user.get().id), "user", user.get().publicView());
    }

    private Object changePassword(User user, J body, String token) {
        if (!Passwords.matches(body.str("old"), user.passwordHash))
            throw ApiException.bad("Your current password is wrong.");
        String fresh = body.str("new");
        if (fresh.length() < 8 || fresh.length() > 100) throw ApiException.bad("Use at least 8 characters.");
        if (fresh.equals(body.str("old"))) throw ApiException.bad("Choose a different password.");
        user.passwordHash = Passwords.hash(fresh);
        user.mustChangePassword = false;
        store.save();
        sessions.closeAllFor(user.id, token);
        return user.publicView();
    }

    // Classrooms and students

    private Object classrooms(User user) {
        List<Map<String, Object>> list = store.classrooms().stream()
                .filter(c -> user.teacher || user.classrooms.contains(c.id))
                .map(c -> {
                    Map<String, Object> m = c.toMap();
                    if (user.teacher) {
                        m.put("students", store.studentsIn(c.id).size());
                        m.put("assignments", store.assignments().stream().filter(a -> a.classroomId.equals(c.id)).count());
                    }
                    return m;
                }).toList();
        return Json.map("classrooms", list);
    }

    private Object saveClassroom(J body) {
        String name = body.str("name").strip();
        if (name.isEmpty() || name.length() > 60 || name.chars().anyMatch(Character::isISOControl))
            throw ApiException.bad("Give the classroom a name of up to 60 characters.");
        String id = body.str("id");
        if (store.classrooms().stream().anyMatch(c -> c.name.equalsIgnoreCase(name) && !c.id.equals(id)))
            throw ApiException.bad("You already have a classroom with that name.");
        Classroom classroom;
        if (id.isEmpty()) {
            if (store.classrooms().size() >= 50) throw ApiException.bad("You can have at most 50 classrooms.");
            classroom = new Classroom(Store.newId(), name, System.currentTimeMillis());
        } else {
            classroom = store.classroom(id);
            classroom.name = name;
        }
        store.putClassroom(classroom);
        return classroom.toMap();
    }

    private Object deleteClassroom(J body) {
        Classroom c = store.classroom(body.str("id"));
        store.removeClassroom(c.id).forEach(userId -> sessions.closeAllFor(userId, null));
        return Json.map();
    }

    private record NewStudent(String username, String name, String email) {}

    /**
     * Adds students to a classroom. New people get an account with a temporary password. People who
     * already have an account just join the class and keep their password.
     */
    private Object addStudents(J body) {
        Classroom classroom = store.classroom(body.str("classroomId"));
        boolean sendEmail = body.bool("sendEmail");
        if (sendEmail && !mail.mailer().ready())
            throw ApiException.bad("Email is not set up on the server. Untick email, or ask for it to be set up.");
        List<String> problems = new ArrayList<>();
        List<NewStudent> fresh = new ArrayList<>();
        List<User> joining = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (J row : body.list("students")) {
            NewStudent s = new NewStudent(row.str("username").strip(), row.str("name").strip(), row.str("email").strip());
            String label = s.username().isEmpty() ? s.name() : s.username();
            if (!s.username().matches("[A-Za-z0-9._-]{3,30}"))
                problems.add("Skipped " + label + ": the roll number must be 3–30 letters, digits, dots or dashes.");
            else if (s.name().isEmpty() || s.name().length() > 60 || s.name().chars().anyMatch(Character::isISOControl))
                problems.add("Skipped " + label + ": the name is missing or too long.");
            else if (!s.email().isEmpty() && !Messages.validAddress(s.email()))
                problems.add("Skipped " + label + ": \"" + s.email() + "\" is not a valid email address.");
            else if (!seen.add(s.username().toLowerCase(Locale.ROOT)))
                problems.add("Skipped " + label + ": it appears twice in this list.");
            else {
                Optional<User> existing = store.userNamed(s.username());
                if (existing.isEmpty()) fresh.add(s);
                else if (existing.get().teacher) problems.add("Skipped " + label + ": that username is the teacher's.");
                else if (existing.get().classrooms.contains(classroom.id))
                    problems.add("Skipped " + label + ": already in this classroom.");
                else if (!existing.get().name.equalsIgnoreCase(s.name()))
                    problems.add("Skipped " + label + ": that roll number belongs to " + existing.get().name + ".");
                else {
                    if (existing.get().email.isEmpty()) existing.get().email = s.email();
                    joining.add(existing.get());
                }
            }
        }
        if (fresh.size() + joining.size() + store.studentsIn(classroom.id).size() > 300)
            throw ApiException.bad("A classroom can have at most 300 students.");
        if (fresh.size() + store.students().size() > 2000) throw ApiException.bad("The server is limited to 2000 students.");

        record Prepared(NewStudent row, String password, String hash) {}
        List<Prepared> prepared = fresh.parallelStream().map(row -> {
            String password = Passwords.generate(10);
            return new Prepared(row, password, Passwords.hash(password));
        }).toList();

        List<Map<String, Object>> accounts = new ArrayList<>();
        List<MailQueue.Letter> letters = new ArrayList<>();
        synchronized (store) {
            for (Prepared p : prepared) {
                User u = store.addUser(p.row().username(), p.row().name(), false, p.hash(), true);
                u.email = p.row().email();
                store.join(u, classroom.id);
                accounts.add(account(u, p.password()));
                if (sendEmail) letter(u, classroom, p.password()).ifPresent(letters::add);
            }
            for (User u : joining) {
                store.join(u, classroom.id);
                accounts.add(account(u, ""));
                if (sendEmail) letter(u, classroom, "").ifPresent(letters::add);
            }
            store.save();
        }
        if (sendEmail && letters.size() < accounts.size())
            problems.add((accounts.size() - letters.size()) + " student(s) have no email address, so give them their details yourself.");
        return Json.map("created", accounts, "problems", problems,
                "batchId", letters.isEmpty() ? "" : mail.send(letters));
    }

    /** @param password empty when the student already had an account */
    private static Map<String, Object> account(User u, String password) {
        return Json.map("username", u.username, "name", u.name, "email", u.email, "password", password);
    }

    private Optional<MailQueue.Letter> letter(User u, Classroom classroom, String password) {
        if (u.email.isEmpty()) return Optional.empty();
        String signIn = password.isEmpty()
                ? "You already have a " + Brand.NAME + " account. Sign in with your current password."
                : "Temporary password: " + password + "\n\nYou will be asked to choose your own password the first time "
                        + "you sign in. Do not share this email.";
        String body = "Hello " + u.name + ",\n\nYou have been added to the classroom \"" + classroom.name
                + "\" on " + Brand.NAME + ".\n\nServer address: " + publicUrl + "\nUsername: " + u.username + "\n" + signIn
                + "\n\nOpen the " + Brand.NAME + " app your teacher gave you to sign in.\n";
        return Optional.of(new MailQueue.Letter(u.username,
                new Email(u.email, "Your " + Brand.NAME + " login for " + classroom.name, body)));
    }

    private User student(J body) {
        return store.user(body.str("userId")).filter(u -> !u.teacher)
                .orElseThrow(() -> ApiException.missing("The student"));
    }

    private Object resetPassword(J body) {
        User student = student(body);
        Classroom classroom = store.classroom(body.str("classroomId"));
        boolean sendEmail = body.bool("sendEmail");
        if (!student.classrooms.contains(classroom.id)) throw ApiException.missing("The student");
        if (sendEmail && (!mail.mailer().ready() || student.email.isEmpty()))
            throw ApiException.bad("This password cannot be emailed: email is not set up, or the student has no address.");
        String password = Passwords.generate(10);
        student.passwordHash = Passwords.hash(password);
        student.mustChangePassword = true;
        store.save();
        sessions.closeAllFor(student.id, null);
        String batch = sendEmail ? mail.send(List.of(letter(student, classroom, password).orElseThrow())) : "";
        return Json.map("created", List.of(account(student, password)), "problems", List.of(), "batchId", batch);
    }

    private Object removeStudent(J body) {
        User student = student(body);
        Classroom classroom = store.classroom(body.str("classroomId"));
        if (store.leave(student, classroom.id)) sessions.closeAllFor(student.id, null);
        return Json.map();
    }

    // Assignments

    private Object languages() {
        return Json.map("languages", Arrays.stream(Lang.values()).filter(judge.sandbox()::supports)
                .map(l -> Json.map("id", l, "label", l.label, "starter", l.starter)).toList());
    }

    private Assignment visible(User user, String id) {
        Assignment a = store.assignment(id);
        if (!user.teacher && !canSee(user, a)) throw ApiException.missing("The assignment");
        return a;
    }

    private static boolean canSee(User student, Assignment a) {
        return a.published && student.classrooms.contains(a.classroomId);
    }

    private Object listAssignments(User user, String classroomId) {
        List<Map<String, Object>> list = store.assignments().stream()
                .filter(a -> user.teacher ? classroomId.isEmpty() || a.classroomId.equals(classroomId) : canSee(user, a))
                .sorted(Comparator.comparingLong((Assignment a) -> a.createdAt))
                .map(a -> {
                    Map<String, Object> m = Json.map("id", a.id, "title", a.title, "dueAt", a.dueAt, "gui", a.gui,
                            "classroomId", a.classroomId, "classroom", store.classroom(a.classroomId).name,
                            "published", a.published, "allowLate", a.allowLate, "languages", a.languages);
                    if (user.teacher) {
                        m.put("submitted", store.latest(a.id).size());
                        m.put("students", store.studentsIn(a.classroomId).size());
                    } else {
                        store.history(a.id, user.id).stream().findFirst().ifPresent(s -> {
                            m.put("submissionId", s.id);
                            m.put("judged", s.judged());
                            m.put("final", finalMarks(a, s, bestTimes(a.id)));
                            m.put("late", s.late);
                        });
                    }
                    return m;
                }).toList();
        return Json.map("assignments", list, "serverTime", System.currentTimeMillis());
    }

    private Object saveAssignment(J body) {
        J data = body.obj("assignment");
        String id = data.str("id");
        Assignment existing = id.isEmpty() ? null : store.assignment(id);
        // Validate on a copy first, so a rejected edit leaves the saved assignment untouched.
        Assignment updated = new Assignment(existing == null ? Store.newId() : existing.id);
        updated.apply(data);
        store.classroom(updated.classroomId);
        if (existing != null && !existing.classroomId.equals(updated.classroomId))
            throw ApiException.bad("An assignment cannot move to another classroom. Copy it instead.");
        updated.createdAt = existing == null ? System.currentTimeMillis() : existing.createdAt;
        store.putAssignment(updated);
        return updated.toMap(true);
    }

    // Writing and judging code

    private Lang language(J body) {
        Lang lang = Lang.parse(body.str("language")).orElseThrow(() -> ApiException.bad("Choose a language."));
        if (!judge.sandbox().supports(lang)) throw ApiException.bad(lang.label + " is not installed on the server.");
        return lang;
    }

    private static String code(J body) {
        String code = body.str("code");
        if (code.isBlank()) throw ApiException.bad("The editor is empty.");
        if (code.length() > MAX_CODE) throw ApiException.bad("The program is too long (limit 40,000 characters).");
        return code;
    }

    private Object draft(User user, J body) {
        Optional<String> saved = store.draft(user.id, body.str("assignmentId"), language(body).name());
        return Json.map("found", saved.isPresent(), "code", saved.orElse(""));
    }

    private Object saveDraft(User user, J body) {
        String assignmentId = body.str("assignmentId");
        if (!assignmentId.isEmpty()) visible(user, assignmentId);
        if (body.str("code").length() > MAX_CODE) throw ApiException.bad("The program is too long to save.");
        store.saveDraft(user.id, assignmentId, language(body).name(), body.str("code"));
        return Json.map();
    }

    private Object liveStart(User user, J body) {
        Lang lang = language(body);
        String code = code(body);
        return Json.map("runId", live.start(user.id, lang, code));
    }

    private Object liveInput(User user, J body) {
        String line = body.str("text");
        if (line.length() > MAX_INPUT || line.contains("\n")) throw ApiException.bad("Send one line at a time.");
        if (!live.get(body.str("runId"), user.id).type(line))
            throw ApiException.bad("The program is not taking input right now.");
        return Json.map();
    }

    private Object saveSnippet(User user, J body) {
        Lang lang = language(body);
        String code = code(body);
        String name = body.str("name").strip();
        if (name.isEmpty() || name.length() > 60) throw ApiException.bad("Give it a name of up to 60 characters.");
        synchronized (store) {
            List<J> all = new ArrayList<>(store.snippets(user.id));
            // Saving under a name that exists replaces that program.
            boolean replaced = all.removeIf(s -> s.str("name").equalsIgnoreCase(name));
            if (!replaced && all.size() >= 30) throw ApiException.bad("You can save 30 programs. Delete one first.");
            all.add(0, J.of(Json.map("id", Store.newId(), "name", name, "language", lang.name(), "code", code,
                    "savedAt", System.currentTimeMillis())));
            store.saveSnippets(user.id, all);
            return Json.map("snippets", all);
        }
    }

    private Object deleteSnippet(User user, J body) {
        synchronized (store) {
            List<J> all = new ArrayList<>(store.snippets(user.id));
            all.removeIf(s -> s.str("id").equals(body.str("id")));
            store.saveSnippets(user.id, all);
            return Json.map("snippets", all);
        }
    }

    private Assignment assignmentFor(User user, J body, Lang lang) {
        Assignment a = visible(user, body.str("assignmentId"));
        if (!a.languages.contains(lang)) throw ApiException.bad(lang.label + " is not allowed for this assignment.");
        return a;
    }

    private Object check(User user, J body) {
        Lang lang = language(body);
        String code = code(body);
        Assignment a = assignmentFor(user, body, lang);
        List<TestCase> samples = a.tests.stream().filter(t -> !t.hidden()).toList();
        if (!a.gui && samples.isEmpty()) throw ApiException.bad("This assignment has no sample tests.");
        JobQueue.Job job = queue.submit(user.id, user.id + ":practice",
                () -> (a.gui ? judge.compileOnly(lang, code) : judge.judge(lang, code, samples, a.timeLimitMillis)).toMap());
        return Json.map("jobId", job.id);
    }

    private Object submit(User user, J body) {
        if (user.teacher) throw ApiException.bad("Only students can submit. Use Check samples to try the code.");
        Lang lang = language(body);
        String code = code(body);
        Assignment a = assignmentFor(user, body, lang);
        long now = System.currentTimeMillis();
        boolean late = a.dueAt > 0 && now > a.dueAt;
        if (late && !a.allowLate) throw ApiException.bad("The deadline has passed and late work is not accepted.");
        if (store.history(a.id, user.id).stream().anyMatch(s -> !s.judged()))
            throw new ApiException(429, "Your last submission is still being checked.");
        // Saved before judging, so the time of submission counts even if the queue is long.
        Submission s = new Submission(Store.newId(), a.id, user.id, lang, code, now, late);
        JobQueue.Job job = enqueue(s, user.id + ":submit");
        return Json.map("jobId", job.id, "submissionId", s.id);
    }

    private JobQueue.Job enqueue(Submission s, String slot) {
        store.addSubmission(s);
        try {
            return queue.submit(s.userId, slot, () -> {
                judgeNow(s);
                return submissionView(store.submission(s.id), false, bestTimes(s.assignmentId));
            });
        } catch (ApiException rejected) {
            store.removeSubmission(s.id);
            throw rejected;
        }
    }

    private void judgeNow(Submission s) {
        Assignment a = store.assignment(s.assignmentId);
        JudgeResult result = a.gui ? judge.compileOnly(s.language, s.code)
                : judge.judge(s.language, s.code, a.tests, a.timeLimitMillis);
        store.finishSubmission(s.id, result.toMap(), QualityAnalyzer.analyse(s.code, s.language));
    }

    /** Queues submissions that were never judged, for example after a server restart. */
    public void resumeUnjudged() {
        store.unjudged().forEach(s -> queue.submit(s.userId, null, () -> {
            judgeNow(s);
            return Json.map();
        }));
    }

    // Scores

    private Map<Lang, Long> bestTimes(String assignmentId) {
        return store.latest(assignmentId).values().stream().filter(Submission::passedEverything)
                .collect(Collectors.toMap(s -> s.language, s -> J.of(s.result).num("millis"), Math::min,
                        () -> new EnumMap<>(Lang.class)));
    }

    private static Map<String, Object> autoScore(Submission s, Map<Lang, Long> best) {
        return codelab.analysis.Scorer.score(J.of(s.result), J.of(s.quality), best.getOrDefault(s.language, 0L));
    }

    /** Marks out of 100, or -1 while there is nothing to show yet. */
    private static int finalMarks(Assignment a, Submission s, Map<Lang, Long> best) {
        if (s.teacherMarks >= 0) return s.teacherMarks;
        if (!s.judged() || a.gui) return -1;
        return J.of(autoScore(s, best)).integer("total");
    }

    private Map<String, Object> submissionView(Submission s, boolean forTeacher, Map<Lang, Long> best) {
        Assignment a = store.assignment(s.assignmentId);
        Map<String, Object> view = Json.map("id", s.id, "assignmentId", s.assignmentId, "userId", s.userId,
                "language", s.language, "code", s.code, "submittedAt", s.submittedAt, "late", s.late,
                "judged", s.judged(), "gui", a.gui, "teacherMarks", s.teacherMarks,
                "teacherComment", s.teacherComment, "final", finalMarks(a, s, best));
        store.user(s.userId).ifPresent(u -> {
            view.put("username", u.username);
            view.put("name", u.name);
        });
        if (s.judged()) {
            view.put("result", forTeacher ? s.result : withoutHiddenDetails(s.result));
            view.put("quality", s.quality);
            if (!a.gui) view.put("score", autoScore(s, best));
        }
        return view;
    }

    /**
     * Students see only pass or fail for hidden tests. Their program's output is removed too,
     * because a program could simply print the hidden input.
     */
    static Map<String, Object> withoutHiddenDetails(Map<String, Object> result) {
        Map<String, Object> copy = new LinkedHashMap<>(result);
        copy.put("tests", J.of(result).list("tests").stream().map(test -> {
            Map<String, Object> t = new LinkedHashMap<>(test.raw());
            if (test.bool("hidden")) for (String key : List.of("input", "expected", "actual", "error")) t.put(key, "");
            return t;
        }).toList());
        return copy;
    }

    private Object history(User user, J body) {
        Assignment a = visible(user, body.str("assignmentId"));
        Map<Lang, Long> best = bestTimes(a.id);
        return Json.map("submissions", store.history(a.id, user.id).stream()
                .map(s -> submissionView(s, user.teacher, best)).toList());
    }

    private Object oneSubmission(User user, J body) {
        Submission s = store.submission(body.str("id"));
        if (!user.teacher && !s.userId.equals(user.id)) throw ApiException.missing("The submission");
        return submissionView(s, user.teacher, bestTimes(s.assignmentId));
    }

    private Object grade(J body) {
        Submission s = store.submission(body.str("submissionId"));
        int marks = body.has("marks") ? body.integer("marks") : -1;
        if (marks < -1 || marks > 100) throw ApiException.bad("Marks must be from 0 to 100.");
        if (body.str("comment").length() > 1000) throw ApiException.bad("The comment is too long.");
        synchronized (store) {
            s.teacherMarks = marks;
            s.teacherComment = body.str("comment").strip();
            store.save();
        }
        return submissionView(s, true, bestTimes(s.assignmentId));
    }

    // Teacher reports

    private record Match(Submission first, Submission second, int percent) {}

    /** Compares every pair of latest submissions written in the same language. */
    private List<Match> matches(Assignment a) {
        List<Submission> latest = new ArrayList<>(store.latest(a.id).values());
        Map<String, Set<Integer>> prints = new HashMap<>();
        for (Submission s : latest) {
            Set<Integer> p = new HashSet<>(Similarity.fingerprint(s.code, s.language));
            // Code every student was given is not evidence of copying.
            p.removeAll(Similarity.fingerprint(s.language.starter, s.language));
            prints.put(s.id, p);
        }
        List<Match> found = new ArrayList<>();
        for (int i = 0; i < latest.size(); i++) {
            for (int k = i + 1; k < latest.size(); k++) {
                Submission x = latest.get(i), y = latest.get(k);
                if (x.language != y.language) continue;
                int percent = Similarity.percent(prints.get(x.id), prints.get(y.id));
                if (percent >= FLAG_AT) found.add(new Match(x, y, percent));
            }
        }
        found.sort(Comparator.comparingInt(Match::percent).reversed());
        return found;
    }

    private String nameOf(String userId) {
        return store.user(userId).map(u -> u.name + " (" + u.username + ")").orElse("Removed student");
    }

    private Object similarityReport(Assignment a) {
        return Json.map("threshold", FLAG_AT, "pairs", matches(a).stream().limit(200)
                .map(m -> Json.map("percent", m.percent(), "language", m.first().language,
                        "firstId", m.first().id, "firstName", nameOf(m.first().userId),
                        "secondId", m.second().id, "secondName", nameOf(m.second().userId)))
                .toList());
    }

    private Map<String, Object> board(Assignment a) {
        Map<String, Submission> latest = store.latest(a.id);
        Map<Lang, Long> best = bestTimes(a.id);
        Map<String, Integer> highest = new HashMap<>();
        for (Match m : matches(a)) {
            highest.merge(m.first().id, m.percent(), Math::max);
            highest.merge(m.second().id, m.percent(), Math::max);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (User u : store.studentsIn(a.classroomId)) {
            Map<String, Object> row = Json.map("userId", u.id, "username", u.username, "name", u.name);
            Submission s = latest.get(u.id);
            row.put("submitted", s != null);
            if (s != null) {
                row.put("submissionId", s.id);
                row.put("language", s.language);
                row.put("submittedAt", s.submittedAt);
                row.put("late", s.late);
                row.put("judged", s.judged());
                row.put("graded", s.teacherMarks >= 0);
                row.put("final", finalMarks(a, s, best));
                row.put("similarity", highest.getOrDefault(s.id, 0));
                if (s.judged()) {
                    J r = J.of(s.result);
                    row.put("verdict", r.str("verdict"));
                    row.put("passed", r.integer("passed"));
                    row.put("total", r.integer("total"));
                    row.put("millis", r.num("millis"));
                    row.put("quality", J.of(s.quality).integer("score"));
                }
            }
            rows.add(row);
        }
        long submitted = rows.stream().filter(r -> J.of(r).bool("submitted")).count();
        OptionalDouble average = rows.stream().map(J::of).filter(r -> r.has("final") && r.integer("final") >= 0)
                .mapToInt(r -> r.integer("final")).average();
        return Json.map("assignment", a.toMap(true), "rows", rows, "stats", Json.map(
                "students", rows.size(), "submitted", submitted, "missing", rows.size() - submitted,
                "late", latest.values().stream().filter(s -> s.late).count(),
                "allPassed", latest.values().stream().filter(Submission::passedEverything).count(),
                "flagged", highest.size(), "average", average.isPresent() ? Math.round(average.getAsDouble()) : -1));
    }

    private String csv(Assignment a) {
        StringBuilder out = new StringBuilder(
                "username,name,status,submitted_at,language,tests_passed,tests_total,final_marks,teacher_comment\n");
        Map<String, Submission> latest = store.latest(a.id);
        Map<Lang, Long> best = bestTimes(a.id);
        for (User u : store.studentsIn(a.classroomId)) {
            Submission s = latest.get(u.id);
            List<String> cells = new ArrayList<>(List.of(u.username, u.name));
            if (s == null) cells.addAll(List.of("Not submitted", "", "", "", "", "", ""));
            else {
                J r = J.of(s.result);
                int marks = finalMarks(a, s, best);
                cells.addAll(List.of(s.late ? "Submitted late" : "Submitted",
                        java.time.Instant.ofEpochMilli(s.submittedAt).toString(), s.language.label,
                        s.judged() ? r.str("passed") : "", s.judged() ? r.str("total") : "",
                        marks < 0 ? "" : Integer.toString(marks), s.teacherComment));
            }
            out.append(cells.stream().map(Api::csvCell).collect(Collectors.joining(","))).append('\n');
        }
        return out.toString();
    }

    /** Quotes a value and stops spreadsheet programs from treating it as a formula. */
    static String csvCell(String value) {
        String safe = !value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    // Used only by the demo data.
    void seed(Submission s) { enqueue(s, null); }
}
