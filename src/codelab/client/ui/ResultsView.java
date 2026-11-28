package codelab.client.ui;

import codelab.analysis.Diagnostics;
import codelab.analysis.OutputDiff;
import codelab.common.J;
import codelab.common.Lang;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.IntConsumer;
import javax.swing.*;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;

/** Shows what the judge found: compiler messages, test results, the score and quality advice. */
final class ResultsView {
    private ResultsView() {}

    /** A found error: where it is, what the computer said, and what it usually means. */
    static JComponent problemCard(Diagnostics.Problem problem, IntConsumer jump) {
        Card card = new Card(new BorderLayout(0, 3), 10);
        card.colors(new Color(0xFEF4F2), Theme.BAD_LINE);
        String where = problem.line() > 0 ? "Line " + problem.line() + ":  " : "";
        card.add(Ui.paragraph(where + problem.message(), Theme.bold(12.5f), Theme.BAD), BorderLayout.NORTH);
        if (!problem.hint().isEmpty())
            card.add(Ui.paragraph(problem.hint(), Theme.font(12.5f), Theme.TEXT));
        if (problem.line() > 0) {
            JButton go = Ui.link("Go to line", Theme.ACCENT);
            go.addActionListener(e -> jump.accept(problem.line()));
            JPanel side = Ui.panel(new BorderLayout());
            side.setBorder(Ui.pad(0, 10, 0, 0));
            side.add(go, BorderLayout.NORTH);
            card.add(side, BorderLayout.EAST);
        }
        return card;
    }

    /** Expected and actual output side by side, with the lines that differ shaded. */
    private static JComponent comparison(String expected, String actual) {
        String[] want = expected.stripTrailing().split("\n", -1);
        String[] got = actual.stripTrailing().split("\n", -1);
        JPanel columns = Ui.panel(new GridLayout(1, 2, 10, 0));
        columns.add(shaded("Expected output", expected, want, got, Theme.GOOD_SOFT));
        columns.add(shaded("Your output", actual, got, want, Theme.BAD_SOFT));
        return columns;
    }

