package codelab.mail;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A small SMTP client for services such as Amazon SES or Gmail. Except for a test server on this
 * computer, it insists on an encrypted connection with a verified certificate before it logs in.
 */
public final class SmtpMailer implements Mailer {
    private static final int TIMEOUT = 20_000;

    private final String host;
    private final int port;
    private final String user;
    private final String password;
    private final String from;

    public SmtpMailer(String host, int port, String user, String password, String from) {
        if (!Messages.validAddress(from)) throw new IllegalArgumentException("CODELAB_MAIL_FROM is not an email address.");
        this.host = host;
        this.port = port;
        this.user = user;
        this.password = password;
        this.from = from;
    }

    @Override public boolean ready() { return true; }

    @Override public String describe() { return "Sends from " + from + " through " + host; }

    @Override public void send(Email email) throws IOException {
        String message = Messages.render(from, email);
        boolean local = Set.of("localhost", "127.0.0.1").contains(host);
        try (Socket plain = new Socket()) {
            plain.connect(new InetSocketAddress(host, port), TIMEOUT);
            plain.setSoTimeout(TIMEOUT);
            // Port 465 is encrypted from the first byte. Other ports upgrade with STARTTLS.
            Connection c = new Connection(port == 465 ? secure(plain) : plain);
            c.expect(220);
            String features = c.command("EHLO codelab", 250);
            if (port != 465 && !local) {
                if (!features.contains("STARTTLS"))
                    throw new IOException("The mail server does not offer encryption, so nothing was sent.");
                c.command("STARTTLS", 220);
                c = new Connection(secure(plain));
                c.command("EHLO codelab", 250);
            }
            if (!user.isEmpty()) {
                c.command("AUTH LOGIN", 334);
                c.command(encode(user), 334);
                c.secret(encode(password), 235);
            }
            c.command("MAIL FROM:<" + from + ">", 250);
            c.command("RCPT TO:<" + email.to() + ">", 250);
            c.command("DATA", 354);
            c.command(message + "\r\n.", 250);
            c.writeLine("QUIT");
        }
    }

    private SSLSocket secure(Socket socket) throws IOException {
        SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                .createSocket(socket, host, port, true);
        SSLParameters parameters = tls.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        tls.setSSLParameters(parameters);
        tls.startHandshake();
        return tls;
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static final class Connection {
        private final BufferedReader in;
        private final OutputStream out;

        Connection(Socket socket) throws IOException {
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            out = socket.getOutputStream();
        }

        void writeLine(String line) throws IOException {
            out.write((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
        }

        String command(String line, int expected) throws IOException {
            writeLine(line);
            return expect(expected);
        }

        /** Like command, but a refusal never repeats what was sent. */
        void secret(String line, int expected) throws IOException {
            writeLine(line);
            try {
                expect(expected);
            } catch (IOException e) {
                throw new IOException("The mail server rejected the username or password.");
            }
        }

        String expect(int code) throws IOException {
            StringBuilder reply = new StringBuilder();
            String line;
            do {
                line = in.readLine();
                if (line == null) throw new IOException("The mail server closed the connection.");
                reply.append(line).append('\n');
                if (reply.length() > 8000) throw new IOException("The mail server's reply was too long.");
            } while (line.length() > 3 && line.charAt(3) == '-');
            if (!line.startsWith(Integer.toString(code)))
                throw new IOException("The mail server said: " + line.substring(0, Math.min(160, line.length())));
            return reply.toString();
        }
    }
}
