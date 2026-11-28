package codelab.client.ui;

import java.awt.*;
import java.util.List;
import java.util.function.Function;
import javax.swing.*;
import javax.swing.table.*;

/** A clean table built from a list of items and a function for each column. */
final class DataTable<T> extends JTable {
    /** A cell that knows how to draw itself and how to sort. */
    record Cell(String text, Pill.Tone pill, double meter, Comparable<?> key, Color ink, boolean bold) {
        static Cell of(String text) { return new Cell(text, null, -1, text, null, false); }
        static Cell of(String text, Comparable<?> key) { return new Cell(text, null, -1, key, null, false); }
        static Cell strong(String text, Comparable<?> key) { return new Cell(text, null, -1, key, null, true); }
        static Cell quiet(String text, Comparable<?> key) { return new Cell(text, null, -1, key, Theme.FAINT, false); }
        static Cell pill(String text, Pill.Tone tone, Comparable<?> key) { return new Cell(text, tone, -1, key, null, false); }
        static Cell meter(String text, double fraction) { return new Cell(text, null, fraction, fraction, null, false); }

        @Override public String toString() { return text; }
    }

    record Column<T>(String title, int width, Function<T, Cell> value) {}

    private final List<Column<T>> columns;
    private List<T> items = List.of();
    private final Model model = new Model();

    DataTable(List<Column<T>> columns) {
        this.columns = columns;
        setModel(model);
        setRowHeight(42);
        setShowVerticalLines(false);
        setShowHorizontalLines(true);
        setGridColor(Theme.BORDER);
        setIntercellSpacing(new Dimension(0, 1));
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFillsViewportHeight(true);
        getTableHeader().setReorderingAllowed(false);
        getTableHeader().setPreferredSize(new Dimension(10, 36));
        getTableHeader().setFont(Theme.bold(11.5f));
        TableCellRenderer plain = getTableHeader().getDefaultRenderer();
        getTableHeader().setDefaultRenderer((table, value, selected, focus, row, column) -> {
            Component c = plain.getTableCellRendererComponent(table, value, selected, focus, row, column);
            if (c instanceof JLabel label) {
                label.setHorizontalAlignment(SwingConstants.LEFT);
                label.setBorder(Ui.pad(0, 14, 0, 4));
            }
            return c;
        });
        TableRowSorter<Model> sorter = new TableRowSorter<>(model);
        for (int i = 0; i < columns.size(); i++) {
            getColumnModel().getColumn(i).setPreferredWidth(columns.get(i).width());
            sorter.setComparator(i, (Cell a, Cell b) -> compare(a.key(), b.key()));
        }
        setRowSorter(sorter);
        setDefaultRenderer(Object.class, new Renderer());
    }

    @SuppressWarnings("unchecked")
    private static int compare(Comparable<?> a, Comparable<?> b) {
        return a.getClass() == b.getClass() ? ((Comparable<Object>) a).compareTo(b) : a.toString().compareTo(b.toString());
    }

    void items(List<T> next) {
        items = List.copyOf(next);
        model.fireTableDataChanged();
    }

    T selected() {
        int row = getSelectedRow();
        return row < 0 ? null : items.get(convertRowIndexToModel(row));
    }

    /** Selects the first item that matches, keeping the selection across a refresh. */
    void select(java.util.function.Predicate<T> match) {
        for (int i = 0; i < items.size(); i++) {
            if (match.test(items.get(i))) {
                int row = convertRowIndexToView(i);
                if (row >= 0) setRowSelectionInterval(row, row);
                return;
            }
        }
    }

    JScrollPane inScroll() {
        JScrollPane s = new JScrollPane(this);
        // An explicit empty border: a null one is replaced by the table's default box.
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getViewport().setBackground(Theme.SURFACE);
        return s;
    }

    private final class Model extends AbstractTableModel {
        @Override public int getRowCount() { return items.size(); }
        @Override public int getColumnCount() { return columns.size(); }
        @Override public String getColumnName(int c) { return columns.get(c).title(); }
        @Override public Object getValueAt(int r, int c) { return columns.get(c).value().apply(items.get(r)); }
    }

    private static final class Renderer extends DefaultTableCellRenderer {
        private Cell cell;
        private Color wash;

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, false, row, column);
            cell = (Cell) value;
            putClientProperty("html.disable", Boolean.TRUE);
            setBorder(Ui.pad(0, 14, 0, 10));
            setFont(cell.bold() ? Theme.bold(13) : Theme.font(13));
            setForeground(cell.ink() != null ? cell.ink() : Theme.TEXT);
            wash = selected ? Theme.ACCENT_SOFT : Theme.SURFACE;
            setBackground(wash);
            setText(cell.pill() != null || cell.meter() >= 0 ? "" : cell.text());
            setToolTipText(cell.text().length() > 28 ? cell.text() : null);
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (cell.pill() != null) {
                Graphics2D g = Ui.smooth(graphics);
                g.setFont(Theme.bold(11.5f));
                FontMetrics m = g.getFontMetrics();
                int w = m.stringWidth(cell.text()) + 20;
                int y = (getHeight() - 22) / 2;
                Pill.paintWash(g, 14, y, w, 22, cell.pill().wash);
                g.setColor(cell.pill().ink);
                g.drawString(cell.text(), 24, y + (22 - m.getHeight()) / 2 + m.getAscent());
                g.dispose();
            } else if (cell.meter() >= 0) {
                Graphics2D g = Ui.smooth(graphics);
                g.setFont(Theme.font(12.5f));
                int bar = Math.max(24, Math.min(70, getWidth() - 70));
                Meter.paint(g, 14, getHeight() / 2 - 4, bar, cell.meter(), Meter.colorFor(cell.meter()));
                g.setColor(Theme.MUTED);
                FontMetrics m = g.getFontMetrics();
                g.drawString(cell.text(), 22 + bar, (getHeight() - m.getHeight()) / 2 + m.getAscent());
                g.dispose();
            }
        }
    }
}
