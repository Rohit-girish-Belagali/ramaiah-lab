package codelab.client.ui;

import codelab.client.Sheets;
import codelab.common.J;
import codelab.common.Json;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Live view of one assignment: who has submitted, how they did, the best answers and similar code. */
final class DashboardPanel extends JPanel {
    private static final int REFRESH_MILLIS = 5000;

    private enum Filter {
        ALL("All", r -> true),
        SUBMITTED("Submitted", r -> r.bool("submitted")),
        MISSING("Not submitted", r -> !r.bool("submitted")),
        LATE("Late", r -> r.bool("late")),
        FLAGGED("Similar code", r -> r.integer("similarity") > 0);

        final String label;
        final Predicate<J> keeps;

        Filter(String label, Predicate<J> keeps) {
            this.label = label;
            this.keeps = keeps;
        }
    }

    private final TeacherView teacher;
    private final Session session;
    private final JComboBox<String> rooms = new JComboBox<>();
    private final List<String> roomIds = new ArrayList<>();
    private final JComboBox<String> chooser = new JComboBox<>();
    private final List<String> ids = new ArrayList<>();
    private final JLabel handedIn = new Headline("–", 56, Theme.TEXT, false);
    private final JLabel handedInOf = Ui.text(" ", Theme.bold(14), Theme.TEXT);
    private final Ui.Stack facts = Ui.stack(3);
    private final JPanel legend = Ui.panel(new FlowLayout(FlowLayout.LEADING, 12, 0));
    private final SeatMap seats = new SeatMap(this::openSubmission);
    private final Map<Filter, JToggleButton> chips = new EnumMap<>(Filter.class);
    private final JTextField search = Ui.hint(new JTextField(16), "Search name or roll no.");
    private final DataTable<J> students;
    private final DataTable<J> best;
    private final DataTable<J> similar;
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel count = Ui.muted(" ");
    private final Timer timer = new Timer(REFRESH_MILLIS, e -> refresh());

    private Filter filter = Filter.ALL;
    private J board = J.of(null);
    private String shownBoard = "";
    private boolean filling;

