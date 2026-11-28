package codelab.server;

import codelab.common.J;
import codelab.common.Json;
import codelab.common.Lang;
import codelab.judge.TestCase;
import java.util.*;

public final class Assignment {
    public static final int MAX_TESTS = 25;

    public final String id;
    public String classroomId = "";
    public String title = "";
    public String description = "";
    /** Epoch milliseconds, or 0 for no deadline. */
    public long dueAt;
    public boolean allowLate = true;
    public boolean published = true;
    /** GUI assignments are only compiled; the teacher reviews the window by hand. */
    public boolean gui;
    public int timeLimitMillis = 3000;
    public List<Lang> languages = new ArrayList<>();
    public List<TestCase> tests = new ArrayList<>();
    public long createdAt;

    public Assignment(String id) { this.id = id; }

    public static Map<String, Object> testMap(TestCase t) {
        return Json.map("input", t.input(), "expected", t.expected(), "hidden", t.hidden());
    }

    public Map<String, Object> toMap(boolean includeHidden) {
        return Json.map("id", id, "classroomId", classroomId, "title", title, "description", description, "dueAt", dueAt,
                "allowLate", allowLate, "published", published, "gui", gui,
                "timeLimitMillis", timeLimitMillis, "languages", languages, "createdAt", createdAt,
                "testCount", tests.size(),
                "tests", tests.stream().filter(t -> includeHidden || !t.hidden()).map(Assignment::testMap).toList());
    }

    static Assignment fromStored(J j) {
        Assignment a = new Assignment(j.str("id"));
        a.apply(j);
        a.createdAt = j.num("createdAt");
        return a;
    }

    /** Copies editable fields from JSON, checking every limit. */
    void apply(J j) {
        String newTitle = j.str("title").strip();
        if (newTitle.isEmpty() || newTitle.length() > 90) throw ApiException.bad("Give a title of up to 90 characters.");
        String newDescription = j.str("description");
        if (newDescription.length() > 8000) throw ApiException.bad("The description is too long.");
        List<Lang> newLanguages = j.strings("languages").stream()
                .map(s -> Lang.parse(s).orElseThrow(() -> ApiException.bad("Unknown language: " + s))).distinct().toList();
        if (newLanguages.isEmpty()) throw ApiException.bad("Choose at least one language.");
        boolean newGui = j.bool("gui");
        if (newGui && !newLanguages.equals(List.of(Lang.JAVA)))
            throw ApiException.bad("Swing GUI assignments use Java only.");
        List<TestCase> newTests = j.list("tests").stream()
                .map(t -> new TestCase(t.str("input"), t.str("expected"), t.bool("hidden"))).toList();
        if (!newGui && newTests.isEmpty()) throw ApiException.bad("Add at least one test case.");
        if (newTests.size() > MAX_TESTS) throw ApiException.bad("Use at most " + MAX_TESTS + " test cases.");
        if (newTests.stream().anyMatch(t -> t.input().length() > 3500 || t.expected().length() > 3500))
            throw ApiException.bad("Each test input and output must be under 3500 characters.");
        int limit = j.integer("timeLimitMillis");
        if (limit < 500 || limit > 10_000) throw ApiException.bad("The time limit must be between 0.5 and 10 seconds.");

        classroomId = j.str("classroomId");
        title = newTitle;
        description = newDescription;
        languages = new ArrayList<>(newLanguages);
        tests = new ArrayList<>(newGui ? List.<TestCase>of() : newTests);
        gui = newGui;
        timeLimitMillis = limit;
        dueAt = Math.max(0, j.num("dueAt"));
        allowLate = j.bool("allowLate");
        published = j.bool("published");
    }
}
