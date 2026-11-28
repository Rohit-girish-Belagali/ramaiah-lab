package codelab.client.ui;

import codelab.client.ApiClient;
import codelab.common.Brand;
import codelab.common.J;
import codelab.server.DemoData;
import java.awt.*;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** The first screen: the lab, an invitation and the sign-in form. */
final class LoginView extends JPanel implements AutoCloseable {
    private static final int FORM_WIDTH = 384;

    private final MainWindow window;
    private final LabRoom room = new LabRoom();
    private final JTextField username = field(new JTextField(), "For example 25ETIS411000");
    private final JPasswordField password = field(new JPasswordField(), "");
    private final JButton signIn = Ui.primary("Sign in", null);
    private final JTextArea message = Ui.paragraph("", Theme.bold(13), Theme.BAD);
    private final JButton server = Ui.link("", Theme.BOARD_MUTED);
    private final JLabel brand = Ui.text(Brand.MARK, Theme.bold(21), Theme.CHALK);
    private final Headline lineOne = new Headline("lab's open.", 100, Theme.CHALK, false);
    private final Headline lineTwo = new Headline("lock in.", 100, Theme.TEXT, true);
    private final JTextArea invitation = Ui.paragraph("Write your code, run it live and hand it in before the deadline. "
            + "Java, Python, C, C++ and JavaScript.", Theme.font(18), new Color(0xD3E6DD));
    private final JLabel notice = Ui.text("A student project. Not an official university service.", Theme.font(12), Theme.BOARD_MUTED);
    private final Card form = new Card(new BorderLayout(), 28);
    private String address;

