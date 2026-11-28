package codelab.mail;

import codelab.common.Brand;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

/** Builds the text of an email safely. */
public final class Messages {
    private static final Pattern ADDRESS = Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9.-]{0,80}[A-Za-z0-9])?\\.[A-Za-z]{2,24}");

    private Messages() {}

    /** Strict on purpose: an address can never carry a line break into the mail headers. */
    public static boolean validAddress(String address) {
        return address.length() <= 120 && ADDRESS.matcher(address).matches() && !address.contains("..");
    }

    private static String header(String text) {
        String oneLine = text.replaceAll("[\\r\\n]+", " ").strip();
        boolean plain = oneLine.chars().allMatch(c -> c >= 32 && c < 127);
        return plain ? oneLine
                : "=?UTF-8?B?" + Base64.getEncoder().encodeToString(oneLine.getBytes(StandardCharsets.UTF_8)) + "?=";
    }

    /** The complete message with headers. The body is base64, so no body line can end the message early. */
    static String render(String from, Email email) {
        if (!validAddress(email.to()) || !validAddress(from)) throw new IllegalArgumentException("Bad email address.");
        String domain = from.substring(from.indexOf('@') + 1);
        return "From: " + Brand.NAME + " <" + from + ">\r\n"
                + "To: <" + email.to() + ">\r\n"
                + "Subject: " + header(email.subject()) + "\r\n"
                + "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now()) + "\r\n"
                + "Message-ID: <" + UUID.randomUUID() + "@" + domain + ">\r\n"
                + "MIME-Version: 1.0\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: base64\r\n\r\n"
                + Base64.getMimeEncoder(76, new byte[] {'\r', '\n'})
                        .encodeToString(email.body().getBytes(StandardCharsets.UTF_8));
    }
}
