package codelab.client.ui;

import codelab.common.J;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;
import javax.accessibility.AccessibleContext;
import javax.swing.JComponent;

/** The class as a room: one screen per student, showing how far each one has got. */
final class SeatMap extends JComponent {
    enum State {
        PASSED("Passed all"), PARTLY("Passed some"), FAILED("Passed none"), CHECKING("Being checked"), EMPTY("Not submitted");

        final String label;

        State(String label) { this.label = label; }

        static State of(J row) {
            if (!row.bool("submitted")) return EMPTY;
            if (!row.bool("judged")) return CHECKING;
            if (row.integer("total") == 0) return row.str("verdict").equals("COMPILED") ? PASSED : FAILED;
            return row.integer("passed") == row.integer("total") ? PASSED : row.integer("passed") > 0 ? PARTLY : FAILED;
        }
    }

    private List<J> rows = List.of();
    private int columns = 1;
    private double cell = 1;
    private int hover = -1;

    SeatMap(Consumer<J> onOpen) {
        setToolTipText("");
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) { hover(seatAt(e.getPoint())); }
            @Override public void mouseExited(MouseEvent e) { hover(-1); }
            @Override public void mouseClicked(MouseEvent e) {
                int seat = seatAt(e.getPoint());
                if (seat >= 0) onOpen.accept(rows.get(seat));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    void show(List<J> next) {
        rows = next;
        getAccessibleContext().setAccessibleName("Seat map of " + next.size() + " students. The table below lists the same details.");
        repaint();
    }

    @Override public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {};
        return accessibleContext;
    }

    private void hover(int seat) {
        if (seat == hover) return;
        hover = seat;
        setCursor(Cursor.getPredefinedCursor(seat >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    private int seatAt(Point p) {
        int column = (int) (p.x / cell), row = (int) (p.y / (cell * 0.86));
        int seat = row * columns + column;
        return column < columns && seat < rows.size() ? seat : -1;
    }

    @Override public String getToolTipText(MouseEvent e) {
        int seat = seatAt(e.getPoint());
        if (seat < 0) return null;
        J r = rows.get(seat);
        return r.str("username") + "  " + r.str("name") + ":  " + State.of(r).label
                + (r.integer("similarity") > 0 ? ",  similar code" : "");
    }

    @Override protected void paintComponent(Graphics graphics) {
        if (rows.isEmpty()) return;
        // The largest screens that still fit everyone.
        columns = 1;
        while (columns < rows.size()) {
            double size = getWidth() / (double) columns;
            int lines = (rows.size() + columns - 1) / columns;
            if (size <= 64 && lines * size * 0.86 <= getHeight()) break;
            columns++;
        }
        cell = Math.min(getWidth() / (double) columns, 64);
        Graphics2D g = Ui.smooth(graphics);
        for (int i = 0; i < rows.size(); i++) {
            double w = cell * (i == hover ? 0.92 : 0.8), h = w * 0.86;
            double x = (i % columns) * cell + (cell - w) / 2, y = (i / columns) * cell * 0.86 + (cell * 0.86 - h) / 2;
            seat(g, rows.get(i), x, y, w, h, i);
        }
        g.dispose();
    }

    private static void seat(Graphics2D g, J row, double x, double y, double w, double h, int seed) {
        switch (State.of(row)) {
            case PASSED -> Screen.paint(g, x, y, w, h, Theme.GOOD_FILL, Theme.GOOD_FILL, null, 0, seed, Screen.Mark.TICK, Color.WHITE);
            case PARTLY -> Screen.paint(g, x, y, w, h, Theme.WARN_SOFT, Theme.WARN_FILL, Theme.WARN_FILL,
                    (double) row.integer("passed") / row.integer("total"), seed, Screen.Mark.NONE, null);
            case FAILED -> Screen.paint(g, x, y, w, h, Theme.BAD_SOFT, Theme.BAD_FILL, null, 0, seed, Screen.Mark.CROSS, Theme.BAD_FILL);
            case CHECKING -> Screen.paint(g, x, y, w, h, Theme.ACCENT_SOFT, Theme.INFO_FILL, null, 0, seed, Screen.Mark.DOTS, Theme.INFO_FILL);
            case EMPTY -> Screen.paint(g, x, y, w, h, Theme.SUBTLE, new Color(0xCFD8D2), null, 0, seed, Screen.Mark.NONE, null);
        }
        if (row.integer("similarity") > 0) {
            double d = Math.max(7, w * 0.26);
            g.setColor(Color.WHITE);
            g.fill(new java.awt.geom.Ellipse2D.Double(x + w - d * 0.72, y - d * 0.28, d, d));
            g.setColor(Theme.BAD);
            g.fill(new java.awt.geom.Ellipse2D.Double(x + w - d * 0.72 + 1.5, y - d * 0.28 + 1.5, d - 3, d - 3));
        }
    }

    /** One entry of the key under the map. */
    static JComponent key(State state, String text) {
        JComponent icon = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Ui.smooth(graphics);
                seat(g, J.of(codelab.common.Json.map("submitted", state != State.EMPTY, "judged", state != State.CHECKING,
                        "verdict", "", "total", 4, "passed", state == State.PASSED ? 4 : state == State.PARTLY ? 2 : 0)),
                        0, 1, 18, 15.5, 3);
                g.dispose();
            }
        };
        icon.setPreferredSize(new Dimension(18, 18));
        icon.setMaximumSize(new Dimension(18, 18));
        return Ui.row(6, icon, Ui.muted(text));
    }
}
