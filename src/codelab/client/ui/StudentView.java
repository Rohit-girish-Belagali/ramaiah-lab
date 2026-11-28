package codelab.client.ui;

import codelab.common.J;
import codelab.common.Json;
import java.awt.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.swing.*;

/** The student's side: home page, one workspace per assignment, and a free playground. */
final class StudentView extends JPanel implements AutoCloseable {
    private static final String HOME = "home";
    private static final String PLAYGROUND = "playground";

    private final Session session;
    private final Sidebar sidebar;
    private final JPanel content = Ui.panel(new BorderLayout());
    private List<J> assignments = List.of();
    private WorkspacePanel workspace;
    private String current = HOME;
    private final Timer refresher;

    StudentView(Session session) {
        super(new BorderLayout());
        this.session = session;
        setBackground(Theme.CANVAS);
        sidebar = new Sidebar(session, 244);
        add(sidebar, BorderLayout.WEST);
        add(content);
        content.add(Ui.emptyState(Glyph.Shape.REFRESH, "Loading your assignments…", ""));
        reload(true);
        // New assignments and teacher marks appear without signing in again.
        refresher = new Timer(30_000, e -> reload(false));
        refresher.start();
    }

    void reload(boolean showPage) {
        session.call(this, "assignments", Json.map(), reply -> {
            assignments = reply.list("assignments");
            fillSidebar();
            if (showPage || current.equals(HOME)) openHome();
        });
    }

    private void fillSidebar() {
        sidebar.clear();
        sidebar.item(HOME, Glyph.Shape.HOME, "Home", this::openHome);
        sidebar.item(PLAYGROUND, Glyph.Shape.CODE, "Playground", this::openPlayground);
        grouped().forEach((classroom, list) -> {
            sidebar.section(classroom);
            for (J a : list) {
                Status s = Status.of(a);
                sidebar.entry(a.str("id"), a.str("title"), s.detail(), s.dot(), () -> open(a.str("id")));
            }
        });
        sidebar.activate(current);
        sidebar.refresh();
    }

    /** How one assignment stands for this student. */
    record Status(String label, String detail, Pill.Tone tone, Color dot) {
        static Status of(J a) {
            if (a.has("submissionId")) {
                if (!a.bool("judged")) return new Status("Checking", "Being checked…", Pill.Tone.INFO, Theme.BOARD_MUTED);
                int marks = a.integer("final");
                String detail = marks < 0 ? "Submitted · awaiting review" : "Submitted · " + marks + " / 100";
                return new Status(a.bool("late") ? "Submitted late" : "Submitted", detail, Pill.Tone.GOOD, new Color(0x5BD197));
            }
            long due = a.num("dueAt");
            boolean closed = due > 0 && due < System.currentTimeMillis();
            if (closed && !a.bool("allowLate")) return new Status("Missed", "Missed", Pill.Tone.BAD, new Color(0xFF8A7E));
            if (closed) return new Status("Overdue", "Overdue · late work accepted", Pill.Tone.BAD, new Color(0xFF8A7E));
            return new Status("To do", Ui.dueText(due), Pill.Tone.WARN, Theme.HIGHLIGHT);
        }
    }

    private void leaveWorkspace() {
        if (workspace != null) workspace.close();
        workspace = null;
    }

    private void show(JComponent page, String key) {
        current = key;
        content.removeAll();
        content.add(page);
        sidebar.activate(key);
        content.revalidate();
        content.repaint();
    }

    void openHome() {
        leaveWorkspace();
        show(homePage(), HOME);
    }

    void openPlayground() {
        leaveWorkspace();
        workspace = new WorkspacePanel(session, null, () -> {});
        show(workspace, PLAYGROUND);
    }

    void open(String assignmentId) {
        if (assignmentId.equals(current)) return;
        session.call(this, "assignment", Json.map("id", assignmentId), assignment -> {
            leaveWorkspace();
            workspace = new WorkspacePanel(session, assignment, () -> reload(false));
            show(workspace, assignmentId);
        });
    }

    WorkspacePanel workspace() { return workspace; }

    List<J> assignments() { return assignments; }

    private Map<String, List<J>> grouped() {
        return assignments.stream().collect(Collectors.groupingBy(a -> a.str("classroom"),
                LinkedHashMap::new, Collectors.toList()));
    }

    private static boolean open(J a) {
        String label = Status.of(a).label();
        return label.equals("To do") || label.equals("Overdue");
    }

    private JComponent homePage() {
        Ui.Stack page = Ui.stack(14);
        page.setBorder(Ui.pad(30, 34, 30, 34));
        List<J> todo = assignments.stream().filter(StudentView::open)
                .sorted(java.util.Comparator.comparingLong(a -> a.num("dueAt") == 0 ? Long.MAX_VALUE : a.num("dueAt"))).toList();
        page.put(nextUp(todo));
        if (assignments.isEmpty())
            page.put(Ui.emptyState(Glyph.Shape.LIST, "No assignments yet", "They appear here when your teacher adds them."), 30);
        grouped().forEach((classroom, list) -> {
            page.put(Ui.text(classroom, Theme.bold(17), Theme.TEXT), 28);
            Card card = new Card(new BorderLayout(), 0);
            Ui.Stack rows = Ui.stack(0);
            for (int i = 0; i < list.size(); i++) rows.put(homeRow(list.get(i), i > 0), 0);
            card.add(rows);
            page.put(card, 10);
        });
        JPanel holder = new JPanel(new BorderLayout());
        holder.setBackground(Theme.CANVAS);
        holder.add(Ui.scroll(page));
        return holder;
    }

