package codelab.client.ui;

import java.awt.*;
import javax.swing.JComponent;

/** A thin rounded progress bar. */
final class Meter extends JComponent {
    private double fraction;
    private Color color;

    Meter(double fraction, Color color) {
        set(fraction, color);
        setPreferredSize(new Dimension(80, 7));
        setMinimumSize(new Dimension(30, 7));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 7));
    }

    void set(double value, Color newColor) {
        fraction = Math.max(0, Math.min(1, value));
        color = newColor;
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        paint(graphics, 0, (getHeight() - 7) / 2, getWidth(), fraction, color);
    }

    static void paint(Graphics graphics, int x, int y, int width, double fraction, Color color) {
        Pill.paintWash(graphics, x, y, width, 7, Theme.NEUTRAL_SOFT);
        if (fraction > 0) Pill.paintWash(graphics, x, y, (int) Math.max(7, width * fraction), 7, color);
    }

    static Color colorFor(double fraction) {
        return fraction >= 0.8 ? Theme.GOOD_FILL : fraction >= 0.5 ? Theme.WARN_FILL : Theme.BAD_FILL;
    }
}
