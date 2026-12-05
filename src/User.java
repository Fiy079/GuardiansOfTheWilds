/**
 * User.java
 *
 * Base class representing any account that can log in to
 * Guardians of the Wilds: Eco-Quest RPG.
 *
 * Two roles exist:
 * <ul>
 *   <li>STORYTELLER - the admin/world-builder role</li>
 *   <li>EXPLORER    - the player role</li>
 * </ul>
 *
 * UN SDG alignment: SDG 4 (Quality Education) - the game itself is an
 * interactive learning tool about ecology and local folklore.
 *
 * File format (users.txt):  username|password|role
 *
 * @author Guardians of the Wilds
 */
public class User {

    /** The login name of the account. */
    private String username;

    /** The login password (plain text, this is a console teaching game). */
    private String password;

    /** Either "STORYTELLER" or "EXPLORER". */
    private String role;

    /**
     * Constructs a new user account.
     *
     * @param username the login name
     * @param password the login password
     * @param role     "STORYTELLER" or "EXPLORER"
     */
    public User(String username, String password, String role) {
        this.username = username;
        this.password = password;
        this.role = role;
    }

    /**
     * Returns the login name.
     *
     * @return the username
     */
    public String getUsername() {
        return username;
    }

    /**
     * Returns the login password.
     *
     * @return the password
     */
    public String getPassword() {
        return password;
    }

    /**
     * Returns the account role.
     *
     * @return "STORYTELLER" or "EXPLORER"
     */
    public String getRole() {
        return role;
    }

    /**
     * Sets the login password (used by the Storyteller account manager).
     *
     * @param password the new password
     */
    public void setPassword(String password) {
        this.password = password;
    }

    /**
     * Serialises this account to one pipe-delimited line of users.txt.
     *
     * @return username|password|role
     */
    public String toFileString() {
        return username + "|" + password + "|" + role;
    }

    /**
     * Reconstructs a User from one line of users.txt.
     * Expected line shape: username|password|role
     *
     * @param line one raw line read from users.txt
     * @return the parsed User, or null if the line is malformed
     */
    public static User fromFileString(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 3) {
            return null;
        }
        return new User(parts[0], parts[1], parts[2]);
    }
}
