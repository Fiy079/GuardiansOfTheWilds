/**
 * Quest.java
 *
 * A stat-check quest anchored to a Location. To attempt a quest, an
 * Explorer rolls their base stat (STR/AGI/LCK) plus a random luck
 * bonus against the quest's difficulty. Success restores the
 * location's ecoHealth; failure costs the Explorer HP.
 *
 * File format (quests.txt):
 * questId|title|locationId|requiredStat|difficulty|ecoReward|hpPenalty|isCompleted
 *
 * @author Guardians of the Wilds
 */
public class Quest {

    /** Unique quest id. */
    private int questId;

    /** Display title of the quest. */
    private String title;

    /** The Location this quest heals (or harms) when attempted. */
    private int locationId;

    /** Which stat is tested: "STR", "AGI", or "LCK". */
    private String requiredStat;

    /** Difficulty 1-12; the player's effective roll must meet it. */
    private int difficulty;

    /** EcoHealth restored to the location on success. */
    private int ecoReward;

    /** XP gained by the player on success. */
    private int xpReward;

    /** HP lost by the player on failure. */
    private int hpPenalty;

    /** Whether this quest has already been completed. */
    private boolean isCompleted;

    /** Lowest allowed difficulty. */
    public static final int MIN_DIFFICULTY = 1;

    /** Highest allowed difficulty. */
    public static final int MAX_DIFFICULTY = 12;

    /**
     * Constructs a quest with an explicit XP reward (used by the
     * Swing GUI quest-builder).
     *
     * @param questId      unique quest id
     * @param title        display title
     * @param locationId   target location id
     * @param requiredStat "STR", "AGI", or "LCK"
     * @param difficulty   difficulty rating 1-12
     * @param ecoReward    ecoHealth restored on success
     * @param xpReward     XP granted on success
     * @param hpPenalty    energy lost on failure
     * @param isCompleted  completion flag
     */
    public Quest(int questId, String title, int locationId, String requiredStat,
                 int difficulty, int ecoReward, int xpReward, int hpPenalty,
                 boolean isCompleted) {
        this.questId = questId;
        this.title = title;
        this.locationId = locationId;
        setRequiredStat(requiredStat);
        setDifficulty(difficulty);
        this.ecoReward = ecoReward;
        this.xpReward = xpReward;
        this.hpPenalty = hpPenalty;
        this.isCompleted = isCompleted;
    }

    /**
     * Constructs a quest with the default XP reward of 2.
     *
     * @param questId      unique quest id
     * @param title        display title
     * @param locationId   target location id
     * @param requiredStat "STR", "AGI", or "LCK"
     * @param difficulty   difficulty rating 1-12
     * @param ecoReward    ecoHealth restored on success
     * @param hpPenalty    energy lost on failure
     * @param isCompleted  completion flag
     */
    public Quest(int questId, String title, int locationId, String requiredStat,
                 int difficulty, int ecoReward, int hpPenalty, boolean isCompleted) {
        this(questId, title, locationId, requiredStat, difficulty, ecoReward, 2,
                hpPenalty, isCompleted);
    }

    /**
     * Returns the quest id.
     *
     * @return the quest id
     */
    public int getQuestId() {
        return questId;
    }

    /**
     * Sets the quest id (used when re-indexing after a deletion).
     *
     * @param questId the new quest id
     */
    public void setQuestId(int questId) {
        this.questId = questId;
    }

    /**
     * Returns the quest title.
     *
     * @return the title
     */
    public String getTitle() {
        return title;
    }

    /**
     * Sets the quest title.
     *
     * @param title the new title
     */
    public void setTitle(String title) {
        this.title = title;
    }

    /**
     * Returns the target location id.
     *
     * @return the location id
     */
    public int getLocationId() {
        return locationId;
    }

    /**
     * Sets the target location id.
     *
     * @param locationId the new location id
     */
    public void setLocationId(int locationId) {
        this.locationId = locationId;
    }

    /**
     * Returns which stat the quest tests.
     *
     * @return "STR", "AGI", or "LCK"
     */
    public String getRequiredStat() {
        return requiredStat;
    }

    /**
     * Sets and normalises the tested stat (case-insensitive; anything
     * unrecognised falls back to "STR" so the file never breaks the game).
     *
     * @param requiredStat the stat to test
     */
    public void setRequiredStat(String requiredStat) {
        if (requiredStat == null) {
            this.requiredStat = "STR";
            return;
        }
        String s = requiredStat.trim().toUpperCase();
        if (s.equals("AGI") || s.equals("LCK") || s.equals("WIS")) {
            this.requiredStat = s;
        } else {
            this.requiredStat = "STR";
        }
    }

    /**
     * Returns the difficulty rating.
     *
     * @return difficulty 1-12
     */
    public int getDifficulty() {
        return difficulty;
    }

