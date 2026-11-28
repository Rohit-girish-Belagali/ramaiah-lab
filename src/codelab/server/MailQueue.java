package codelab.server;

import codelab.common.Json;
import codelab.mail.Email;
import codelab.mail.Mailer;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

/** Sends emails one at a time in the background and remembers whether each one went out. */
final class MailQueue {
    private static final long GAP_MILLIS = 120;

    private static final class Delivery {
        final String username;
        final String address;
        volatile String state = "WAITING";
        volatile String problem = "";

        Delivery(String username, String address) {
            this.username = username;
            this.address = address;
        }
    }

    record Letter(String username, Email email) {}

    private final Mailer mailer;
    private final Map<String, List<Delivery>> batches = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<Delivery>> eldest) { return size() > 30; }
    });
    private final ExecutorService sender = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "mail-sender");
        t.setDaemon(true);
        return t;
    });

    MailQueue(Mailer mailer) { this.mailer = mailer; }

    Mailer mailer() { return mailer; }

    /** Returns a batch id to check progress with. Message text, including passwords, is dropped once sent. */
    String send(List<Letter> letters) {
        String id = Store.newId();
        List<Delivery> deliveries = new ArrayList<>();
        batches.put(id, deliveries);
        for (Letter letter : letters) {
            Delivery delivery = new Delivery(letter.username(), letter.email().to());
            deliveries.add(delivery);
            sender.execute(() -> {
                try {
                    mailer.send(letter.email());
                    delivery.state = "SENT";
                    Thread.sleep(GAP_MILLIS);
                } catch (IOException | IllegalArgumentException e) {
                    delivery.problem = e.getMessage() == null ? "Could not send." : e.getMessage();
                    delivery.state = "FAILED";
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        return id;
    }

    Map<String, Object> status(String batchId) {
        List<Delivery> deliveries = batches.get(batchId);
        if (deliveries == null) throw ApiException.missing("That email batch");
        return Json.map("done", deliveries.stream().noneMatch(d -> d.state.equals("WAITING")),
                "deliveries", deliveries.stream().map(d -> Json.map("username", d.username, "email", d.address,
                        "state", d.state, "problem", d.problem)).toList());
    }

    void shutdown() { sender.shutdownNow(); }
}
