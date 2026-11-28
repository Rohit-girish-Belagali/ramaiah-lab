package codelab.analysis;

import codelab.common.Json;
import java.util.Map;

/** One code-quality problem, the marks it costs and how to improve. */
public record Finding(String title, String advice, int penalty) {
    public Map<String, Object> toMap() {
        return Json.map("title", title, "advice", advice, "penalty", penalty);
    }
}
