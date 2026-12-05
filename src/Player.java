/**
 * Player.java
 *
 * Explorer (player) account with RPG stats. A Player has:
 * <ul>
 *   <li>HP - current health points, capped at 100, death at 0</li>
 *   <li>STR - strength, gates strength-based stat-check quests</li>
 *   <li>AGI - agility, gates agility-based stat-check quests</li>
 *   <li>LCK - luck, gates luck-based stat-check quests and adds a
 *              random luck bonus to every quest attempt</li>
 *   <li>turnCount - how many "turns" (player actions) have elapsed;
 *              environmental turn events fire after each action</li>
 * </ul>
 *
 * UN SDG alignment: SDG 13/15 - training and resting teach players
 * that a healthy adventurer, like a healthy ecosystem, needs balance.
 *
 * File format (users.txt):
 * username|password|role|hp|str|agi|lck|turnCount|discoveredQuestIds
 *
 * @author Guardians of the Wilds
 */
public class Player extends User {

    /** Maximum HP a Player can ever have. */
    public static final int MAX_HP = 100;

    /** Maximum value any single stat (STR/AGI/LCK) can reach. */
    public static final int STAT_CAP = 10;

    /** HP cost of one training session. */
    public static final int TRAIN_HP_COST = 15;

    /** Minimum HP required to survive a training session. */
    public static final int TRAIN_HP_MIN = 15;

    private int hp;
    private int strength;
    private int agility;
    private int luck;
    private int turnCount;

    /**
     * Ids of quests this player has learned about by talking to the
     * NPCs who guard them. A quest can only be attempted after it is
     * discovered this way (plain array, no Collections).
     */
    private final int[] discoveredQuests = new int[60];
    private int discoveredCount = 0;

    /**
     * Creates a brand new Explorer with starting stats.
     *
     * @param username the login name
     * @param password the login password
     */
    public Player(String username, String password) {
        super(username, password, "EXPLORER");
        this.hp = 100;
        this.strength = 3;
        this.agility = 3;
        this.luck = 2;
        this.turnCount = 0;
    }

    /**
     * Rehydrates an Explorer from persisted fields. Used by FileManager.
     *
     * @param username  login name
     * @param password  login password
     * @param hp        persisted health points
     * @param strength  persisted strength stat
     * @param agility   persisted agility stat
     * @param luck      persisted luck stat
     * @param turnCount persisted turn counter
     */
    public Player(String username, String password, int hp, int strength,
                  int agility, int luck, int turnCount) {
        super(username, password, "EXPLORER");
        this.hp = hp;
        this.strength = strength;
        this.agility = agility;
        this.luck = luck;
        this.turnCount = turnCount;
    }

    /**
     * Returns the current health points.
     *
     * @return current HP (0-100)
     */
    public int getHp() {
        return hp;
    }

    /**
     * Returns the strength stat.
     *
     * @return STR value (0-10)
     */
    public int getStrength() {
        return strength;
    }

    /**
     * Returns the agility stat.
     *
     * @return AGI value (0-10)
     */
    public int getAgility() {
        return agility;
    }

    /**
     * Returns the luck stat.
     *
     * @return LCK value (0-10)
     */
    public int getLuck() {
        return luck;
    }

    /**
     * Returns how many player actions (turns) have elapsed.
     *
     * @return the turn counter
     */
    public int getTurnCount() {
        return turnCount;
    }

    /**
     * Records that this player has learned about a quest from an NPC.
     * Duplicate ids are ignored.
     *
     * @param questId the discovered quest id
     */
    public void discoverQuest(int questId) {
        if (hasDiscovered(questId)) {
            return;
        }
        if (discoveredCount >= discoveredQuests.length) {
            return; // discovery ledger full; oldest entries stay valid
        }
        discoveredQuests[discoveredCount] = questId;
        discoveredCount++;
    }

