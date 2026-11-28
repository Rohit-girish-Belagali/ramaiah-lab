package codelab.client.ui;

import codelab.client.ClientOptions;
import codelab.server.DemoData;
import codelab.server.Server;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Developer tool: drives the demo app and saves a picture of every screen. */
public class Snapshots {
    static Path out;
    static MainWindow window;

    public static void main(String[] args) throws Exception {
        System.setProperty("apple.awt.UIElement", "true");
        out = Path.of(args[0]);
        Files.createDirectories(out);
        Path data = Files.createTempDirectory("codelab-shots-");
        Server server = Server.start(new Server.Options(data, "127.0.0.1", 0, null, "", "auto", 5, true, false));
        ui(() -> {
            Theme.install();
            window = new MainWindow(new ClientOptions(server.url(), null, true));
            window.addNotify();
            window.setSize(1380, 860);
            window.validate();
            return null;
        });
        Thread.sleep(1500);
        shot("01-login-early", window);
        Thread.sleep(8000);
        ui(() -> { ((LoginView) window.view()).typeForTest("25ETIS411048"); return null; });
        shot("01-login", window);
        ui(() -> { window.setSize(1040, 660); window.validate(); ((LoginView) window.view()).typeForTest(""); ((LoginView) window.view()).signIn("", ""); return null; });
        shot("01-login-small", window);
        ui(() -> { window.setSize(1380, 860); window.validate(); return null; });

        signIn("DEMO001", DemoData.STUDENT_PASSWORD);
        until(() -> window.view() instanceof StudentView s && !s.assignments().isEmpty());
        shot("02-student-home", window);

        StudentView student = (StudentView) window.view();
        String second = student.assignments().stream().filter(x -> x.str("title").startsWith("Second")).findFirst().orElseThrow().str("id");
        ui(() -> { student.open(second); return null; });
        until(() -> student.workspace() != null && student.workspace().ready());
        // A submission with a classic mistake, to show how a wrong answer is explained.
        ui(() -> {
            student.workspace().setCodeForTest("n = int(input(\"Enter n: \"))\nvalues = sorted(map(int, input().split()))\nprint(values[-2])\n");
            return null;
        });
        ui(() -> { student.workspace().setLanguageForTest("PYTHON"); return null; });
        until(() -> student.workspace().ready());
        ui(() -> { student.workspace().setCodeForTest("n = int(input(\"Enter n: \"))\nvalues = sorted(map(int, input().split()))\nprint(values[-2])\n"); return null; });
        shot("03-student-workspace", window);
        ui(() -> { student.workspace().submitForTest(); return null; });
        Thread.sleep(700);
        until(() -> student.workspace().ready());
        Thread.sleep(3500);
        ui(() -> { student.workspace().scrollResultsForTest(250); return null; });
        shot("04-student-wrong-answer", window);

        ui(() -> { student.openPlayground(); return null; });
        until(() -> student.workspace().ready());
        ui(() -> {
            student.workspace().setCodeForTest(Examples.of(codelab.common.Lang.JAVA).get("Ask for a name and age"));
            student.workspace().runForTest();
            return null;
        });
        until(() -> student.workspace().terminal().acceptingInput() && student.workspace().terminal().transcript().contains("name?"));
        ui(() -> { student.workspace().terminal().typeForTest("Asha"); return null; });
        until(() -> student.workspace().terminal().transcript().contains("old are you?"));
        shot("05-live-terminal-waiting", window);
        ui(() -> { student.workspace().terminal().typeForTest("19"); return null; });
        until(() -> !student.workspace().terminal().running());
        shot("06-live-terminal-finished", window);

        ui(() -> {
            student.workspace().setCodeForTest("public class Main {\n    public static void main(String[] args) {\n        int total = 0\n        System.out.println(total);\n    }\n}\n");
            student.workspace().runForTest();
            return null;
        });
        Thread.sleep(500);
        until(() -> !student.workspace().terminal().running());
        shot("07-clickable-error", window);

        ui(() -> { window.signOut(); return null; });
        signIn("teacher", DemoData.TEACHER_PASSWORD);
        until(() -> window.view() instanceof TeacherView);
        TeacherView teacher = (TeacherView) window.view();
        until(() -> teacher.dashboard().ready());
        Thread.sleep(1500);
        shot("08-teacher-dashboard", window);
        ui(() -> { teacher.openClassrooms(); return null; });
        Thread.sleep(1500);
        shot("09-classrooms", window);
        var rows = codelab.client.StudentSheet.parse(codelab.client.Sheets.parseCsv(
                "Roll Number,Name,Email\n25CS001,Asha Example,asha@example.com\n25CS002,Ravi Example,ravi@example.com\n"
                + "25CS003,Neha Example,\n25CS004,Bad Email,not-an-email\n"));
        ui(() -> { teacher.classrooms().previewForTest(rows); return null; });
        dialogShot("10-excel-import-preview");
        ui(() -> { teacher.classrooms().previewForTest(rows); return null; });
        Thread.sleep(800);
        ui(() -> { clickButton(visibleDialog(), "Create"); return null; });
        until(() -> visibleDialog() != null && visibleDialog().getTitle().equals("Login details"));
        Thread.sleep(2500);
        Window logins = ui(Snapshots::visibleDialog);
        shot("11-login-details", (RootPaneContainer) logins);
        ui(() -> { logins.dispose(); return null; });
        ui(() -> { teacher.openAssignments(); return null; });
        Thread.sleep(900);
        ui(() -> { teacher.assignments().openFirst(); return null; });
        Thread.sleep(1200);
        shot("12-teacher-assignments", window);
        // The smallest window size the app allows.
        ui(() -> { teacher.openDashboard(); window.setSize(1040, 660); window.validate(); return null; });
        Thread.sleep(2000);
        shot("13-small-dashboard", window);
        ui(() -> { window.signOut(); return null; });
        signIn("DEMO002", DemoData.STUDENT_PASSWORD);
        until(() -> window.view() instanceof StudentView v && !v.assignments().isEmpty());
        StudentView other = (StudentView) window.view();
        ui(() -> { other.open(other.assignments().get(0).str("id")); return null; });
        until(() -> other.workspace() != null && other.workspace().ready());
        shot("14-small-workspace", window);

        server.close();
        System.out.println("Saved screenshots to " + out);
        System.exit(0);
    }

