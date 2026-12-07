/**
 * NonPlayerCharacter.java
 *
 * A folklore figure who lives at a Location and speaks to the Explorer.
 * NPCs are the cultural-heritage half of the game (UN SDG 4): each one
 * carries a role title and personality drawn from regional folklore,
 * and their AI-generated in-character hints teach conservation wisdom.
 *
 * File format (lore.txt):  NPC|id|name|region|description|roleTitle|personality|locationId
 *
 * @author Guardians of the Wilds
 */
public class NonPlayerCharacter extends WorldElement {

    /** Folklore role title, e.g. "River Spirit Elder". */
    private String roleTitle;

    /** One-line personality, e.g. "Wise, teasing, protective of otters". */
    private String personality;

    /** Id of the Location this NPC calls home. */
    private int locationId;

    /**
     * Constructs an NPC.
     *
     * @param id          unique id
     * @param name        display name
     * @param region      region name
     * @param description lore / backstory text
     * @param roleTitle   folklore role title
     * @param personality one-line personality
     * @param locationId  home Location id
     */
    public NonPlayerCharacter(int id, String name, String region, String description,
                              String roleTitle, String personality, int locationId) {
        super(id, name, region, description);
        this.roleTitle = roleTitle;
        this.personality = personality;
        this.locationId = locationId;
    }

    /**
     * Returns the folklore role title.
     *
     * @return the role title
     */
    public String getRoleTitle() {
        return roleTitle;
    }

    /**
     * Returns the NPC's clean display name for speech lines and
     * lists: the plain name, with the role title appended ONLY when
     * the name does not already carry a "the ..." epithet (so
     * "Lily the Guide" prints as "Lily the Guide" - never "Lily the
     * Guide the Firefly Guide", and "Adam the Wanderer" never gains
     * a second epithet).
     *
     * @return the clean display name
     */
    public String getDisplayName() {
        String name = getName() == null ? "" : getName().trim();
        String role = roleTitle == null ? "" : roleTitle.trim();
        if (name.isEmpty()) {
            return role.isEmpty() ? "The spirit" : "The " + role;
        }
        // Name already carries an epithet ("X the Y"): print as-is.
        if (name.toLowerCase().contains(" the ")) {
            return name;
        }
        // Skip the role when the name already contains its text.
        if (!role.isEmpty()
                && name.toLowerCase().contains(role.toLowerCase())) {
            return name;
        }
        return name + " the " + role;
    }

    /**
     * Sets the folklore role title.
     *
     * @param roleTitle the new role title
     */
    public void setRoleTitle(String roleTitle) {
        this.roleTitle = roleTitle;
    }

    /**
     * Returns the one-line personality.
     *
     * @return the personality
     */
    public String getPersonality() {
        return personality;
    }

    /**
     * Sets the one-line personality.
     *
     * @param personality the new personality
     */
    public void setPersonality(String personality) {
        this.personality = personality;
    }

    /**
     * Returns the id of the home Location.
     *
     * @return the home location id
     */
    public int getLocationId() {
        return locationId;
    }

    /**
     * Sets the id of the home Location.
     *
     * @param locationId the new home location id
     */
    public void setLocationId(int locationId) {
        this.locationId = locationId;
    }

    /**
     * Renders this NPC as a console card, including the name of its
     * home location when one can be found by the caller-supplied
     * location name (resolved by WorldManager before printing).
     *
     * @return a formatted multi-line card
     */
    @Override
    public String getFormattedCard() {
        StringBuilder sb = new StringBuilder();
        sb.append("  +--------------------------------------------------\n");
        sb.append("  | NPC #").append(getId()).append("  ").append(getName())
          .append(", ").append(roleTitle).append('\n');
        sb.append("  | Region     : ").append(getRegion()).append('\n');
        sb.append("  | Personality: ").append(personality).append('\n');
        sb.append("  | Home       : Location #").append(locationId).append('\n');
        sb.append("  | Lore       : ").append(getDescription());
        return sb.toString();
    }

    /**
     * Serialises this NPC to its lore.txt payload.
     *
     * @return id|name|region|description|roleTitle|personality|locationId
     */
    @Override
    public String formatForFile() {
        return getId() + "|" + getName() + "|" + getRegion() + "|"
                + getDescription() + "|" + roleTitle + "|" + personality
                + "|" + locationId;
    }

    /**
     * Reconstructs an NPC from the pipe-delimited payload that
     * followed the "NPC|" prefix on a lore.txt line.
     *
     * @param payload the part of the line after "NPC|"
     * @return the parsed NPC, or null if malformed
     */
    public static NonPlayerCharacter fromFilePayload(String payload) {
        String[] parts = payload.split("\\|");
        if (parts.length < 7) {
            return null;
        }
        try {
            return new NonPlayerCharacter(Integer.parseInt(parts[0].trim()), parts[1],
                    parts[2], parts[3], parts[4], parts[5],
                    Integer.parseInt(parts[6].trim()));
        } catch (NumberFormatException nfe) {
            return null;
        }
    }
}
