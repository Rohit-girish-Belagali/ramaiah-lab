package codelab.client.ui;

import codelab.common.Lang;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.prefs.Preferences;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import org.fife.ui.rsyntaxtextarea.*;
import org.fife.ui.rtextarea.RTextScrollPane;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;

/** The code editor: line numbers, syntax colours, light or dark, find and replace. */
final class CodeEditor extends JPanel {
    private static final Preferences PREFS = Preferences.userNodeForPackage(CodeEditor.class);

    final RSyntaxTextArea area = new RSyntaxTextArea();
    private final RTextScrollPane scroll;
    private final JPanel findBar;
    private final JTextField find = Ui.hint(new JTextField(14), "Find");
    private final JTextField replace = Ui.hint(new JTextField(14), "Replace with");
    private final JCheckBox matchCase = new JCheckBox("Match case");
    private final JLabel found = Ui.muted(" ");

    CodeEditor(boolean editable) {
        super(new BorderLayout());
        area.setCodeFoldingEnabled(true);
        area.setTabSize(4);
        area.setTabsEmulated(true);
        area.setAutoIndentEnabled(true);
        area.setAntiAliasingEnabled(true);
        area.setEditable(editable);
        area.setFadeCurrentLineHighlight(false);
        area.setMargin(new Insets(8, 8, 8, 8));
        area.getAccessibleContext().setAccessibleName("Code editor");

        scroll = new RTextScrollPane(area);
        scroll.setBorder(null);
        add(scroll);
        findBar = findBar();
        findBar.setVisible(false);
        add(findBar, BorderLayout.SOUTH);
        look();

        if (editable) {
            int menu = GraphicsEnvironment.isHeadless() ? 0 : Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
            area.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_F, menu), "codelab-find");
            area.getActionMap().put("codelab-find", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) { showFind(); }
            });
        }
        area.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { clearErrorLine(); }
            @Override public void removeUpdate(DocumentEvent e) { clearErrorLine(); }
            @Override public void changedUpdate(DocumentEvent e) {}
        });
    }

    private void clearErrorLine() {
        area.removeAllLineHighlights();
        area.setHighlightCurrentLine(area.isEditable());
    }

    boolean dark() { return PREFS.getBoolean("dark", true); }

    boolean wraps() { return PREFS.getBoolean("wrap", false); }

    void setDark(boolean on) {
        PREFS.putBoolean("dark", on);
        look();
    }

    void setWraps(boolean on) {
        PREFS.putBoolean("wrap", on);
        look();
    }

    void zoom(int step) {
        PREFS.putInt("size", Math.max(10, Math.min(24, PREFS.getInt("size", 13) + step)));
        look();
    }

    /** Applies the saved theme, text size and wrapping. */
    private void look() {
        boolean dark = dark();
        Color back = dark ? Theme.CODE_BG : Color.WHITE;
        Color text = dark ? Theme.CODE_TEXT : Theme.TEXT;
        Color line = dark ? Theme.CODE_LINE : new Color(0xF1F5F2);
        Color faint = dark ? Theme.CODE_FAINT : Theme.FAINT;
        area.setBackground(back);
        area.setForeground(text);
        area.setCaretColor(dark ? Color.WHITE : Color.BLACK);
        area.setSelectionColor(dark ? new Color(0x2C4A40) : new Color(0xCDE6DC));
        area.setCurrentLineHighlightColor(line);
        area.setHighlightCurrentLine(area.isEditable());
        area.setMatchedBracketBGColor(dark ? new Color(0x2C4A40) : new Color(0xD5EBE2));
        area.setMatchedBracketBorderColor(new Color(0x6FA390));
        area.setLineWrap(wraps());
        area.setWrapStyleWord(true);
        colourSyntax(dark);
        Font font = Theme.mono(PREFS.getInt("size", 13) + 0.5f);
        area.setFont(font);
        for (Style style : area.getSyntaxScheme().getStyles()) if (style != null) style.font = font;

        scroll.getViewport().setBackground(back);
        scroll.getGutter().setBackground(back);
        scroll.getGutter().setBorderColor(line);
        scroll.getGutter().setLineNumberColor(faint);
        scroll.getGutter().setLineNumberFont(font.deriveFont(font.getSize2D() - 1.5f));
        scroll.getGutter().setFoldBackground(back);
        scroll.getGutter().setFoldIndicatorForeground(faint);
        for (JScrollBar bar : new JScrollBar[] {scroll.getVerticalScrollBar(), scroll.getHorizontalScrollBar()}) {
            bar.setBackground(back);
            bar.putClientProperty("FlatLaf.style", dark ? "track: #101d19; thumb: #35493f" : "track: #ffffff; thumb: #cdd7d1");
        }
        setBackground(back);
        area.revalidate();
        repaint();
    }

    private void colourSyntax(boolean dark) {
        SyntaxScheme scheme = area.getSyntaxScheme();
        for (int i = 0; i < scheme.getStyleCount(); i++) {
            Style style = scheme.getStyle(i);
            if (style == null) continue;
            style.foreground = dark ? Theme.CODE_TEXT : Theme.TEXT;
            style.background = null;
        }
        paint(scheme, new Color(dark ? 0xFFD76A : 0x8A4B00), Token.RESERVED_WORD, Token.RESERVED_WORD_2,
                Token.PREPROCESSOR, Token.ANNOTATION);
        paint(scheme, new Color(dark ? 0x7FDCC0 : 0x0F766E), Token.DATA_TYPE);
        paint(scheme, new Color(dark ? 0x8CCBFF : 0x1D5FA8), Token.FUNCTION);
        paint(scheme, new Color(dark ? 0xA6E3A1 : 0x15803D), Token.LITERAL_STRING_DOUBLE_QUOTE, Token.LITERAL_CHAR,
                Token.LITERAL_BACKQUOTE);
        paint(scheme, new Color(dark ? 0xFF9E80 : 0xB3401E), Token.LITERAL_NUMBER_DECIMAL_INT,
                Token.LITERAL_NUMBER_FLOAT, Token.LITERAL_NUMBER_HEXADECIMAL, Token.LITERAL_BOOLEAN);
        paint(scheme, new Color(dark ? 0x7C9388 : 0x66756D), Token.COMMENT_EOL, Token.COMMENT_MULTILINE,
                Token.COMMENT_DOCUMENTATION, Token.COMMENT_KEYWORD, Token.COMMENT_MARKUP);
        paint(scheme, new Color(dark ? 0xB5C9C0 : 0x475A51), Token.OPERATOR, Token.SEPARATOR);
    }

    /** Highlights a line with an error and moves the cursor there. */
    void showErrorLine(int line) {
        if (line < 1 || line > area.getLineCount()) return;
        try {
            area.removeAllLineHighlights();
            area.setHighlightCurrentLine(false);
            area.addLineHighlight(line - 1, dark() ? new Color(0x5A2A2A) : new Color(0xFFE1DE));
            area.setCaretPosition(area.getLineStartOffset(line - 1));
            area.requestFocusInWindow();
        } catch (BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // Find and replace

    private JPanel findBar() {
        JButton next = Ui.secondary("Next", null);
        JButton previous = Ui.secondary("Previous", null);
        JButton one = Ui.secondary("Replace", null);
        JButton all = Ui.secondary("All", null);
        JButton close = Ui.link("Close", Theme.MUTED);
        next.addActionListener(e -> search(true, 0));
        previous.addActionListener(e -> search(false, 0));
        one.addActionListener(e -> search(true, 1));
        all.addActionListener(e -> search(true, 2));
        close.addActionListener(e -> hideFind());
        find.addActionListener(e -> search(true, 0));
        find.getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"), "hide");
        find.getActionMap().put("hide", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { hideFind(); }
        });
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        bar.setBackground(Theme.SUBTLE);
        matchCase.setOpaque(false);
        for (JComponent c : new JComponent[] {find, next, previous, replace, one, all, matchCase, found, close}) bar.add(c);
        return bar;
    }

    @Override public void doLayout() {
        // The find controls wrap onto a second row in a narrow editor.
        if (findBar != null && findBar.isVisible())
            findBar.setPreferredSize(new Dimension(getWidth(), getWidth() < 720 ? 80 : 44));
        super.doLayout();
    }

    void showFind() {
        findBar.setVisible(true);
        String selected = area.getSelectedText();
        if (selected != null && !selected.contains("\n")) find.setText(selected);
        revalidate();
        find.requestFocusInWindow();
        find.selectAll();
    }

    private void hideFind() {
        findBar.setVisible(false);
        revalidate();
        area.requestFocusInWindow();
    }

    /** @param replacing 0 to only find, 1 to replace one match, 2 to replace all */
    private void search(boolean forward, int replacing) {
        if (find.getText().isEmpty()) return;
        SearchContext context = new SearchContext(find.getText(), matchCase.isSelected());
        context.setReplaceWith(replace.getText());
        context.setSearchForward(forward);
        context.setSearchWrap(true);
        context.setMarkAll(false);
        if (replacing == 2 && area.isEditable()) {
            found.setText(SearchEngine.replaceAll(area, context).getCount() + " replaced");
        } else if (replacing == 1 && area.isEditable()) {
            found.setText(SearchEngine.replace(area, context).wasFound() ? " " : "No more matches");
        } else {
            found.setText(SearchEngine.find(area, context).wasFound() ? " " : "Not found");
        }
    }

    private static void paint(SyntaxScheme scheme, Color color, int... tokens) {
        for (int token : tokens) scheme.getStyle(token).foreground = color;
    }

    void language(Lang lang) {
        area.setSyntaxEditingStyle(switch (lang) {
            case JAVA -> SyntaxConstants.SYNTAX_STYLE_JAVA;
            case PYTHON -> SyntaxConstants.SYNTAX_STYLE_PYTHON;
            case C -> SyntaxConstants.SYNTAX_STYLE_C;
            case CPP -> SyntaxConstants.SYNTAX_STYLE_CPLUSPLUS;
            case JAVASCRIPT -> SyntaxConstants.SYNTAX_STYLE_JAVASCRIPT;
        });
    }

    String code() { return area.getText(); }

    /** Replaces the whole program and clears undo history. */
    void load(String code) {
        area.setText(code);
        area.setCaretPosition(0);
        area.discardAllEdits();
    }
}
