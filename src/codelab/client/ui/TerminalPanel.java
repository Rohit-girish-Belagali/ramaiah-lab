package codelab.client.ui;

import codelab.analysis.Diagnostics;
import codelab.common.J;
import codelab.common.Lang;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.*;
import javax.swing.text.*;

/**
 * A live console. Output appears as the program prints it, the user answers prompts while it runs,
 * and typed text is shown in a different colour, so the transcript is easy to read.
 */
final class TerminalPanel extends JPanel {
    private static final Color ERROR_INK = new Color(0xFF9E94);
    private static final Color TYPED_INK = Theme.HIGHLIGHT;
    private static final Color INFO_INK = new Color(0x8FA69B);

    private final Session session;
    private final IntConsumer jumpToLine;
    private final JTextPane screen = new JTextPane();
    private final JTextField input = new JTextField();
    private final Pill status = new Pill("Ready", Pill.Tone.PLAIN);
    private final JLabel timing = Ui.muted(" ");
    private final JButton stop = Ui.secondary("Stop", null);
    private final JButton end = Ui.secondary("End input", null);
    private final JButton send = Ui.primary("Send", null);
    private final Ui.Stack problems = Ui.stack(6);
    private final StringBuilder errors = new StringBuilder();
    private boolean printed;

    private volatile int generation;
    private String runId = "";
    private boolean running;
    private Runnable onIdle = () -> {};