    /** The one thing to do now, on the board. */
    private JComponent nextUp(List<J> todo) {
        Card board = new Card(new BorderLayout(), 28) {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = Ui.smooth(graphics);
                // Three screens: finished work, the next program, and one waiting.
                double h = getHeight() * 0.62, w = h * 1.12;
                double x = getWidth() - w * 1.95 - 30, y = getHeight() - h - 24;
                if (x > getWidth() * 0.5) {
                    Screen.paint(g, x - w * 0.42, y + h * 0.28, w * 0.7, h * 0.72, Theme.CHALK, Theme.BOARD_LIGHT,
                            new Color(0xD5E6DC), 1, 4, Screen.Mark.TICK, Theme.ACCENT);
                    Screen.paint(g, x + w * 1.27, y + h * 0.28, w * 0.7, h * 0.72, Theme.BOARD_DEEP, Theme.BOARD_LIGHT,
                            new Color(0x7FB9A4), 0.4, 9, Screen.Mark.NONE, null);
                    Screen.paint(g, x + w * 0.31, y, w * 0.94, h, todo.isEmpty() ? Theme.CHALK : Theme.HIGHLIGHT, Theme.CHALK,
                            Theme.TEXT, todo.isEmpty() ? 0 : 0.7, 17, todo.isEmpty() ? Screen.Mark.TICK : Screen.Mark.NONE, Theme.ACCENT);
                }
                g.dispose();
            }
        };
        board.colors(Theme.BOARD, Theme.BOARD);
        String first = session.user.str("name").split("\\s+")[0];
        var average = assignments.stream().filter(a -> a.has("final") && a.integer("final") >= 0)
                .mapToInt(a -> a.integer("final")).average();
        String summary = todo.isEmpty() ? "hey " + first + ", everything's handed in"
                : "hey " + first + ", " + todo.size() + " to hand in. next up:";
        Ui.Stack words = Ui.stack(0);
        words.put(Ui.text(summary, Theme.font(15), Theme.BOARD_MUTED));
        words.put(new Headline(todo.isEmpty() ? "all done, W" : todo.get(0).str("title"), 46, Theme.CHALK, false), 2);
        String detail = todo.isEmpty() ? "Try out an idea in the playground." : Status.of(todo.get(0)).label().equals("Overdue")
                ? "Overdue. Late work is still accepted." : Ui.dueText(todo.get(0).num("dueAt"));
        if (average.isPresent()) detail += "   ·   Your average so far is " + Math.round(average.getAsDouble()) + " out of 100";
        words.put(Ui.text(detail, Theme.font(15), new Color(0xD3E6DD)), 4);
        JButton go = Ui.highlight(todo.isEmpty() ? "open the playground" : "lock in");
        go.addActionListener(e -> {
            if (todo.isEmpty()) openPlayground();
            else open(todo.get(0).str("id"));
        });
        JPanel action = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        action.add(go);
        words.put(action, 20);
        board.add(words);
        return board;
    }

    private JComponent homeRow(J a, boolean line) {
        Status status = Status.of(a);
        JPanel row = Ui.panel(new BorderLayout(16, 0));
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(line ? 1 : 0, 0, 0, 0, Theme.BORDER), Ui.pad(16, 20, 16, 18)));
        JPanel words = Ui.panel(new GridLayout(2, 1, 0, 3));
        words.add(Ui.text(a.str("title"), Theme.bold(15.5f), Theme.TEXT));
        String languages = a.bool("gui") ? "Java Swing" : a.strings("languages").size() > 2
                ? "Any of " + a.strings("languages").size() + " languages"
                : String.join(", ", a.strings("languages").stream().map(session::label).toList());
        words.add(Ui.muted(Ui.dueText(a.num("dueAt")) + "   ·   " + languages));
        row.add(words);
        boolean scored = a.has("final") && a.integer("final") >= 0;
        JLabel marks = Ui.text(scored ? a.integer("final") + " / 100" : "", Theme.bold(15), Theme.TEXT);
        JButton button = Ui.secondary(a.has("submissionId") ? "View" : "Start", null);
        button.addActionListener(e -> open(a.str("id")));
        JPanel right = Ui.panel(new GridBagLayout());
        right.add(Ui.row(18, marks, new Pill(status.label(), status.tone()), button));
        row.add(right, BorderLayout.EAST);
        return row;
    }

    void saveNow() {
        if (workspace != null) workspace.saveNow();
    }

    @Override public void close() {
        refresher.stop();
        if (workspace != null) workspace.stopTimers();
    }
}
