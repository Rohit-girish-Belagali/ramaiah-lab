package codelab.client.ui;

import codelab.client.ApiClient;
import codelab.common.J;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.*;

/** The signed-in connection, shared by all screens. Network calls never block the screen. */
final class Session {
    private static final ExecutorService NETWORK = Executors.newCachedThreadPool(task -> {
        Thread t = new Thread(task, "codelab-network");
        t.setDaemon(true);
        return t;
    });

    final ApiClient api;
    final J user;
    final Map<String, J> languages = new LinkedHashMap<>();
    private final MainWindow window;

    Session(ApiClient api, J user, MainWindow window) {
        this.api = api;
        this.user = user;
        this.window = window;
    }

    MainWindow window() { return window; }

    String starter(String language) {
        J info = languages.get(language);
        return info == null ? "" : info.str("starter");
    }

    String label(String language) {
        J info = languages.get(language);
        return info == null ? language : info.str("label");
    }

    /** Runs work in the background, then delivers the result on the screen thread. */
    static <T> void background(Callable<T> work, Consumer<T> onDone, Consumer<Exception> onError) {
        NETWORK.execute(() -> {
            try {
                T value = work.call();
                SwingUtilities.invokeLater(() -> onDone.accept(value));
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> onError.accept(e));
            }
        });
    }

    static Future<?> task(Runnable work) { return NETWORK.submit(work); }

    /** A server call whose errors are shown as a message; an expired login returns to the sign-in screen. */
    void call(JComponent from, String operation, Map<String, Object> body, Consumer<J> onDone) {
        background(() -> api.call(operation, body), onDone, e -> report(from, e));
    }

    void report(JComponent from, Exception error) {
        if (error instanceof ApiClient.Failure f && f.status == 401) {
            window.signedOut(f.getMessage());
            return;
        }
        String message = error instanceof ApiClient.Failure ? error.getMessage() : "Something went wrong in the app.";
        if (!(error instanceof ApiClient.Failure)) error.printStackTrace();
        Toast.show(from, message, true);
    }
}
