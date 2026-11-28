package codelab.server;

/** An error whose message is safe to show to the person using the app. */
public class ApiException extends RuntimeException {
    public final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public static ApiException bad(String message) { return new ApiException(400, message); }
    public static ApiException forbidden() { return new ApiException(403, "You are not allowed to do that."); }
    public static ApiException missing(String what) { return new ApiException(404, what + " was not found."); }
}
