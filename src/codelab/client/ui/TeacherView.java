package codelab.client.ui;

import java.awt.*;
import javax.swing.*;

/** The teacher's side: class progress, assignments and student accounts. */
final class TeacherView extends JPanel implements AutoCloseable {
    private final Sidebar sidebar;
    private final JPanel content = Ui.panel(new BorderLayout());
    private final DashboardPanel dashboard;
    private final AssignmentsPanel assignments;
    private final ClassroomsPanel classrooms;
    /** The classroom that all teacher screens are showing. */
    private String classroomId = "";

    TeacherView(Session session) {
        super(new BorderLayout());
        setBackground(Theme.CANVAS);
        dashboard = new DashboardPanel(this, session);
        assignments = new AssignmentsPanel(this, session);
        classrooms = new ClassroomsPanel(this, session);
        sidebar = new Sidebar(session, 220);
        sidebar.item("dashboard", Glyph.Shape.GRID, "Class progress", this::openDashboard);
        sidebar.item("assignments", Glyph.Shape.LIST, "Assignments", this::openAssignments);
        sidebar.item("classrooms", Glyph.Shape.USERS, "Classrooms", this::openClassrooms);
        add(sidebar, BorderLayout.WEST);
        add(content);
        openDashboard();
    }

    private void show(JComponent page, String key) {
        content.removeAll();
        content.add(page);
        sidebar.activate(key);
        content.revalidate();
        content.repaint();
    }

    void openDashboard() {
        show(dashboard, "dashboard");
        dashboard.start();
    }

    void openAssignments() {
        dashboard.stop();
        show(assignments, "assignments");
        assignments.reload();
    }

    void openClassrooms() {
        dashboard.stop();
        show(classrooms, "classrooms");
        classrooms.reload();
    }

    String classroomId() { return classroomId; }

    void setClassroom(String id) { classroomId = id; }

    ClassroomsPanel classrooms() { return classrooms; }

    DashboardPanel dashboard() { return dashboard; }

    AssignmentsPanel assignments() { return assignments; }

    @Override public void close() { dashboard.stop(); }
}
