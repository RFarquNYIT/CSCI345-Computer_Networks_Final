package messenger;

/**
 * Shared protocol constants and helper methods.
 * This starter uses one UTF-encoded command per line.
 */
public final class Protocol {
    private Protocol() {}

    public static final String LOGIN = "LOGIN";
    public static final String LOGIN_OK = "LOGIN_OK";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String MESSAGE = "MESSAGE";
    public static final String STATUS = "STATUS";
    public static final String USERS = "USERS";
    public static final String FILE = "FILE";
    public static final String QUIT = "QUIT";

    /** Split a command while preserving empty fields. */
    public static String[] split(String line) {
        return line.split("\\|", -1);
    }
}
