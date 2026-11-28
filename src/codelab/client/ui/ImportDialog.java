package codelab.client.ui;

import codelab.client.StudentSheet;
import codelab.common.J;
import codelab.common.Json;
import java.awt.*;
import java.util.List;
import javax.swing.*;

/** Shows what will be imported before any account is created. */
final class ImportDialog {
    private ImportDialog() {}

    static void open(Session session, JComponent from, String source, String classroom, String classroomId,
                     List<StudentSheet.Row> rows, boolean mailReady, Runnable onDone) {
        List<StudentSheet.Row> good = rows.stream().filter(r -> r.problem().isEmpty()).toList();
        long withEmail = good.stream().filter(r -> !r.email().isEmpty()).count();
        JDialog dialog = new JDialog(session.window(), "Import students", Dialog.ModalityType.MODELESS);
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Theme.CANVAS);
        root.setBorder(Ui.pad(18, 18, 16, 18));

        JPanel top = Ui.panel(new GridLayout(2, 1, 0, 4));
        top.add(Ui.text("Import into " + classroom, Theme.bold(18), Theme.TEXT));
        top.add(Ui.muted(source + ":  " + good.size() + " ready"
                + (good.size() == rows.size() ? "" : ",  " + (rows.size() - good.size()) + " will be skipped")
                + ",  " + withEmail + " with an email address."));
        root.add(top, BorderLayout.NORTH);

        DataTable<StudentSheet.Row> table = new DataTable<>(List.of(
                new DataTable.Column<>("Check", 220, r -> r.problem().isEmpty()
                        ? DataTable.Cell.pill("Ready", Pill.Tone.GOOD, "1") : DataTable.Cell.pill(r.problem(), Pill.Tone.BAD, "0")),
                new DataTable.Column<>("Roll number", 130, r -> DataTable.Cell.of(r.username())),
                new DataTable.Column<>("Name", 170, r -> DataTable.Cell.strong(r.name(), r.name())),
                new DataTable.Column<>("Email", 220, r -> r.email().isEmpty()
                        ? DataTable.Cell.quiet("—", "") : DataTable.Cell.of(r.email()))));
        table.items(rows);
        Card card = new Card(new BorderLayout(), 6);
        card.add(table.inScroll());
        root.add(card);

        JCheckBox email = new JCheckBox("Email each student their login details", mailReady && withEmail > 0);
        email.setOpaque(false);
        email.setEnabled(mailReady && withEmail > 0);
        if (!mailReady) email.setText("Email is not set up on the server. You can download the login list instead.");
        JButton cancel = Ui.secondary("Cancel", null);
        cancel.addActionListener(e -> dialog.dispose());
        JButton create = Ui.primary("Create " + good.size() + (good.size() == 1 ? " login" : " logins"), Glyph.Shape.CHECK);
        create.setEnabled(!good.isEmpty());
        create.addActionListener(e -> {
            create.setEnabled(false);
            create.setText("Creating…");
            Session.background(() -> session.api.call("addStudents", "classroomId", classroomId,
                    "sendEmail", email.isSelected(), "students", good.stream().map(r -> Json.map("username",
                            r.username(), "name", r.name(), "email", r.email())).toList()), reply -> {
                dialog.dispose();
                onDone.run();
                AccountsDialog.open(session, from, reply);
            }, error -> {
                create.setEnabled(true);
                create.setText("Try again");
                session.report(from, error);
                Toast.show(root, error.getMessage(), true);
            });
        });
        JPanel foot = Ui.panel(new BorderLayout(12, 0));
        foot.add(email);
        foot.add(Ui.row(8, cancel, create), BorderLayout.EAST);
        root.add(foot, BorderLayout.SOUTH);
        dialog.setContentPane(root);
        dialog.setSize(Math.min(900, session.window().getWidth() - 60), Math.min(620, session.window().getHeight() - 40));
        dialog.setLocationRelativeTo(session.window());
        dialog.setVisible(true);
    }
}
