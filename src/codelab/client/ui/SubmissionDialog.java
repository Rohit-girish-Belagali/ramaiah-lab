package codelab.client.ui;

import codelab.common.J;
import codelab.common.Json;
import codelab.common.Lang;
import java.awt.*;
import javax.swing.*;

/** The teacher reads one submission, sees its results and gives marks. */
final class SubmissionDialog extends JDialog {
    private final Session session;
    private final Runnable onSaved;

    private SubmissionDialog(Session session, J submission, Runnable onSaved) {
        super(session.window(), submission.str("name") + " — submission", ModalityType.MODELESS);
        this.session = session;
        this.onSaved = onSaved;
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(Theme.CANVAS);
        root.setBorder(Ui.pad(18, 18, 18, 18));
        root.add(header(submission), BorderLayout.NORTH);

        CodeEditor code = new CodeEditor(false);
        code.language(Lang.valueOf(submission.str("language")));
        code.load(submission.str("code"));
        Card codeCard = new Card(new BorderLayout(), 6);
        codeCard.colors(Theme.CODE_BG, Theme.CODE_BG);
        codeCard.add(code);

        Ui.Stack report = Ui.stack(10);
        report.setBorder(Ui.pad(14, 14, 14, 14));
        if (submission.bool("judged")) {
            report.put(ResultsView.score(submission));
            Ui.Stack tests = Ui.stack(8);
            ResultsView.tests(tests, submission.obj("result"), Lang.valueOf(submission.str("language")),
                    code::showErrorLine);
            report.put(tests, 14);
            ResultsView.quality(report, submission.obj("quality"));
        } else {
            report.put(Ui.muted("This submission is still being checked."));
        }
        Card reportCard = new Card(new BorderLayout(), 4);
        reportCard.add(Ui.scroll(report));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, codeCard, reportCard);
        split.setBorder(null);
        split.setOpaque(false);
        split.setDividerSize(12);
        split.setDividerLocation(600);
        split.setResizeWeight(0.55);
        root.add(split);
        root.add(gradeBar(submission), BorderLayout.SOUTH);
        setContentPane(root);
        setSize(Math.min(1180, session.window().getWidth() - 40), Math.min(780, session.window().getHeight() - 30));
        setLocationRelativeTo(session.window());
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private JComponent header(J s) {
        JPanel header = Ui.panel(new BorderLayout());
        JPanel words = Ui.panel(new GridLayout(2, 1, 0, 3));
        words.add(Ui.text(s.str("name"), Theme.bold(19), Theme.TEXT));
        words.add(Ui.muted(s.str("username") + "   ·   " + session.label(s.str("language"))
                + "   ·   submitted " + Ui.when(s.num("submittedAt"))));
        header.add(words, BorderLayout.WEST);
        if (s.bool("late")) {
            JPanel right = Ui.panel(new GridBagLayout());
            right.add(new Pill("Late", Pill.Tone.WARN));
            header.add(right, BorderLayout.EAST);
        }
        return header;
    }

    private JComponent gradeBar(J submission) {
        boolean graded = submission.integer("teacherMarks") >= 0;
        int start = graded ? submission.integer("teacherMarks") : Math.max(0, submission.integer("final"));
        JSpinner marks = new JSpinner(new SpinnerNumberModel(start, 0, 100, 1));
        marks.setPreferredSize(new Dimension(80, 34));
        JTextField comment = Ui.hint(new JTextField(submission.str("teacherComment")),
                "Comment for the student (optional)");
        JButton save = Ui.primary("Save marks", Glyph.Shape.CHECK);
        JButton automatic = Ui.secondary("Use auto score", Glyph.Shape.REFRESH);
        automatic.setEnabled(graded && !submission.bool("gui"));
        save.addActionListener(e -> grade(submission, (Integer) marks.getValue(), comment.getText()));
        automatic.addActionListener(e -> grade(submission, -1, comment.getText()));

        Card bar = new Card(new BorderLayout(14, 0), 12);
        bar.add(Ui.row(10, Ui.heading("Marks"), marks, Ui.muted("out of 100")), BorderLayout.WEST);
        bar.add(comment);
        bar.add(Ui.row(8, automatic, save), BorderLayout.EAST);
        return bar;
    }

    private void grade(J submission, int marks, String comment) {
        session.call((JComponent) getContentPane(), "grade", Json.map("submissionId", submission.str("id"),
                "marks", marks, "comment", comment), reply -> {
            onSaved.run();
            dispose();
            Toast.show((JComponent) session.window().getContentPane(), "Marks saved for " + submission.str("name"), false);
        });
    }

    static void open(Session session, JComponent from, String submissionId, Runnable onSaved) {
        session.call(from, "submission", Json.map("id", submissionId),
                submission -> new SubmissionDialog(session, submission, onSaved).setVisible(true));
    }
}