    DashboardPanel(TeacherView teacher, Session session) {
        super(new BorderLayout(0, 16));
        this.teacher = teacher;
        this.session = session;
        setBackground(Theme.CANVAS);
        setBorder(Ui.pad(20, 24, 20, 24));

        students = new DataTable<>(List.of(
                new DataTable.Column<>("Roll number", 105, r -> DataTable.Cell.of(r.str("username"))),
                new DataTable.Column<>("Student", 150, r -> DataTable.Cell.strong(r.str("name"), r.str("name"))),
                new DataTable.Column<>("Status", 165, DashboardPanel::status),
                new DataTable.Column<>("Tests passed", 130, DashboardPanel::tests),
                new DataTable.Column<>("Language", 90, r -> text(r, r.bool("submitted") ? session.label(r.str("language")) : "")),
                new DataTable.Column<>("Submitted at", 125, r -> r.bool("submitted")
                        ? DataTable.Cell.of(Ui.when(r.num("submittedAt")), r.num("submittedAt")) : DataTable.Cell.quiet("—", 0L)),
                new DataTable.Column<>("Similarity", 90, r -> r.integer("similarity") > 0
                        ? DataTable.Cell.pill(r.integer("similarity") + "%", Pill.Tone.BAD, r.integer("similarity"))
                        : DataTable.Cell.quiet("—", 0)),
                new DataTable.Column<>("Marks", 70, DashboardPanel::marks)));
        best = new DataTable<>(List.of(
                new DataTable.Column<>("Rank", 55, r -> DataTable.Cell.strong("#" + r.integer("rank"), r.integer("rank"))),
                new DataTable.Column<>("Student", 170, r -> DataTable.Cell.strong(r.str("name"), r.str("name"))),
                new DataTable.Column<>("Marks", 70, DashboardPanel::marks),
                new DataTable.Column<>("Tests passed", 130, DashboardPanel::tests),
                new DataTable.Column<>("Quality (of 20)", 110, r -> DataTable.Cell.of(
                        Integer.toString(r.integer("quality")), r.integer("quality"))),
                new DataTable.Column<>("Run time", 90, r -> DataTable.Cell.of(r.num("millis") + " ms", r.num("millis"))),
                new DataTable.Column<>("Language", 95, r -> DataTable.Cell.of(session.label(r.str("language"))))));
        similar = new DataTable<>(List.of(
                new DataTable.Column<>("Match", 80, p -> DataTable.Cell.pill(p.integer("percent") + "%",
                        Pill.Tone.BAD, p.integer("percent"))),
                new DataTable.Column<>("First student", 240, p -> DataTable.Cell.strong(p.str("firstName"), p.str("firstName"))),
                new DataTable.Column<>("Second student", 240, p -> DataTable.Cell.strong(p.str("secondName"), p.str("secondName"))),
                new DataTable.Column<>("Language", 100, p -> DataTable.Cell.of(session.label(p.str("language"))))));

        onOpen(students, () -> openSubmission(students.selected()));
        onOpen(best, () -> openSubmission(best.selected()));
        onOpen(similar, () -> {
            J pair = similar.selected();
            if (pair != null) CompareDialog.open(session, this, pair);
        });

        JPanel top = Ui.panel(new BorderLayout(0, 16));
        top.add(header(), BorderLayout.NORTH);
        top.add(roomCard());
        add(top, BorderLayout.NORTH);

        tabs.addTab("Students", studentsTab());
        tabs.addTab("Best solutions", withNote(best.inScroll(),
                "Ranked by marks, then code quality; ties go to the earlier submission. Speed marks compare the same language only. Lists solutions that pass every test."));
        tabs.addTab("Similar code", withNote(similar.inScroll(),
                "A high match is a reason to look, not proof of copying. Very short programs are skipped. Double-click to compare."));
        Card card = new Card(new BorderLayout(), 6);
        card.add(tabs);
        add(card);
        rooms.addActionListener(e -> {
            int i = rooms.getSelectedIndex();
            if (filling || i < 0) return;
            teacher.setClassroom(roomIds.get(i));
            shownBoard = "";
            loadAssignments();
        });
        chooser.addActionListener(e -> {
            if (!filling) {
                shownBoard = "";
                refresh();
            }
        });
    }

