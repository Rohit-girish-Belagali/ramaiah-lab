package codelab.client.ui;

import codelab.client.Sheets;
import codelab.client.StudentSheet;
import codelab.common.J;
import codelab.common.Json;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** The teacher's classrooms: create them, fill them from Excel, and hand out login details. */
final class ClassroomsPanel extends JPanel {
    private final TeacherView teacher;
    private final Session session;
    private final DefaultListModel<J> rooms = new DefaultListModel<>();
    private final JList<J> list = new JList<>(rooms);
    private final DataTable<J> table;
    private final JLabel title = Ui.text("No classroom yet", Theme.bold(17), Theme.TEXT);
    private final JLabel detail = Ui.muted("Create a classroom to add students.");
    private final JLabel mailNote = Ui.muted(" ");
    private final List<JComponent> needRoom = new ArrayList<>();
    private boolean mailReady;
    private boolean filling;

    ClassroomsPanel(TeacherView teacher, Session session) {
        super(new BorderLayout(16, 16));
        this.teacher = teacher;
        this.session = session;
        setBackground(Theme.CANVAS);
        setBorder(Ui.pad(20, 24, 20, 24));

        JPanel header = Ui.panel(new BorderLayout());
        JPanel words = Ui.stack(0).put(Ui.title("Classrooms")).put(mailNote);
        header.add(words, BorderLayout.WEST);
        JButton create = Ui.primary("New classroom", Glyph.Shape.PLUS);
        create.addActionListener(e -> rename(null));
        JPanel top = Ui.panel(new GridBagLayout());
        top.add(create);
        header.add(top, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        list.setFixedCellHeight(60);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer((l, room, index, selected, focus) -> {
            JPanel cell = new JPanel(new GridLayout(2, 1, 0, 3));
            cell.setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            cell.setBorder(Ui.pad(10, 12, 10, 12));
            cell.add(Ui.heading(room.str("name")));
            cell.add(Ui.muted(count(room.integer("students"), "student") + " · "
                    + count(room.integer("assignments"), "assignment")));
            return cell;
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !filling && list.getSelectedValue() != null) show(list.getSelectedValue());
        });
        Card side = new Card(new BorderLayout(), 6);
        side.add(Ui.scroll(list));
        side.setPreferredSize(new Dimension(236, 100));
        add(side, BorderLayout.WEST);

        table = new DataTable<>(List.of(
                new DataTable.Column<>("Roll number", 110, s -> DataTable.Cell.of(s.str("username"))),
                new DataTable.Column<>("Name", 170, s -> DataTable.Cell.strong(s.str("name"), s.str("name"))),
                new DataTable.Column<>("Email", 220, s -> s.str("email").isEmpty()
                        ? DataTable.Cell.quiet("No email", "") : DataTable.Cell.of(s.str("email"))),
                new DataTable.Column<>("Account", 130, s -> s.bool("mustChangePassword")
                        ? DataTable.Cell.pill("Not signed in yet", Pill.Tone.PLAIN, 1)
                        : DataTable.Cell.pill("Active", Pill.Tone.GOOD, 0))));
        add(roomCard());
    }

    private JComponent roomCard() {
        Card card = new Card(new BorderLayout(0, 10), 6);
        JPanel head = Ui.panel(new BorderLayout(0, 10));
        head.setBorder(Ui.pad(8, 10, 0, 10));
        JPanel name = Ui.panel(new BorderLayout(10, 0));
        JPanel words = Ui.panel(new GridLayout(2, 1, 0, 2));
        words.add(title);
        words.add(detail);
        name.add(words);
        JButton progress = Ui.secondary("Class progress", Glyph.Shape.GRID);
        progress.addActionListener(e -> teacher.openDashboard());
        JButton rename = Ui.secondary("Rename", null);
        rename.addActionListener(e -> rename(list.getSelectedValue()));
        JButton delete = Ui.danger("Delete", Glyph.Shape.TRASH);
        delete.addActionListener(e -> delete());
        name.add(Ui.row(8, progress, rename, delete), BorderLayout.EAST);
        head.add(name, BorderLayout.NORTH);

        JButton excel = Ui.primary("Import from Excel", Glyph.Shape.SEND);
        excel.addActionListener(e -> chooseSheet());
        JButton type = Ui.secondary("Type or paste", Glyph.Shape.PLUS);
        type.addActionListener(e -> typeStudents());
        JButton template = Ui.link("Download Excel template", Theme.ACCENT);
        template.addActionListener(e -> saveTemplate());
        JButton reset = Ui.secondary("Reset password", Glyph.Shape.KEY);
        reset.addActionListener(e -> reset());
        JButton remove = Ui.secondary("Remove student", null);
        remove.addActionListener(e -> remove());
        JPanel actions = Ui.panel(new BorderLayout());
        actions.add(Ui.row(8, excel, type, template), BorderLayout.WEST);
        actions.add(Ui.row(8, reset, remove), BorderLayout.EAST);
        head.add(actions);
        card.add(head, BorderLayout.NORTH);
        card.add(table.inScroll());
        needRoom.addAll(List.of(progress, rename, delete, excel, type, reset, remove));
        return card;
    }

    private static String count(int number, String word) { return number + " " + word + (number == 1 ? "" : "s"); }

    private String roomId() {
        J room = list.getSelectedValue();
        return room == null ? "" : room.str("id");
    }

    void reload() {
        session.call(this, "mailStatus", Json.map(), reply -> {
            mailReady = reply.bool("ready");
            mailNote.setText("Login emails: " + reply.str("description"));
        });
        reload(teacher.classroomId());
    }

