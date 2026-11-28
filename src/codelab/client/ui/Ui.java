package codelab.client.ui;

import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.Border;

/** Small building blocks used by every screen. */
final class Ui {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);

    private Ui() {}

    static Graphics2D smooth(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    // Text

    static JLabel text(String value, Font font, Color color) {
        JLabel label = new JLabel(value);
        label.setFont(font);
        label.setForeground(color);
        // Names and titles come from users, so never let Swing treat them as HTML.
        label.putClientProperty("html.disable", Boolean.TRUE);
        return label;
    }

    static JLabel body(String value) { return text(value, Theme.font(13), Theme.TEXT); }

    static JLabel muted(String value) { return text(value, Theme.font(12.5f), Theme.MUTED); }

    static JLabel heading(String value) { return text(value, Theme.bold(14), Theme.TEXT); }

    static JLabel title(String value) { return new Headline(value, 34, Theme.TEXT, false); }

    static JLabel caps(String value, Color color) {
        return text(value.toUpperCase(Locale.ROOT), Theme.bold(10.5f), color);
    }

    /** Read-only text that wraps to the available width. */
    static JTextArea paragraph(String value, Font font, Color color) {
        JTextArea area = new JTextArea(value) {
            @Override public Dimension getMinimumSize() { return new Dimension(40, super.getMinimumSize().height); }

            @Override public void setBounds(int x, int y, int width, int height) {
                boolean widthChanged = width != getWidth();
                super.setBounds(x, y, width, height);
                // The wrapped height depends on the width, so the parents must measure again.
                if (widthChanged) SwingUtilities.invokeLater(this::revalidate);
            }
        };
        area.setFont(font);
        area.setForeground(color);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setBorder(null);
        return area;
    }

    /** A selectable block of program input or output. */
    static JTextArea codeBlock(String value) {
        JTextArea area = new JTextArea(value.isEmpty() ? "(nothing)" : value.stripTrailing());
        area.setFont(Theme.mono(12));
        area.setForeground(value.isEmpty() ? Theme.FAINT : Theme.TEXT);
        area.setBackground(Theme.SUBTLE);
        area.setLineWrap(true);
        area.setEditable(false);
        area.setBorder(BorderFactory.createCompoundBorder(new Rounded(Theme.BORDER, 8), pad(8, 10, 8, 10)));
        return area;
    }

    // Buttons

    private static JButton button(String label, Glyph icon, String style) {
        JButton b = new JButton(label, icon);
        b.putClientProperty("FlatLaf.style", style + "; arc: 10; focusWidth: 1; innerFocusWidth: 0");
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMargin(new Insets(7, 14, 7, 14));
        b.setIconTextGap(8);
        return b;
    }

    static JButton primary(String label, Glyph.Shape icon) {
        JButton b = button(label, icon == null ? null : Glyph.of(icon, 14, Color.WHITE),
                "background: #0d5f4e; foreground: #ffffff; hoverBackground: #0a4d3f; pressedBackground: #083d32;"
                + " focusedBackground: #0d5f4e; borderWidth: 0; disabledBackground: #a9c8be; disabledText: #ffffff");
        b.setFont(Theme.bold(13));
        return b;
    }

    /** The yellow button: used once on a green surface, for the thing to do next. */
    static JButton highlight(String label) {
        JButton b = button(label, null, "background: #ffd23f; foreground: #12211c; hoverBackground: #ffdc66;"
                + " pressedBackground: #f2c22b; focusedBackground: #ffd23f; borderWidth: 0; focusColor: #ffffff");
        b.setFont(Theme.bold(14));
        b.setMargin(new Insets(9, 20, 9, 20));
        return b;
    }

    static JButton secondary(String label, Glyph.Shape icon) {
        return button(label, icon == null ? null : Glyph.of(icon, 14, Theme.TEXT),
                "background: #ffffff; hoverBackground: #f1f4f1; borderColor: #c9d3cc");
    }

    static JButton danger(String label, Glyph.Shape icon) {
        return button(label, icon == null ? null : Glyph.of(icon, 14, Theme.BAD),
                "background: #ffffff; foreground: #b3261e; hoverBackground: #fce4e1; borderColor: #f3c1bb");
    }

    static JButton link(String label, Color color) {
        JButton b = button(label, null, "background: null; borderWidth: 0; foreground: " + Theme.hex(color));
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setMargin(new Insets(2, 0, 2, 0));
        return b;
    }

    static <T extends JTextField> T hint(T field, String placeholder) {
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.putClientProperty("FlatLaf.style", "margin: 6,10,6,10; arc: 10");
        return field;
    }

    // Layout

    static Border pad(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    static JPanel panel(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    /** Components side by side, vertically centred. */
    static JPanel row(int gap, Component... parts) {
        JPanel p = panel(null);
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) p.add(Box.createHorizontalStrut(gap));
            if (parts[i] instanceof JComponent c) c.setAlignmentY(0.5f);
            p.add(parts[i]);
        }
        return p;
    }

    /** Components stacked top to bottom, each stretched to the full width. */
    static Stack stack(int gap) { return new Stack(gap); }

    static final class Stack extends JPanel implements Scrollable {
        private final int gap;
        private int rows;

        private Stack(int gap) {
            super(new GridBagLayout());
            this.gap = gap;
            setOpaque(false);
        }

        Stack put(Component component) { return put(component, gap); }

        Stack put(Component component, int spaceAbove) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = rows++;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.anchor = GridBagConstraints.NORTHWEST;
            c.insets = new Insets(c.gridy == 0 ? 0 : spaceAbove, 0, 0, 0);
            add(component, c);
            return this;
        }

        void clear() {
            removeAll();
            rows = 0;
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 40; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** Scrolls a stack vertically while keeping it pinned to the top. */
    static JScrollPane scroll(Component view) {
        JScrollPane s = new JScrollPane(view);
        s.setBorder(null);
        s.setOpaque(false);
        s.getViewport().setOpaque(false);
        s.getVerticalScrollBar().setUnitIncrement(18);
        s.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return s;
    }

    static JComponent emptyState(Glyph.Shape icon, String heading, String detail) {
        JPanel p = panel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.insets = new Insets(4, 12, 4, 12);
        p.add(new JLabel(Glyph.of(icon, 34, Theme.FAINT)), c);
        p.add(heading(heading), c);
        if (!detail.isEmpty()) p.add(muted(detail), c);
        return p;
    }

    // Words

    static String when(long millis) {
        return WHEN.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    static String dueText(long dueAt) {
        if (dueAt == 0) return "No deadline";
        long left = dueAt - System.currentTimeMillis();
        if (left < 0) return "Closed " + when(dueAt);
        long hours = left / 3_600_000;
        if (hours < 1) return "Due in under an hour";
        if (hours < 48) return "Due in " + hours + (hours == 1 ? " hour" : " hours");
        return "Due in " + (hours / 24) + " days";
    }

    static String initials(String name) {
        String[] parts = name.strip().split("\\s+");
        String out = parts[0].isEmpty() ? "?" : parts[0].substring(0, 1);
        if (parts.length > 1) out += parts[parts.length - 1].substring(0, 1);
        return out.toUpperCase(Locale.ROOT);
    }
}
