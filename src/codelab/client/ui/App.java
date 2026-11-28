package codelab.client.ui;

import codelab.client.ClientOptions;
import codelab.common.Brand;
import javax.swing.SwingUtilities;

/** Starts the desktop app. */
public final class App {
    private App() {}

    public static void launch(ClientOptions options) {
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        System.setProperty("apple.awt.application.name", Brand.NAME);
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            new MainWindow(options).setVisible(true);
        });
    }
}
