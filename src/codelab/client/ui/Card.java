package codelab.client.ui;

import java.awt.*;
import javax.swing.JPanel;

/** A white rounded surface with a soft outline. */
class Card extends JPanel {
    private Color fill = Theme.SURFACE;
    private Color outline = Theme.BORDER;
    private static final int RADIUS = 16;

    Card(LayoutManager layout, int padding) {
        super(layout);
        setOpaque(false);
        setBorder(Ui.pad(padding, padding, padding, padding));
    }

    Card colors(Color newFill, Color newOutline) {
        fill = newFill;
        outline = newOutline;
        repaint();
        return this;
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        g.setColor(fill);
        g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, RADIUS, RADIUS);
        g.setColor(outline);
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, RADIUS, RADIUS);
        g.dispose();
        super.paintComponent(graphics);
    }
}
