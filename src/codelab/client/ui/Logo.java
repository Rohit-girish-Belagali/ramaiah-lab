package codelab.client.ui;

import java.awt.*;
import javax.swing.Icon;

/** The mark: one lab screen with a prompt on it. */
final class Logo implements Icon {
    private final int size;

    Logo(int size) { this.size = size; }

    static void paint(Graphics2D g, int x, int y, int size) {
        Screen.paintLogo(g, x, y, size);
    }

    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = Ui.smooth(graphics);
        paint(g, x, y, size);
        g.dispose();
    }

    @Override public int getIconWidth() { return size; }

    @Override public int getIconHeight() { return size; }
}