    private static JComponent shaded(String label, String text, String[] mine, String[] other, Color wash) {
        JTextArea area = Ui.codeBlock(text);
        for (int i = 0; i < mine.length && !text.isEmpty() && i < area.getLineCount(); i++) {
            if (i < other.length && mine[i].stripTrailing().equals(other[i].stripTrailing())) continue;
            try {
                area.getHighlighter().addHighlight(area.getLineStartOffset(i), area.getLineEndOffset(i),
                        new DefaultHighlighter.DefaultHighlightPainter(wash));
            } catch (BadLocationException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        JPanel column = Ui.panel(new BorderLayout(0, 4));
        column.add(Ui.caps(label, Theme.MUTED), BorderLayout.NORTH);
        column.add(area);
        return column;
    }

    /** The outcome of a judge result: a summary line, any errors and one row per test. */
    static void tests(Ui.Stack into, J result, Lang lang, IntConsumer jump) {
        String verdict = result.str("verdict");
        int total = result.integer("total");
        int passed = result.integer("passed");
        String summary;
        if (verdict.equals("COMPILE_ERROR")) summary = "Fix the errors below, then try again.";
        else if (verdict.equals("COMPILED")) summary = "The program compiles. Your teacher will run and review the window.";
        else if (verdict.equals("SYSTEM_ERROR")) summary = result.str("compileOutput");
        else summary = passed + " of " + total + " tests passed  ·  " + result.num("millis") + " ms";
        Pill pill = verdict.equals("ACCEPTED") ? new Pill("All passed", Pill.Tone.GOOD) : Pill.verdict(verdict);
        JPanel head = Ui.panel(new BorderLayout(10, 0));
        head.add(Ui.row(0, pill), BorderLayout.WEST);
        head.add(Ui.muted(summary));
        into.put(head);

        String compiler = result.str("compileOutput");
        if (verdict.equals("COMPILE_ERROR"))
            Diagnostics.find(lang, compiler).forEach(p -> into.put(problemCard(p, jump), 10));
        if (!compiler.isBlank() && !verdict.equals("SYSTEM_ERROR")) {
            into.put(Ui.heading(verdict.equals("COMPILE_ERROR") ? "Full compiler message" : "Compiler notes"), 12);
            into.put(Ui.codeBlock(compiler), 6);
        }
        boolean opened = false;
        for (J t : result.list("tests")) {
            boolean open = !opened && !t.str("verdict").equals("ACCEPTED") && !t.str("expected").isEmpty();
            opened |= open;
            into.put(testRow(t, open, lang, jump), 8);
        }
    }

    private static JComponent testRow(J test, boolean open, Lang lang, IntConsumer jump) {
        boolean hidden = test.bool("hidden");
        boolean secret = hidden && test.str("input").isEmpty() && test.str("expected").isEmpty();
        Card card = new Card(new BorderLayout(), 10);
        JPanel line = Ui.panel(new BorderLayout(10, 0));
        line.add(Ui.row(10, Ui.heading("Test " + test.integer("number")),
                new Pill(hidden ? "Hidden" : "Sample", Pill.Tone.PLAIN)), BorderLayout.WEST);
        JLabel time = Ui.muted(test.num("millis") + " ms");
        line.add(Ui.row(10, time, Pill.verdict(test.str("verdict"))), BorderLayout.EAST);
        card.add(line, BorderLayout.NORTH);

        Ui.Stack detail = Ui.stack(4);
        detail.setBorder(Ui.pad(8, 0, 0, 0));
        if (secret) {
            detail.put(Ui.muted("Hidden test: its input and expected output stay private."));
        } else {
            String outcome = test.str("verdict");
            if (outcome.equals("WRONG_ANSWER")) {
                Card why = new Card(new BorderLayout(), 9);
                why.colors(Theme.WARN_SOFT, Theme.WARN_LINE);
                why.add(Ui.paragraph(OutputDiff.compare(test.str("expected"), test.str("actual")).summary(),
                        Theme.bold(12.5f), Theme.WARN));
                detail.put(why);
            }
            if (outcome.equals("RUNTIME_ERROR"))
                Diagnostics.find(lang, test.str("error")).stream().limit(1)
                        .forEach(p -> detail.put(problemCard(p, jump)));
            detail.put(Ui.caps("Input", Theme.MUTED), 8).put(Ui.codeBlock(test.str("input")), 4);
            detail.put(comparison(test.str("expected"), test.str("actual")), 8);
            if (!test.str("error").isBlank())
                detail.put(Ui.caps("Error messages", Theme.MUTED), 8).put(Ui.codeBlock(test.str("error")), 4);
        }
        detail.setVisible(open);
        card.add(detail);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.setToolTipText("Click to show or hide details");
        card.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                detail.setVisible(!detail.isVisible());
                card.revalidate();
            }
        });
        return card;
    }

    /** The score ring, the three parts of the score, and how each was worked out. */
    static JComponent score(J submission) {
        J score = submission.obj("score");
        int marks = submission.integer("final");
        boolean graded = submission.integer("teacherMarks") >= 0;
        Card card = new Card(new BorderLayout(18, 10), 16);
        card.colors(Theme.SUBTLE, Theme.BORDER);

        JPanel ring = Ui.panel(new BorderLayout(0, 6));
        ring.add(new ScoreRing(marks, 84), BorderLayout.NORTH);
        JLabel under = Ui.muted(graded ? "Teacher's marks" : marks < 0 ? "Awaiting review" : "Auto score");
        under.setHorizontalAlignment(SwingConstants.CENTER);
        ring.add(under);
        card.add(ring, BorderLayout.WEST);

        Ui.Stack parts = Ui.stack(7);
        if (submission.has("score")) {
            parts.put(part("Correctness", score.integer("correctness"), 70));
            parts.put(part("Code quality", score.integer("quality"), 20));
            parts.put(part("Speed", score.integer("speed"), 10));
        } else {
            parts.put(Ui.paragraph("This is a GUI assignment, so your teacher gives the marks after trying the window.",
                    Theme.font(13), Theme.MUTED));
        }
        card.add(parts);

        Ui.Stack notes = Ui.stack(3);
        for (String note : score.strings("notes")) notes.put(Ui.paragraph("• " + note, Theme.font(12), Theme.MUTED));
        if (graded && submission.has("score"))
            notes.put(Ui.paragraph("• The teacher set the final marks. The automatic score was "
                    + score.integer("total") + ".", Theme.font(12), Theme.MUTED));
        card.add(notes, BorderLayout.SOUTH);
        return card;
    }

    private static JComponent part(String label, int value, int outOf) {
        JPanel row = Ui.panel(new BorderLayout(10, 0));
        JLabel name = Ui.body(label);
        name.setPreferredSize(new Dimension(92, 18));
        row.add(name, BorderLayout.WEST);
        row.add(new Meter((double) value / outOf, Meter.colorFor((double) value / outOf)));
        JLabel number = Ui.text(value + " / " + outOf, Theme.bold(12), Theme.TEXT);
        number.setPreferredSize(new Dimension(54, 18));
        number.setHorizontalAlignment(SwingConstants.RIGHT);
        row.add(number, BorderLayout.EAST);
        return row;
    }

    static void quality(Ui.Stack into, J quality) {
        if (quality.raw().isEmpty()) return;
        into.put(Ui.heading("Code quality advice"), 14);
        if (quality.list("findings").isEmpty()) {
            into.put(Ui.muted("No readability problems found by the checks."), 6);
            return;
        }
        for (J f : quality.list("findings")) {
            Card card = new Card(new BorderLayout(10, 3), 10);
            card.add(Ui.paragraph(f.str("title"), Theme.bold(12.5f), Theme.TEXT));
            card.add(Ui.row(0, new Pill("−" + f.integer("penalty"), Pill.Tone.WARN)), BorderLayout.EAST);
            card.add(Ui.paragraph(f.str("advice"), Theme.font(12.5f), Theme.MUTED), BorderLayout.SOUTH);
            into.put(card, 6);
        }
    }

    static void teacherComment(Ui.Stack into, J submission) {
        if (submission.str("teacherComment").isEmpty()) return;
        Card card = new Card(new BorderLayout(0, 4), 12);
        card.colors(Theme.ACCENT_SOFT, Theme.ACCENT_LINE);
        card.add(Ui.text("Comment from your teacher", Theme.bold(12), Theme.ACCENT), BorderLayout.NORTH);
        card.add(Ui.paragraph(submission.str("teacherComment"), Theme.font(13), Theme.TEXT));
        into.put(card, 10);
    }
}
