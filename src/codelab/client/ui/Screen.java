package codelab.client.ui;

import java.awt.*;
import java.awt.geom.*;

/** Draws one lab computer. The same drawing is used on the sign-in scene, the dashboard and the home page. */
final class Screen {
    enum Mark { NONE, TICK, CROSS, DOTS }

    private Screen() {}

    /** The screen without its stand takes this share of the height. */
    private static final double BODY = 0.78;

    /**
     * @param typed how much of its code is visible, from 0 to 1
     * @param seed  picks the shape of the code, so every screen looks different
     */
    static void paint(Graphics2D g, double x, double y, double w, double h, Color fill, Color edge,
                      Color ink, double typed, int seed, Mark mark, Color markInk) {
        double bodyHeight = h * BODY;
        double arc = Math.max(3, w * 0.13);
        // stand
        g.setColor(edge);
        g.fill(new Rectangle2D.Double(x + w * 0.44, y + bodyHeight, w * 0.12, h * 0.15));
        g.fill(new RoundRectangle2D.Double(x + w * 0.28, y + h * 0.91, w * 0.44, h * 0.07, h * 0.05, h * 0.05));
        // body
        double line = Math.max(1, w * 0.035);
        g.fill(new RoundRectangle2D.Double(x, y, w, bodyHeight, arc, arc));
        g.setColor(fill);
        double inner = Math.max(2, arc - line);
        g.fill(new RoundRectangle2D.Double(x + line, y + line, w - 2 * line, bodyHeight - 2 * line, inner, inner));

        if (typed > 0) code(g, x + w * 0.14, y + bodyHeight * 0.18, w * 0.72, bodyHeight * 0.64, ink, typed, seed);
        if (mark != Mark.NONE) mark(g, x + w / 2, y + bodyHeight / 2, Math.min(w, bodyHeight) * 0.26, mark, markInk);
    }

    private static void code(Graphics2D g, double x, double y, double w, double h, Color ink, double typed, int seed) {
        int lines = 5;
        double step = h / lines;
        double bar = Math.max(1, step * 0.42);
        double[] lengths = new double[lines];
        double[] indents = new double[lines];
        double total = 0;
        int state = seed * 7919 + 13;
        for (int i = 0; i < lines; i++) {
            state = state * 1103515245 + 12345;
            indents[i] = i == 0 || i == lines - 1 ? 0 : ((state >>> 16) % 3) * 0.11;
            lengths[i] = Math.min(1 - indents[i], 0.28 + ((state >>> 20) % 60) / 100.0);
            total += lengths[i];
        }
        double left = typed * total;
        g.setColor(ink);
        for (int i = 0; i < lines && left > 0; i++) {
            double shown = Math.min(lengths[i], left);
            left -= lengths[i];
            g.fill(new RoundRectangle2D.Double(x + indents[i] * w, y + i * step + (step - bar) / 2, shown * w, bar, bar, bar));
        }
    }

    private static void mark(Graphics2D g, double cx, double cy, double r, Mark mark, Color ink) {
        g.setColor(ink);
        g.setStroke(new BasicStroke((float) Math.max(1.4, r * 0.34), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D p = new Path2D.Double();
        switch (mark) {
            case TICK -> {
                p.moveTo(cx - r * 0.85, cy + r * 0.05);
                p.lineTo(cx - r * 0.2, cy + r * 0.68);
                p.lineTo(cx + r * 0.9, cy - r * 0.65);
                g.draw(p);
            }
            case CROSS -> {
                p.moveTo(cx - r * 0.6, cy - r * 0.6);
                p.lineTo(cx + r * 0.6, cy + r * 0.6);
                p.moveTo(cx + r * 0.6, cy - r * 0.6);
                p.lineTo(cx - r * 0.6, cy + r * 0.6);
                g.draw(p);
            }
            case DOTS -> {
                double d = Math.max(1.6, r * 0.42);
                for (int i = -1; i <= 1; i++) g.fill(new Ellipse2D.Double(cx + i * d * 1.7 - d / 2, cy - d / 2, d, d));
            }
            default -> {}
        }
    }

    /** The logo: a yellow screen with a prompt. */
    static void paintLogo(Graphics2D g, double x, double y, double size) {
        paint(g, x, y + size * 0.06, size, size * 0.94, Theme.BOARD_DEEP, Theme.HIGHLIGHT, Theme.HIGHLIGHT, 0, 0, Mark.NONE, null);
        g.setColor(Theme.HIGHLIGHT);
        g.setStroke(new BasicStroke((float) (size * 0.085), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D p = new Path2D.Double();
        p.moveTo(x + size * 0.25, y + size * 0.28);
        p.lineTo(x + size * 0.40, y + size * 0.42);
        p.lineTo(x + size * 0.25, y + size * 0.56);
        p.moveTo(x + size * 0.50, y + size * 0.57);
        p.lineTo(x + size * 0.73, y + size * 0.57);
        g.draw(p);
    }
}
