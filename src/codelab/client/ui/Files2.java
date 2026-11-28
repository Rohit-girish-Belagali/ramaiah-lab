package codelab.client.ui;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import javax.swing.*;

/** Small helpers for saving files from the app. */
final class Files2 {
    private Files2() {}

    /** Asks where to save, and asks again before replacing a file. Returns null if cancelled. */
    static File chooseSave(JComponent from, String suggestedName) {
        JFileChooser dialog = new JFileChooser();
        dialog.setSelectedFile(new File(suggestedName));
        if (dialog.showSaveDialog(from) != JFileChooser.APPROVE_OPTION) return null;
        File target = dialog.getSelectedFile();
        if (target.exists() && JOptionPane.showConfirmDialog(from, "Replace " + target.getName() + "?",
                "File exists", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return null;
        return target;
    }

    /** Limits a file with passwords to its owner, where the system supports it. */
    static void keepPrivate(Path file) {
        try {
            if (file.getFileSystem().supportedFileAttributeViews().contains("posix"))
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (IOException ignored) {
            // The file is already saved; tighter permissions are an extra.
        }
    }
}
