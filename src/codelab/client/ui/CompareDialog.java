package codelab.client.ui;

import codelab.common.J;
import codelab.common.Lang;
import java.awt.*;
import javax.swing.*;

/** Two similar submissions side by side. */
final class CompareDialog {
    private CompareDialog() {}

    static void open(Session session, JComponent from, J pair) {
        record Both(J first, J second) {}
        Session.background(() -> new Both(session.api.call("submission", "id", pair.str("firstId")),
                session.api.call("submission", "id", pair.str("secondId"))), both -> {
            JDialog dialog = new JDialog(session.window(), "Compare similar code", Dialog.ModalityType.MODELESS);
            JPanel root = new JPanel(new BorderLayout(0, 14));
            root.setBackground(Theme.CANVAS);
            root.setBorder(Ui.pad(18, 18, 18, 18));
            JPanel top = Ui.panel(new GridLayout(2, 1, 0, 4));
            top.add(Ui.text(pair.integer("percent") + "% match in structure", Theme.bold(19), Theme.TEXT));
            top.add(Ui.muted("Names, numbers, text and comments are ignored. Read both and talk to the students before deciding anything."));
            root.add(top, BorderLayout.NORTH);
            JPanel columns = Ui.panel(new GridLayout(1, 2, 14, 0));
            columns.add(column(pair.str("firstName"), both.first()));
            columns.add(column(pair.str("secondName"), both.second()));
            root.add(columns);
            dialog.setContentPane(root);
            dialog.setSize(Math.min(1200, session.window().getWidth() - 40), Math.min(760, session.window().getHeight() - 30));
            dialog.setLocationRelativeTo(session.window());
            root.registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                    JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.setVisible(true);
        }, error -> session.report(from, error));
    }

    private static JComponent column(String name, J submission) {
        CodeEditor code = new CodeEditor(false);
        code.language(Lang.valueOf(submission.str("language")));
        code.load(submission.str("code"));
        Card card = new Card(new BorderLayout(), 6);
        card.colors(Theme.CODE_BG, Theme.CODE_BG);
        card.add(code);
        JPanel column = Ui.panel(new BorderLayout(0, 8));
        column.add(Ui.heading(name + "  ·  " + Ui.when(submission.num("submittedAt"))), BorderLayout.NORTH);
        column.add(card);
        return column;
    }
}
