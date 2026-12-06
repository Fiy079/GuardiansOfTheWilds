/**
 * GameValidationException.java
 *
 * Custom checked exception thrown by the backend (WorldManager /
 * Player) when a player or storyteller action is invalid: attempting
 * an unknown or undiscovered quest, resting at an unhealthy
 * location, submitting an incomplete world-entry form, and so on.
 *
 * The Swing GUI catches this exception and shows the message in a
 * friendly dialog, so invalid input never crashes the program.
 *
 * @author Guardians of the Wilds
 */
public class GameValidationException extends Exception {

    /**
     * Creates a validation failure with a user-presentable message.
     *
     * @param message what was invalid, in player-friendly wording
     */
    public GameValidationException(String message) {
        super(message);
    }
}