    LoginView(MainWindow window, String reason) {
        super(new BorderLayout());
        this.window = window;
        address = window.options.server();
        brand.setIcon(new Logo(34));
        brand.setIconTextGap(12);
        buildForm(reason);
        showServer();
        server.addActionListener(e -> changeServer());
        room.setLayout(new Arrangement());
        for (JComponent c : new JComponent[] {brand, server, form, lineOne, lineTwo, invitation, notice}) room.add(c);
        add(room);
        username.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { room.setRoll(username.getText()); }
            @Override public void removeUpdate(DocumentEvent e) { room.setRoll(username.getText()); }
            @Override public void changedUpdate(DocumentEvent e) {}
        });
    }

    private static <T extends JTextField> T field(T field, String example) {
        field.setFont(Theme.font(15));
        field.putClientProperty("JTextField.placeholderText", example);
        field.putClientProperty("FlatLaf.style", "margin: 10,12,10,12; arc: 12; focusWidth: 2; borderColor: #b9c6be"
                + (field instanceof JPasswordField ? "; showRevealButton: true" : ""));
        return field;
    }

    private void buildForm(String reason) {
        Ui.Stack stack = Ui.stack(6);
        stack.put(new Headline("Sign in", 36, Theme.TEXT, false));
        JLabel name = Ui.heading("Roll number or username");
        name.setLabelFor(username);
        JLabel secret = Ui.heading("Password");
        secret.setLabelFor(password);
        stack.put(name, 14).put(username, 6).put(secret, 14).put(password, 6);
        message.setText(reason);
        message.setVisible(!reason.isEmpty());
        stack.put(message, 10);
        signIn.setFont(Theme.bold(15));
        signIn.setMargin(new Insets(11, 14, 11, 14));
        stack.put(signIn, 16);
        stack.put(Ui.paragraph("Forgot your password? Your teacher can reset it.", Theme.font(13), Theme.MUTED), 12);
        if (window.options.demo()) {
            JSeparator line = new JSeparator();
            line.setForeground(Theme.BORDER);
            stack.put(line, 16);
            stack.put(Ui.heading("Look around the demo class"), 14);
            JPanel buttons = Ui.panel(new GridLayout(1, 2, 10, 0));
            JButton student = Ui.secondary("As a student", null);
            JButton teacher = Ui.secondary("As the teacher", null);
            student.addActionListener(e -> signIn("DEMO001", DemoData.STUDENT_PASSWORD));
            teacher.addActionListener(e -> signIn("teacher", DemoData.TEACHER_PASSWORD));
            buttons.add(student);
            buttons.add(teacher);
            stack.put(buttons, 8);
        }
        form.add(stack);
        form.colors(Color.WHITE, Color.WHITE);
        signIn.addActionListener(e -> signIn(username.getText().strip(), new String(password.getPassword())));
        username.addActionListener(e -> password.requestFocusInWindow());
        password.addActionListener(e -> signIn.doClick());
    }

    private void showServer() {
        server.setText("Server: " + address.replaceFirst("^https?://", "") + "   Change");
        server.setToolTipText("Change the server address your teacher gave you");
    }

    private void changeServer() {
        Object next = JOptionPane.showInputDialog(this, "Server address from your teacher", "Change server",
                JOptionPane.PLAIN_MESSAGE, null, null, address);
        if (next == null || next.toString().isBlank()) return;
        address = next.toString().strip();
        showServer();
    }

    private void showMessage(String text) {
        message.setText(text);
        message.setVisible(!text.isBlank());
        room.revalidate();
    }

    void typeForTest(String text) { username.setText(text); }

    @Override public void close() { room.stop(); }

    /** Headline on the left, form on the right, screens across the whole width below. */
    private final class Arrangement implements LayoutManager {
        @Override public void layoutContainer(Container parent) {
            int width = parent.getWidth(), height = parent.getHeight();
            int margin = Math.max(36, width / 22);
            boolean compact = height < 720;
            int top = compact ? 22 : 34;
            Dimension logo = brand.getPreferredSize();
            brand.setBounds(margin, top, logo.width + 8, 40);

            int formWidth = Math.min(FORM_WIDTH, width / 2 - margin);
            form.setBorder(Ui.pad(compact ? 18 : 26, 28, compact ? 18 : 26, 28));
            form.setSize(formWidth, 10_000);
            form.validate();
            int formHeight = form.getPreferredSize().height;
            Dimension link = server.getPreferredSize();
            int formTop = top + (compact ? 34 : 48);
            form.setBounds(width - margin - formWidth, formTop, formWidth, formHeight);
            server.setBounds(width - margin - link.width, top, link.width, 28);

            int textWidth = width - 2 * margin - formWidth - 48;
            float size = Math.max(64, Math.min(156, Math.min(textWidth / 4.5f, formHeight / 3.45f)));
            lineOne.size(size);
            lineTwo.size(size);
            int line = (int) (size * 1.12f);
            int labelHeight = lineOne.getPreferredSize().height;
            int gap = (int) (size * 0.16f) + (compact ? 14 : 22);
            invitation.setFont(Theme.font(compact ? 16 : 19));
            invitation.setSize(Math.min(textWidth, 470), 10_000);
            int words = invitation.getPreferredSize().height;
            int blockHeight = 2 * line + gap + words;
            int y = formTop + Math.max(compact ? 24 : 0, (formHeight - blockHeight) / 2);
            int lift = (labelHeight - line) / 2;
            lineOne.setBounds(margin - 3, y - lift, textWidth, labelHeight);
            lineTwo.setBounds(margin - Math.round(size * 0.03f), y - lift + line, textWidth, labelHeight);
            invitation.setBounds(margin, y + 2 * line + gap, Math.min(textWidth, 470), words);
            notice.setBounds(margin, height - (compact ? 22 : 30), width - 2 * margin, 18);
            room.setFloorTop(formTop + formHeight + (compact ? 14 : 26));
        }

        @Override public Dimension preferredLayoutSize(Container parent) { return new Dimension(1040, 640); }
        @Override public Dimension minimumLayoutSize(Container parent) { return new Dimension(800, 560); }
        @Override public void addLayoutComponent(String name, Component c) {}
        @Override public void removeLayoutComponent(Component c) {}
    }

    void signIn(String name, String secret) {
        if (name.isEmpty() || secret.isEmpty()) {
            showMessage("Enter your roll number and password.");
            return;
        }
        signIn.setEnabled(false);
        signIn.setText("Signing in…");
        showMessage("");
        String address = this.address;
        record SignedIn(ApiClient api, J user, J languages) {}
        Session.background(() -> {
            ApiClient api = new ApiClient(address, window.options.certificate());
            J reply = api.call("login", "username", name, "password", secret);
            api.setToken(reply.str("token"));
            J user = reply.obj("user");
            J languages = user.bool("mustChangePassword") ? J.of(null) : api.call("languages");
            return new SignedIn(api, user, languages);
        }, done -> {
            reset();
            if (done.user().bool("mustChangePassword")) {
                new PasswordDialog(window, done.api(), true, user -> finish(done.api(), user)).setVisible(true);
            } else {
                open(done.api(), done.user(), done.languages());
            }
        }, error -> {
            reset();
            showMessage(error.getMessage());
        });
    }

    private void finish(ApiClient api, J user) {
        Session.background(() -> api.call("languages"), languages -> open(api, user, languages),
                error -> showMessage(error.getMessage()));
    }

    private void open(ApiClient api, J user, J languages) {
        Session session = new Session(api, user, window);
        languages.list("languages").forEach(l -> session.languages.put(l.str("id"), l));
        window.signedIn(session);
    }

    private void reset() {
        signIn.setEnabled(true);
        signIn.setText("Sign in");
        password.setText("");
    }
}
