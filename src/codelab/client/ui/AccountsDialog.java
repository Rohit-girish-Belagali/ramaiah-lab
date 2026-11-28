package codelab.client.ui;

import codelab.client.Sheets;
import codelab.common.J;
import codelab.common.Json;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.Timer;

/** New login details, shown once, with the progress of any emails being sent. */
final class AccountsDialog {
    private AccountsDialog() {}

    static void open(Session session, JComponent from, J reply) {
        List<J> accounts = reply.list("created");
        List<String> problems = reply.strings("problems");
        String batch = reply.str("batchId");
        Map<String, J> deliveries = new HashMap<>();

        JDialog dialog = new JDialog(session.window(), "Login details", Dialog.ModalityType.MODELESS);
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(Theme.CANVAS);
        root.setBorder(Ui.pad(18, 18, 16, 18));

        JLabel status = Ui.muted(batch.isEmpty() ? "No emails were sent." : "Sending emails…");
        JPanel top = Ui.panel(new BorderLayout(0, 6));
        top.add(Ui.text(accounts.size() + (accounts.size() == 1 ? " student" : " students") + " ready",
                Theme.bold(18), Theme.TEXT), BorderLayout.NORTH);
        top.add(Ui.paragraph("Temporary passwords are shown only now. Download the list before you close this window.",
                Theme.font(13), Theme.WARN));
        top.add(status, BorderLayout.SOUTH);
        root.add(top, BorderLayout.NORTH);

        DataTable<J> table = new DataTable<>(List.of(
                new DataTable.Column<>("Roll number", 120, a -> DataTable.Cell.of(a.str("username"))),
                new DataTable.Column<>("Name", 150, a -> DataTable.Cell.strong(a.str("name"), a.str("name"))),
                new DataTable.Column<>("Temporary password", 150, a -> a.str("password").isEmpty()
                        ? DataTable.Cell.quiet("Keeps old password", "") : DataTable.Cell.of(a.str("password"))),
                new DataTable.Column<>("Email", 180, a -> a.str("email").isEmpty()
                        ? DataTable.Cell.quiet("—", "") : DataTable.Cell.of(a.str("email"))),
                new DataTable.Column<>("Sent?", 110, a -> a.str("email").isEmpty()
                        ? DataTable.Cell.quiet("No email", "0") : sent(deliveries.get(a.str("username")), batch))));
        table.items(accounts);
        if (!batch.isEmpty()) table.setToolTipText("Hover over a failed row to see why.");
        JPanel middle = Ui.panel(new BorderLayout(0, 10));
        Card card = new Card(new BorderLayout(), 6);
        card.add(table.inScroll());
        middle.add(card);
        if (!problems.isEmpty()) {
            JTextArea notes = Ui.codeBlock(String.join("\n", problems));
            JScrollPane scroll = new JScrollPane(notes);
            scroll.setPreferredSize(new Dimension(100, Math.min(110, 24 + problems.size() * 17)));
            middle.add(scroll, BorderLayout.SOUTH);
        }
        root.add(middle);

        boolean[] downloaded = {false};
        JButton save = Ui.primary("Download login list (Excel)", Glyph.Shape.DOWNLOAD);
        save.setEnabled(!accounts.isEmpty());
        save.addActionListener(e -> {
            File target = Files2.chooseSave(root, "codelab-logins.xlsx");
            if (target == null) return;
            List<List<String>> rows = new ArrayList<>();
            rows.add(List.of("Roll Number", "Name", "Email", "Temporary Password"));
            accounts.forEach(a -> rows.add(List.of(a.str("username"), a.str("name"), a.str("email"),
                    a.str("password").isEmpty() ? "(keeps old password)" : a.str("password"))));
            try {
                Sheets.writeXlsx(target.toPath(), rows);
                Files2.keepPrivate(target.toPath());
                downloaded[0] = true;
                Toast.show(root, "Saved. Keep this file private.", false);
            } catch (IOException problem) {
                Toast.show(root, "Could not save the file.", true);
            }
        });
        JButton close = Ui.secondary("Close", null);
        JPanel foot = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        foot.add(close);
        foot.add(save);
        root.add(foot, BorderLayout.SOUTH);

        Timer poll = new Timer(900, null);
        poll.addActionListener(e -> Session.background(() -> session.api.call("deliveries", "batchId", batch), progress -> {
            progress.list("deliveries").forEach(d -> deliveries.put(d.str("username"), d));
            long ok = deliveries.values().stream().filter(d -> d.str("state").equals("SENT")).count();
            long failed = deliveries.values().stream().filter(d -> d.str("state").equals("FAILED")).count();
            status.setText("Emails: " + ok + " sent, " + failed + " failed, "
                    + (deliveries.size() - ok - failed) + " waiting");
            table.repaint();
            if (progress.bool("done")) {
                poll.stop();
                deliveries.values().stream().filter(d -> d.str("state").equals("FAILED")).findFirst()
                        .ifPresent(d -> status.setText(status.getText() + ".  First problem: " + d.str("problem")));
            }
        }, error -> poll.stop()));
        if (!batch.isEmpty()) poll.start();

        Runnable tryClose = () -> {
            boolean secrets = accounts.stream().anyMatch(a -> !a.str("password").isEmpty());
            if (secrets && !downloaded[0] && JOptionPane.showConfirmDialog(dialog,
                    "Close without downloading? These passwords cannot be shown again\n(you would have to reset them).",
                    "Close", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
            poll.stop();
            dialog.dispose();
        };
        close.addActionListener(e -> tryClose.run());
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { tryClose.run(); }
        });
        dialog.setContentPane(root);
        dialog.setSize(Math.min(940, session.window().getWidth() - 60), Math.min(600, session.window().getHeight() - 40));
        dialog.setLocationRelativeTo(session.window());
        dialog.setVisible(true);
    }

    private static DataTable.Cell sent(J delivery, String batch) {
        if (delivery == null) return DataTable.Cell.quiet(batch.isEmpty() ? "Not emailed" : "…", "0");
        return switch (delivery.str("state")) {
            case "SENT" -> DataTable.Cell.pill("Sent", Pill.Tone.GOOD, "3");
            case "FAILED" -> DataTable.Cell.pill("Failed", Pill.Tone.BAD, "1");
            default -> DataTable.Cell.pill("Waiting", Pill.Tone.PLAIN, "2");
        };
    }
}
