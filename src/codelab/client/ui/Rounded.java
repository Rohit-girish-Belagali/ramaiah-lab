package codelab.client.ui;

import java.awt.*;
import javax.swing.border.AbstractBorder;

/** A one-pixel rounded outline. */
final class Rounded extends AbstractBorder {
    private final Color color;
    private final int radius;

    Rounded(Color color, int radius) {
        this.color = color;
        this.radius = radius;
    }

    @Override public void paintBorder(Component c, Graphics graphics, int x, int y, int w, int h) {
        Graphics2D g = Ui.smooth(graphics);
        g.setColor(color);
        g.drawRoundRect(x, y, w - 1, h - 1, radius, radius);
        g.dispose();
    }

    @Override public Insets getBorderInsets(Component c) { return new Insets(1, 1, 1, 1); }
}
