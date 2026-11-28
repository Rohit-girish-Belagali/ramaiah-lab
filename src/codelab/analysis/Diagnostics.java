package codelab.analysis;

import codelab.common.Lang;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds line numbers in compiler and runtime errors, and explains common ones in plain English. */
public final class Diagnostics {
    private static final int MOST = 5;

    /** @param line 1-based line in the student's file, or 0 if unknown */
    public record Problem(int line, String message, String hint) {}

    private record Hint(Pattern when, String advice) {}

    private static Hint hint(String when, String advice) {
        return new Hint(Pattern.compile(when, Pattern.CASE_INSENSITIVE), advice);
    }

    private static final List<Hint> HINTS = List.of(
            hint("';' expected|expected ';'", "A semicolon is probably missing at the end of this line or the line above."),
            hint("cannot find symbol|undeclared identifier|was not declared|use of undeclared",
                    "A name is not known here. Check the spelling and capital letters, and that you declared or imported it first."),
            hint("reached end of file|expected '\\}'|unexpected end of input|expected '\\)'|'\\)' expected",
                    "A bracket is not closed. Check that every { ( [ has a matching } ) ]."),
            hint("incompatible types|cannot convert|incompatible type",
                    "The value's type does not match the variable. For example, text cannot go into an int."),
            hint("might not have been initialized|uninitialized", "Give the variable a starting value before using it."),
            hint("missing return|should return a value", "Every path through this function must return a value."),
            hint("non-static .* cannot be referenced", "A static method cannot use this directly. Create an object first, or make it static."),
            hint("IndentationError|TabError|unexpected indent|expected an indented block",
                    "Python uses spaces to group lines. Indent this block evenly, using spaces only."),
            hint("SyntaxError", "Python could not read this line. Check for a missing colon, quote or bracket."),
            hint("NameError", "This name has no value yet. Check the spelling, or define it before this line."),
            hint("TypeError.*(str|int)", "Text and numbers are being mixed. Convert with int(...) or str(...)."),
            hint("ValueError.*invalid literal", "int() received text that is not a whole number. For several numbers on one line, use input().split()."),
            hint("EOFError|NoSuchElementException", "The program asked for more input than it was given."),
            hint("InputMismatchException|NumberFormatException", "The input was not the kind of value the program tried to read."),
            hint("ZeroDivisionError|ArithmeticException.*zero", "Something is divided by zero. Check the divisor first."),
            hint("ArrayIndexOutOfBounds|StringIndexOutOfBounds|IndexOutOfBounds|IndexError",
                    "The program used a position outside the list. Positions run from 0 to length − 1."),
            hint("NullPointerException", "A variable that is null was used. Create the object before using it."),
            hint("StackOverflowError|RecursionError|Maximum call stack", "A function keeps calling itself. Check the stopping condition."),
            hint("Segmentation fault", "The program used memory it does not own. Check array positions and pointers."),
            hint("KeyError", "That key is not in the dictionary. Check with 'in' before reading it."),
            hint("ReferenceError", "This name is not defined. Check the spelling, or declare it first."));

    private static Pattern location(Lang lang) {
        return switch (lang) {
            case JAVA -> Pattern.compile("(?m)^(?:[\\w$]+)\\.java:(\\d+):\\s*(?:error:)?\\s*(.*)$");
            case C, CPP -> Pattern.compile("(?m)^main\\.(?:c|cpp):(\\d+):\\d+:\\s*(?:fatal )?error:\\s*(.*)$");
            case PYTHON -> Pattern.compile("File \"[^\"]*main\\.py\", line (\\d+)");
            case JAVASCRIPT -> Pattern.compile("main\\.js:(\\d+)");
        };
    }

    private static final Pattern JAVA_TRACE = Pattern.compile("\\bat (?!java\\.|jdk\\.|CodeLabLive)[\\w.$<>]+\\(([\\w$]+)\\.java:(\\d+)\\)");
    private static final Pattern LAST_ERROR = Pattern.compile("(?m)^((?:[\\w.]+(?:Error|Exception|Interrupt))\\b.*|Exception in thread .*|Segmentation fault.*)$");

    private Diagnostics() {}

    public static List<Problem> find(Lang lang, String text) {
        List<Problem> found = new ArrayList<>();
        String headline = "";
        Matcher last = LAST_ERROR.matcher(text);
        while (last.find()) headline = last.group(1).replaceFirst("^Exception in thread \"[^\"]*\" ", "");

        Matcher at = location(lang).matcher(text);
        Set<Integer> lines = new LinkedHashSet<>();
        while (at.find() && found.size() < MOST) {
            int line = Integer.parseInt(at.group(1));
            // Python and JavaScript put the explanation on a later line.
            String message = at.groupCount() >= 2 ? at.group(2).strip() : headline;
            if (lines.add(line)) found.add(new Problem(line, message, advice(message + "\n" + (at.groupCount() >= 2 ? "" : text))));
        }
        // For a Python traceback the last location is where the error happened.
        if (lang == Lang.PYTHON && found.size() > 1) found = new ArrayList<>(List.of(found.get(found.size() - 1)));
        if (lang == Lang.JAVASCRIPT && found.size() > 1) found = new ArrayList<>(List.of(found.get(0)));
        if (found.isEmpty()) {
            Matcher trace = lang == Lang.JAVA ? JAVA_TRACE.matcher(text) : null;
            if (trace != null && trace.find() && !headline.isEmpty())
                found.add(new Problem(Integer.parseInt(trace.group(2)), headline, advice(headline)));
            else if (!headline.isEmpty() && !advice(headline).isEmpty())
                found.add(new Problem(0, headline, advice(headline)));
        }
        return found;
    }

    private static String advice(String text) {
        return HINTS.stream().filter(h -> h.when().matcher(text).find()).map(Hint::advice).findFirst().orElse("");
    }
}
