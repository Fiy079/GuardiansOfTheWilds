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

    /** HP lost by the player on failure. */
    private int hpPenalty;

    /** Whether this quest has already been completed. */
    private boolean isCompleted;

    /** Lowest allowed difficulty. */
    public static final int MIN_DIFFICULTY = 1;

    /** Highest allowed difficulty. */
    public static final int MAX_DIFFICULTY = 12;

    /**
     * Constructs a quest.
     *
     * @param questId      unique quest id
     * @param title        display title
     * @param locationId   target location id
     * @param requiredStat "STR", "AGI", or "LCK"
     * @param difficulty   difficulty rating 1-12
     * @param ecoReward    ecoHealth restored on success
     * @param hpPenalty    HP lost on failure
     * @param isCompleted  completion flag
     */
    public Quest(int questId, String title, int locationId, String requiredStat,
                 int difficulty, int ecoReward, int hpPenalty, boolean isCompleted) {
        this.questId = questId;
        this.title = title;
        this.locationId = locationId;
        setRequiredStat(requiredStat);
        setDifficulty(difficulty);
        this.ecoReward = ecoReward;
        this.hpPenalty = hpPenalty;
        this.isCompleted = isCompleted;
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
        if (s.equals("AGI") || s.equals("LCK")) {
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
     * Returns the HP penalty on failure.
     *
     * @return the HP penalty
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
     * Renders this quest as a console listing line.
     *
     * @return a formatted multi-line quest description
     */
    public String getFormattedCard() {
        StringBuilder sb = new StringBuilder();
        sb.append("  Quest #").append(questId).append("  ").append(title).append('\n');
        sb.append("    At Location #").append(locationId)
          .append(" | Tests ").append(requiredStat)
          .append(" | Difficulty ").append(difficulty).append('/').append(MAX_DIFFICULTY).append('\n');
        sb.append("    Rewards: +").append(ecoReward).append(" ecoHealth")
          .append(" | Risk: -").append(hpPenalty).append(" HP on failure")
          .append(" | Status: ").append(isCompleted ? "COMPLETED" : "OPEN");
        return sb.toString();
    }

    /**
     * Serialises this quest to one quests.txt line.
     *
     * @return questId|title|locationId|requiredStat|difficulty|ecoReward|hpPenalty|isCompleted
     */
    public String formatForFile() {
        return questId + "|" + title + "|" + locationId + "|" + requiredStat
                + "|" + difficulty + "|" + ecoReward + "|" + hpPenalty + "|" + isCompleted;
    }

    /**
     * Reconstructs a Quest from one quests.txt line.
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
            return new Quest(Integer.parseInt(parts[0].trim()), parts[1],
                    Integer.parseInt(parts[2].trim()), parts[3],
                    Integer.parseInt(parts[4].trim()),
                    Integer.parseInt(parts[5].trim()),
                    Integer.parseInt(parts[6].trim()),
                    Boolean.parseBoolean(parts[7].trim()));
        } catch (NumberFormatException nfe) {
            return null;
        }
    }
}
