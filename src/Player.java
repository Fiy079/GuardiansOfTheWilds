/**
 * Player.java
 *
 * Explorer (player) account with RPG stats. A Player has:
 * <ul>
 *   <li>Energy - current health/energy, capped at the level-based
 *       maximum, 0 = collapse (forced ending)</li>
 *   <li>Strength (STR) - heavy physical work (clearing, planting, hauling)</li>
 *   <li>Wisdom (WIS) - reading signs, observation, quest insight</li>
 *   <li>Agility (AGI) - dodging hazards and reducing energy loss</li>
 *   <li>Luck (LCK) - improves training success and event outcomes</li>
 *   <li>XP and Level - gained by completing quests; every 3 XP
 *       grants a level, and each level adds +5 max energy.</li>
 *   <li>turnCount - how many "turns" (player actions) have elapsed;
 *              eco-degradation events roll after each action</li>
 * </ul>
 *
 * Gameplay effects of the stats (beyond quest checks):
 * <ul>
 *   <li>Agility - every environmental hazard that would drain
 *       energy triggers an agility dodge check; high agility
 *       reduces or nullifies the damage.</li>
 *   <li>Luck - the training failure chance is reduced by 1% per
 *       luck point, and luck adds its value to quest-attempt
 *       wisdom-bonus rolls (in WorldManager).</li>
 * </ul>
 *
 * File format (users.txt):
 * username|password|role|energy|str|wis|agi|lck|turnCount|xp|level|discoveredQuestIds
 *
 * Older formats (str/nat/wis and str/agi/lck legacy lines) still
 * load: a Nature value maps to Agility and the fourth stat defaults.
 *
 * @author Guardians of the Wilds
 */
public class Player extends User {

    /** Base maximum energy a Player starts with. */
    public static final int BASE_MAX_ENERGY = 100;

    /** Hard ceiling for maximum energy: maxEnergy is LOCKED at 100 -
     *  level-ups never raise it, so Energy always displays cleanly
     *  out of /100. */
    public static final int MAX_ENERGY_CEILING = 100;

    /** Legacy constant kept for save compatibility; no longer used
     *  (level-ups grant no extra max energy). */
    public static final int ENERGY_PER_LEVEL = 0;

    /** XP needed per level. */
    public static final int XP_PER_LEVEL = 3;

    /** Maximum value any single stat (STR/WIS/AGI/LCK) can reach. */
    public static final int STAT_CAP = 10;

    /** Minimum value any single stat can drain to. */
    public static final int STAT_FLOOR = 1;

    /** Stat boost codes for boostStat(): Strength. */
    public static final int BOOST_STR = 0;

    /** Stat boost codes for boostStat(): Agility. */
    public static final int BOOST_AGI = 1;

    /** Stat boost codes for boostStat(): Luck. */
    public static final int BOOST_LCK = 2;

    /** Stat boost codes for boostStat(): Wisdom. */
    public static final int BOOST_WIS = 3;

    /** Energy cost of one training session. */
    public static final int TRAIN_ENERGY_COST = 15;

    /** Minimum energy required to survive a training session. */
    public static final int TRAIN_ENERGY_MIN = 15;

    /** Base chance (percent) that a training session fails. */
    public static final int TRAIN_FAIL_CHANCE_BASE = 20;

    private int energy;
    private int strength;
    private int wisdom;
    private int agility;
    private int luck;
    private int turnCount;
    private int xp;
    private int level;

    /**
     * Ids of quests this player has learned about by talking to the
     * NPCs who guard them. A quest can only be attempted after it is
     * discovered this way (plain array, no Collections).
     */
    private final int[] discoveredQuests = new int[60];
    private int discoveredCount = 0;

    /**
     * Ids of NPCs this player has already spoken to during the
     * CURRENT visit to a location. The list resets whenever the
     * player travels (a new visit means NPCs may be met again).
     * Plain array, no Collections.
     */
    private final int[] spokenNpcIds = new int[30];
    private int spokenCount = 0;

    /**
     * Creates a brand new Explorer with starting stats.
     *
     * @param username the login name
     * @param password the login password
     */
    public Player(String username, String password) {
        super(username, password, "EXPLORER");
        this.energy = 100;
        this.strength = 3;
        this.wisdom = 2;
        this.agility = 2;
        this.luck = 2;
        this.turnCount = 0;
        this.xp = 0;
        this.level = 1;
    }

