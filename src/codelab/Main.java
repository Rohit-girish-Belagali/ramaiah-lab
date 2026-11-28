package codelab;

import codelab.client.ClientOptions;
import codelab.client.ui.App;
import codelab.common.Brand;
import codelab.server.Server;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * One jar, three modes:
 *   demo     a sample class on this computer, server and app together
 *   server   the judge server (run on the teacher's computer or on AWS)
 *   client   the desktop app for students and the teacher (default)
 */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        List<String> list = new ArrayList<>(Arrays.asList(args));
        String mode = !list.isEmpty() && !list.get(0).startsWith("--") ? list.remove(0) : "client";
        try {
            Map<String, String> flags = flags(list);
            switch (mode) {
                case "server" -> server(flags);
                case "demo" -> demo(flags);
                case "client" -> App.launch(ClientOptions.from(flags));
                default -> {
                    System.err.println("Usage: java -jar codelab.jar [client | server | demo] [--option value]");
                    System.exit(2);
                }
            }
        } catch (Exception e) {
            System.err.println(Brand.NAME + " could not start: " + e.getMessage());
            System.exit(1);
        }
    }

    private static Map<String, String> flags(List<String> args) {
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < args.size(); i++) {
            String name = args.get(i);
            if (!name.startsWith("--")) throw new IllegalArgumentException("Unexpected argument " + name);
            boolean hasValue = i + 1 < args.size() && !args.get(i + 1).startsWith("--");
            out.put(name.substring(2), hasValue ? args.get(++i) : "true");
        }
        return out;
    }

    private static int defaultWorkers() {
        return Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() / 2));
    }

    private static Server.Options options(Map<String, String> f, Path data, int port, boolean demo) {
        String keystore = f.get("keystore");
        String password = System.getenv().getOrDefault("CODELAB_KEYSTORE_PASSWORD", "");
        return new Server.Options(data, f.getOrDefault("host", "127.0.0.1"), port,
                keystore == null ? null : Path.of(keystore), password, f.getOrDefault("sandbox", "auto"),
                Integer.parseInt(f.getOrDefault("workers", Integer.toString(defaultWorkers()))), demo,
                f.containsKey("allow-insecure-lan"));
    }

    private static void server(Map<String, String> f) throws Exception {
        boolean demo = f.containsKey("demo");
        Path data = Path.of(f.getOrDefault("data", demo ? "demo-data" : "data"));
        Server server = Server.start(options(f, data, Integer.parseInt(f.getOrDefault("port", "8443")), demo));
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        Thread.currentThread().join();
    }

    private static void demo(Map<String, String> f) throws Exception {
        Path data = f.containsKey("data") ? Path.of(f.get("data")) : Files.createTempDirectory("codelab-demo-");
        Server server = Server.start(options(f, data, Integer.parseInt(f.getOrDefault("port", "0")), true));
        Map<String, String> client = new HashMap<>(Map.of("server", server.url(), "demo", "true"));
        App.launch(ClientOptions.from(client));
    }
}
