package codelab.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** @param certificate the server's own certificate, or null to use the normal public authorities */
public record ClientOptions(String server, Path certificate, boolean demo) {
    private static final String DEFAULT_CERTIFICATE = "codelab-server.crt";
    private static final String DEFAULT_ADDRESS = "codelab-server.txt";

    /** A file in the current folder, or else in the folder that holds the app. */
    private static Path beside(String name) {
        Path here = Path.of(name);
        if (Files.exists(here)) return here;
        try {
            Path jar = Path.of(ClientOptions.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return jar.resolveSibling(name);
        } catch (java.net.URISyntaxException | RuntimeException e) {
            return here;
        }
    }

    /** Reads flags, then falls back to files a teacher can hand out next to the app. */
    public static ClientOptions from(Map<String, String> flags) {
        String server = flags.get("server");
        if (server == null) {
            try {
                Path file = beside(DEFAULT_ADDRESS);
                server = Files.exists(file) ? Files.readString(file).strip() : "http://127.0.0.1:8443";
            } catch (java.io.IOException e) {
                server = "http://127.0.0.1:8443";
            }
        }
        Path certificate = flags.containsKey("cert") ? Path.of(flags.get("cert")) : beside(DEFAULT_CERTIFICATE);
        return new ClientOptions(server, Files.exists(certificate) ? certificate : null, flags.containsKey("demo"));
    }
}