    /**
     * Sets the difficulty, clamped to 1-12.
     *
     * @param difficulty the new difficulty
     */
    public void setDifficulty(int difficulty) {
        this.difficulty = Math.max(MIN_DIFFICULTY, Math.min(MAX_DIFFICULTY, difficulty));
    }

    /**
     * Returns the ecoHealth reward on success.
     *
     * @return the eco reward
     */
    public int getEcoReward() {
        return ecoReward;
    }

    /**
     * Sets the ecoHealth reward on success.
     *
     * @param ecoReward the new eco reward
     */
    public void setEcoReward(int ecoReward) {
        this.ecoReward = ecoReward;
    }

    /**
     * Returns the XP reward on success.
     *
     * @return the XP reward
     */
    public int getXpReward() {
        return xpReward;
    }

    /**
     * Sets the XP reward on success.
     *
     * @param xpReward the new XP reward
     */
    public void setXpReward(int xpReward) {
        this.xpReward = xpReward;
    }

    /**
     * Returns the energy penalty on failure.
     *
     * @return the energy penalty
     */
    public int getHpPenalty() {
        return hpPenalty;
    }

    /**
     * Sets the HP penalty on failure.
     *
     * @param hpPenalty the new HP penalty
     */
    public void setHpPenalty(int hpPenalty) {
        this.hpPenalty = hpPenalty;
    }

    /**
     * Returns whether the quest has been completed.
     *
     * @return true if completed
     */
    public boolean isCompleted() {
        return isCompleted;
    }

    /**
     * Marks the quest completed or reopens it.
     *
     * @param completed the new completion state
     */
    public void setCompleted(boolean completed) {
        isCompleted = completed;
    }

    /**
     * Renders this quest as a console/GUI listing text.
     *
     * @return a formatted multi-line quest description
     */
    public String getFormattedCard() {
        StringBuilder sb = new StringBuilder();
        sb.append("  Quest #").append(questId).append("  ").append(title).append('\n');
        sb.append("    At Location #").append(locationId)
          .append(" | Requires: ").append(statDisplayName())
          .append(" >= ").append(difficulty).append('\n');
        sb.append("    Rewards: +").append(ecoReward).append(" ecoHealth, +")
          .append(xpReward).append(" XP")
          .append(" | Risk: -").append(hpPenalty).append(" energy on failure")
          .append(" | Status: ").append(isCompleted ? "COMPLETED" : "OPEN");
        return sb.toString();
    }

    /**
     * Returns the display name of the tested stat: STR -> Strength,
     * AGI -> Agility, LCK -> Luck.
     *
     * @return the friendly stat name
     */
    public String statDisplayName() {
        if ("AGI".equals(requiredStat)) {
            return "Agility (AGI)";
        }
        if ("LCK".equals(requiredStat)) {
            return "Luck (LCK)";
        }
        if ("WIS".equals(requiredStat)) {
            return "Wisdom (WIS)";
        }
        return "Strength (STR)";
    }

    /**
     * Serialises this quest to one quests.txt line. XP reward
     * (9th field) is optional on load for backward compatibility.
     *
     * @return questId|title|locationId|requiredStat|difficulty|ecoReward|xpReward|hpPenalty|isCompleted
     */
    public String formatForFile() {
        return questId + "|" + title + "|" + locationId + "|" + requiredStat
                + "|" + difficulty + "|" + ecoReward + "|" + xpReward + "|" + hpPenalty
                + "|" + isCompleted;
    }

    /**
     * Reconstructs a Quest from one quests.txt line. Accepts both
     * the new 9-field format (with xpReward) and the old 8-field
     * format (xpReward defaults to 2).
     *
     * @param line one raw quests.txt line
     * @return the parsed Quest, or null if malformed
     */
    public static Quest fromFileString(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 8) {
            return null;
        }
        try {
            if (parts.length >= 9) {
                return new Quest(Integer.parseInt(parts[0].trim()), parts[1],
                        Integer.parseInt(parts[2].trim()), parts[3],
                        Integer.parseInt(parts[4].trim()),
                        Integer.parseInt(parts[5].trim()),
                        Integer.parseInt(parts[6].trim()),
                        Integer.parseInt(parts[7].trim()),
                        Boolean.parseBoolean(parts[8].trim()));
            }
            // Old 8-field format: field 6 was hpPenalty, field 7 completed.
            return new Quest(Integer.parseInt(parts[0].trim()), parts[1],
                    Integer.parseInt(parts[2].trim()), parts[3],
                    Integer.parseInt(parts[4].trim()),
                    Integer.parseInt(parts[5].trim()),
                    2, // default XP
                    Integer.parseInt(parts[6].trim()),
                    Boolean.parseBoolean(parts[7].trim()));
        } catch (NumberFormatException nfe) {
            return null;
        }
    }
}
