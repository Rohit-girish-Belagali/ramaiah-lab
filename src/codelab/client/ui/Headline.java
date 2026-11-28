package codelab.client.ui;

import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import javax.swing.JLabel;

/**
 * A big line of text filled from its outlines, which keeps heavy letters crisp at every size.
 * It can be swiped with a highlighter pen.
 */
final class Headline extends JLabel {
    private final boolean swiped;

    Headline(String text, float size, Color color, boolean swiped) {
        super(text);
        this.swiped = swiped;
        putClientProperty("html.disable", Boolean.TRUE);
        setForeground(color);
        size(size);
    }

    void size(float size) {
        setFont(Theme.display(size));
        // Room around the letters for the highlighter stroke.
        int side = swiped ? Math.round(size * 0.12f) : 0;
        setBorder(Ui.pad(0, side, 0, side));
    }

    @Override protected void paintComponent(Graphics graphics) {
        if (getText().isEmpty()) return;
        Graphics2D g = Ui.smooth(graphics);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        FontMetrics m = getFontMetrics(getFont());
        Insets in = getInsets();
        String text = getText();
        int room = getWidth() - in.left - in.right;
        while (text.length() > 2 && m.stringWidth(text) > room + 2) text = text.substring(0, text.length() - 2) + "…";
        TextLayout layout = new TextLayout(text, getFont(), g.getFontRenderContext());
        double baseline = in.top + (getHeight() - in.top - in.bottom - m.getHeight()) / 2.0 + m.getAscent();
        if (swiped) {
            double size = getFont().getSize2D(), w = layout.getAdvance();
            double left = 1, right = in.left + w + in.right - 1;
            double top = baseline - size * 0.80, bottom = baseline + size * 0.15;
            // Uneven ends, like a real pen stroke.
            Path2D pen = new Path2D.Double();
            pen.moveTo(left + size * 0.05, top + size * 0.03);
            pen.lineTo(right, top - size * 0.015);
            pen.lineTo(right - size * 0.06, bottom - size * 0.02);
            pen.lineTo(left, bottom + size * 0.02);
            pen.closePath();
            g.setColor(Theme.HIGHLIGHT);
            g.fill(pen);
        }
        g.setColor(getForeground());
        g.fill(layout.getOutline(AffineTransform.getTranslateInstance(in.left, baseline)));
        g.dispose();
    }
}