    /**
     * Rehydrates an Explorer from persisted fields. Used by FileManager.
     *
     * @param username  login name
     * @param password  login password
     * @param energy    persisted energy
     * @param strength  persisted Strength stat
     * @param wisdom    persisted Wisdom stat
     * @param agility   persisted Agility stat
     * @param luck      persisted Luck stat
     * @param turnCount persisted turn counter
     * @param xp        persisted experience points
     * @param level     persisted level
     */
    public Player(String username, String password, int energy, int strength,
                  int wisdom, int agility, int luck, int turnCount,
                  int xp, int level) {
        super(username, password, "EXPLORER");
        this.level = Math.max(1, level);
        // Clamp persisted energy into [0, maxEnergy] so a corrupted
        // save file can never show impossible values like 120/105.
        this.energy = Math.min(getMaxEnergy(), Math.max(0, energy));
        this.strength = strength;
        this.wisdom = wisdom;
        this.agility = agility;
        this.luck = luck;
        this.turnCount = turnCount;
        this.xp = xp;
    }

    /**
     * Returns the maximum energy for the player's current level.
     *
     * @return max energy (100 + 5 per level above 1)
     */
    public int getMaxEnergy() {
        // LOCKED at 100: maxEnergy never grows with level, so energy
        // always displays cleanly out of /100 (fix for 20/105).
        return MAX_ENERGY_CEILING;
    }

    /**
     * Returns the current energy.
     *
     * @return current energy (0..max)
     */
    public int getHp() {
        return Math.min(getMaxEnergy(), Math.max(0, energy));
    }

    /**
     * Returns the current energy (GUI-friendly alias of getHp()).
     *
     * @return current energy
     */
    public int getEnergy() {
        return Math.min(getMaxEnergy(), Math.max(0, energy));
    }

    /**
     * Returns the Strength stat.
     *
     * @return STR value (1-10)
     */
    public int getStrength() {
        return strength;
    }

    /**
     * Returns the Wisdom stat.
     *
     * @return WIS value (1-10)
     */
    public int getWisdom() {
        return wisdom;
    }

    /**
     * Returns the Luck stat (was the old Nature/AGI display slot).
     *
     * @return LCK value (1-10)
     */
    public int getLuck() {
        return luck;
    }

