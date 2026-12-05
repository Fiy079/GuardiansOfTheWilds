/**
 * Location.java
 *
 * A place the Explorer can travel to. Each Location tracks its
 * ecoHealth (0-100), which rises when quests are completed there and
 * is the core SDG 13/15 simulation of the game: healing the world is
 * the real victory condition.
 *
 * File format (lore.txt):  LOC|id|name|region|description|biome|ecoHealth
 *
 * @author Guardians of the Wilds
 */
public class Location extends WorldElement {

    /** The biome type (Rainforest, Wetland, Highlands...). */
    private String biome;

    /** Ecological health of this location, 0 (dying) to 100 (thriving). */
    private int ecoHealth;

    /** Minimum ecoHealth required for an Explorer to rest there. */
    public static final int REST_ECO_THRESHOLD = 60;

    /**
     * Constructs a Location.
     *
     * @param id          unique id
     * @param name        display name
     * @param region      region name
     * @param description eco/folklore flavour text
     * @param biome       biome type
     * @param ecoHealth   starting ecological health (clamped 0-100)
     */
    public Location(int id, String name, String region, String description,
                    String biome, int ecoHealth) {
        super(id, name, region, description);
        this.biome = biome;
        this.setEcoHealth(ecoHealth);
    }

    /**
     * Returns the biome type.
     *
     * @return the biome
     */
    public String getBiome() {
        return biome;
    }

    /**
     * Sets the biome type.
     *
     * @param biome the new biome
     */
    public void setBiome(String biome) {
        this.biome = biome;
    }

    /**
     * Returns the current ecological health.
     *
     * @return ecoHealth between 0 and 100
     */
    public int getEcoHealth() {
        return ecoHealth;
    }

    /**
     * Sets the ecological health, clamped to 0-100.
     *
     * @param ecoHealth the new ecoHealth value
     */
    public void setEcoHealth(int ecoHealth) {
        this.ecoHealth = Math.max(0, Math.min(100, ecoHealth));
    }

    /**
     * Adjusts ecological health by a delta (positive = restoration,
     * negative = damage), clamped to 0-100.
     *
     * @param delta how much the ecoHealth should change
     */
    public void adjustEcoHealth(int delta) {
        setEcoHealth(this.ecoHealth + delta);
    }

    /**
     * Returns a human-readable health band for the ecoHealth value.
     *
     * @return "Thriving", "Stable", "Strained", "Dying" etc.
     */
    public String getHealthBand() {
        if (ecoHealth >= 80) {
            return "Thriving";
        }
        if (ecoHealth >= 60) {
            return "Stable";
        }
        if (ecoHealth >= 40) {
            return "Strained";
        }
        if (ecoHealth >= 20) {
            return "Wounded";
        }
        return "Dying";
    }

    /**
     * Returns true when this location is healthy enough (ecoHealth
     * of at least 60) for an Explorer to rest and recover HP here.
     *
     * @return true if resting is allowed
     */
    public boolean canRest() {
        return ecoHealth >= REST_ECO_THRESHOLD;
    }

    /**
     * Renders this location as a console card.
     *
     * @return a formatted multi-line card
     */
    @Override
    public String getFormattedCard() {
        StringBuilder sb = new StringBuilder();
        sb.append("  +--------------------------------------------------\n");
        sb.append("  | LOCATION #").append(getId()).append("  ").append(getName()).append('\n');
        sb.append("  | Region : ").append(getRegion()).append("   Biome: ").append(biome).append('\n');
        sb.append("  | Eco    : ").append(ecoHealth).append("/100 (").append(getHealthBand()).append(")\n");
        sb.append("  | Lore   : ").append(getDescription());
        return sb.toString();
    }

    /**
     * Serialises this location to its lore.txt payload.
     *
     * @return id|name|region|description|biome|ecoHealth
     */
    @Override
    public String formatForFile() {
        return getId() + "|" + getName() + "|" + getRegion() + "|"
                + getDescription() + "|" + biome + "|" + ecoHealth;
    }

    /**
     * Reconstructs a Location from the pipe-delimited payload that
     * followed the "LOC|" prefix on a lore.txt line.
     *
     * @param payload the part of the line after "LOC|"
     * @return the parsed Location, or null if malformed
     */
    public static Location fromFilePayload(String payload) {
        String[] parts = payload.split("\\|");
        if (parts.length < 6) {
            return null;
        }
        try {
            return new Location(Integer.parseInt(parts[0].trim()), parts[1],
                    parts[2], parts[3], parts[4],
                    Integer.parseInt(parts[5].trim()));
        } catch (NumberFormatException nfe) {
            return null;
        }
    }
}
