package codelab.client.ui;

import codelab.common.J;
import codelab.common.Json;
import codelab.common.Lang;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Where students read the problem, write code, run it and submit. With no assignment it is the playground. */
final class WorkspacePanel extends JPanel {
    private static final long POLL_MILLIS = 350;

    private final Session session;
    private final J assignment;
    private final String assignmentId;
    private final Runnable onSubmitted;

    private final CodeEditor editor = new CodeEditor(true);
    private final JComboBox<String> language = new JComboBox<>();
    private final List<String> languageIds = new ArrayList<>();
    private final JLabel saved = Ui.text(" ", Theme.font(12), Theme.FAINT);
    private final TerminalPanel terminal;
    private String pendingCode;
    private final Ui.Stack results = Ui.stack(8);
    private final Ui.Stack history = Ui.stack(8);
    private final JTabbedPane console = new JTabbedPane();
    private final JTabbedPane left = new JTabbedPane();
    private final List<JButton> actions = new ArrayList<>();
    private final Timer autosave = new Timer(1200, e -> saveNow());

    private String loadedLanguage = "";
    private boolean loading;
    private boolean dirty;
    private volatile boolean closed;

    WorkspacePanel(Session session, J assignment, Runnable onSubmitted) {
        super(new BorderLayout(0, 14));
        this.session = session;
        this.assignment = assignment;
        this.assignmentId = assignment == null ? "" : assignment.str("id");
        this.onSubmitted = onSubmitted;
        setBackground(Theme.CANVAS);
        setBorder(Ui.pad(18, 20, 18, 20));
        autosave.setRepeats(false);
        terminal = new TerminalPanel(session, editor::showErrorLine);

        List<String> allowed = assignment == null ? List.copyOf(session.languages.keySet())
                : assignment.strings("languages").stream().filter(session.languages::containsKey).toList();
        allowed.forEach(id -> {
            languageIds.add(id);
            language.addItem(session.label(id));
        });

        add(header(), BorderLayout.NORTH);
        JSplitPane code = split(JSplitPane.VERTICAL_SPLIT, editorCard(), consoleCard(), 0.58);
        if (assignment == null) add(code);
        else {
            JSplitPane main = split(JSplitPane.HORIZONTAL_SPLIT, problemCard(), code, 0.34);
            main.setResizeWeight(0.25);
            // The problem text takes about a third, so the editor keeps enough room in a small window.
            main.addComponentListener(new ComponentAdapter() {
                private boolean placed;

                @Override public void componentResized(ComponentEvent e) {
                    if (placed || main.getWidth() == 0) return;
                    placed = true;
                    main.setDividerLocation(Math.max(250, Math.min(390, (int) (main.getWidth() * 0.34))));
                }
            });
            main.setDividerLocation(390);
            add(main);
        }
        editor.area.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { edited(); }
            @Override public void removeUpdate(DocumentEvent e) { edited(); }
            @Override public void changedUpdate(DocumentEvent e) {}
        });
        language.addActionListener(e -> switchLanguage());
        shortcut(KeyEvent.VK_ENTER, 0, this::runCode);
        shortcut(KeyEvent.VK_S, 0, this::saveNow);

        results.put(Ui.muted("Check samples, or submit, to see test results here."));
        if (!languageIds.isEmpty()) switchLanguage();
        if (assignment != null) {
            loadHistory(true);
        }
    }

    private static JSplitPane split(int direction, JComponent first, JComponent second, double weight) {
        JSplitPane s = new JSplitPane(direction, first, second);
        s.setOpaque(false);
        s.setBorder(null);
        s.setDividerSize(12);
        s.setResizeWeight(weight);
        s.setContinuousLayout(true);
        return s;
    }

    private void shortcut(int key, int extra, Runnable action) {
        int menu = GraphicsEnvironment.isHeadless() ? 0 : Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        KeyStroke stroke = KeyStroke.getKeyStroke(key, menu | extra);
        editor.area.getInputMap().put(stroke, stroke.toString());
        editor.area.getActionMap().put(stroke.toString(), new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }

    private JComponent header() {
        JPanel header = Ui.panel(new BorderLayout(16, 0));
        JPanel words = Ui.panel(new GridLayout(2, 1, 0, 4));
        words.add(Ui.text(assignment == null ? "Playground" : assignment.str("title"), Theme.bold(20), Theme.TEXT));
        String detail = "Try anything here. Nothing is graded.";
        if (assignment != null) {
            long due = assignment.num("dueAt");
            detail = Ui.dueText(due) + (due == 0 ? "" : assignment.bool("allowLate")
                    ? "   ·   late work is marked late" : "   ·   late work not accepted")
                    + "   ·   " + (assignment.bool("gui") ? "Swing GUI, reviewed by your teacher"
                    : assignment.integer("testCount") + " tests");
        }
        words.add(Ui.muted(detail));
        header.add(words);

        JButton run = Ui.secondary("Run", Glyph.Shape.PLAY);
        run.setToolTipText("Run in the live terminal (⌘/Ctrl + Enter)");
        run.addActionListener(e -> runCode());
        actions.add(run);
        JPanel buttons = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        if (assignment == null || !assignment.bool("gui")) buttons.add(run);
        if (assignment != null) {
            JButton check = Ui.secondary(assignment.bool("gui") ? "Check compile" : "Check samples", Glyph.Shape.CHECK);
            check.addActionListener(e -> judge("check"));
            JButton submit = Ui.primary("Submit", Glyph.Shape.SEND);
            submit.addActionListener(e -> confirmSubmit());
            actions.add(check);
            actions.add(submit);
            buttons.add(check);
            buttons.add(submit);
        }
        header.add(buttons, BorderLayout.EAST);
        return header;
    }

    private JComponent editorCard() {
        Card card = new Card(new BorderLayout(), 1);
        JPanel bar = Ui.panel(new BorderLayout(10, 0));
        bar.setBorder(Ui.pad(8, 12, 8, 12));
        language.setMaximumSize(new Dimension(130, 30));
        language.setPreferredSize(new Dimension(122, 30));
        saved.setPreferredSize(new Dimension(104, 20));
        saved.setMaximumSize(new Dimension(104, 20));
        saved.setMinimumSize(new Dimension(0, 20));
        bar.add(Ui.row(12, language, saved), BorderLayout.WEST);
        JButton findButton = Ui.link("Find", Theme.TEXT);
        findButton.setToolTipText("Find and replace (⌘/Ctrl + F)");
        findButton.addActionListener(e -> editor.showFind());
        JButton smaller = Ui.link("A−", Theme.TEXT);
        smaller.setToolTipText("Smaller text");
        smaller.addActionListener(e -> editor.zoom(-1));
        JButton bigger = Ui.link("A+", Theme.TEXT);
        bigger.setToolTipText("Bigger text");
        bigger.addActionListener(e -> editor.zoom(1));
        JButton view = Ui.link("View ▾", Theme.TEXT);
        view.addActionListener(e -> popup(view, viewMenu()));
        JButton file = Ui.link("File ▾", Theme.TEXT);
        file.addActionListener(e -> popup(file, fileMenu()));
        List<Component> tools = new ArrayList<>(List.of(findButton, smaller, bigger, view, file));
        if (assignment == null) {
            JButton examples = Ui.link("Examples ▾", Theme.ACCENT);
            examples.addActionListener(e -> popup(examples, exampleMenu()));
            tools.add(examples);
        }
        bar.add(Ui.row(10, tools.toArray(Component[]::new)), BorderLayout.EAST);
        card.add(bar, BorderLayout.NORTH);
        card.add(editor);
        card.setMinimumSize(new Dimension(300, 200));
        return card;
    }

    private JComponent consoleCard() {
        results.setBorder(Ui.pad(12, 14, 12, 14));
        console.addTab("Terminal", terminal);
        if (assignment != null) console.addTab("Test results", Ui.scroll(results));
        Card card = new Card(new BorderLayout(), 4);
        card.add(console);
        card.setMinimumSize(new Dimension(300, 190));
        return card;
    }

    // Menus

    private static void popup(Component under, JPopupMenu menu) { menu.show(under, 0, under.getHeight()); }

    private static JMenuItem item(String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> action.run());
        return item;
    }

    private JPopupMenu viewMenu() {
        JPopupMenu menu = new JPopupMenu();
        JCheckBoxMenuItem dark = new JCheckBoxMenuItem("Dark editor", editor.dark());
        dark.addActionListener(e -> editor.setDark(dark.isSelected()));
        JCheckBoxMenuItem wrap = new JCheckBoxMenuItem("Wrap long lines", editor.wraps());
        wrap.addActionListener(e -> editor.setWraps(wrap.isSelected()));
        menu.add(dark);
        menu.add(wrap);
        return menu;
    }

    private JPopupMenu fileMenu() {
        JPopupMenu menu = new JPopupMenu();
        menu.add(item("Open a file from this computer…", this::openFile));
        menu.add(item("Download as a file…", this::downloadFile));
        menu.addSeparator();
        menu.add(item("Save to My programs…", this::saveSnippet));
        menu.add(item("Open My programs…", this::openSnippets));
        menu.addSeparator();
        menu.add(item("Reset to starter code", () -> replaceCode(session.starter(selectedLanguage()))));
        return menu;
    }

    private JPopupMenu exampleMenu() {
        JPopupMenu menu = new JPopupMenu();
        Examples.of(Lang.valueOf(selectedLanguage()))
                .forEach((name, code) -> menu.add(item(name, () -> replaceCode(code))));
        return menu;
    }

    /** Asks before throwing away code the student has written. The change can be undone. */
    private boolean mayReplace() {
        String now = editor.code().strip();
        return now.isEmpty() || now.equals(session.starter(selectedLanguage()).strip())
                || JOptionPane.showConfirmDialog(this, "Replace the code in the editor? (You can undo this.)",
                "Replace code", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION;
    }

    private void replaceCode(String code) {
        if (!loading && mayReplace()) editor.area.setText(code);
    }

    private static String extension(Lang lang) {
        return switch (lang) {
            case JAVA -> "java";
            case PYTHON -> "py";
            case C -> "c";
            case CPP -> "cpp";
            case JAVASCRIPT -> "js";
        };
    }

    private void openFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Source files", "java", "py", "c", "cpp", "cc", "js", "txt"));
        if (loading || chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.nio.file.Path path = chooser.getSelectedFile().toPath();
        try {
            if (Files.size(path) > 40_000) {
                Toast.show(this, "That file is too large (limit 40,000 characters).", true);
                return;
            }
            replaceCode(Files.readString(path));
        } catch (IOException e) {
            Toast.show(this, "That file could not be read as text.", true);
        }
    }

    private void downloadFile() {
        Lang lang = Lang.valueOf(selectedLanguage());
        String name = lang == Lang.JAVA ? javaName(editor.code()) : "main";
        File target = Files2.chooseSave(this, name + "." + extension(lang));
        if (target == null) return;
        try {
            Files.writeString(target.toPath(), editor.code());
            Toast.show(this, "Saved " + target.getName(), false);
        } catch (IOException e) {
            Toast.show(this, "Could not save the file.", true);
        }
    }

    private static String javaName(String code) {
        var match = java.util.regex.Pattern.compile("\\bpublic\\s+(?:final\\s+)?class\\s+(\\w+)").matcher(code);
        return match.find() ? match.group(1) : "Main";
    }

    private void saveSnippet() {
        String name = JOptionPane.showInputDialog(this, "Name this program (the same name replaces the old one):",
                "Save to My programs", JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) return;
        session.call(this, "saveSnippet", Json.map("name", name, "language", selectedLanguage(), "code", editor.code()),
                ok -> Toast.show(this, "Saved to My programs", false));
    }

    private void openSnippets() {
        session.call(this, "snippets", Json.map(), reply -> {
            List<J> programs = reply.list("snippets");
            if (programs.isEmpty()) {
                Toast.show(this, "You have not saved any program yet.", true);
                return;
            }
            DefaultListModel<String> names = new DefaultListModel<>();
            programs.forEach(p -> names.addElement(p.str("name") + "   (" + session.label(p.str("language")) + ")"));
            JList<String> list = new JList<>(names);
            list.setSelectedIndex(0);
            list.setVisibleRowCount(10);
            Object[] choices = {"Open", "Delete", "Cancel"};
            int picked = JOptionPane.showOptionDialog(this, new JScrollPane(list), "My programs",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
            int index = list.getSelectedIndex();
            if (index < 0) return;
            J program = programs.get(index);
            if (picked == 0) loadProgram(program.str("language"), program.str("code"));
            if (picked == 1 && JOptionPane.showConfirmDialog(this, "Delete \"" + program.str("name") + "\"?",
                    "Delete program", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION)
                session.call(this, "deleteSnippet", Json.map("id", program.str("id")),
                        ok -> Toast.show(this, "Deleted", false));
        });
    }

    private void loadProgram(String languageId, String code) {
        int index = languageIds.indexOf(languageId);
        if (index < 0) {
            Toast.show(this, session.label(languageId) + " is not allowed for this assignment.", true);
        } else if (languageId.equals(loadedLanguage)) {
            replaceCode(code);
        } else {
            // Loaded after the language switch has finished, so the old draft cannot overwrite it.
            pendingCode = code;
            language.setSelectedIndex(index);
        }
    }

    private JComponent problemCard() {
        Ui.Stack problem = Ui.stack(8);
        problem.setBorder(Ui.pad(16, 16, 16, 16));
        problem.put(Ui.paragraph(assignment.str("description"), Theme.font(13.5f), Theme.TEXT));
        int number = 1;
        for (J test : assignment.list("tests")) {
            problem.put(Ui.heading("Example " + number++), 18);
            problem.put(Ui.caps("Input", Theme.MUTED), 6).put(Ui.codeBlock(test.str("input")), 4);
            problem.put(Ui.caps("Expected output", Theme.MUTED), 8).put(Ui.codeBlock(test.str("expected")), 4);
        }
        history.setBorder(Ui.pad(14, 14, 14, 14));
        history.put(Ui.muted("Loading…"));
        left.addTab("Problem", Ui.scroll(problem));
        left.addTab("My submissions", Ui.scroll(history));
        Card card = new Card(new BorderLayout(), 4);
        card.add(left);
        card.setMinimumSize(new Dimension(250, 200));
        return card;
    }

    private String selectedLanguage() { return languageIds.get(Math.max(0, language.getSelectedIndex())); }

    private void switchLanguage() {
        String next = selectedLanguage();
        if (next.equals(loadedLanguage)) return;
        saveNow();
        loadedLanguage = next;
        loading = true;
        editor.language(Lang.valueOf(next));
        editor.load("");
        editor.area.setEditable(false);
        saved.setText("Loading…");
        Session.background(() -> session.api.call("draft", "assignmentId", assignmentId, "language", next), draft -> {
            if (!next.equals(loadedLanguage)) return;
            editor.load(draft.bool("found") ? draft.str("code") : session.starter(next));
            editor.area.setEditable(true);
            loading = false;
            dirty = false;
            saved.setText(draft.bool("found") ? "Draft restored" : " ");
            if (pendingCode != null) {
                editor.area.setText(pendingCode);
                pendingCode = null;
            }
        }, error -> session.report(this, error));
    }

    private void edited() {
        if (loading) return;
        dirty = true;
        saved.setText("Editing…");
        autosave.restart();
    }

    void saveNow() {
        autosave.stop();
        if (!dirty || loading || loadedLanguage.isEmpty()) return;
        dirty = false;
        Map<String, Object> body = Json.map("assignmentId", assignmentId, "language", loadedLanguage, "code", editor.code());
        Session.background(() -> session.api.call("saveDraft", body), ok -> saved.setText("Draft saved"), error -> {
            dirty = true;
            saved.setText("Not saved: " + error.getMessage());
        });
    }

    void stopTimers() {
        closed = true;
        autosave.stop();
        terminal.close();
    }

    void close() {
        saveNow();
        stopTimers();
    }

    private Map<String, Object> request() {
        return Json.map("assignmentId", assignmentId, "language", selectedLanguage(), "code", editor.code());
    }

    private void runCode() {
        if (loading || assignment != null && assignment.bool("gui") || !actions.stream().allMatch(Component::isEnabled)) return;
        console.setSelectedIndex(0);
        terminal.run(Lang.valueOf(selectedLanguage()), editor.code(), () -> {});
    }

    TerminalPanel terminal() { return terminal; }

    void runForTest() { runCode(); }

    void setLanguageForTest(String id) { language.setSelectedIndex(languageIds.indexOf(id)); }

    void scrollResultsForTest(int pixels) {
        if (SwingUtilities.getAncestorOfClass(JScrollPane.class, results) instanceof JScrollPane pane)
            pane.getVerticalScrollBar().setValue(pixels);
    }

    private void judge(String operation) {
        if (loading) return;
        boolean submitting = operation.equals("submit");
        start(operation, request(), results, 1, result -> {
            if (submitting) {
                showSubmission(result);
                loadHistory(false);
                onSubmitted.run();
                Toast.show(this, "Submitted. Your latest submission is the one that counts.", false);
            } else {
                ResultsView.tests(results, result, Lang.valueOf(selectedLanguage()), editor::showErrorLine);
                results.put(Ui.muted("This was only a check of the samples. Press Submit to hand in your work."), 12);
            }
        });
    }

    private void confirmSubmit() {
        boolean again = history.getClientProperty("count") instanceof Integer n && n > 0;
        String question = again ? "Submit again? This new submission replaces your previous one for marks."
                : "Submit this program?";
        if (JOptionPane.showConfirmDialog(this, question, "Submit", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION) judge("submit");
    }

    /** Submits without asking. Used by the screenshot tool. */
    void submitForTest() { judge("submit"); }

    void setCodeForTest(String code) { editor.area.setText(code); }

    boolean ready() { return !loading && actions.stream().allMatch(Component::isEnabled); }

    private void showSubmission(J submission) {
        results.clear();
        Lang lang = Lang.valueOf(submission.has("language") ? submission.str("language") : selectedLanguage());
        if (!submission.bool("judged")) {
            ResultsView.tests(results, submission, lang, editor::showErrorLine);
            return;
        }
        results.put(ResultsView.score(submission));
        ResultsView.teacherComment(results, submission);
        Ui.Stack tests = Ui.stack(8);
        ResultsView.tests(tests, submission.obj("result"), lang, editor::showErrorLine);
        results.put(tests, 14);
        ResultsView.quality(results, submission.obj("quality"));
    }

    private interface Show { void result(J result); }

    /** Sends a job to the server, then checks on it until it finishes. */
    private void start(String operation, Map<String, Object> body, Ui.Stack target, int tab, Show show) {
        actions.forEach(b -> b.setEnabled(false));
        console.setSelectedIndex(tab);
        JLabel progress = Ui.muted("Sending your code…");
        JProgressBar bar = new JProgressBar();
        bar.setIndeterminate(true);
        target.clear();
        target.put(progress).put(bar, 10);
        refresh(target);
        Session.background(() -> {
            String jobId = session.api.call(operation, body).str("jobId");
            long deadline = System.currentTimeMillis() + 10 * 60_000;
            while (!closed && System.currentTimeMillis() < deadline) {
                J job = session.api.call("job", "jobId", jobId);
                if (job.str("state").equals("DONE")) return job.obj("result");
                long ahead = job.num("ahead");
                String words = job.str("state").equals("RUNNING") ? "Compiling and running…"
                        : "Waiting in line" + (ahead > 0 ? " · " + ahead + " ahead of you" : "…");
                SwingUtilities.invokeLater(() -> progress.setText(words));
                Thread.sleep(POLL_MILLIS);
            }
            return J.of(Json.map("verdict", "SYSTEM_ERROR", "compileOutput", "Stopped waiting for the result."));
        }, result -> {
            actions.forEach(b -> b.setEnabled(true));
            target.clear();
            show.result(result);
            refresh(target);
        }, error -> {
            actions.forEach(b -> b.setEnabled(true));
            target.clear();
            target.put(Ui.paragraph(error.getMessage(), Theme.font(13), Theme.BAD));
            refresh(target);
            session.report(this, error);
        });
    }

    private static void refresh(JComponent c) {
        c.revalidate();
        c.repaint();
    }

    private void loadHistory(boolean showLatest) {
        session.call(this, "history", Json.map("assignmentId", assignmentId), reply -> {
            List<J> list = reply.list("submissions");
            history.clear();
            history.putClientProperty("count", list.size());
            left.setTitleAt(1, list.isEmpty() ? "My submissions" : "My submissions (" + list.size() + ")");
            if (list.isEmpty()) history.put(Ui.muted("Nothing submitted yet."));
            for (int i = 0; i < list.size(); i++) history.put(historyRow(list.get(i), i == 0), 8);
            if (showLatest && !list.isEmpty() && list.get(0).bool("judged")) {
                showSubmission(list.get(0));
                console.setSelectedIndex(1);
            }
            refresh(history);
            refresh(results);
        });
    }

    private JComponent historyRow(J submission, boolean latest) {
        Card card = new Card(new BorderLayout(12, 8), 12);
        card.add(new ScoreRing(submission.integer("final"), 44), BorderLayout.WEST);
        JPanel words = Ui.panel(new GridLayout(2, 1, 0, 2));
        words.add(Ui.heading(Ui.when(submission.num("submittedAt"))));
        J result = submission.obj("result");
        words.add(Ui.muted(session.label(submission.str("language")) + (!submission.bool("judged") ? " · being checked"
                : result.integer("total") > 0 ? " · " + result.integer("passed") + "/" + result.integer("total") + " tests" : "")));
        card.add(words);
        JButton view = Ui.link("View results", Theme.ACCENT);
        view.addActionListener(e -> {
            showSubmission(submission);
            console.setSelectedIndex(1);
            refresh(results);
        });
        JPanel foot = Ui.panel(new BorderLayout());
        JPanel pills = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        if (latest) pills.add(new Pill("Counts for marks", Pill.Tone.INFO));
        if (submission.bool("late")) pills.add(new Pill("Late", Pill.Tone.WARN));
        foot.add(pills);
        foot.add(view, BorderLayout.EAST);
        card.add(foot, BorderLayout.SOUTH);
        return card;
    }
}
