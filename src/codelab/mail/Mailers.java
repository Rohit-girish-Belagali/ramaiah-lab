package codelab.mail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;
import java.util.UUID;

/** Chooses how email is delivered. */
public final class Mailers {
    private Mailers() {}

    /** Email is switched off until the person who runs the server sets it up. */
    public static Mailer off() {
        return new Mailer() {
            @Override public boolean ready() { return false; }
            @Override public String describe() { return "Email is not set up on the server."; }
            @Override public void send(Email email) throws IOException { throw new IOException("Email is not set up."); }
        };
    }

    /** Writes each message to a folder instead of sending it. Used by the demo, so no real mail ever goes out. */
    public static Mailer outbox(Path folder) {
        return new Mailer() {
            @Override public boolean ready() { return true; }
            @Override public String describe() { return "Practice mode: emails are saved to a folder, not sent."; }

            @Override public void send(Email email) throws IOException {
                Files.createDirectories(folder);
                Path file = folder.resolve(System.currentTimeMillis() + "-" + UUID.randomUUID() + ".eml");
                Files.writeString(file, Messages.render("codelab@example.com", email), StandardCharsets.UTF_8);
            }
        };
    }

    /**
     * Reads settings from environment variables, so the mail password lives only on the server,
     * never in the code or the data file.
     */
    public static Mailer fromEnvironment(Map<String, String> env) {
        String host = env.getOrDefault("CODELAB_SMTP_HOST", "").strip();
        if (host.isEmpty()) return off();
        return new SmtpMailer(host, Integer.parseInt(env.getOrDefault("CODELAB_SMTP_PORT", "587").strip()),
                env.getOrDefault("CODELAB_SMTP_USER", "").strip(), env.getOrDefault("CODELAB_SMTP_PASSWORD", ""),
                env.getOrDefault("CODELAB_MAIL_FROM", "").strip());
    }
}
