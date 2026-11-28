package codelab.client.ui;

import java.awt.*;
import javax.swing.*;

/** A short message that appears at the bottom of the window and goes away by itself. */
final class Toast extends JPanel {
    private static final String KEY = "codelab.toast";

    private final Color accent;

    private Toast(String message, Color accent) {
        super(new BorderLayout());
        this.accent = accent;
        setOpaque(false);
        setBorder(Ui.pad(12, 22, 12, 18));
        add(Ui.text(message, Theme.bold(13), Color.WHITE));
    }

    static void show(JComponent anywhere, String message, boolean problem) {
        JRootPane root = SwingUtilities.getRootPane(anywhere);
        if (root == null) return;
        JLayeredPane layers = root.getLayeredPane();
        if (layers.getClientProperty(KEY) instanceof Toast old) layers.remove(old);
        Toast toast = new Toast(message, problem ? new Color(0xFF8A7E) : Theme.HIGHLIGHT);
        Dimension size = toast.getPreferredSize();
        int width = Math.min(size.width, layers.getWidth() - 40);
        toast.setBounds((layers.getWidth() - width) / 2, layers.getHeight() - size.height - 28, width, size.height);
        layers.add(toast, JLayeredPane.POPUP_LAYER);
        layers.putClientProperty(KEY, toast);
        layers.repaint();
        Timer timer = new Timer(problem ? 5000 : 3000, e -> {
            layers.remove(toast);
            layers.repaint();
        });
        timer.setRepeats(false);
        timer.start();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        g.setColor(Theme.NAV);
        g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
        g.setColor(accent);
        g.fillRoundRect(9, 12, 4, getHeight() - 24, 4, 4);
        g.dispose();
    }
}