    private static void onOpen(JTable table, Runnable action) {
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) action.run();
            }
        });
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ENTER"), "open");
        table.getActionMap().put("open", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { action.run(); }
        });
    }

    private JComponent header() {
        JPanel header = Ui.panel(new BorderLayout(12, 0));
        JPanel words = Ui.stack(0).put(Ui.title("Class progress")).put(Ui.muted("Updates by itself every few seconds."));
        header.add(words, BorderLayout.WEST);
        rooms.setPreferredSize(new Dimension(176, 34));
        chooser.setPreferredSize(new Dimension(196, 34));
        rooms.getAccessibleContext().setAccessibleName("Classroom");
        chooser.getAccessibleContext().setAccessibleName("Assignment");
        JButton export = Ui.secondary("Export marks", Glyph.Shape.DOWNLOAD);
        export.addActionListener(e -> export());
        JPanel right = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 10, 6));
        right.add(rooms);
        right.add(chooser);
        right.add(export);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JComponent studentsTab() {
        JPanel bar = Ui.panel(new BorderLayout(12, 0));
        bar.setBorder(Ui.pad(10, 10, 10, 10));
        JPanel filters = Ui.panel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        ButtonGroup group = new ButtonGroup();
        for (Filter f : Filter.values()) {
            JToggleButton chip = new JToggleButton(f.label, f == filter);
            chip.putClientProperty("FlatLaf.style", "arc: 999; background: #ffffff; selectedBackground: #0d5f4e;"
                    + " selectedForeground: #ffffff; borderColor: #c9d3cc; margin: 4,12,4,12; focusWidth: 1");
            chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            chip.addActionListener(e -> {
                filter = f;
                fillStudents();
            });
            group.add(chip);
            chips.put(f, chip);
            filters.add(chip);
        }
        bar.add(filters, BorderLayout.WEST);
        search.putClientProperty("JTextField.leadingIcon", Glyph.of(Glyph.Shape.SEARCH, 13, Theme.FAINT));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fillStudents(); }
            @Override public void removeUpdate(DocumentEvent e) { fillStudents(); }
            @Override public void changedUpdate(DocumentEvent e) {}
        });
        bar.add(search, BorderLayout.EAST);

        JPanel tab = Ui.panel(new BorderLayout());
        tab.add(bar, BorderLayout.NORTH);
        tab.add(students.inScroll());
        count.setBorder(Ui.pad(8, 14, 4, 14));
        tab.add(count, BorderLayout.SOUTH);
        return tab;
    }

    private static JComponent withNote(JComponent body, String note) {
        JPanel tab = Ui.panel(new BorderLayout());
        JTextArea words = Ui.paragraph(note, Theme.font(12.5f), Theme.MUTED);
        words.setBorder(Ui.pad(12, 14, 12, 14));
        tab.add(words, BorderLayout.NORTH);
        tab.add(body);
        return tab;
    }

    private static DataTable.Cell text(J row, String value) {
        return value.isEmpty() ? DataTable.Cell.quiet("—", "") : DataTable.Cell.of(value);
    }

    private static DataTable.Cell status(J r) {
        if (!r.bool("submitted")) return DataTable.Cell.pill("Not submitted", Pill.Tone.PLAIN, 3);
        if (!r.bool("judged")) return DataTable.Cell.pill("Checking…", Pill.Tone.INFO, 2);
        return r.bool("late") ? DataTable.Cell.pill("Late", Pill.Tone.WARN, 1)
                : DataTable.Cell.pill("Submitted", Pill.Tone.GOOD, 0);
    }

    private static DataTable.Cell tests(J r) {
        if (!r.bool("judged")) return DataTable.Cell.quiet("—", -1.0);
        if (r.str("verdict").equals("COMPILE_ERROR")) return DataTable.Cell.pill("Compile error", Pill.Tone.BAD, 0.0);
        if (r.integer("total") == 0) return DataTable.Cell.pill("Compiles", Pill.Tone.GOOD, 1.0);
        return DataTable.Cell.meter(r.integer("passed") + "/" + r.integer("total"),
                (double) r.integer("passed") / r.integer("total"));
    }

    private static DataTable.Cell marks(J r) {
        if (!r.has("final") || r.integer("final") < 0)
            return DataTable.Cell.quiet(r.bool("judged") ? "Review" : "—", -1);
        String mark = r.integer("final") + (r.bool("graded") ? " ✎" : "");
        return DataTable.Cell.strong(mark, r.integer("final"));
    }

    void start() {
        timer.start();
        session.call(this, "classrooms", Json.map(), reply -> {
            filling = true;
            roomIds.clear();
            rooms.removeAllItems();
            for (J room : reply.list("classrooms")) {
                roomIds.add(room.str("id"));
                rooms.addItem(room.str("name"));
            }
            if (roomIds.contains(teacher.classroomId())) rooms.setSelectedIndex(roomIds.indexOf(teacher.classroomId()));
            else if (!roomIds.isEmpty()) teacher.setClassroom(roomIds.get(0));
            filling = false;
            loadAssignments();
        });
    }

    private void loadAssignments() {
        if (teacher.classroomId().isEmpty() || roomIds.isEmpty()) {
            ids.clear();
            chooser.removeAllItems();
            clear();
            return;
        }
        String room = teacher.classroomId();
        session.call(this, "assignments", Json.map("classroomId", room), reply -> {
            if (!room.equals(teacher.classroomId())) return;
            String selected = selectedId();
            filling = true;
            ids.clear();
            chooser.removeAllItems();
            for (J a : reply.list("assignments")) {
                ids.add(a.str("id"));
                chooser.addItem(a.str("title"));
            }
            if (ids.contains(selected)) chooser.setSelectedIndex(ids.indexOf(selected));
            filling = false;
            shownBoard = "";
            if (ids.isEmpty()) clear();
            refresh();
        });
    }

    void stop() { timer.stop(); }

    private String selectedId() {
        int i = chooser.getSelectedIndex();
        return i < 0 || i >= ids.size() ? "" : ids.get(i);
    }

    private void clear() {
        board = J.of(null);
        students.items(List.of());
        best.items(List.of());
        similar.items(List.of());
        shownBoard = "";
        handedIn.setText("–");
        handedInOf.setText(" ");
        facts.clear();
        legend.removeAll();
        seats.show(List.of());
        revalidate();
        count.setText("This classroom has no assignment yet.");
    }

    void refresh() {
        String id = selectedId();
        if (id.isEmpty()) return;
        record Both(J board, J similarity) {}
        Session.background(() -> new Both(session.api.call("board", "assignmentId", id),
                session.api.call("similarity", "assignmentId", id)), reply -> {
            if (!id.equals(selectedId())) return;
            String fingerprint = Json.write(reply.board()) + Json.write(reply.similarity());
            // Redraw only when something changed, so scrolling and selection stay put.
            if (fingerprint.equals(shownBoard)) return;
            shownBoard = fingerprint;
            board = reply.board();
            fillStats();
            fillStudents();
            fillBest();
            J pair = similar.selected();
            similar.items(reply.similarity().list("pairs"));
            if (pair != null) similar.select(p -> p.str("firstId").equals(pair.str("firstId"))
                    && p.str("secondId").equals(pair.str("secondId")));
        }, error -> {
            timer.stop();
            session.report(this, error);
        });
    }

    boolean ready() { return !board.raw().isEmpty()
            && board.list("rows").stream().noneMatch(r -> r.bool("submitted") && !r.bool("judged")); }

    void showTab(int index) { tabs.setSelectedIndex(index); }

    J firstRow(Predicate<J> match) { return board.list("rows").stream().filter(match).findFirst().orElse(null); }

    List<J> similarPairs() {
        List<J> out = new ArrayList<>();
        for (int i = 0; i < similar.getRowCount(); i++) {
            similar.setRowSelectionInterval(i, i);
            out.add(similar.selected());
        }
        return out;
    }

    /** The class at a glance: how many have handed in, and a screen for every student. */
    private JComponent roomCard() {
        Ui.Stack left = Ui.stack(0);
        left.put(handedIn).put(handedInOf, 0).put(facts, 10);
        left.setPreferredSize(new Dimension(190, 150));
        JPanel map = Ui.panel(new BorderLayout(0, 8));
        map.add(seats);
        // FlowLayout also adds its gap before the first item; pull it back in line with the seats.
        legend.setBorder(Ui.pad(0, -8, 0, 0));
        map.add(legend, BorderLayout.SOUTH);
        map.setPreferredSize(new Dimension(300, 158));
        Card card = new Card(new BorderLayout(20, 0), 16);
        JPanel pinned = Ui.panel(new BorderLayout());
        pinned.add(left, BorderLayout.NORTH);
        pinned.setPreferredSize(new Dimension(190, 150));
        card.add(pinned, BorderLayout.WEST);
        card.add(map);
        return card;
    }

    private void fillStats() {
        J s = board.obj("stats");
        List<J> rows = board.list("rows");
        boolean gui = board.obj("assignment").bool("gui");
        handedIn.setText(s.integer("submitted") + " of " + s.integer("students"));
        handedInOf.setText("handed in" + (s.integer("late") > 0 ? ", " + s.integer("late") + " late" : ""));
        facts.clear();
        int mean = s.integer("average");
        facts.put(Ui.muted(mean < 0 ? "No marks yet" : "Class average " + mean + " out of 100"));
        int similarCount = s.integer("flagged");
        facts.put(similarCount == 0 ? Ui.muted("No similar code found")
                : Ui.text(similarCount + " students have similar code", Theme.bold(12.5f), Theme.BAD));
        Map<SeatMap.State, Long> counts = rows.stream()
                .collect(Collectors.groupingBy(SeatMap.State::of, () -> new EnumMap<>(SeatMap.State.class), Collectors.counting()));
        legend.removeAll();
        counts.forEach((state, number) -> legend.add(SeatMap.key(state, number + " "
                + (gui && state == SeatMap.State.PASSED ? "compiled" : state.label.toLowerCase(Locale.ROOT)))));
        seats.show(rows);
        revalidate();
        repaint();
    }

    private void fillStudents() {
        List<J> rows = board.list("rows");
        for (Filter f : Filter.values()) {
            JToggleButton chip = chips.get(f);
            if (chip != null) chip.setText(f.label + "  " + rows.stream().filter(f.keeps).count());
        }
        String needle = search.getText().strip().toLowerCase(Locale.ROOT);
        List<J> shown = rows.stream().filter(filter.keeps)
                .filter(r -> (r.str("name") + " " + r.str("username")).toLowerCase(Locale.ROOT).contains(needle))
                .toList();
        J selected = students.selected();
        students.items(shown);
        if (selected != null) students.select(r -> r.str("userId").equals(selected.str("userId")));
        count.setText("Showing " + shown.size() + " of " + rows.size()
                + " students. Double-click a student to read the code and give marks.");
    }

    private void fillBest() {
        Comparator<J> order = Comparator.<J>comparingInt(r -> -r.integer("final"))
                .thenComparingInt(r -> -r.integer("quality"))
                // Run times of different languages are not comparable, so ties go to the earlier submission.
                .thenComparingLong(r -> r.num("submittedAt"));
        List<J> ranked = board.list("rows").stream()
                .filter(r -> r.bool("judged") && r.integer("total") > 0 && r.integer("passed") == r.integer("total"))
                .sorted(order).collect(Collectors.toCollection(ArrayList::new));
        List<J> numbered = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            Map<String, Object> copy = new LinkedHashMap<>(ranked.get(i).raw());
            copy.put("rank", i + 1);
            numbered.add(J.of(copy));
        }
        best.items(numbered);
    }

    private void openSubmission(J row) {
        if (row == null) return;
        if (!row.bool("submitted")) {
            Toast.show(this, row.str("name") + " has not submitted this assignment.", true);
            return;
        }
        SubmissionDialog.open(session, this, row.str("submissionId"), () -> {
            shownBoard = "";
            refresh();
        });
    }

    private void export() {
        String id = selectedId();
        if (id.isEmpty()) return;
        String name = String.valueOf(chooser.getSelectedItem()).replaceAll("[^A-Za-z0-9]+", "-") + "-marks.xlsx";
        session.call(this, "exportCsv", Json.map("assignmentId", id), reply -> {
            File target = Files2.chooseSave(this, name);
            if (target == null) return;
            String csv = reply.str("csv");
            try {
                if (target.getName().toLowerCase(Locale.ROOT).endsWith(".csv"))
                    Files.writeString(target.toPath(), csv, StandardCharsets.UTF_8);
                else Sheets.writeXlsx(target.toPath(), Sheets.parseCsv(csv));
                Toast.show(this, "Saved " + target.getName(), false);
            } catch (IOException e) {
                Toast.show(this, "Could not save the file.", true);
            }
        });
    }
}
