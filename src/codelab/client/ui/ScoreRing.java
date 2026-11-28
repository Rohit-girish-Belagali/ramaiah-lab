package codelab.client.ui;

import java.awt.*;
import java.awt.geom.Arc2D;
import javax.swing.JComponent;

/** A circular gauge for marks out of 100. A negative score shows a dash. */
final class ScoreRing extends JComponent {
    private final int score;
    private final int size;

    ScoreRing(int score, int size) {
        this.score = score;
        this.size = size;
        Dimension d = new Dimension(size, size);
        setPreferredSize(d);
        setMinimumSize(d);
        setMaximumSize(d);
        setToolTipText(score < 0 ? "No score yet" : score + " out of 100");
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        float thick = Math.max(4f, size / 11f);
        double inset = thick / 2 + 1;
        double d = size - 2 * inset;
        g.setStroke(new BasicStroke(thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(Theme.NEUTRAL_SOFT);
        g.draw(new Arc2D.Double(inset, inset, d, d, 0, 360, Arc2D.OPEN));
        if (score > 0) {
            g.setColor(Meter.colorFor(score / 100.0));
            g.draw(new Arc2D.Double(inset, inset, d, d, 90, -3.6 * Math.min(100, score), Arc2D.OPEN));
        }
        String text = score < 0 ? "–" : Integer.toString(score);
        g.setFont(Theme.bold(size * 0.3f));
        g.setColor(Theme.TEXT);
        FontMetrics m = g.getFontMetrics();
        g.drawString(text, (size - m.stringWidth(text)) / 2f, (size - m.getHeight()) / 2f + m.getAscent());
        g.dispose();
    }
}
