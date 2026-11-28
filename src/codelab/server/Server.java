package codelab.server;

import codelab.common.Brand;
import codelab.common.J;
import codelab.common.Json;
import codelab.judge.*;
import codelab.mail.Mailers;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** The CodeLab server: a small JSON-over-HTTP(S) service in front of {@link Api}. */
public final class Server implements AutoCloseable {
    private static final int MAX_BODY = 256 * 1024;

    public record Options(Path data, String host, int port, Path keystore, String keystorePassword,
                          String sandbox, int workers, boolean demo, boolean allowInsecureLan) {
        /** How many interactive terminals may be open at once. */
        int liveLimit() { return Math.max(12, workers * 4); }
    }

    private final HttpServer http;
    private final ExecutorService requests = Executors.newFixedThreadPool(48);
    private final JobQueue queue;
    private final LiveRuns live;
    private final MailQueue mail;
    private final boolean tls;

    private Server(HttpServer http, JobQueue queue, LiveRuns live, MailQueue mail, boolean tls) {
        this.live = live;
        this.mail = mail;
        this.http = http;
        this.queue = queue;
        this.tls = tls;
    }

    public String url() {
        InetSocketAddress at = http.getAddress();
        String host = at.getAddress().isAnyLocalAddress() ? "localhost" : at.getAddress().getHostAddress();
        return (tls ? "https://" : "http://") + host + ":" + at.getPort();
    }

    public static Sandbox createSandbox(String choice) {
        boolean mac = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("mac");
        return switch (choice) {
            case "mac" -> new MacSandbox();
            case "docker" -> new DockerSandbox();
            case "auto" -> mac ? new MacSandbox() : new DockerSandbox();
            default -> throw new IllegalArgumentException("Unknown sandbox: " + choice);
        };
    }

    public static Server start(Options options) throws IOException, GeneralSecurityException {
        InetAddress address = InetAddress.getByName(options.host());
        boolean local = address.isLoopbackAddress();
        boolean tls = options.keystore() != null;
        if (options.demo() && !local)
            throw new IllegalStateException("Demo mode has public passwords, so it only runs on this computer.");
        if (!local && !tls && !options.allowInsecureLan())
            throw new IllegalStateException("Refusing to send passwords over a network without HTTPS. "
                    + "Use --keystore, or --allow-insecure-lan on a network you trust.");

        Judge judge = new Judge(createSandbox(options.sandbox()));
        List<String> problems = SandboxCheck.run(judge);
        if (!problems.isEmpty())
            throw new IllegalStateException("The sandbox safety check failed, so the server will not start.\n"
                    + String.join("\n", problems));
        System.out.println("Safety check passed (" + judge.sandbox().name() + ").");

        Store store = new Store(options.data());
        JobQueue queue = new JobQueue(options.workers(), 400);
        LiveRuns live = new LiveRuns(judge.sandbox(), options.liveLimit(), options.workers());
        // The demo never sends real email, whatever the environment says.
        MailQueue mail = new MailQueue(options.demo() ? Mailers.outbox(options.data().resolve("outbox"))
                : Mailers.fromEnvironment(System.getenv()));
        System.out.println("Email: " + mail.mailer().describe());
        String publicUrl = System.getenv().getOrDefault("CODELAB_PUBLIC_URL", "ask your teacher for the address");
        Api api = new Api(store, judge, queue, live, mail, publicUrl);
        if (options.demo()) DemoData.seed(store, api);
        else createTeacherIfNeeded(store);
        api.resumeUnjudged();

        // Drop clients that send or read too slowly.
        System.setProperty("sun.net.httpserver.maxReqTime", "30");
        System.setProperty("sun.net.httpserver.maxRspTime", "60");
        InetSocketAddress bind = new InetSocketAddress(address, options.port());
        HttpServer http;
        if (tls) {
            HttpsServer https = HttpsServer.create(bind, 128);
            https.setHttpsConfigurator(new HttpsConfigurator(sslContext(options.keystore(), options.keystorePassword())));
            http = https;
        } else {
            http = HttpServer.create(bind, 128);
        }
        Server server = new Server(http, queue, live, mail, tls);
        http.createContext("/api/", exchange -> handle(api, exchange));
        http.createContext("/health", exchange -> respond(exchange, 200, Json.map("status", "ok")));
        http.setExecutor(server.requests);
        http.start();
        System.out.println(Brand.NAME + " server is ready at " + server.url() + "  (" + queue.workers() + " judge workers)");
        return server;
    }

    private static void createTeacherIfNeeded(Store store) throws IOException {
        if (store.hasTeacher()) return;
        String password = Passwords.generate(14);
        store.addUser("teacher", "Teacher", true, Passwords.hash(password), true);
        store.save();
        Path note = store.directory().resolve("first-login.txt");
        Files.writeString(note, "username: teacher\ntemporary password: " + password
                + "\nYou will be asked to change it. Delete this file afterwards.\n");
        Store.restrict(note, "rw-------");
        System.out.println("A teacher account was created. Its temporary password is in " + note.toAbsolutePath());
    }

    private static SSLContext sslContext(Path keystore, String password) throws IOException, GeneralSecurityException {
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(keystore)) {
            keys.load(in, password.toCharArray());
        }
        KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys, password.toCharArray());
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(managers.getKeyManagers(), null, null);
        return context;
    }

    private static void handle(Api api, HttpExchange exchange) throws IOException {
        try {
            if (!exchange.getRequestMethod().equals("POST")) throw new ApiException(405, "Use POST.");
            byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
            if (body.length > MAX_BODY) throw new ApiException(413, "That request is too large.");
            J json = body.length == 0 ? J.of(null) : J.parse(new String(body, StandardCharsets.UTF_8));
            String header = exchange.getRequestHeaders().getFirst("Authorization");
            String token = header != null && header.startsWith("Bearer ") ? header.substring(7) : null;
            String operation = exchange.getRequestURI().getPath().substring("/api/".length());
            respond(exchange, 200, api.call(operation, json, token,
                    exchange.getRemoteAddress().getAddress().getHostAddress()));
        } catch (ApiException e) {
            respond(exchange, e.status, Json.map("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            respond(exchange, 400, Json.map("error", "The request was not understood."));
        } catch (RuntimeException e) {
            e.printStackTrace();
            respond(exchange, 500, Json.map("error", "Something went wrong on the server."));
        }
    }

    private static void respond(HttpExchange exchange, int status, Object value) throws IOException {
        byte[] bytes = Json.write(value).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Override public void close() {
        http.stop(0);
        requests.shutdownNow();
        queue.shutdown();
        live.shutdown();
        mail.shutdown();
    }
}