    TerminalPanel(Session session, IntConsumer jumpToLine) {
        super(new BorderLayout());
        this.session = session;
        this.jumpToLine = jumpToLine;
        setOpaque(false);

        stop.addActionListener(e -> stopRun());
        end.setToolTipText("Tell the program there is no more input (needed when it reads until the end)");
        end.addActionListener(e -> {
            if (!runId.isEmpty()) session.call(this, "liveEnd", codelab.common.Json.map("runId", runId), ok -> {});
        });
        JButton copy = Ui.link("Copy", Theme.ACCENT);
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(screen.getText()), null);
            Toast.show(this, "Output copied", false);
        });
        JButton clear = Ui.link("Clear", Theme.MUTED);
        clear.addActionListener(e -> {
            if (!running) reset();
        });
        JPanel bar = Ui.panel(new BorderLayout());
        bar.setBorder(Ui.pad(7, 12, 7, 10));
        bar.add(Ui.row(10, status, timing), BorderLayout.WEST);
        bar.add(Ui.row(10, copy, clear, end, stop), BorderLayout.EAST);

        problems.setBorder(Ui.pad(0, 10, 6, 10));
        JPanel top = Ui.panel(new BorderLayout());
        top.add(bar, BorderLayout.NORTH);
        top.add(problems);
        add(top, BorderLayout.NORTH);

        screen.setEditable(false);
        screen.setBackground(Theme.CODE_BG);
        screen.setForeground(Theme.CODE_TEXT);
        screen.setFont(Theme.mono(13));
        screen.setBorder(Ui.pad(8, 12, 8, 12));
        screen.getAccessibleContext().setAccessibleName("Program output");
        JScrollPane scroll = new JScrollPane(screen);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.CODE_BG);
        scroll.getVerticalScrollBar().putClientProperty("FlatLaf.style", "track: #101d19; thumb: #35493f");
        add(scroll);

        JLabel caret = Ui.text("›", Theme.mono(16), TYPED_INK);
        input.setFont(Theme.mono(13));
        input.putClientProperty("JTextField.placeholderText", "Run your program, then type your answers here");
        input.putClientProperty("FlatLaf.style", "background: #192a24; foreground: #e2ece7; caretColor: #ffffff;"
                + " placeholderForeground: #7c9388; borderColor: #2c443b; disabledBackground: #15231e; margin: 5,8,5,8");
        input.addActionListener(e -> sendLine());
        send.addActionListener(e -> sendLine());
        JPanel entry = new JPanel(new BorderLayout(8, 0));
        entry.setBackground(Theme.CODE_BG);
        entry.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.CODE_LINE), Ui.pad(7, 12, 7, 10)));
        entry.add(caret, BorderLayout.WEST);
        entry.add(input);
        entry.add(send, BorderLayout.EAST);
        add(entry, BorderLayout.SOUTH);

        controls(false);
        reset();
    }

    private void controls(boolean accepting) {
        input.putClientProperty("JTextField.placeholderText", accepting
                ? "Type your answer and press Enter" : "Run your program, then type your answers here");
        input.setEnabled(accepting);
        send.setEnabled(accepting);
        end.setEnabled(accepting);
        stop.setEnabled(running);
    }

    private void reset() {
        screen.setText("");
        errors.setLength(0);
        printed = false;
        problems.clear();
        timing.setText(" ");
        status.setText("Ready");
        status.tone(Pill.Tone.PLAIN);
        append("info", "Press Run. Your program's output appears here, and you can type while it runs.\n");
        relayout();
    }

    private void relayout() {
        revalidate();
        repaint();
    }

    private void append(String kind, String text) {
        SimpleAttributeSet style = new SimpleAttributeSet();
        StyleConstants.setForeground(style, switch (kind) {
            case "err" -> ERROR_INK;
            case "in" -> TYPED_INK;
            case "info" -> INFO_INK;
            default -> Theme.CODE_TEXT;
        });
        StyleConstants.setBold(style, kind.equals("in"));
        StyleConstants.setItalic(style, kind.equals("info"));
        StyledDocument document = screen.getStyledDocument();
        try {
            // CodeLab's own notes always start on a fresh line.
            int length = document.getLength();
            if (kind.equals("info") && length > 0 && !document.getText(length - 1, 1).equals("\n"))
                document.insertString(length, "\n", style);
            document.insertString(document.getLength(), text, style);
            screen.setCaretPosition(document.getLength());
        } catch (BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** @param whenIdle called once the run has finished, however it ends */
    void run(Lang lang, String code, Runnable whenIdle) {
        int mine = ++generation;
        onIdle = whenIdle;
        reset();
        screen.setText("");
        running = true;
        runId = "";
        status.setText("Sending…");
        status.tone(Pill.Tone.INFO);
        controls(false);
        Session.task(() -> follow(mine, lang, code));
    }

    /** Runs on a network thread: starts the program, then keeps collecting its output. */
    private void follow(int mine, Lang lang, String code) {
        try {
            String id = session.api.call("liveStart", "language", lang.name(), "code", code).str("runId");
            SwingUtilities.invokeLater(() -> {
                if (mine == generation) runId = id;
            });
            int from = 0;
            long pause = 100;
            while (mine == generation) {
                J reply = session.api.call("liveRead", "runId", id, "from", from);
                from = reply.integer("next");
                boolean done = reply.str("state").equals("DONE");
                SwingUtilities.invokeLater(() -> update(mine, id, lang, reply));
                if (done) return;
                // Check often while output is flowing, and less often while the program waits.
                pause = reply.list("events").isEmpty() ? Math.min(400, pause + 40) : 100;
                Thread.sleep(pause);
            }
            session.api.call("liveStop", "runId", id);
        } catch (Exception error) {
            SwingUtilities.invokeLater(() -> {
                if (mine != generation) return;
                append("err", (error.getMessage() == null ? "The run failed." : error.getMessage()) + "\n");
                finish("SYSTEM_ERROR", 0, lang);
                session.report(this, error);
            });
        }
    }

    private void update(int mine, String id, Lang lang, J reply) {
        if (mine != generation) return;
        runId = id;
        for (J event : reply.list("events")) {
            String kind = event.str("kind");
            append(kind, event.str("text"));
            if (kind.equals("err")) errors.append(event.str("text"));
            if (kind.equals("out")) printed = true;
        }
        switch (reply.str("state")) {
            case "WAITING" -> status.setText("Waiting in line…");
            case "COMPILING" -> status.setText("Compiling…");
            case "RUNNING" -> {
                status.setText("Running");
                if (!input.isEnabled()) {
                    controls(true);
                    input.requestFocusInWindow();
                }
            }
            case "DONE" -> finish(reply.str("verdict"), reply.num("millis"), lang);
            default -> {}
        }
    }

    private void finish(String verdict, long millis, Lang lang) {
        if (!running) return;
        running = false;
        controls(false);
        boolean good = verdict.equals("ACCEPTED");
        status.setText(good ? "Finished" : verdict.equals("STOPPED") ? "Stopped" : codelab.common.Verdict.labelOf(verdict));
        status.tone(good ? Pill.Tone.GOOD : verdict.equals("STOPPED") ? Pill.Tone.PLAIN : Pill.Tone.BAD);
        timing.setText(millis > 0 ? String.format("%.1f s, including time spent waiting for you", millis / 1000.0) : " ");
        if (good && !printed) append("info", "The program ran but printed nothing.\n");
        showProblems(good ? List.of() : Diagnostics.find(lang, errors.toString()));
        onIdle.run();
    }

    private void showProblems(List<Diagnostics.Problem> found) {
        problems.clear();
        found.stream().limit(2).forEach(p -> problems.put(ResultsView.problemCard(p, jumpToLine)));
        if (!found.isEmpty() && found.get(0).line() > 0) jumpToLine.accept(found.get(0).line());
        relayout();
    }

    private void sendLine() {
        if (!running || runId.isEmpty() || !input.isEnabled()) return;
        String line = input.getText();
        input.setText("");
        session.call(this, "liveInput", codelab.common.Json.map("runId", runId, "text", line), ok -> {});
    }

    private void stopRun() {
        if (!runId.isEmpty()) session.call(this, "liveStop", codelab.common.Json.map("runId", runId), ok -> {});
    }

    /** Called when the screen is left: stops any program that is still running. */
    void close() {
        if (!running) return;
        running = false;
        // The following thread notices the new number, stops the program on the server and ends.
        generation++;
    }

    boolean running() { return running; }

    boolean acceptingInput() { return input.isEnabled(); }

    String transcript() { return screen.getText(); }

    void typeForTest(String line) {
        input.setText(line);
        sendLine();
    }
}
