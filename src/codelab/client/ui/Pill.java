package codelab.client.ui;

import codelab.common.Verdict;
import java.awt.*;
import javax.swing.JLabel;

/** A rounded status label. The text always states the status, so colour is never the only clue. */
final class Pill extends JLabel {
    enum Tone {
        GOOD(Theme.GOOD, Theme.GOOD_SOFT), WARN(Theme.WARN, Theme.WARN_SOFT), BAD(Theme.BAD, Theme.BAD_SOFT),
        INFO(Theme.ACCENT, Theme.ACCENT_SOFT), PLAIN(Theme.MUTED, Theme.NEUTRAL_SOFT);

        final Color ink;
        final Color wash;

        Tone(Color ink, Color wash) {
            this.ink = ink;
            this.wash = wash;
        }
    }

    private Tone tone;

    Pill(String text, Tone tone) {
        super(text);
        setFont(Theme.bold(11.5f));
        setBorder(Ui.pad(3, 10, 3, 10));
        tone(tone);
    }

    Pill tone(Tone next) {
        tone = next;
        setForeground(next.ink);
        repaint();
        return this;
    }

    static Pill verdict(String id) {
        Tone tone = switch (id) {
            case "ACCEPTED", "COMPILED" -> Tone.GOOD;
            case "TIME_LIMIT", "OUTPUT_LIMIT", "MEMORY_LIMIT" -> Tone.WARN;
            default -> Tone.BAD;
        };
        return new Pill(Verdict.labelOf(id), tone);
    }

    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics graphics) {
        paintWash(graphics, 0, 0, getWidth(), getHeight(), tone.wash);
        super.paintComponent(graphics);
    }

    static void paintWash(Graphics graphics, int x, int y, int w, int h, Color color) {
        Graphics2D g = Ui.smooth(graphics);
        g.setColor(color);
        g.fillRoundRect(x, y, w, h, h, h);
        g.dispose();
    }
}