    private static Session sessionOf(TeacherView teacher) throws Exception {
        var field = DashboardPanel.class.getDeclaredField("session");
        field.setAccessible(true);
        return (Session) field.get(teacher.dashboard());
    }

    static JDialog visibleDialog() {
        return (JDialog) java.util.Arrays.stream(window.getOwnedWindows())
                .filter(w -> w instanceof JDialog && w.isVisible()).reduce((first, last) -> last).orElse(null);
    }

    static boolean clickButton(Container in, String startsWith) {
        for (Component c : in.getComponents()) {
            if (c instanceof JButton b && b.getText() != null && b.getText().startsWith(startsWith)) {
                b.doClick(0);
                return true;
            }
            if (c instanceof Container box && clickButton(box, startsWith)) return true;
        }
        return false;
    }

    static <T> T ui(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> result.set(work.get()));
        return result.get();
    }

    static void signIn(String user, String password) throws Exception {
        ui(() -> { ((LoginView) window.view()).signIn(user, password); return null; });
    }

    static void until(Supplier<Boolean> condition) throws Exception {
        for (int i = 0; i < 900; i++) {
            if (ui(condition)) return;
            Thread.sleep(100);
        }
        throw new AssertionError("Timed out waiting for the screen");
    }

    static void dialogShot(String name) throws Exception {
        until(() -> java.util.Arrays.stream(window.getOwnedWindows()).anyMatch(Window::isVisible));
        Thread.sleep(700);
        Window dialog = ui(() -> java.util.Arrays.stream(window.getOwnedWindows()).filter(Window::isVisible).findFirst().orElseThrow());
        shot(name, (RootPaneContainer) dialog);
        ui(() -> { dialog.dispose(); return null; });
    }

    static void shot(String name, RootPaneContainer target) throws Exception {
        Thread.sleep(400);
        for (int pass = 0; pass < 3; pass++) {
            ui(() -> { layout(target.getRootPane()); return null; });
        }
        ui(() -> {
            JRootPane root = target.getRootPane();
            BufferedImage image = new BufferedImage(root.getWidth() * 2, root.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.scale(2, 2);
            root.printAll(g);
            g.dispose();
            try {
                ImageIO.write(image, "png", new File(out.toFile(), name + ".png"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return null;
        });
    }

    static void layout(Component c) {
        c.invalidate();
        if (c instanceof Container box) for (Component child : box.getComponents()) layout(child);
        if (c instanceof JRootPane root) root.validate();
    }
}
