package codelab.client.ui;

import codelab.client.ClientOptions;
import codelab.common.Brand;
import java.awt.*;
import javax.swing.*;

final class MainWindow extends JFrame {
    final ClientOptions options;
    private Session session;
    private JComponent view;

    MainWindow(ClientOptions options) {
        super(Brand.NAME);
        this.options = options;
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        Rectangle screen = GraphicsEnvironment.isHeadless() ? new Rectangle(1440, 900)
                : GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1380, screen.width), Math.min(860, screen.height));
        setMinimumSize(new Dimension(1040, 660));
        setLocationRelativeTo(null);
        showView(new LoginView(this, ""));
    }

    private void showView(JComponent next) {
        if (view instanceof AutoCloseable closing) {
            try {
                closing.close();
            } catch (Exception ignored) {
                // Closing only stops timers.
            }
        }
        view = next;
        setContentPane(next);
        revalidate();
        repaint();
    }

    JComponent view() { return view; }

    void signedIn(Session next) {
        session = next;
        boolean teacher = next.user.bool("teacher");
        showView(teacher ? new TeacherView(next) : new StudentView(next));
        setTitle(Brand.NAME + " — " + next.user.str("name"));
    }

    void signedOut(String reason) {
        if (session == null) return;
        session = null;
        for (Window owned : getOwnedWindows()) owned.dispose();
        setTitle(Brand.NAME);
        showView(new LoginView(this, reason));
    }

    void signOut() {
        Session current = session;
        if (current == null) return;
        if (view instanceof StudentView student) student.saveNow();
        Session.task(() -> {
            try {
                current.api.call("logout");
            } catch (Exception ignored) {
                // The token expires by itself if the server cannot be reached.
            }
        });
        signedOut("");
    }
}
