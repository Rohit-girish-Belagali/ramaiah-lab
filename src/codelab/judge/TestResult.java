package codelab.judge;

import codelab.common.Json;
import codelab.common.Verdict;
import java.util.Map;

public record TestResult(int number, boolean hidden, Verdict verdict, long millis, long peakKb,
                         String input, String expected, String actual, String error) {
    public Map<String, Object> toMap() {
        return Json.map("number", number, "hidden", hidden, "verdict", verdict, "millis", millis,
                "peakKb", peakKb, "input", input, "expected", expected, "actual", actual, "error", error);
    }
}
