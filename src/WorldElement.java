/**
 * WorldElement.java
 *
 * Abstract parent of everything that can appear in the world's lore
 * file: Locations (places) and NonPlayerCharacters (folklore figures).
 * Each WorldElement knows how to render itself as a card in the
 * console and how to serialise itself into lore.txt.
 *
 * UN SDG alignment: SDG 15 (Life on Land) - every element of the world
 * carries a description that teaches something about real ecosystems,
 * biomes, or conservation folklore.
 *
 * lore.txt line shape:  LOC|...  or  NPC|...
 * The prefix is what makes polymorphic loading possible.
 *
 * @author Guardians of the Wilds
 */
public abstract class WorldElement {

    /** Unique numeric id of this element within its array. */
    private int id;

    /** Display name of the element. */
    private String name;

    /** Region of the world the element belongs to. */
    private String region;

    /** Free-text description (eco-education / folklore flavour). */
    private String description;

    /**
     * Constructs a world element.
     *
     * @param id          unique id
     * @param name        display name
     * @param region      region name
     * @param description flavour text
     */
    public WorldElement(int id, String name, String region, String description) {
        this.id = id;
        this.name = name;
        this.region = region;
        this.description = description;
    }

    /**
     * Returns the element id.
     *
     * @return the unique id
     */
    public int getId() {
        return id;
    }

    /**
     * Sets the element id (used when re-indexing after a deletion).
     *
     * @param id the new id
     */
    public void setId(int id) {
        this.id = id;
    }

    /**
     * Returns the display name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the display name.
     *
     * @param name the new name
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Returns the region.
     *
     * @return the region name
     */
    public String getRegion() {
        return region;
    }

    /**
     * Sets the region.
     *
     * @param region the new region name
     */
    public void setRegion(String region) {
        this.region = region;
    }

    /**
     * Returns the description.
     *
     * @return the flavour text
     */
    public String getDescription() {
        return description;
    }

    /**
     * Sets the description.
     *
     * @param description the new flavour text
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * Renders this element as a pretty console card. Subclasses must
     * implement this to add their own fields (biome/ecoHealth or
     * roleTitle/personality).
     *
     * @return a formatted multi-line card
     */
    public abstract String getFormattedCard();

    /**
     * Serialises this element to one lore.txt line, WITHOUT the
     * LOC|/NPC| polymorphism prefix (FileManager adds that).
     *
     * @return the pipe-delimited payload for one line
     */
    public abstract String formatForFile();
}
