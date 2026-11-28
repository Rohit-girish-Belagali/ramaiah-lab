package codelab.analysis;

import codelab.common.Lang;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds closely matching programs with k-gram fingerprints (the "winnowing" method).
 * Variable names, numbers, text and comments are ignored, so renaming does not hide a copy.
 * A high match is only a reason for the teacher to look; it does not prove copying.
 */
public final class Similarity {
    private static final int K = 6;
    private static final int WINDOW = 4;
    /** Programs with fewer fingerprints than this are too short to compare fairly. */
    public static final int MINIMUM = 34;

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*|\\d+(\\.\\d+)?|[\"'`]_*[\"'`]|\\S");
    private static final Set<String> KEYWORDS = Set.of((
            "if else for while do switch case break continue return class public private protected static final void "
            + "int long double float char boolean bool new this try catch finally throw throws import include using "
            + "namespace struct const let var function def in range and or not elif except lambda with as from pass "
            + "None True False true false null String Scanner printf scanf cout cin print input len stream map filter")
            .split(" "));

    private Similarity() {}

    public static Set<Integer> fingerprint(String code, Lang lang) {
        String clean = CodeText.blankCommentsAndStrings(code, lang);
        List<String> tokens = new ArrayList<>();
        Matcher m = TOKEN.matcher(clean);
        while (m.find()) {
            String t = m.group();
            char c = t.charAt(0);
            if (Character.isDigit(c)) tokens.add("N");
            else if (c == '"' || c == '\'' || c == '`') tokens.add("S");
            else if (Character.isLetter(c) || c == '_' || c == '$') tokens.add(KEYWORDS.contains(t) ? t : "V");
            else tokens.add(t);
        }
        List<Integer> grams = new ArrayList<>();
        for (int i = 0; i + K <= tokens.size(); i++) grams.add(String.join(" ", tokens.subList(i, i + K)).hashCode());
        Set<Integer> prints = new HashSet<>();
        for (int i = 0; i + WINDOW <= grams.size(); i++) prints.add(Collections.min(grams.subList(i, i + WINDOW)));
        return prints;
    }

    /** Percentage of shared fingerprints, or -1 when either program is too short to judge. */
    public static int percent(Set<Integer> a, Set<Integer> b) {
        if (a.size() < MINIMUM || b.size() < MINIMUM) return -1;
        long shared = a.stream().filter(b::contains).count();
        return (int) Math.round(200.0 * shared / (a.size() + b.size()));
    }
}
