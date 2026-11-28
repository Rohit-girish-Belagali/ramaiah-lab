package codelab.server;

import codelab.common.J;
import codelab.common.Json;
import codelab.common.Lang;
import java.util.Map;

public final class Submission {
    public final String id;
    public final String assignmentId;
    public final String userId;
    public final Lang language;
    public final String code;
    public final long submittedAt;
    public final boolean late;
    /** Null until the judge has finished. */
    public volatile Map<String, Object> result;
    public volatile Map<String, Object> quality;
    /** Marks out of 100 set by the teacher, or -1 to keep the automatic score. */
    public int teacherMarks = -1;
    public String teacherComment = "";

    public Submission(String id, String assignmentId, String userId, Lang language, String code,
                      long submittedAt, boolean late) {
        this.id = id;
        this.assignmentId = assignmentId;
        this.userId = userId;
        this.language = language;
        this.code = code;
        this.submittedAt = submittedAt;
        this.late = late;
    }

    public boolean judged() { return result != null; }

    public boolean passedEverything() {
        if (!judged()) return false;
        J r = J.of(result);
        return r.integer("total") > 0 && r.integer("passed") == r.integer("total");
    }

    Map<String, Object> toStored() {
        return Json.map("id", id, "assignmentId", assignmentId, "userId", userId, "language", language,
                "code", code, "submittedAt", submittedAt, "late", late, "result", result, "quality", quality,
                "teacherMarks", teacherMarks, "teacherComment", teacherComment);
    }

    static Submission fromStored(J j) {
        Submission s = new Submission(j.str("id"), j.str("assignmentId"), j.str("userId"),
                Lang.valueOf(j.str("language")), j.str("code"), j.num("submittedAt"), j.bool("late"));
        if (j.has("result")) s.result = j.obj("result").raw();
        if (j.has("quality")) s.quality = j.obj("quality").raw();
        s.teacherMarks = j.has("teacherMarks") ? j.integer("teacherMarks") : -1;
        s.teacherComment = j.str("teacherComment");
        return s;
    }
}
