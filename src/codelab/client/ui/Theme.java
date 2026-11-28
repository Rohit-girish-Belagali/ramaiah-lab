package codelab.client.ui;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import javax.swing.UIManager;

/** One place for every colour and font, so all screens look like one product. */
final class Theme {
    // Paper and ink
    static final Color CANVAS = new Color(0xF1F4F1);
    static final Color SURFACE = Color.WHITE;
    static final Color SUBTLE = new Color(0xF6F8F6);
    static final Color BORDER = new Color(0xDFE5E0);
    static final Color TEXT = new Color(0x12211C);
    static final Color MUTED = new Color(0x55645D);
    static final Color FAINT = new Color(0x8C9992);

    // Board green is the brand. Highlighter yellow marks the one thing that is yours or comes next.
    static final Color BOARD = new Color(0x0D4A3E);
    static final Color BOARD_DEEP = new Color(0x093A31);
    static final Color BOARD_LIGHT = new Color(0x17614F);
    static final Color BOARD_MUTED = new Color(0xA9CBBE);
    static final Color CHALK = new Color(0xF4F9F3);
    static final Color HIGHLIGHT = new Color(0xFFD23F);

    static final Color ACCENT = new Color(0x0D5F4E);
    static final Color ACCENT_SOFT = new Color(0xE1F0EA);
    static final Color ACCENT_LINE = new Color(0xB9DACE);

    static final Color GOOD = new Color(0x0B6B3F);
    static final Color GOOD_SOFT = new Color(0xD8F3E1);
    static final Color GOOD_FILL = new Color(0x1FA463);
    static final Color WARN = new Color(0x8F4A00);
    static final Color WARN_SOFT = new Color(0xFFECCB);
    static final Color WARN_FILL = new Color(0xF08A1D);
    static final Color WARN_LINE = new Color(0xF7D49A);
    static final Color BAD = new Color(0xB3261E);
    static final Color BAD_SOFT = new Color(0xFCE4E1);
    static final Color BAD_FILL = new Color(0xE0483D);
    static final Color BAD_LINE = new Color(0xF3C1BB);
    static final Color INFO_FILL = new Color(0x2E7BB8);
    static final Color NEUTRAL_SOFT = new Color(0xE9EEEA);

    static final Color NAV = BOARD_DEEP;
    static final Color NAV_ACTIVE = new Color(0x155646);
    static final Color NAV_HOVER = new Color(0x0F4A3D);
    static final Color NAV_TEXT = CHALK;
    static final Color NAV_MUTED = BOARD_MUTED;

    static final Color CODE_BG = new Color(0x101D19);
    static final Color CODE_LINE = new Color(0x192A24);
    static final Color CODE_TEXT = new Color(0xE2ECE7);
    static final Color CODE_FAINT = new Color(0x6C8278);

    private static Font base;
    private static Font strong;
    private static Font display;
    private static String mono = Font.MONOSPACED;

    private Theme() {}

    static void install() {
        FlatLaf.setGlobalExtraDefaults(Map.of("@accentColor", "#0D5F4E"));
        FlatLightLaf.setup();
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("CheckBox.arc", 5);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("Component.borderColor", new Color(0xC9D3CC));
        UIManager.put("ScrollBar.width", 11);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("TabbedPane.tabHeight", 40);
        UIManager.put("TabbedPane.underlineColor", ACCENT);
        UIManager.put("TabbedPane.inactiveUnderlineColor", ACCENT);
        UIManager.put("TabbedPane.showContentSeparator", true);
        UIManager.put("TabbedPane.contentAreaColor", BORDER);
        UIManager.put("TabbedPane.background", SURFACE);
        UIManager.put("TabbedPane.foreground", MUTED);
        UIManager.put("TabbedPane.selectedForeground", TEXT);
        UIManager.put("TabbedPane.hoverColor", SUBTLE);
        UIManager.put("TabbedPane.focusColor", SUBTLE);
        UIManager.put("SplitPaneDivider.gripDotCount", 0);
        UIManager.put("Table.selectionBackground", ACCENT_SOFT);
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.selectionInactiveBackground", ACCENT_SOFT);
        UIManager.put("Table.selectionInactiveForeground", TEXT);
        UIManager.put("TableHeader.background", SUBTLE);
        UIManager.put("TableHeader.foreground", MUTED);
        UIManager.put("TableHeader.separatorColor", SUBTLE);
        UIManager.put("TableHeader.bottomSeparatorColor", BORDER);
        UIManager.put("ToolTip.background", NAV);
        UIManager.put("ToolTip.foreground", NAV_TEXT);

        Set<String> installed = Set.copyOf(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        String body = first(installed, "Avenir Next", "Segoe UI Variable Text", "Segoe UI", "Noto Sans");
        if (body != null) base = new Font(body, Font.PLAIN, 13);
        else base = UIManager.getFont("defaultFont") != null ? UIManager.getFont("defaultFont")
                : new Font(Font.SANS_SERIF, Font.PLAIN, 13);
        strong = face("AvenirNext-DemiBold", "Avenir Next", base.deriveFont(Font.BOLD));
        display = face("AvenirNextCondensed-Heavy", "Avenir Next Condensed",
                installed.contains("Bahnschrift") ? new Font("Bahnschrift", Font.BOLD, 13)
                        : installed.contains("Segoe UI Black") ? new Font("Segoe UI Black", Font.PLAIN, 13) : strong);
        UIManager.put("defaultFont", base.deriveFont(13f));
        String fixed = first(installed, "JetBrains Mono", "SF Mono", "Menlo", "Cascadia Code", "Consolas", "DejaVu Sans Mono");
        if (fixed != null) mono = fixed;
    }

    private static String first(Set<String> installed, String... names) {
        return Arrays.stream(names).filter(installed::contains).findFirst().orElse(null);
    }

    /** One exact weight of a family when the computer has it, otherwise the fallback. */
    private static Font face(String name, String family, Font fallback) {
        Font f = new Font(name, Font.PLAIN, 13);
        return f.getFamily().startsWith(family) ? f : fallback;
    }

    static Font font(float size) { return base.deriveFont(Font.PLAIN, size); }

    static Font bold(float size) { return strong.deriveFont(size); }

    /** The condensed heavy face, used only for the biggest words on a screen. */
    static Font display(float size) {
        return display.deriveFont(Map.of(TextAttribute.SIZE, size, TextAttribute.TRACKING, -0.015f));
    }

    static Font mono(float size) { return new Font(mono, Font.PLAIN, 12).deriveFont(size); }

    static String hex(Color c) { return String.format("#%06x", c.getRGB() & 0xFFFFFF); }
}
