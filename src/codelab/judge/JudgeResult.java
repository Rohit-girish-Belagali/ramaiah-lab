package codelab.judge;

import codelab.common.Json;
import codelab.common.Verdict;
import java.util.List;
import java.util.Map;

public record JudgeResult(Verdict verdict, String compileOutput, List<TestResult> tests) {
    public long passed() {
        return tests.stream().filter(t -> t.verdict() == Verdict.ACCEPTED).count();
    }

    public long totalMillis() {
        return tests.stream().mapToLong(TestResult::millis).sum();
    }

    public Map<String, Object> toMap() {
        return Json.map("verdict", verdict, "compileOutput", compileOutput,
                "passed", passed(), "total", tests.size(), "millis", totalMillis(),
                "tests", tests.stream().map(TestResult::toMap).toList());
    }
}
