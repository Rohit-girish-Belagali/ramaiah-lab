package codelab.analysis;

import codelab.common.Lang;

/** Source-code helpers shared by the judge and the analysers. */
public final class CodeText {
    private CodeText() {}

    /**
     * Replaces comments with spaces and the contents of string literals with underscores,
     * keeping line breaks, so that braces or keywords inside them are not counted as code.
     */
    public static String blankCommentsAndStrings(String code, Lang lang) {
        StringBuilder out = new StringBuilder(code);
        boolean python = lang == Lang.PYTHON;
        int i = 0;
        int n = code.length();
        while (i < n) {
            char c = code.charAt(i);
            if (python && c == '#') {
                i = blank(out, i, indexOr(code, "\n", i), ' ');
            } else if (!python && code.startsWith("//", i)) {
                i = blank(out, i, indexOr(code, "\n", i), ' ');
            } else if (!python && code.startsWith("/*", i)) {
                i = blank(out, i, Math.min(n, indexOr(code, "*/", i + 2) + 2), ' ');
            } else if (code.startsWith("\"\"\"", i) || python && code.startsWith("'''", i)) {
                String quote = code.substring(i, i + 3);
                int close = indexOr(code, quote, i + 3);
                blank(out, i + 3, close, '_');
                i = Math.min(n, close + 3);
            } else if (c == '"' || c == '\'' || lang == Lang.JAVASCRIPT && c == '`') {
                int j = i + 1;
                while (j < n && code.charAt(j) != c && (code.charAt(j) != '\n' || c == '`')) {
                    j += code.charAt(j) == '\\' ? 2 : 1;
                }
                j = Math.min(j, n);
                blank(out, i + 1, j, '_');
                i = j + 1;
            } else {
                i++;
            }
        }
        return out.toString();
    }

    private static int indexOr(String s, String find, int from) {
        int at = s.indexOf(find, from);
        return at < 0 ? s.length() : at;
    }

    private static int blank(StringBuilder out, int from, int to, char with) {
        for (int i = from; i < to; i++) if (out.charAt(i) != '\n') out.setCharAt(i, with);
        return Math.max(to, from + 1);
    }
}