    private void reload(String select) {
        session.call(this, "classrooms", Json.map(), reply -> {
            filling = true;
            rooms.clear();
            reply.list("classrooms").forEach(rooms::addElement);
            int index = 0;
            for (int i = 0; i < rooms.size(); i++) if (rooms.get(i).str("id").equals(select)) index = i;
            if (!rooms.isEmpty()) list.setSelectedIndex(index);
            filling = false;
            needRoom.forEach(c -> c.setEnabled(!rooms.isEmpty()));
            if (rooms.isEmpty()) {
                teacher.setClassroom("");
                title.setText("No classroom yet");
                detail.setText("Create a classroom to add students.");
                table.items(List.of());
            } else show(list.getSelectedValue());
        });
    }

    private void show(J room) {
        teacher.setClassroom(room.str("id"));
        title.setText(room.str("name"));
        session.call(this, "students", Json.map("classroomId", room.str("id")), reply -> {
            if (!room.str("id").equals(roomId())) return;
            List<J> students = reply.list("students");
            table.items(students);
            detail.setText(students.size() + (students.size() == 1 ? " student" : " students"));
        });
    }

    private void rename(J room) {
        String name = (String) JOptionPane.showInputDialog(this, "Classroom name (for example CSE 3A · Java Lab)",
                room == null ? "New classroom" : "Rename classroom", JOptionPane.PLAIN_MESSAGE, null, null,
                room == null ? "" : room.str("name"));
        if (name == null || name.isBlank()) return;
        session.call(this, "saveClassroom", Json.map("id", room == null ? "" : room.str("id"), "name", name),
                saved -> reload(saved.str("id")));
    }

    private void delete() {
        J room = list.getSelectedValue();
        if (room == null || JOptionPane.showConfirmDialog(this, "Delete \"" + room.str("name") + "\"?\n\n"
                + "This permanently deletes its assignments and submissions, and the accounts of students\n"
                + "who are in no other classroom. This cannot be undone.",
                "Delete classroom", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
        session.call(this, "deleteClassroom", Json.map("id", room.str("id")), ok -> reload(""));
    }

    private J chosen() {
        J student = table.selected();
        if (student == null) Toast.show(this, "Select a student first.", true);
        return student;
    }

    private void remove() {
        J student = chosen();
        if (student == null || JOptionPane.showConfirmDialog(this, "Remove " + student.str("name")
                + " from this classroom?\nTheir work in this classroom is deleted. This cannot be undone.",
                "Remove student", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) return;
        session.call(this, "removeStudent", Json.map("userId", student.str("id"), "classroomId", roomId()),
                ok -> reload(roomId()));
    }

    private void reset() {
        J student = chosen();
        if (student == null) return;
        JCheckBox email = new JCheckBox("Email the new password to " + student.str("email"),
                mailReady && !student.str("email").isEmpty());
        email.setVisible(mailReady && !student.str("email").isEmpty());
        JPanel ask = new JPanel(new BorderLayout(0, 8));
        ask.add(new JLabel("Make a new temporary password for " + student.str("name") + "?"), BorderLayout.NORTH);
        ask.add(email);
        if (JOptionPane.showConfirmDialog(this, ask, "Reset password", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        session.call(this, "resetPassword", Json.map("userId", student.str("id"), "classroomId", roomId(),
                "sendEmail", email.isVisible() && email.isSelected()), reply -> {
            AccountsDialog.open(session, this, reply);
            reload(roomId());
        });
    }

    private void chooseSheet() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose the class list");
        chooser.setFileFilter(new FileNameExtensionFilter("Excel or CSV (.xlsx, .csv)", "xlsx", "csv"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File file = chooser.getSelectedFile();
        Session.background(() -> StudentSheet.parse(Sheets.read(file.toPath())),
                rows -> preview(file.getName(), rows),
                error -> Toast.show(this, error instanceof IOException ? error.getMessage()
                        : "That file could not be read.", true));
    }

    private void typeStudents() {
        JTextArea lines = new JTextArea(12, 48);
        lines.setFont(Theme.mono(13));
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(new JLabel("One student per line:  roll number, name, email (email is optional)"), BorderLayout.NORTH);
        panel.add(new JScrollPane(lines));
        if (JOptionPane.showConfirmDialog(this, panel, "Add students", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION || lines.getText().isBlank()) return;
        // Cells copied from Excel are separated by tabs.
        String text = lines.getText();
        List<List<String>> cells = text.contains("\t")
                ? text.lines().map(l -> List.of(l.split("\t", -1))).toList() : Sheets.parseCsv(text);
        preview("Typed list", StudentSheet.parse(cells));
    }

    private void preview(String source, List<StudentSheet.Row> rows) {
        if (rows.isEmpty()) {
            Toast.show(this, "No students were found in that list.", true);
            return;
        }
        ImportDialog.open(session, this, source, title.getText(), roomId(), rows, mailReady, () -> reload(roomId()));
    }

    private void saveTemplate() {
        File target = Files2.chooseSave(this, "codelab-class-list.xlsx");
        if (target == null) return;
        try {
            Sheets.writeXlsx(target.toPath(), StudentSheet.template());
            Toast.show(this, "Saved " + target.getName(), false);
        } catch (IOException e) {
            Toast.show(this, "Could not save the file.", true);
        }
    }

    /** Shows the import preview for a prepared list. Used by the screenshot tool. */
    void previewForTest(List<StudentSheet.Row> rows) { preview("class-list.xlsx", rows); }
}
