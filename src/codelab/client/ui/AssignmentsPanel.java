package codelab.client.ui;

import codelab.common.J;
import codelab.common.Json;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.List;
import javax.swing.*;

/** Where the teacher writes assignments and their test cases. */
final class AssignmentsPanel extends JPanel {
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final TeacherView teacher;
    private final Session session;
    private final JComboBox<String> rooms = new JComboBox<>();
    private final List<J> roomList = new ArrayList<>();
    private final JButton create;
    private final DefaultListModel<J> listModel = new DefaultListModel<>();
    private final JList<J> list = new JList<>(listModel);
    private final JPanel editorHolder = Ui.panel(new BorderLayout());
    private Form form;
    private boolean filling;

    AssignmentsPanel(TeacherView teacher, Session session) {
        super(new BorderLayout(16, 16));
        this.teacher = teacher;
        this.session = session;
        setBackground(Theme.CANVAS);
        setBorder(Ui.pad(20, 24, 20, 24));

        JPanel header = Ui.panel(new BorderLayout());
        header.add(Ui.title("Assignments"), BorderLayout.WEST);
        create = Ui.primary("New assignment", Glyph.Shape.PLUS);
        create.addActionListener(e -> {
            list.clearSelection();
            edit(null);
        });
        rooms.setPreferredSize(new Dimension(220, 34));
        rooms.getAccessibleContext().setAccessibleName("Classroom");
        rooms.addActionListener(e -> {
            int i = rooms.getSelectedIndex();
            if (filling || i < 0) return;
            teacher.setClassroom(roomList.get(i).str("id"));
            showEmpty();
            list.clearSelection();
            reload("");
        });
        JPanel right = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 10, 2));
        right.add(rooms);
        right.add(create);
        header.add(right, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        list.setFixedCellHeight(58);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer((l, a, index, selected, focus) -> {
            JPanel cell = new JPanel(new GridLayout(2, 1, 0, 3));
            cell.setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            cell.setBorder(Ui.pad(9, 12, 9, 12));
            cell.add(Ui.heading(a.str("title")));
            cell.add(Ui.muted((a.bool("published") ? "" : "Draft · ") + Ui.dueText(a.num("dueAt"))));
            return cell;
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling && list.getSelectedValue() != null) load(list.getSelectedValue().str("id"));
        });
        Card side = new Card(new BorderLayout(), 6);
        side.add(Ui.scroll(list));
        side.setPreferredSize(new Dimension(250, 100));
        add(side, BorderLayout.WEST);
        add(editorHolder);
        showEmpty();
    }

    private void showEmpty() {
        form = null;
        Card card = new Card(new BorderLayout(), 20);
        card.add(Ui.emptyState(Glyph.Shape.LIST, "Choose an assignment to edit", "or create a new one."));
        replace(card);
    }

    private void replace(JComponent next) {
        editorHolder.removeAll();
        editorHolder.add(next);
        editorHolder.revalidate();
        editorHolder.repaint();
    }

    void reload() {
        session.call(this, "classrooms", Json.map(), reply -> {
            filling = true;
            roomList.clear();
            roomList.addAll(reply.list("classrooms"));
            rooms.removeAllItems();
            roomList.forEach(r -> rooms.addItem(r.str("name")));
            int index = -1;
            for (int i = 0; i < roomList.size(); i++)
                if (roomList.get(i).str("id").equals(teacher.classroomId())) index = i;
            if (index < 0 && !roomList.isEmpty()) {
                index = 0;
                teacher.setClassroom(roomList.get(0).str("id"));
            }
            rooms.setSelectedIndex(index);
            filling = false;
            create.setEnabled(!roomList.isEmpty());
            if (form != null && !form.classroomId.equals(teacher.classroomId())) showEmpty();
            reload(list.getSelectedValue() == null ? "" : list.getSelectedValue().str("id"));
        });
    }

    private void reload(String select) {
        String room = teacher.classroomId();
        if (room.isEmpty()) {
            listModel.clear();
            return;
        }
        session.call(this, "assignments", Json.map("classroomId", room), reply -> {
            if (!room.equals(teacher.classroomId())) return;
            filling = true;
            listModel.clear();
            reply.list("assignments").forEach(listModel::addElement);
            for (int i = 0; i < listModel.size(); i++)
                if (listModel.get(i).str("id").equals(select)) list.setSelectedIndex(i);
            filling = false;
        });
    }

    private void load(String id) {
        session.call(this, "assignment", Json.map("id", id), this::edit);
    }

    void openFirst() {
        if (!listModel.isEmpty()) list.setSelectedIndex(0);
    }

    private void edit(J assignment) {
        form = new Form(assignment);
        replace(form);
    }

    private static final class TestEditor extends Card {
        final JTextArea input = area();
        final JTextArea expected = area();
        final JCheckBox hidden = new JCheckBox("Hidden from students");
        final JLabel label = Ui.heading("Test");

        TestEditor(J test) {
            super(new BorderLayout(0, 8), 12);
            colors(Theme.SUBTLE, Theme.BORDER);
            input.setText(test.str("input"));
            expected.setText(test.str("expected"));
            hidden.setSelected(test.bool("hidden"));
            hidden.setOpaque(false);
            JPanel fields = Ui.panel(new GridLayout(1, 2, 10, 0));
            fields.add(labelled("Input", input));
            fields.add(labelled("Expected output", expected));
            add(fields);
        }

        private static JTextArea area() {
            JTextArea a = new JTextArea(3, 10);
            a.setFont(Theme.mono(12.5f));
            a.setMargin(new Insets(6, 8, 6, 8));
            return a;
        }

        private static JComponent labelled(String name, JTextArea area) {
            JPanel p = Ui.panel(new BorderLayout(0, 4));
            p.add(Ui.caps(name, Theme.MUTED), BorderLayout.NORTH);
            p.add(new JScrollPane(area));
            return p;
        }
    }

    private final class Form extends Card {
        private final String id;
        private final String classroomId;
        private final JTextField title = Ui.hint(new JTextField(), "For example: Sum of Even Numbers");
        private final JTextArea description = new JTextArea(6, 30);
        private final JTextField due = Ui.hint(new JTextField(16), "yyyy-MM-dd HH:mm (empty = none)");
        private final JCheckBox allowLate = new JCheckBox("Accept late work (marked late)", true);
        private final JCheckBox published = new JCheckBox("Visible to students", true);
        private final JCheckBox gui = new JCheckBox("Java Swing GUI (compile check, marks by hand)");
        private final JSpinner seconds = new JSpinner(new SpinnerNumberModel(3.0, 0.5, 10.0, 0.5));
        private final Map<String, JCheckBox> languages = new LinkedHashMap<>();
        private final Ui.Stack tests = Ui.stack(10);
        private final List<TestEditor> editors = new ArrayList<>();
        private final JButton addTest = Ui.secondary("Add test case", Glyph.Shape.PLUS);
        private final JLabel testHelp = Ui.muted("Visible tests are examples for students. Hidden tests check the work fairly.");

        Form(J a) {
            super(new BorderLayout(0, 10), 6);
            J data = a == null ? J.of(null) : a;
            id = data.str("id");
            classroomId = a == null ? teacher.classroomId() : data.str("classroomId");
            title.setText(data.str("title"));
            description.setText(data.str("description"));
            description.setLineWrap(true);
            description.setWrapStyleWord(true);
            description.setMargin(new Insets(8, 10, 8, 10));
            if (a != null) {
                allowLate.setSelected(data.bool("allowLate"));
                published.setSelected(data.bool("published"));
                gui.setSelected(data.bool("gui"));
                seconds.setValue(data.integer("timeLimitMillis") / 1000.0);
                if (data.num("dueAt") > 0) due.setText(DUE.format(
                        Instant.ofEpochMilli(data.num("dueAt")).atZone(ZoneId.systemDefault())));
            }

            Ui.Stack body = Ui.stack(6);
            body.setBorder(Ui.pad(12, 16, 16, 16));
            body.put(Ui.heading("Title")).put(title);
            body.put(Ui.heading("Problem description"), 12).put(new JScrollPane(description));

            JPanel when = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            when.add(Ui.row(10, due, Ui.muted("Time limit"), seconds, Ui.muted("seconds per test")));
            body.put(Ui.heading("Deadline"), 12).put(when);
            JPanel options = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            options.add(Ui.row(18, allowLate, published));
            body.put(options);

            body.put(Ui.heading("Languages students may use"), 12);
            JPanel boxes = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            session.languages.forEach((key, info) -> {
                JCheckBox box = new JCheckBox(info.str("label"), a == null || data.strings("languages").contains(key));
                box.setBorder(Ui.pad(0, 0, 0, 14));
                languages.put(key, box);
                boxes.add(box);
            });
            body.put(boxes);
            JPanel guiRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            guiRow.add(gui);
            body.put(guiRow);

            body.put(Ui.heading("Test cases"), 16).put(testHelp, 2).put(tests, 8);
            data.list("tests").forEach(this::addTest);
            if (a == null) addTest(J.of(Json.map("hidden", false)));
            JPanel addRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            addRow.add(addTest);
            body.put(addRow, 8);
            addTest.addActionListener(e -> {
                addTest(J.of(Json.map("hidden", true)));
                renumber();
            });
            gui.addActionListener(e -> guiChanged());
            guiChanged();
            add(Ui.scroll(body));

            JPanel foot = Ui.panel(new BorderLayout());
            foot.setBorder(Ui.pad(4, 12, 6, 12));
            if (!id.isEmpty()) {
                JButton delete = Ui.danger("Delete", Glyph.Shape.TRASH);
                delete.addActionListener(e -> delete());
                JButton copy = Ui.secondary("Copy to classroom…", null);
                copy.addActionListener(e -> copyTo(data));
                foot.add(Ui.row(8, delete, copy), BorderLayout.WEST);
            }
            JButton save = Ui.primary(id.isEmpty() ? "Create assignment" : "Save changes", Glyph.Shape.CHECK);
            save.addActionListener(e -> save(save));
            foot.add(save, BorderLayout.EAST);
            add(foot, BorderLayout.SOUTH);
        }

        private void guiChanged() {
            boolean on = gui.isSelected();
            languages.forEach((key, box) -> {
                if (on) box.setSelected(key.equals("JAVA"));
                box.setEnabled(!on);
            });
            tests.setVisible(!on);
            addTest.setVisible(!on);
            testHelp.setText(on ? "GUI assignments have no automatic tests."
                    : "Visible tests are examples for students. Hidden tests check the work fairly.");
        }

        private void addTest(J test) {
            TestEditor editor = new TestEditor(test);
            JButton remove = Ui.link("Remove", Theme.BAD);
            JPanel head = Ui.panel(new BorderLayout());
            head.add(editor.label, BorderLayout.WEST);
            head.add(Ui.row(14, editor.hidden, remove), BorderLayout.EAST);
            editor.add(head, BorderLayout.NORTH);
            remove.addActionListener(e -> {
                editors.remove(editor);
                tests.clear();
                editors.forEach(tests::put);
                renumber();
            });
            editors.add(editor);
            tests.put(editor);
            renumber();
        }

        private void renumber() {
            for (int i = 0; i < editors.size(); i++) editors.get(i).label.setText("Test " + (i + 1));
            tests.revalidate();
            tests.repaint();
        }

        private void save(JButton button) {
            long dueAt = 0;
            if (!due.getText().isBlank()) {
                try {
                    dueAt = LocalDateTime.parse(due.getText().strip(), DUE).atZone(ZoneId.systemDefault())
                            .toInstant().toEpochMilli();
                } catch (DateTimeParseException e) {
                    Toast.show(this, "Write the deadline like 2026-12-31 23:59", true);
                    return;
                }
            }
            Map<String, Object> data = Json.map("id", id, "classroomId", classroomId, "title", title.getText(), "description", description.getText(),
                    "dueAt", dueAt, "allowLate", allowLate.isSelected(), "published", published.isSelected(),
                    "gui", gui.isSelected(), "timeLimitMillis", (int) Math.round(((Number) seconds.getValue()).doubleValue() * 1000),
                    "languages", languages.entrySet().stream().filter(en -> en.getValue().isSelected()).map(Map.Entry::getKey).toList(),
                    "tests", editors.stream().map(t -> Json.map("input", t.input.getText(),
                            "expected", t.expected.getText(), "hidden", t.hidden.isSelected())).toList());
            button.setEnabled(false);
            Session.background(() -> session.api.call("saveAssignment", "assignment", data), saved -> {
                Toast.show(AssignmentsPanel.this, "Assignment saved", false);
                reload(saved.str("id"));
                edit(saved);
            }, error -> {
                button.setEnabled(true);
                session.report(AssignmentsPanel.this, error);
            });
        }

        /** Copies the saved version, without any submissions, into another classroom. */
        private void copyTo(J saved) {
            List<J> others = roomList.stream().filter(r -> !r.str("id").equals(classroomId)).toList();
            if (others.isEmpty()) {
                Toast.show(this, "Create another classroom first.", true);
                return;
            }
            Object[] names = others.stream().map(r -> r.str("name")).toArray();
            Object picked = JOptionPane.showInputDialog(this, "Copy this assignment to:", "Copy assignment",
                    JOptionPane.PLAIN_MESSAGE, null, names, names[0]);
            if (picked == null) return;
            J target = others.get(Arrays.asList(names).indexOf(picked));
            Map<String, Object> copy = new LinkedHashMap<>(saved.raw());
            copy.put("id", "");
            copy.put("classroomId", target.str("id"));
            session.call(AssignmentsPanel.this, "saveAssignment", Json.map("assignment", copy),
                    ok -> Toast.show(AssignmentsPanel.this, "Copied to " + picked, false));
        }

        private void delete() {
            int answer = JOptionPane.showConfirmDialog(this,
                    "Delete \"" + title.getText() + "\" and every submission for it? This cannot be undone.",
                    "Delete assignment", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) return;
            session.call(AssignmentsPanel.this, "deleteAssignment", Json.map("id", id), ok -> {
                showEmpty();
                list.clearSelection();
                reload("");
            });
        }
    }
}
