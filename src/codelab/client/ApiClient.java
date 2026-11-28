package codelab.client;

import codelab.common.J;
import codelab.common.Json;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Talks to the CodeLab server. Calls block, so the app makes them off the screen thread. */
public final class ApiClient {
    public static final class Failure extends Exception {
        public final int status;

        public Failure(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    private final HttpClient http;
    private final String base;
    private volatile String token;

    public ApiClient(String server, Path certificate) throws Failure {
        String address = server.strip().replaceAll("/+$", "");
        if (!address.contains("://")) address = "https://" + address;
        URI uri;
        try {
            uri = URI.create(address);
        } catch (IllegalArgumentException e) {
            throw new Failure(0, "That server address is not valid.");
        }
        if (uri.getHost() == null) throw new Failure(0, "That server address is not valid.");
        boolean local = Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost());
        if ("http".equals(uri.getScheme()) && !local && !Boolean.getBoolean("codelab.allowInsecure"))
            throw new Failure(0, "Use an https:// address, so your password is encrypted.");
        base = address;
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8));
        if (certificate != null) builder.sslContext(trusting(certificate));
        http = builder.build();
    }

    /** Trusts exactly the certificate the teacher handed out, which suits a server without a domain name. */
    private static SSLContext trusting(Path certificate) throws Failure {
        try (InputStream in = Files.newInputStream(certificate)) {
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            store.setCertificateEntry("codelab", CertificateFactory.getInstance("X.509").generateCertificate(in));
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, factory.getTrustManagers(), null);
            return context;
        } catch (IOException | GeneralSecurityException e) {
            throw new Failure(0, "The server certificate file could not be read.");
        }
    }

    public void setToken(String token) { this.token = token; }

    public J call(String operation, Map<String, Object> body) throws Failure {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + "/api/" + operation))
                .timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)));
        if (token != null) request.header("Authorization", "Bearer " + token);
        try {
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            J json = J.parse(response.body());
            if (response.statusCode() != 200) {
                String message = json.str("error");
                throw new Failure(response.statusCode(), message.isEmpty() ? "The server refused the request." : message);
            }
            return json;
        } catch (IOException e) {
            throw new Failure(0, "Cannot reach the server. Check the address and your connection.");
        } catch (IllegalArgumentException e) {
            throw new Failure(0, "The server sent a reply the app did not understand.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failure(0, "The request was interrupted.");
        }
    }

    public J call(String operation, Object... pairs) throws Failure {
        return call(operation, Json.map(pairs));
    }
}
