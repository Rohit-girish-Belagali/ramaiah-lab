package codelab.client.ui;

import codelab.client.ApiClient;
import java.awt.*;
import java.util.function.Consumer;
import javax.swing.*;

final class PasswordDialog extends JDialog {
    private final JPasswordField current = Ui.hint(new JPasswordField(22), "Current password");
    private final JPasswordField fresh = Ui.hint(new JPasswordField(22), "New password (8 or more characters)");
    private final JPasswordField again = Ui.hint(new JPasswordField(22), "Repeat the new password");
    private final JLabel problem = Ui.text(" ", Theme.font(12.5f), Theme.BAD);

    PasswordDialog(Window owner, ApiClient api, boolean required, Consumer<codelab.common.J> onChanged) {
        super(owner, "Change password", ModalityType.APPLICATION_MODAL);
        Ui.Stack form = Ui.stack(10);
        form.put(Ui.text("Change your password", Theme.bold(18), Theme.TEXT));
        if (required) form.put(Ui.muted("Choose your own password before you continue."), 4);
        form.put(current, 16).put(fresh).put(again).put(problem, 6);
        JButton save = Ui.primary("Save password", null);
        JButton cancel = Ui.secondary("Cancel", null);
        cancel.addActionListener(e -> dispose());
        JPanel buttons = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(cancel);
        buttons.add(save);
        form.put(buttons, 8);
        form.setBorder(Ui.pad(22, 26, 20, 26));
        getContentPane().setBackground(Theme.SURFACE);
        add(form);
        getRootPane().setDefaultButton(save);
        save.addActionListener(e -> {
            String next = new String(fresh.getPassword());
            if (!next.equals(new String(again.getPassword()))) {
                problem.setText("The two new passwords are different.");
                return;
            }
            String old = new String(current.getPassword());
            save.setEnabled(false);
            Session.background(() -> api.call("changePassword", "old", old, "new", next), user -> {
                dispose();
                onChanged.accept(user);
            }, error -> {
                save.setEnabled(true);
                problem.setText(error.getMessage());
            });
        });
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }
}
