package codelab.client.ui;

import java.awt.*;
import java.awt.event.*;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.*;

/** The dark navigation column on the left. */
final class Sidebar extends JPanel {
    private final Ui.Stack items = Ui.stack(3);
    private final Map<String, Item> byKey = new LinkedHashMap<>();
    private String active = "";

    Sidebar(Session session, int width) {
        super(new BorderLayout());
        setBackground(Theme.NAV);
        setPreferredSize(new Dimension(width, 10));

        JLabel brand = Ui.text(codelab.common.Brand.MARK, Theme.bold(19), Theme.CHALK);
        brand.setIcon(new Logo(32));
        brand.setIconTextGap(11);
        brand.setBorder(Ui.pad(18, 18, 16, 18));
        add(brand, BorderLayout.NORTH);

        items.setBorder(Ui.pad(0, 10, 10, 10));
        JScrollPane scroll = Ui.scroll(items);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(7, 0));
        scroll.getVerticalScrollBar().putClientProperty("FlatLaf.style", "track: #093a31; thumb: #2a6a59");
        add(scroll);
        add(profile(session), BorderLayout.SOUTH);
    }

    private JComponent profile(Session session) {
        String name = session.user.str("name");
        JComponent avatar = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = Ui.smooth(graphics);
                g.setColor(Theme.BOARD_LIGHT);
                g.fillOval(0, 0, 34, 34);
                g.setColor(Color.WHITE);
                g.setFont(Theme.bold(12.5f));
                String text = Ui.initials(name);
                FontMetrics m = g.getFontMetrics();
                g.drawString(text, (34 - m.stringWidth(text)) / 2, (34 - m.getHeight()) / 2 + m.getAscent());
                g.dispose();
            }
        };
        avatar.setPreferredSize(new Dimension(34, 34));
        JPanel who = Ui.panel(new GridLayout(2, 1));
        who.add(Ui.text(name, Theme.bold(13), Theme.NAV_TEXT));
        who.add(Ui.text(session.user.bool("teacher") ? "Teacher" : session.user.str("username"),
                Theme.font(11.5f), Theme.NAV_MUTED));
        JPanel top = Ui.panel(new BorderLayout(10, 0));
        top.add(avatar, BorderLayout.WEST);
        top.add(who);

        JButton password = Ui.link("Password", Theme.NAV_MUTED);
        password.setIcon(Glyph.of(Glyph.Shape.KEY, 13, Theme.NAV_MUTED));
        password.addActionListener(e -> new PasswordDialog(session.window(), session.api, false,
                user -> Toast.show(this, "Password changed", false)).setVisible(true));
        JButton out = Ui.link("Sign out", Theme.NAV_MUTED);
        out.setIcon(Glyph.of(Glyph.Shape.EXIT, 13, Theme.NAV_MUTED));
        out.addActionListener(e -> session.window().signOut());
        JPanel links = Ui.panel(new BorderLayout());
        links.add(password, BorderLayout.WEST);
        links.add(out, BorderLayout.EAST);

        JPanel box = Ui.panel(new BorderLayout(0, 10));
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.NAV_ACTIVE), Ui.pad(12, 16, 12, 16)));
        box.add(top);
        box.add(links, BorderLayout.SOUTH);
        return box;
    }

    void clear() {
        items.clear();
        byKey.clear();
    }

    void section(String label) {
        JLabel l = Ui.caps(label, Theme.NAV_MUTED);
        l.setBorder(Ui.pad(0, 10, 3, 0));
        items.put(l, 16);
    }

    void item(String key, Glyph.Shape icon, String label, Runnable action) {
        add(key, new Item(Glyph.of(icon, 16, Theme.NAV_MUTED), label, "", null, action));
    }

    /** A two-line entry with a coloured status dot, used for assignments. */
    void entry(String key, String label, String detail, Color dot, Runnable action) {
        add(key, new Item(null, label, detail, dot, action));
    }

    private void add(String key, Item item) {
        byKey.put(key, item);
        item.selected = key.equals(active);
        items.put(item);
    }

    void refresh() {
        items.revalidate();
        items.repaint();
    }

    void activate(String key) {
        active = key;
        byKey.forEach((k, item) -> item.selected = k.equals(key));
        repaint();
    }

    private static final class Item extends JButton {
        private boolean selected;

        Item(Icon icon, String label, String detail, Color dot, Runnable action) {
            setLayout(new BorderLayout(10, 0));
            setBorder(Ui.pad(9, 12, 9, 10));
            setContentAreaFilled(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName(label + (detail.isEmpty() ? "" : ", " + detail));
            setToolTipText(label.length() > 24 ? label : null);
            JPanel words = Ui.panel(new GridLayout(detail.isEmpty() ? 1 : 2, 1, 0, 2));
            words.add(Ui.text(label, detail.isEmpty() ? Theme.font(13.5f) : Theme.bold(12.5f), Theme.NAV_TEXT));
            if (!detail.isEmpty()) words.add(Ui.text(detail, Theme.font(11.5f), Theme.NAV_MUTED));
            add(words);
            if (icon != null) add(new JLabel(icon), BorderLayout.WEST);
            if (dot != null) {
                JComponent mark = new JComponent() {
                    @Override protected void paintComponent(Graphics graphics) {
                        Graphics2D g = Ui.smooth(graphics);
                        g.setColor(dot);
                        g.fillOval(1, 5, 8, 8);
                        g.dispose();
                    }
                };
                mark.setPreferredSize(new Dimension(10, 18));
                add(mark, BorderLayout.WEST);
            }
            addActionListener(e -> action.run());
        }

        @Override public Dimension getPreferredSize() {
            Dimension d = getLayout().preferredLayoutSize(this);
            return new Dimension(40, d.height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            if (selected || getModel().isRollover()) {
                Graphics2D g = Ui.smooth(graphics);
                g.setColor(selected ? Theme.NAV_ACTIVE : Theme.NAV_HOVER);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                if (selected) {
                    g.setColor(Theme.HIGHLIGHT);
                    g.fillRoundRect(0, 8, 3, getHeight() - 16, 3, 3);
                }
                g.dispose();
            }
        }
    }
}
