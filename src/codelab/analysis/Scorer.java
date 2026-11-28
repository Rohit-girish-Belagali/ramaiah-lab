package codelab.analysis;

import codelab.common.J;
import codelab.common.Json;
import codelab.common.Verdict;
import java.util.*;

/**
 * The transparent scoring rule: 70 for correctness, 20 for code quality and 10 for speed.
 * Speed only counts when every test passes, and is compared with the same language only.
 */
public final class Scorer {
    public static final int CORRECTNESS = 70;
    public static final int QUALITY = QualityAnalyzer.MAX;
    public static final int SPEED = 10;

    private Scorer() {}

    /**
     * @param result      the judge result of this submission
     * @param quality     the quality report of this submission
     * @param bestMillis  fastest total time among fully correct submissions in the same language, or 0
     */
    public static Map<String, Object> score(J result, J quality, long bestMillis) {
        int total = result.integer("total");
        int passed = result.integer("passed");
        List<String> notes = new ArrayList<>();
        if (Verdict.COMPILE_ERROR.name().equals(result.str("verdict"))) {
            notes.add("The code does not compile, so it scores 0.");
            return breakdown(0, 0, 0, notes);
        }
        if (total == 0 || passed == 0) {
            notes.add("No tests passed. Quality and speed count once at least one test passes.");
            return breakdown(0, 0, 0, notes);
        }
        int correctness = (int) Math.round((double) CORRECTNESS * passed / total);
        notes.add("Correctness: " + passed + " of " + total + " tests passed.");
        int style = quality.integer("score");
        notes.add("Quality: " + style + " of " + QUALITY + " from readability checks.");
        int speed = 0;
        if (passed < total) {
            notes.add("Speed: counted only when every test passes.");
        } else {
            long mine = result.num("millis");
            long best = bestMillis > 0 ? Math.min(bestMillis, mine) : mine;
            // Small timing differences are noise, so anything close to the best earns full marks.
            long allowed = Math.max(best + 40L * total, Math.round(best * 1.3));
            speed = mine <= allowed ? SPEED : (int) Math.max(3, Math.round((double) SPEED * allowed / mine));
            notes.add("Speed: " + mine + " ms. Full marks up to " + allowed + " ms for this language.");
        }
        return breakdown(correctness, style, speed, notes);
    }

    private static Map<String, Object> breakdown(int correctness, int quality, int speed, List<String> notes) {
        return Json.map("correctness", correctness, "quality", quality, "speed", speed,
                "total", correctness + quality + speed, "notes", notes);
    }
}