    /**
     * Returns true if this player has already learned about the quest.
     *
     * @param questId the quest id to check
     * @return true if discovered
     */
    public boolean hasDiscovered(int questId) {
        for (int i = 0; i < discoveredCount; i++) {
            if (discoveredQuests[i] == questId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true when the player has no health left.
     *
     * @return true if hp has reached 0
     */
    public boolean isDefeated() {
        return hp <= 0;
    }

    /**
     * Recovers health points, clamped to MAX_HP.
     *
     * @param amount how much HP to recover (negative values are ignored)
     */
    public void rest(int amount) {
        if (amount <= 0) {
            return;
        }
        this.hp = Math.min(hp + amount, MAX_HP);
    }

    /**
     * Applies damage, clamped so HP never drops below 0.
     *
     * @param amount how much HP to lose (negative values are ignored)
     */
    public void takeDamage(int amount) {
        if (amount <= 0) {
            return;
        }
        this.hp = Math.max(hp - amount, 0);
    }

    /**
     * Costs 15 HP and randomly increases STR, AGI, or LCK by +1
     * (up to the cap of 10). Only works when HP is above 15, so
     * exhausted adventurers must rest before training again.
     *
     * @return a short human-readable description of the outcome,
     *         or null if training was not possible
     */
    public String trainRandomStat() {
        if (hp <= TRAIN_HP_MIN) {
            return null;
        }
        if (strength >= STAT_CAP && agility >= STAT_CAP && luck >= STAT_CAP) {
            return null; // nothing left to train
        }
        takeDamage(TRAIN_HP_COST);
        // Keep re-rolling until we hit a stat that is below the cap.
        while (true) {
            int pick = (int) (Math.random() * 3);
            if (pick == 0 && strength < STAT_CAP) {
                strength++;
                return "You lift and carry heavy branches. STR +1 (now " + strength + "), HP -15.";
            }
            if (pick == 1 && agility < STAT_CAP) {
                agility++;
                return "You run and jump between the trees. AGI +1 (now " + agility + "), HP -15.";
            }
            if (pick == 2 && luck < STAT_CAP) {
                luck++;
                return "You help a small animal in trouble. LCK +1 (now " + luck + "), HP -15.";
            }
        }
    }

    /**
     * Records that one more player action (turn) has elapsed.
     */
    public void incrementTurn() {
        turnCount++;
    }

    /**
     * Renders the character sheet shown by the Explorer menu.
     *
     * @return a formatted multi-line character sheet
     */
    public String getCharacterSheet() {
        StringBuilder sb = new StringBuilder();
        sb.append("  Name : ").append(getUsername()).append(" the Explorer\n");
        sb.append("  HP   : ").append(hp).append("/").append(MAX_HP).append("\n");
        sb.append("  STR  : ").append(strength).append("   AGI: ").append(agility)
          .append("   LCK: ").append(luck).append("\n");
        sb.append("  Turns survived: ").append(turnCount);
        return sb.toString();
    }

    /**
     * Serialises this Explorer to one pipe-delimited line of users.txt.
     * Player lines are longer than base User lines; the role field
     * tells FileManager which parser to use. The last field is the
     * comma-separated list of discovered (NPC-revealed) quest ids.
     *
     * @return username|password|EXPLORER|hp|str|agi|lck|turnCount|discoveredIds
     */
    @Override
    public String toFileString() {
        StringBuilder discovered = new StringBuilder();
        for (int i = 0; i < discoveredCount; i++) {
            if (i > 0) {
                discovered.append(',');
            }
            discovered.append(discoveredQuests[i]);
        }
        return getUsername() + "|" + getPassword() + "|" + getRole() + "|"
                + hp + "|" + strength + "|" + agility + "|" + luck + "|" + turnCount
                + "|" + discovered;
    }

    /**
     * Reconstructs a Player from a full pipe-delimited users.txt line.
     *
     * @param line one raw line of users.txt
     * @return the parsed Player, or null if the line is malformed
     */
    public static Player fromFileString(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 8) {
            return null;
        }
        try {
            Player player = new Player(parts[0], parts[1],
                    Integer.parseInt(parts[3].trim()),
                    Integer.parseInt(parts[4].trim()),
                    Integer.parseInt(parts[5].trim()),
                    Integer.parseInt(parts[6].trim()),
                    Integer.parseInt(parts[7].trim()));
            if (parts.length >= 9 && !parts[8].trim().isEmpty()) {
                String[] ids = parts[8].trim().split(",");
                for (int i = 0; i < ids.length; i++) {
                    try {
                        player.discoverQuest(Integer.parseInt(ids[i].trim()));
                    } catch (NumberFormatException nfe) {
                        // Skip a malformed id; the rest still load.
                    }
                }
            }
            return player;
        } catch (NumberFormatException nfe) {
            return null;
        }
    }
}