    /**
     * Returns the Agility stat.
     *
     * @return AGI value (1-10)
     */
    public int getAgility() {
        return agility;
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
     * Returns the current experience points.
     *
     * @return XP total
     */
    public int getXp() {
        return xp;
    }

    /**
     * Returns the current level.
     *
     * @return level (starts at 1)
     */
    public int getLevel() {
        return level;
    }

    /**
     * Returns true when the player has no energy left.
     *
     * @return true if energy has reached 0
     */
    public boolean isDefeated() {
        return energy <= 0;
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
     * Hides a quest from this player's board again (used when a
     * quest attempt FAILS): the quest becomes unavailable until the
     * player speaks to an NPC once more to re-unlock it, preventing
     * spam-retries. Plain-array left-shift removal.
     *
     * @param questId the quest id to forget
     */
    public void undiscoverQuest(int questId) {
        for (int i = 0; i < discoveredCount; i++) {
            if (discoveredQuests[i] == questId) {
                // Shift the remaining ids left over the removed slot.
                for (int j = i; j < discoveredCount - 1; j++) {
                    discoveredQuests[j] = discoveredQuests[j + 1];
                }
                discoveredCount--;
                return;
            }
        }
    }

    /**
     * Returns how many quests this player has discovered (for
     * per-account campaign snapshots).
     *
     * @return the discovered-quest count
     */
    public int getDiscoveredCount() {
        return discoveredCount;
    }

    /**
     * Returns the discovered quest id at the given index (for
     * per-account campaign snapshots).
     *
     * @param index the index (0..getDiscoveredCount()-1)
     * @return the quest id
     */
    public int getDiscoveredAt(int index) {
        if (index < 0 || index >= discoveredCount) {
            return -1;
        }
        return discoveredQuests[index];
    }

    /**
     * Clears ALL discovered quests (used when restoring a fresh or
     * another account's campaign state).
     */
    public void clearAllDiscovered() {
        discoveredCount = 0;
    }

    /**
     * Clears the spoken mark for ONE NPC (used when a quest attempt
     * fails, so that area's NPC request is re-enabled and the player
     * can talk again to re-unlock the quest). Does NOT change other
     * NPCs' spoken state.
     *
     * @param npcId the NPC element id to re-enable
     */
    public void clearSpokenNpc(int npcId) {
        for (int i = 0; i < spokenCount; i++) {
            if (spokenNpcIds[i] == npcId) {
                for (int j = i; j < spokenCount - 1; j++) {
                    spokenNpcIds[j] = spokenNpcIds[j + 1];
                }
                spokenCount--;
                return;
            }
        }
    }

    /**
     * Records that this player has spoken to an NPC during the
     * current visit. Duplicate ids are ignored.
     *
     * @param npcId the NPC element id
     */
    public void markNpcSpoken(int npcId) {
        if (hasSpokenTo(npcId)) {
            return;
        }
        if (spokenCount >= spokenNpcIds.length) {
            return;
        }
        spokenNpcIds[spokenCount] = npcId;
        spokenCount++;
    }

    /**
     * Returns true if this player has spoken to the NPC during the
     * current visit.
     *
     * @param npcId the NPC element id
     * @return true if already spoken
     */
    public boolean hasSpokenTo(int npcId) {
        for (int i = 0; i < spokenCount; i++) {
            if (spokenNpcIds[i] == npcId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Clears the spoken-NPC list. Called when the player travels to
     * a new location - a fresh visit means NPCs can be met again.
     */
    public void resetSpokenNpcs() {
        spokenCount = 0;
    }

    /**
     * Recovers energy, clamped to the level-based maximum.
     *
     * @param amount how much energy to recover (negative ignored)
     */
    public void rest(int amount) {
        if (amount <= 0) {
            return;
        }
        this.energy = Math.min(energy + amount, getMaxEnergy());
    }

    /**
     * Applies damage, clamped so energy never drops below 0.
     *
     * @param amount how much energy to lose (negative ignored)
     */
    public void takeDamage(int amount) {
        if (amount <= 0) {
            return;
        }
        this.energy = Math.max(energy - amount, 0);
    }

    /**
     * AGILITY DODGE: applies hazard damage after an agility check.
     * The dodge roll is 2 x Agility + a random 0-9; a roll of 10+
     * nullifies the damage entirely, 5-9 halves it (rounded up).
     * Higher agility means hazards hurt far less.
     *
     * @param amount the raw hazard damage
     * @return the amount actually applied
     */
    public int takeDamageWithDodge(int amount) {
        if (amount <= 0) {
            return 0;
        }
        int dodgeRoll = agility * 2 + (int) (Math.random() * 10);
        int applied;
        if (dodgeRoll >= 10) {
            applied = 0;
        } else if (dodgeRoll >= 5) {
            applied = (amount + 1) / 2;
        } else {
            applied = amount;
        }
        takeDamage(applied);
        return applied;
    }

    /**
     * Drains Strength by 1, clamped at the floor of 1.
     */
    public void drainStrength() {
        this.strength = Math.max(STAT_FLOOR, strength - 1);
    }

    /**
     * Directly boosts a stat by +1 with NO energy cost - the quest
     * completion reward. Clamped at the cap of 10.
     *
     * @param code BOOST_STR, BOOST_AGI, BOOST_LCK, or BOOST_WIS
     * @return the new stat value, or -1 when already at the cap
     */
    public int boostStat(int code) {
        if (code == BOOST_STR) {
            if (strength >= STAT_CAP) {
                return -1;
            }
            strength++;
            return strength;
        }
        if (code == BOOST_AGI) {
            if (agility >= STAT_CAP) {
                return -1;
            }
            agility++;
            return agility;
        }
        if (code == BOOST_LCK) {
            if (luck >= STAT_CAP) {
                return -1;
            }
            luck++;
            return luck;
        }
        if (code == BOOST_WIS) {
            if (wisdom >= STAT_CAP) {
                return -1;
            }
            wisdom++;
            return wisdom;
        }
        return -1;
    }

    /**
     * Drains Wisdom by 1, clamped at the floor of 1.
     */
    public void drainWisdom() {
        this.wisdom = Math.max(STAT_FLOOR, wisdom - 1);
    }

    /**
     * Drains Agility by 1, clamped at the floor of 1.
     */
    public void drainAgility() {
        this.agility = Math.max(STAT_FLOOR, agility - 1);
    }

    /**
     * Drains Luck by 1, clamped at the floor of 1.
     */
    public void drainLuck() {
        this.luck = Math.max(STAT_FLOOR, luck - 1);
    }

    /**
     * Grants experience points and processes any level-ups.
     * Each level grants +5 maximum energy and heals 10 energy.
     *
     * @param amount how many XP to grant
     * @return the number of levels gained (0 if none)
     */
    public int gainXp(int amount) {
        if (amount <= 0) {
            return 0;
        }
        this.xp += amount;
        int levelsGained = 0;
        while (this.xp >= level * XP_PER_LEVEL) {
            this.xp -= level * XP_PER_LEVEL;
            level++;
            levelsGained++;
            rest(10); // a level-up refreshes the spirit
        }
        return levelsGained;
    }

    /**
     * Returns the effective training failure chance for this player:
     * the 20% base reduced by 1% per Luck point (min 5%).
     *
     * @return the failure chance in percent
     */
    public int getTrainFailChance() {
        return Math.max(5, TRAIN_FAIL_CHANCE_BASE - luck);
    }

    /**
     * Costs 15 energy and randomly raises Strength, Wisdom, Agility,
     * or Luck by +1 (up to the cap of 10). The failure chance is the
     * Luck-adjusted base (LUCK helps training succeed). A failure
     * grants nothing but the energy cost is still paid. Only works
     * when energy is above 15.
     *
     * @return a short description of the outcome, or null if training
     *         was not possible (too tired, or all stats capped)
     */
    public String trainRandomStat() {
        if (energy <= TRAIN_ENERGY_MIN) {
            return null;
        }
        if (strength >= STAT_CAP && wisdom >= STAT_CAP
                && agility >= STAT_CAP && luck >= STAT_CAP) {
            return null; // nothing left to train
        }
        takeDamage(TRAIN_ENERGY_COST);

        // Training failure: Luck-reduced chance.
        if ((int) (Math.random() * 100) < getTrainFailChance()) {
            return "FAIL: " + randomFailReason() + " No stat change. Energy -15.";
        }

        // Keep re-rolling until we hit a stat that is below the cap.
        while (true) {
            int pick = (int) (Math.random() * 4);
            if (pick == 0 && strength < STAT_CAP) {
                strength++;
                return "OK: You hauled branches and built muscle. STR +1 (now "
                        + strength + "), Energy -15.";
            }
            if (pick == 1 && wisdom < STAT_CAP) {
                wisdom++;
                return "OK: You studied the land and learned its tricks. WIS +1 (now "
                        + wisdom + "), Energy -15.";
            }
            if (pick == 2 && agility < STAT_CAP) {
                agility++;
                return "OK: You sprinted rough trails until your footing was sure. "
                        + "AGI +1 (now " + agility + "), Energy -15.";
            }
            if (pick == 3 && luck < STAT_CAP) {
                luck++;
                return "OK: You helped a stranger and good fortune followed. "
                        + "LCK +1 (now " + luck + "), Energy -15.";
            }
        }
    }

    /**
     * Returns one random training-failure flavour reason.
     *
     * @return a short failure reason
     */
    private String randomFailReason() {
        int pick = (int) (Math.random() * 3);
        if (pick == 0) {
            return "You ran out of steam halfway.";
        }
        if (pick == 1) {
            return "A storm wrecked your training session.";
        }
        return "Loud noises broke your focus.";
    }

    /**
     * Records that one more player action (turn) has elapsed.
     */
    public void incrementTurn() {
        turnCount++;
    }

    /**
     * Renders the character sheet shown by the GUI stats panel.
     *
     * @return a formatted multi-line character sheet
     */
    public String getCharacterSheet() {
        StringBuilder sb = new StringBuilder();
        sb.append("  Name : ").append(getUsername()).append(" the Explorer\n");
        sb.append("  Level: ").append(level).append(" (XP ").append(xp).append("/")
          .append(level * XP_PER_LEVEL).append(")\n");
        sb.append("  Energy: ").append(energy).append("/").append(getMaxEnergy()).append("\n");
        sb.append("  STR  : ").append(strength).append("   WIS: ").append(wisdom)
          .append("   AGI: ").append(agility).append("   LCK: ").append(luck).append("\n");
        sb.append("  Turns taken: ").append(turnCount);
        return sb.toString();
    }

    /**
     * Serialises this Explorer to one pipe-delimited line of users.txt.
     * The last field is the comma-separated list of discovered
     * (NPC-revealed) quest ids.
     *
     * @return username|password|EXPLORER|energy|str|wis|agi|lck|turns|xp|level|discovered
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
                + energy + "|" + strength + "|" + wisdom + "|" + agility + "|"
                + luck + "|" + turnCount + "|" + xp + "|" + level + "|"
                + discovered;
    }

    /**
     * Reconstructs a Player from a full pipe-delimited users.txt line.
     * Accepts the current 12-field format
     * (energy|str|wis|agi|lck|turns|xp|level|discovered), the older
     * 11-field Nature format (str|nat|wis -> nature maps to agility,
     * luck defaults to 2), and legacy 9-field lines.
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
            int energy = Integer.parseInt(parts[3].trim());
            int strength = Integer.parseInt(parts[4].trim());
            Player player;
            if (parts.length >= 12) {
                // Current: str|wis|agi|lck|turns|xp|level|discovered
                player = new Player(parts[0], parts[1], energy, strength,
                        Integer.parseInt(parts[5].trim()),
                        Integer.parseInt(parts[6].trim()),
                        Integer.parseInt(parts[7].trim()),
                        Integer.parseInt(parts[8].trim()),
                        Integer.parseInt(parts[9].trim()),
                        Integer.parseInt(parts[10].trim()));
                loadDiscovered(player, parts[11]);
            } else if (parts.length == 11) {
                // Old Nature format: str|nat|wis|turns|xp|level|discovered.
                // Nature becomes Agility; Luck defaults to 2.
                player = new Player(parts[0], parts[1], energy, strength,
                        Integer.parseInt(parts[6].trim()),
                        Integer.parseInt(parts[5].trim()),
                        2,
                        Integer.parseInt(parts[7].trim()),
                        Integer.parseInt(parts[8].trim()),
                        Integer.parseInt(parts[9].trim()));
                loadDiscovered(player, parts[10]);
            } else if (parts.length == 9 || parts.length == 10) {
                // Legacy 9/10-field: energy|str|agi|lck|turns[|xp].
                player = new Player(parts[0], parts[1], energy, strength,
                        Integer.parseInt(parts[6].trim()),
                        Integer.parseInt(parts[5].trim()),
                        Integer.parseInt(parts[6].trim()),
                        Integer.parseInt(parts[7].trim()),
                        parts.length >= 10
                                ? Integer.parseInt(parts[8].trim()) : 0,
                        1);
                loadDiscovered(player, parts[parts.length - 1]);
            } else {
                // 8-field legacy: no stats beyond str/agi/lck.
                player = new Player(parts[0], parts[1], energy, strength,
                        2, Integer.parseInt(parts[5].trim()),
                        Integer.parseInt(parts[6].trim()),
                        Integer.parseInt(parts[7].trim()), 0, 1);
            }
            return player;
        } catch (NumberFormatException nfe) {
            return null;
        }
    }

    /**
     * Loads the comma-separated discovered-quest id list into a player.
     *
     * @param player the target player
     * @param field  the raw comma-separated field ("" allowed)
     */
    private static void loadDiscovered(Player player, String field) {
        if (field == null) {
            return;
        }
        String trimmed = field.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        String[] ids = trimmed.split(",");
        for (int i = 0; i < ids.length; i++) {
            try {
                player.discoverQuest(Integer.parseInt(ids[i].trim()));
            } catch (NumberFormatException nfe) {
                // Skip a malformed id; the rest still load.
            }
        }
    }
}
