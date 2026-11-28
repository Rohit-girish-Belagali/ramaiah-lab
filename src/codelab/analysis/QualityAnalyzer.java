package codelab.analysis;

import codelab.common.Json;
import codelab.common.Lang;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Scores readability out of 20. Each rule is a small function from measurements to an optional finding. */
public final class QualityAnalyzer {
    public static final int MAX = 20;

    private static final Pattern CONTROL = Pattern.compile("\\b(if|for|while|switch|else|try|catch|do)\\b");
    private static final Pattern BRANCH = Pattern.compile("\\b(if|for|while|case|catch|elif|except)\\b|&&|\\|\\||\\band\\b|\\bor\\b");
    private static final Pattern FUNCTION_HEADER = Pattern.compile("(\\)\\s*(throws\\s+[\\w.,\\s]+|const|noexcept|override)*|=>)\\s*$");
    private static final Pattern CONTROL_START = Pattern.compile("^\\s*(else\\s+)?(if|for|while|switch|catch|synchronized)\\b.*", Pattern.DOTALL);
    private static final Pattern EMPTY_CATCH = Pattern.compile("\\bcatch\\s*(\\([^)]*\\))?\\s*\\{\\s*\\}|\\bexcept\\b[^:\\n]*:\\s*pass\\b");

    private static final List<Function<Metrics, Optional<Finding>>> RULES = List.of(
            m -> tier(m.longestFunction(), 40, 60, "A function is " + m.longestFunction() + " lines long",
                    "Split it into smaller functions that each do one job."),
            m -> tier(m.deepestNesting(), 3, 4, "Blocks are nested " + m.deepestNesting() + " levels deep",
                    "Return early or move inner blocks into their own function."),
            m -> tier(m.mostBranches(), 10, 15, "One function makes " + m.mostBranches() + " decisions",
                    "Simplify conditions or split the logic."),
            m -> tier(m.repeatedLines(), 3, 7, m.repeatedLines() + " lines are repeated",
                    "Put repeated code in a loop or a function."),
            m -> m.longLines() < 3 ? Optional.empty() : Optional.of(new Finding(
                    m.longLines() + " lines are longer than 110 characters", "Break long lines to make them readable.", 2)),
            m -> m.emptyCatches() == 0 ? Optional.empty() : Optional.of(new Finding(
                    "Errors are caught and ignored", "Handle the error or show a message.", 3)));

    private QualityAnalyzer() {}

    /** Costs 2 marks above the first limit and 5 above the second. */
    private static Optional<Finding> tier(int value, int warn, int bad, String title, String advice) {
        if (value <= warn) return Optional.empty();
        return Optional.of(new Finding(title, advice, value > bad ? 5 : 2));
    }

    public static Map<String, Object> analyse(String code, Lang lang) {
        Metrics metrics = measure(code, lang);
        List<Finding> findings = RULES.stream().map(rule -> rule.apply(metrics)).flatMap(Optional::stream).toList();
        int score = Math.max(0, MAX - findings.stream().mapToInt(Finding::penalty).sum());
        return Json.map("score", score, "codeLines", metrics.codeLines(),
                "longestFunction", metrics.longestFunction(), "deepestNesting", metrics.deepestNesting(),
                "findings", findings.stream().map(Finding::toMap).toList());
    }

    static Metrics measure(String code, Lang lang) {
        String clean = CodeText.blankCommentsAndStrings(code, lang);
        List<String> lines = clean.lines().toList();
        int codeLines = (int) lines.stream().filter(l -> !l.isBlank()).count();
        int longLines = (int) code.lines().filter(l -> l.length() > 110).count();
        int emptyCatches = (int) EMPTY_CATCH.matcher(clean).results().count();
        int[] shape = lang == Lang.PYTHON ? pythonShape(lines) : braceShape(clean);
        return new Metrics(codeLines, shape[0], shape[1], shape[2], repeatedLines(lines), longLines, emptyCatches);
    }

    /** Returns {longest function, deepest nesting, most branches} for brace languages. */
    private static int[] braceShape(String code) {
        record Block(boolean function, boolean control, int startLine, int branchesBefore) {}
        Deque<Block> stack = new ArrayDeque<>();
        List<Integer> branchLines = BRANCH.matcher(code).results().map(r -> r.start()).toList();
        int longest = 0, deepest = 0, busiest = 0, depth = 0, line = 0, headerStart = 0, parens = 0, branches = 0;
        for (int i = 0; i < code.length(); i++) {
            while (branches < branchLines.size() && branchLines.get(branches) <= i) branches++;
            char c = code.charAt(i);
            if (c == '\n') line++;
            else if (c == '(') parens++;
            else if (c == ')') parens--;
            else if (c == ';' && parens <= 0) headerStart = i + 1;
            else if (c == '{') {
                String header = code.substring(headerStart, i);
                boolean control = CONTROL.matcher(header).find();
                boolean function = !CONTROL_START.matcher(header).matches() && FUNCTION_HEADER.matcher(header).find()
                        && !header.contains("->");
                stack.push(new Block(function, control && !function, line, branches));
                if (control && !function) deepest = Math.max(deepest, ++depth);
                headerStart = i + 1;
            } else if (c == '}') {
                Block block = stack.poll();
                if (block != null) {
                    if (block.control()) depth--;
                    if (block.function()) {
                        longest = Math.max(longest, line - block.startLine() + 1);
                        busiest = Math.max(busiest, branches - block.branchesBefore());
                    }
                }
                headerStart = i + 1;
            }
        }
        return new int[] {longest, deepest, busiest};
    }

    /** The same three measurements for Python, using indentation. */
    private static int[] pythonShape(List<String> lines) {
        Pattern opener = Pattern.compile("^(if|for|while|with|try|elif|else|except|finally)\\b.*");
        Deque<Integer> controls = new ArrayDeque<>();
        int longest = 0, deepest = 0, busiest = 0;
        int defIndent = -1, defLines = 0, defBranches = 0;
        for (String raw : lines) {
            if (raw.isBlank()) continue;
            String text = raw.stripLeading();
            int indent = raw.length() - text.length();
            while (!controls.isEmpty() && controls.peek() >= indent) controls.pop();
            if (defIndent >= 0 && indent <= defIndent) defIndent = -1;
            if (text.startsWith("def ") || text.startsWith("async def ")) {
                defIndent = indent;
                defLines = 0;
                defBranches = 0;
            }
            if (defIndent >= 0) {
                defBranches += (int) BRANCH.matcher(text).results().count();
                longest = Math.max(longest, ++defLines);
                busiest = Math.max(busiest, defBranches);
            }
            if (opener.matcher(text).matches()) {
                controls.push(indent);
                deepest = Math.max(deepest, controls.size());
            }
        }
        return new int[] {longest, deepest, busiest};
    }

    /** Counts lines that belong to a later copy of a block of four meaningful lines. */
    private static int repeatedLines(List<String> lines) {
        List<String> real = lines.stream().map(String::strip)
                .filter(l -> l.length() > 2 && !l.startsWith("import ") && !l.startsWith("#include")).toList();
        Map<String, Integer> firstSeen = new HashMap<>();
        BitSet repeated = new BitSet();
        for (int i = 0; i + 4 <= real.size(); i++) {
            String window = String.join("\n", real.subList(i, i + 4));
            Integer first = firstSeen.putIfAbsent(window, i);
            if (first != null && i >= first + 4) repeated.set(i, i + 4);
        }
        return repeated.cardinality();
    }
}
