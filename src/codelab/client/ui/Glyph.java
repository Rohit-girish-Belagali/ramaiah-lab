package codelab.client.ui;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.Icon;

/** Small line icons drawn in code, so they stay sharp on any screen and need no image files. */
final class Glyph implements Icon {
    enum Shape { HOME, CODE, GRID, LIST, USERS, PLAY, CHECK, SEND, PLUS, REFRESH, DOWNLOAD, EXIT, KEY, TRASH, SEARCH }

    private final Shape shape;
    private final int size;
    private final Color color;

    private Glyph(Shape shape, int size, Color color) {
        this.shape = shape;
        this.size = size;
        this.color = color;
    }

    static Glyph of(Shape shape, Color color) { return new Glyph(shape, 16, color); }

    static Glyph of(Shape shape, int size, Color color) { return new Glyph(shape, size, color); }

    @Override public int getIconWidth() { return size; }

    @Override public int getIconHeight() { return size; }

    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = Ui.smooth(graphics);
        g.translate(x, y);
        g.scale(size / 16.0, size / 16.0);
        g.setColor(color);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (shape) {
            case HOME -> {
                path(g, 2, 7.5, 8, 2.5, 14, 7.5);
                path(g, 3.5, 7, 3.5, 13.5, 12.5, 13.5, 12.5, 7);
            }
            case CODE -> {
                path(g, 5, 4, 1.8, 8, 5, 12);
                path(g, 11, 4, 14.2, 8, 11, 12);
                path(g, 9.4, 3, 6.6, 13);
            }
            case GRID -> {
                for (int i = 0; i < 4; i++)
                    g.draw(new RoundRectangle2D.Double(2 + 7 * (i % 2), 2 + 7 * (i / 2), 5, 5, 2, 2));
            }
            case LIST -> {
                for (int i = 0; i < 3; i++) {
                    path(g, 6, 4 + 4 * i, 14, 4 + 4 * i);
                    path(g, 2.5, 4 + 4 * i, 2.6, 4 + 4 * i);
                }
            }
            case USERS -> {
                g.draw(new Ellipse2D.Double(3.5, 2.5, 5, 5));
                g.draw(new Arc2D.Double(1.5, 9.5, 9, 9, 0, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Double(8.5, 3, 4, 4.4, 270, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Double(8, 9.5, 7, 9, 0, 80, Arc2D.OPEN));
            }
            case PLAY -> {
                Path2D p = new Path2D.Double();
                p.moveTo(4.5, 2.8);
                p.lineTo(13, 8);
                p.lineTo(4.5, 13.2);
                p.closePath();
                g.fill(p);
                g.draw(p);
            }
            case CHECK -> path(g, 2.5, 8.5, 6.2, 12, 13.5, 4);
            case SEND -> {
                path(g, 8, 11, 8, 2.8);
                path(g, 4.5, 6, 8, 2.5, 11.5, 6);
                path(g, 2.5, 10.5, 2.5, 13.5, 13.5, 13.5, 13.5, 10.5);
            }
            case DOWNLOAD -> {
                path(g, 8, 2.5, 8, 10.5);
                path(g, 4.5, 7.5, 8, 11, 11.5, 7.5);
                path(g, 2.5, 13.5, 13.5, 13.5);
            }
            case PLUS -> {
                path(g, 8, 3, 8, 13);
                path(g, 3, 8, 13, 8);
            }
            case REFRESH -> {
                g.draw(new Arc2D.Double(2.8, 2.8, 10.4, 10.4, 50, 285, Arc2D.OPEN));
                path(g, 11.8, 1.8, 11.8, 5, 8.6, 5);
            }
            case EXIT -> {
                path(g, 6.5, 2.5, 2.5, 2.5, 2.5, 13.5, 6.5, 13.5);
                path(g, 6.5, 8, 14, 8);
                path(g, 11, 5, 14, 8, 11, 11);
            }
            case KEY -> {
                g.draw(new Ellipse2D.Double(1.8, 6, 5.6, 5.6));
                path(g, 6.4, 7, 13.5, 2.5);
                path(g, 10.8, 4.2, 12.6, 6.6);
            }
            case TRASH -> {
                path(g, 2.5, 4.5, 13.5, 4.5);
                path(g, 6, 4.5, 6, 2.5, 10, 2.5, 10, 4.5);
                path(g, 4, 4.5, 4.8, 13.8, 11.2, 13.8, 12, 4.5);
            }
            case SEARCH -> {
                g.draw(new Ellipse2D.Double(2.2, 2.2, 8.6, 8.6));
                path(g, 9.8, 9.8, 14, 14);
            }
        }
        g.dispose();
    }

    private static void path(Graphics2D g, double... points) {
        Path2D p = new Path2D.Double();
        p.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) p.lineTo(points[i], points[i + 1]);
        g.draw(p);
    }
}
