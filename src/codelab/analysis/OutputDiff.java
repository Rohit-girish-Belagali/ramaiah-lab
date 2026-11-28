package codelab.analysis;

import java.util.*;

/** Says exactly why a program's output did not match, in words a student can act on. */
public final class OutputDiff {
    /** @param line 0-based line where the two outputs first differ, or -1 */
    public record Difference(int line, String summary) {}

    private OutputDiff() {}

    private static List<String> lines(String text) {
        List<String> out = new ArrayList<>(text.replace("\r\n", "\n").lines().map(String::stripTrailing).toList());
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    private static String squeeze(String s) { return s.replaceAll("\\s+", ""); }

    public static Difference compare(String expected, String actual) {
        List<String> want = lines(expected);
        List<String> got = lines(actual);
        int first = 0;
        while (first < want.size() && first < got.size() && want.get(first).equals(got.get(first))) first++;
        if (first == want.size() && first == got.size()) return new Difference(-1, "The outputs match.");
        String all = String.join("\n", want);
        String mine = String.join("\n", got);
        if (got.isEmpty()) return new Difference(0, "The program printed nothing.");
        if (squeeze(mine).equals(squeeze(all)))
            return new Difference(first, "Only the spacing or line breaks differ. Match them exactly.");
        if (mine.equalsIgnoreCase(all))
            return new Difference(first, "Only capital and small letters differ.");
        if (!all.isEmpty() && mine.endsWith(all) || all.length() > 1 && mine.contains(all))
            return new Difference(first, "The right answer is there, with extra text around it. "
                    + "Remove prompts such as \"Enter a number:\" and print only the answer.");
        if (first == got.size()) return new Difference(first, "The output stops early: line " + (first + 1) + " is missing.");
        if (first == want.size()) return new Difference(first, "There are extra lines, starting at line " + (first + 1) + ".");
        return new Difference(first, "Line " + (first + 1) + " is the first one that differs: expected \""
                + brief(want.get(first)) + "\" but got \"" + brief(got.get(first)) + "\".");
    }

    private static String brief(String s) { return s.length() <= 60 ? s : s.substring(0, 60) + "…"; }
}
