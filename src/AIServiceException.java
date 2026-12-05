/**
 * AIServiceException.java
 *
 * Custom checked exception thrown by {@link AIHelper} whenever the
 * AI narration service cannot be used: config.txt is missing, the
 * API key is empty or invalid, or the network/HTTP call fails.
 *
 * Callers are REQUIRED to catch this exception and fall back to an
 * offline message so the game stays 100% playable without a key.
 *
 * @author Guardians of the Wilds
 */
public class AIServiceException extends Exception {

    /**
     * Creates an AI service failure with a user-presentable message.
     *
     * @param message what went wrong, in player-friendly wording
     */
    public AIServiceException(String message) {
        super(message);
    }

    /**
     * Creates an AI service failure wrapping an underlying cause
     * (for example an IOException from HttpURLConnection).
     *
     * @param message user-presentable description of the failure
     * @param cause   the underlying network/IO exception
     */
    public AIServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
