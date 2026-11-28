package codelab.client.ui;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.*;

/**
 * The lab behind the sign-in form: three rows of twenty screens. They switch on, fill with code and
 * are ticked off once, then the scene rests. Typing a roll number lights up one screen.
 */
final class LabRoom extends JPanel {
    private static final int ROWS = 3;
    private static final int COLUMNS = 20;
    private static final double LENGTH = 7.5;
    private static final Pattern LAST_DIGITS = Pattern.compile("(\\d{1,9})\\D*$");

    private final long start = System.nanoTime();
    private final Timer timer = new Timer(33, e -> tick());
    private double time;
    private int mine = -1;
    private String tag = "";
    private int floorTop;

    LabRoom() {
        setOpaque(true);
        setBackground(Theme.BOARD);
        // Set -Dcodelab.reduceMotion=true to show the finished scene at once.
        if (Boolean.getBoolean("codelab.reduceMotion")) time = LENGTH;
        else timer.start();
    }

    private void tick() {
        time = (System.nanoTime() - start) / 1e9;
        if (time >= LENGTH) timer.stop();
        repaint();
    }

    void stop() { timer.stop(); }

    /** Where the rows of screens may begin. */
    void setFloorTop(int y) {
        floorTop = y;
        repaint();
    }

    /** Lights up the screen that matches the last number in what was typed. */
    void setRoll(String text) {
        Matcher m = LAST_DIGITS.matcher(text.strip());
        int next = m.find() ? Math.floorMod(Integer.parseInt(m.group(1)) - 1, ROWS * COLUMNS) : -1;
        tag = text.strip();
        mine = next;
        repaint();
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }

    private static double ease(double v) { return 1 - Math.pow(1 - clamp(v), 3); }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = Ui.smooth(graphics);
        int width = getWidth(), height = getHeight();
        int margin = Math.max(28, width / 30);
        int top = Math.max(floorTop, height / 2);

        // the floor
        g.setColor(Theme.BOARD_DEEP);
        g.fillRect(0, top + (height - top) / 4, width, height);

        // Rows get a little bigger towards the front, like looking across a real lab.
        double available = height - top - 34;
        double[] scale = available < 110 ? new double[] {1.0} : available < 150 ? new double[] {0.92, 1.0} : new double[] {0.84, 0.92, 1.0};
        double units = java.util.Arrays.stream(scale).sum();
        double aisle = width * 0.035;
        double pitch = (width - 2.0 * margin - aisle) / COLUMNS;
        double frontHeight = Math.min(available / units, pitch * 0.98);
        double y = top + Math.max(0, (available - frontHeight * units) / 2);
        double ownX = 0, ownY = 0, ownSize = 0;
        for (int row = 0; row < scale.length; row++) {
            double h = frontHeight * scale[row] * 0.84;
            double w = h * 1.12;
            double rowPitch = pitch * (1 - 0.03 * (scale.length - 1 - row));
            double rowWidth = rowPitch * COLUMNS + aisle;
            double x = (width - rowWidth) / 2;
            for (int column = 0; column < COLUMNS; column++) {
                int seat = row * COLUMNS + column;
                double left = x + column * rowPitch + (column >= COLUMNS / 2 ? aisle : 0) + (rowPitch - w) / 2;
                if (mine >= 0 && seat == mine % (scale.length * COLUMNS)) {
                    ownX = left;
                    ownY = y;
                    ownSize = h;
                } else {
                    seat(g, left, y, w, h, seat);
                }
            }
            y += frontHeight * scale[row];
        }
        if (mine >= 0) own(g, ownX, ownY, ownSize);
        g.dispose();
    }

    private void seat(Graphics2D g, double x, double y, double w, double h, int seat) {
        // A repeatable scatter, so the room fills in an uneven, natural order.
        int mixed = (seat * 37 + 11) % 60;
        double on = clamp((time - 0.15 - mixed * 0.012) / 0.35);
        double typed = clamp((time - 0.8 - mixed * 0.02) / (2.4 + (seat * 13 % 7) * 0.35));
        boolean finishes = seat * 29 % 60 < 43;
        boolean done = finishes && typed >= 1 && time > 3.4 + mixed * 0.06;
        if (done) {
            Screen.paint(g, x, y, w, h, Theme.CHALK, Theme.BOARD_LIGHT, new Color(0xD5E6DC), 1, seat,
                    Screen.Mark.TICK, Theme.ACCENT);
        } else {
            Color fill = blend(Theme.BOARD_DEEP, new Color(0x135446), on);
            Screen.paint(g, x, y, w, h, fill, Theme.BOARD_LIGHT, new Color(0x7FB9A4), on >= 1 ? typed * 0.86 : 0, seat,
                    Screen.Mark.NONE, null);
        }
    }

    private void own(Graphics2D g, double x, double y, double h) {
        double grow = 1.25;
        double bigHeight = h * grow;
        double bigWidth = bigHeight * 1.12;
        double left = x + h * 1.12 / 2 - bigWidth / 2;
        double up = y + h - bigHeight;
        Screen.paint(g, left, up, bigWidth, bigHeight, Theme.HIGHLIGHT, Theme.CHALK, Theme.TEXT, 0.72, mine,
                Screen.Mark.NONE, null);
        g.setFont(Theme.mono(13).deriveFont(Font.BOLD));
        FontMetrics m = g.getFontMetrics();
        String label = tag.length() > 24 ? tag.substring(0, 24) + "…" : tag;
        double w = m.stringWidth(label) + 20;
        double labelX = Math.max(8, Math.min(getWidth() - w - 8, left + bigWidth / 2 - w / 2));
        double labelY = up - 36;
        g.setColor(Theme.HIGHLIGHT);
        g.fill(new RoundRectangle2D.Double(labelX, labelY, w, 26, 8, 8));
        Path2D tip = new Path2D.Double();
        double cx = left + bigWidth / 2;
        tip.moveTo(cx - 6, labelY + 25);
        tip.lineTo(cx + 6, labelY + 25);
        tip.lineTo(cx, labelY + 32);
        tip.closePath();
        g.fill(tip);
        g.setColor(Theme.TEXT);
        g.drawString(label, (float) labelX + 10, (float) (labelY + (26 - m.getHeight()) / 2.0 + m.getAscent()));
    }

    private static Color blend(Color a, Color b, double t) {
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}
