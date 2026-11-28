package codelab.mail;

import java.io.IOException;

/** A way of delivering email. The server picks one when it starts. */
public interface Mailer {
    /** False when email has not been set up, so the app can say so instead of failing. */
    boolean ready();

    /** A short description for the teacher, without any secrets. */
    String describe();

    void send(Email email) throws IOException;
}
