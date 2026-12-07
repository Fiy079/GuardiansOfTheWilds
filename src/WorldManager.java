/**
 * WorldManager.java
 *
 * The game engine. Holds ALL mutable state in fixed-size plain
 * arrays with int counters (NO Java Collections anywhere):
 * <ul>
 *   <li>User[20]       users / userCount</li>
 *   <li>WorldElement[100] elements / elementCount (Locations AND
 *       NPCs live together in one polymorphic array)</li>
 *   <li>Quest[50]      quests / questCount</li>
 * </ul>
 *
 * Implements CRUD (including array-shift deletion), quest attempts
 * with stat checks, the post-action turn event system, and campaign
 * conclusion with ending tiers and the AI-generated final paragraph.
 *
 * UN SDG alignment: quest success heals Location ecoHealth (SDG 15),
 * turn events model climate hazards and nature's resilience (SDG 13),
 * and NPC folklore teaches environmental stewardship (SDG 4).
 *
 * @author Guardians of the Wilds
 */
public class WorldManager {

    /** Accounts (Storytellers and Explorers/Players). */
    private final User[] users = new User[20];
    private int userCount = 0;

    /** All world lore: Locations and NonPlayerCharacters together. */
    private final WorldElement[] elements = new WorldElement[100];
    private int elementCount = 0;

    /** All stat-check quests. Grows automatically (plain-array copy)
     *  when full, so quests are truly unlimited. */
    private Quest[] quests = new Quest[50];
    private int questCount = 0;

    /** Growth increment when the quest array needs to expand. */
    private static final int QUEST_ARRAY_GROWTH = 25;

    /** Chance weight for the nature-blessing turn event (percent). */
    private static final int BLESSING_CHANCE = 30; // percent

    /** Reference used for AI narration (may be null in offline mode). */
    private final AIHelper aiHelper;

    /**
     * Constructs the world manager. The AIHelper may be null (fully
     * offline game); every AI call site guards for this.
     *
     * @param aiHelper the configured AI helper, or null for offline
     */
    public WorldManager(AIHelper aiHelper) {
        this.aiHelper = aiHelper;
    }

    // ------------------------------------------------------------------
    // Accessors used by FileManager / MenuUI
    // ------------------------------------------------------------------

    /**
     * Returns the user array (occupied slots: 0..userCount-1).
     *
     * @return the fixed-size user array
     */
    public User[] getUsers() {
        return users;
    }

    /**
     * Returns the world element array.
     *
     * @return the fixed-size element array
     */
    public WorldElement[] getElements() {
        return elements;
    }

    /**
     * Returns the quest array.
     *
     * @return the fixed-size quest array
     */
    public Quest[] getQuests() {
        return quests;
    }

    /**
     * Returns how many accounts are stored.
     *
     * @return the user counter
     */
    public int getUserCount() {
        return userCount;
    }

    /**
     * Sets the user counter (used by FileManager during load).
     *
     * @param userCount the new counter value
     */
    public void setUserCount(int userCount) {
        this.userCount = userCount;
    }

    /**
     * Returns how many world elements are stored.
     *
     * @return the element counter
     */
    public int getElementCount() {
        return elementCount;
    }

    /**
     * Sets the element counter (used by FileManager during load).
     *
     * @param elementCount the new counter value
     */
    public void setElementCount(int elementCount) {
        this.elementCount = elementCount;
    }

    /**
     * Returns how many quests are stored.
     *
     * @return the quest counter
     */
    public int getQuestCount() {
        return questCount;
    }

    /**
     * Sets the quest counter (used by FileManager during load).
     *
     * @param questCount the new counter value
     */
    public void setQuestCount(int questCount) {
        this.questCount = questCount;
    }

    // ------------------------------------------------------------------
    // User CRUD
    // ------------------------------------------------------------------

    /**
     * Finds a user by username (case-insensitive manual linear scan).
     *
     * @param username the login name to find
     * @return the matching User, or null
     */
    public User findUser(String username) {
        if (username == null) {
            return null;
        }
        for (int i = 0; i < userCount; i++) {
            if (users[i] != null
                    && users[i].getUsername().equalsIgnoreCase(username.trim())) {
                return users[i];
            }
        }
        return null;
    }

    /**
     * Adds a new account if the username is free and there is space.
     *
     * @param user the account to add
     * @return true if added
     */
    public boolean addUser(User user) {
        if (user == null || userCount >= users.length) {
            return false;
        }
        if (findUser(user.getUsername()) != null) {
            return false;
        }
        users[userCount] = user;
        userCount++;
        return true;
    }

    /**
     * Replaces the persisted form of an existing user (used after a
     * Player's stats change; the username acts as the key).
     *
     * @param user the updated account
     * @return true if a slot was updated
     */
    public boolean updateUser(User user) {
        if (user == null) {
            return false;
        }
        for (int i = 0; i < userCount; i++) {
            if (users[i] != null
                    && users[i].getUsername().equalsIgnoreCase(user.getUsername())) {
                users[i] = user;
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // World element CRUD
    // ------------------------------------------------------------------

    /**
     * Adds a world element (Location or NPC) to the array.
     *
     * @param element the element to add
     * @return true if added
     */
    /** Default (seeded) ecoHealth per location id - the fresh-campaign
     *  baseline captured when a Location first enters the world. */
    private final int[] defaultEcoIds = new int[100];
    private final int[] defaultEcoValues = new int[100];
    private int defaultEcoCount = 0;

    public boolean addElement(WorldElement element) {
        if (element == null || elementCount >= elements.length) {
            return false;
        }
        elements[elementCount] = element;
        elementCount++;
        // Record the location's seeded ecoHealth as its fresh-campaign
        // baseline (once per location id).
        if (element instanceof Location && defaultEcoCount < defaultEcoIds.length) {
            boolean known = false;
            for (int i = 0; i < defaultEcoCount; i++) {
                if (defaultEcoIds[i] == element.getId()) {
                    known = true;
                }
            }
            if (!known) {
                defaultEcoIds[defaultEcoCount] = element.getId();
                defaultEcoValues[defaultEcoCount] =
                        ((Location) element).getEcoHealth();
                defaultEcoCount++;
            }
        }
        return true;
    }

    /**
     * Finds a world element by id.
     *
     * @param id the element id
     * @return the element, or null
     */
    public WorldElement findElementById(int id) {
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] != null && elements[i].getId() == id) {
                return elements[i];
            }
        }
        return null;
    }

    /**
     * Deletes a world element by id, shifting everything after it
     * one slot to the left and re-indexing so ids stay contiguous.
     * Deleting a Location also cascades: NPCs and quests anchored to
     * it are removed too (no orphaned lore).
     *
     * @param id the element id to delete
     * @return a human-readable description of what was removed
     */
    public String deleteElementById(int id) {
        WorldElement target = findElementById(id);
        if (target == null) {
            return null;
        }
        String result;
        if (target instanceof Location) {
            // Cascade: remove NPCs and quests bound to this location.
            int removedNpcs = 0;
            for (int i = elementCount - 1; i >= 0; i--) {
                if (elements[i] instanceof NonPlayerCharacter
                        && ((NonPlayerCharacter) elements[i]).getLocationId() == id) {
                    shiftElementsLeft(i);
                    removedNpcs++;
                }
            }
            int removedQuests = 0;
            for (int i = questCount - 1; i >= 0; i--) {
                if (quests[i] != null && quests[i].getLocationId() == id) {
                    shiftQuestsLeft(i);
                    removedQuests++;
                }
            }
            result = "Location '" + target.getName() + "' removed, plus "
                    + removedNpcs + " resident NPC(s) and " + removedQuests + " quest(s).";
        } else {
            result = "NPC '" + target.getName() + "' removed.";
        }
        // Remove the location (or NPC) itself.
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] != null && elements[i].getId() == id) {
                shiftElementsLeft(i);
                break;
            }
        }
        return result;
    }

    /**
     * Removes the slot at index and shifts the remaining occupied
     * slots left by one, then re-assigns sequential ids.
     *
     * @param index the slot to remove
     */
    private void shiftElementsLeft(int index) {
        for (int i = index; i < elementCount - 1; i++) {
            elements[i] = elements[i + 1];
        }
        elements[elementCount - 1] = null;
        elementCount--;
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] != null) {
                elements[i].setId(i + 1);
            }
        }
    }

    /**
     * Removes the quest slot at index and shifts the rest left.
     *
     * @param index the slot to remove
     */
    private void shiftQuestsLeft(int index) {
        for (int i = index; i < questCount - 1; i++) {
            quests[i] = quests[i + 1];
        }
        quests[questCount - 1] = null;
        questCount--;
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null) {
                quests[i].setQuestId(i + 1);
            }
        }
    }

    /**
     * Returns the Location with the given id, or null.
     *
     * @param id the location id
     * @return the Location, or null
     */
    public Location getLocation(int id) {
        WorldElement element = findElementById(id);
        if (element instanceof Location) {
            return (Location) element;
        }
        return null;
    }

    /**
     * Returns the display name of a location id ("#id Name" or
     * "Unknown") for cards and reports.
     *
     * @param id the location id
     * @return a printable location label
     */
    public String getLocationName(int id) {
        Location loc = getLocation(id);
        if (loc == null) {
            return "Unknown";
        }
        return "#" + loc.getId() + " " + loc.getName();
    }

    /**
     * Counts how many locations exist.
     *
     * @return the number of Location elements
     */
    public int countLocations() {
        int count = 0;
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                count++;
            }
        }
        return count;
    }

    /**
     * Counts how many NPCs exist.
     *
     * @return the number of NonPlayerCharacter elements
     */
    public int countNpcs() {
        int count = 0;
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof NonPlayerCharacter) {
                count++;
            }
        }
        return count;
    }

    // ------------------------------------------------------------------
    // Quest CRUD + gameplay
    // ------------------------------------------------------------------

    /**
     * Adds a quest to the array. When the plain array is full it is
     * expanded by copying into a larger plain array (Arrays.copyOf -
     * no Collections), so quests remain unlimited.
     *
     * @param quest the quest to add
     * @return true if added (always, thanks to auto-growth)
     */
    public boolean addQuest(Quest quest) {
        if (quest == null) {
            return false;
        }
        if (questCount >= quests.length) {
            quests = java.util.Arrays.copyOf(quests,
                    quests.length + QUEST_ARRAY_GROWTH);
        }
        quests[questCount] = quest;
        questCount++;
        return true;
    }

    /**
     * Returns the current capacity of the quest array (grows on
     * demand). Used by tests to verify unlimited-quest expansion.
     *
     * @return the array capacity
     */
    public int getQuestCapacity() {
        return quests.length;
    }

    // ------------------------------------------------------------------
    // Per-account campaign snapshots (progress isolation)
    // ------------------------------------------------------------------

    /**
     * Builds a complete snapshot of one player's campaign progress:
     * every location's ecoHealth, every quest's completed flag, and
     * the player's discovered-quest ids. Returned as a plain
     * pipe-delimited string (one line per entry, "L|" / "Q|" / "D|"
     * prefixes) suitable for a per-account .txt save file.
     *
     * @param player the player whose discovery state is snapshotted
     * @return the snapshot text
     */
    public String buildCampaignSnapshot(Player player) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                Location loc = (Location) elements[i];
                sb.append("L|").append(loc.getId()).append('|')
                  .append(loc.getEcoHealth()).append('\n');
            }
        }
        for (int i = 0; i < questCount; i++) {
            Quest q = quests[i];
            sb.append("Q|").append(q.getQuestId()).append('|')
              .append(q.isCompleted()).append('\n');
        }
        for (int i = 0; i < player.getDiscoveredCount(); i++) {
            sb.append("D|").append(player.getDiscoveredAt(i)).append('\n');
        }
        return sb.toString();
    }

    /**
     * Restores a player's campaign progress from a snapshot produced
     * by {@link #buildCampaignSnapshot(Player)}: sets every
     * location's ecoHealth, every quest's completed flag, and the
     * player's discovered-quest ids. Also clears the global NPC
     * sighting board so no stale requests leak across accounts.
     *
     * @param player   the player to restore into
     * @param snapshot the snapshot text ("" or null = fresh world)
     */
    public void restoreCampaignSnapshot(Player player, String snapshot) {
        // Always start from clean sighting state.
        spottedCount = 0;
        if (snapshot == null || snapshot.trim().isEmpty()) {
            // Fresh campaign: every location back to its seeded
            // (default) ecoHealth, every quest open, nothing
            // discovered - no leftovers from any prior account.
            for (int i = 0; i < elementCount; i++) {
                if (elements[i] instanceof Location) {
                    int def = defaultEcoFor(elements[i].getId());
                    if (def >= 0) {
                        ((Location) elements[i]).setEcoHealth(def);
                    }
                }
            }
            for (int i = 0; i < questCount; i++) {
                quests[i].setCompleted(false);
            }
            player.clearAllDiscovered();
            return;
        }
        String[] lines = snapshot.split("\n");
        // Pass 1: reset everything, then apply snapshot values.
        for (int i = 0; i < questCount; i++) {
            quests[i].setCompleted(false);
        }
        player.clearAllDiscovered();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("L|")) {
                String[] parts = line.split("\\|");
                if (parts.length >= 3) {
                    try {
                        Location loc = getLocation(Integer.parseInt(parts[1]));
                        if (loc != null) {
                            loc.setEcoHealth(
                                    Integer.parseInt(parts[2]));
                        }
                    } catch (NumberFormatException nfe) {
                        // Skip malformed line.
                    }
                }
            } else if (line.startsWith("Q|")) {
                String[] parts = line.split("\\|");
                if (parts.length >= 3) {
                    try {
                        Quest q = findQuestById(
                                Integer.parseInt(parts[1]));
                        if (q != null) {
                            q.setCompleted(
                                    Boolean.parseBoolean(parts[2]));
                        }
                    } catch (NumberFormatException nfe) {
                        // Skip malformed line.
                    }
                }
            } else if (line.startsWith("D|")) {
                String[] parts = line.split("\\|");
                if (parts.length >= 2) {
                    try {
                        player.discoverQuest(
                                Integer.parseInt(parts[1]));
                    } catch (NumberFormatException nfe) {
                        // Skip malformed line.
                    }
                }
            }
        }
    }

    /**
     * Returns the recorded seeded (default) ecoHealth for a location
     * id, or -1 when unknown.
     *
     * @param locationId the location id
     * @return the default ecoHealth, or -1
     */
    private int defaultEcoFor(int locationId) {
        for (int i = 0; i < defaultEcoCount; i++) {
            if (defaultEcoIds[i] == locationId) {
                return defaultEcoValues[i];
            }
        }
        return -1;
    }

    /**
     * Saves one player's campaign snapshot to their per-account file
     * (data/campaign_<username>.txt) so each Explorer's world
     * progress is fully isolated from every other account.
     *
     * @param player the player whose campaign is saved
     */
    public void savePlayerCampaign(Player player) {
        try {
            java.io.File dir = new java.io.File("data");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            try (java.io.BufferedWriter bw = new java.io.BufferedWriter(
                    new java.io.FileWriter(
                            "data/campaign_" + player.getUsername() + ".txt",
                            java.nio.charset.StandardCharsets.UTF_8))) {
                bw.write(buildCampaignSnapshot(player));
            }
        } catch (java.io.IOException ioe) {
            System.out.println("  ! Could not save campaign for "
                    + player.getUsername() + ": " + ioe.getMessage());
        }
    }

    /**
     * Loads one player's campaign snapshot from their per-account
     * file (data/campaign_<username>.txt) and restores it. A missing
     * file yields a fresh campaign (default ecoHealth, no completed
     * or discovered quests).
     *
     * @param player the player whose campaign is loaded/restored
     */
    public void loadPlayerCampaign(Player player) {
        java.io.File file = new java.io.File(
                "data/campaign_" + player.getUsername() + ".txt");
        if (!file.exists()) {
            restoreCampaignSnapshot(player, null);
            return;
        }
        StringBuilder sb = new StringBuilder();
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.FileReader(file,
                        java.nio.charset.StandardCharsets.UTF_8))) {
            String line = br.readLine();
            while (line != null) {
                sb.append(line).append('\n');
                line = br.readLine();
            }
        } catch (java.io.IOException ioe) {
            System.out.println("  ! Could not load campaign for "
                    + player.getUsername() + ": " + ioe.getMessage());
            restoreCampaignSnapshot(player, null);
            return;
        }
        restoreCampaignSnapshot(player, sb.toString());
    }

    /**
     * Finds a quest by id.
     *
     * @param id the quest id
     * @return the quest, or null
     */
    public Quest findQuestById(int id) {
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null && quests[i].getQuestId() == id) {
                return quests[i];
            }
        }
        return null;
    }

    /**
     * Attempts a stat-check quest for a player. The effective roll is
     * the player's base stat plus a random luck bonus (0 up to WIS);
     * success requires the roll to meet or beat the difficulty.
     * Success heals the location's ecoHealth, grants XP (with
     * level-ups), and marks the quest complete; failure drains the
     * player's energy. The quest must be discovered first.
     *
     * @param player the attempting player
     * @param quest  the quest being attempted
     * @return a human-readable multi-line outcome summary
     * @throws GameValidationException if the quest is unknown,
     *                                 already completed, or not yet
     *                                 discovered by this player
     */
    public String attemptQuest(Player player, Quest quest)
            throws GameValidationException {
        if (player == null || quest == null) {
            throw new GameValidationException("That quest does not exist.");
        }
        if (quest.isCompleted()) {
            throw new GameValidationException(
                    "Quest '" + quest.getTitle() + "' is already completed.");
        }
        if (!player.hasDiscovered(quest.getQuestId())) {
            throw new GameValidationException(
                    "You have not learned about this quest yet. Talk to the NPC spirits "
                    + "at its location first.");
        }
        // LOCATION LOCK: the explorer must stand in the quest's
        // target area - name-matched case-insensitively.
        Location loc = getLocation(quest.getLocationId());
        Location here = getLocation(explorerLocationId);
        if (loc == null) {
            throw new GameValidationException(
                    "The target area of this quest no longer exists.");
        }
        if (here == null || !here.getName().trim().equalsIgnoreCase(
                loc.getName().trim())) {
            throw new GameValidationException("You must travel to "
                    + loc.getName().trim() + " before attempting this quest!");
        }

        // EXACT SKILL-CHECK ALIGNMENT: one stat-name resolver feeds
        // the roll, the card, and the log so they can never diverge.
        int base;
        if ("AGI".equals(quest.getRequiredStat())) {
            base = player.getAgility();
        } else if ("LCK".equals(quest.getRequiredStat())) {
            base = player.getLuck();
        } else if ("WIS".equals(quest.getRequiredStat())) {
            base = player.getWisdom();
        } else {
            base = player.getStrength();
        }
        // LUCK BONUS: every quest attempt rolls a random bonus of
        // 0..Luck - a lucky adventurer swings above their base stat.
        int luckBonus = (int) (Math.random() * (player.getLuck() + 1));
        int roll = base + luckBonus;
        boolean success = roll >= quest.getDifficulty();

        StringBuilder sb = new StringBuilder();
        // The log names the SAME stat (the quest's own full display
        // name + exact required value) shown on the quest card.
        String statName = quest.statDisplayName();
        sb.append("  [Quest Check] Requires ").append(statName)
          .append(" >= ").append(quest.getDifficulty())
          .append(" | Your ").append(statName)
          .append(" ").append(base).append(" + luck bonus ").append(luckBonus)
          .append(" = ").append(roll)
          .append(" -> ").append(success ? "SUCCESS" : "FAIL").append('\n');

        if (success) {
            quest.setCompleted(true);
            int ecoBefore = loc == null ? 0 : loc.getEcoHealth();
            int levels = player.gainXp(quest.getXpReward());
            // STAT BOOST reward: completing a quest permanently
            // raises the stat it tested by +1 (capped at 10).
            String statBoostText = boostQuestStat(player, quest.getRequiredStat());
            if (loc != null) {
                loc.adjustEcoHealth(quest.getEcoReward());
                sb.append("  QUEST COMPLETE! ").append(loc.getName())
                  .append(" -> EcoHealth +").append(quest.getEcoReward())
                  .append(" (").append(ecoBefore).append(" -> ")
                  .append(loc.getEcoHealth()).append("/100)!\n");
            } else {
                sb.append("  QUEST COMPLETE! Great job!\n");
            }
            sb.append("  XP +").append(quest.getXpReward());
            if (statBoostText != null) {
                sb.append(statBoostText);
            }
            if (levels > 0) {
                sb.append(" - LEVEL UP! Now level ").append(player.getLevel()).append("!");
            }
            sb.append('\n');
            sb.append("  ").append(narrateQuestOutcome(quest, player, true));
            // Fresh adventures: completing a quest often spawns a
            // brand-new AI-generated quest somewhere in the world.
            sb.append(spawnGeneratedQuest(player));
        } else {
            int energyBefore = player.getEnergy();
            player.takeDamage(quest.getHpPenalty());
            // ANTI-SPAM-RETRY: a failed quest becomes unavailable
            // (hidden from the board) until the player speaks to an
            // NPC in that area again to re-unlock it.
            player.undiscoverQuest(quest.getQuestId());
            reenableNpcRequest(player, quest.getLocationId());
            sb.append("  QUEST FAILED! -> Energy -").append(quest.getHpPenalty())
              .append(" (").append(energyBefore).append(" -> ")
              .append(player.getEnergy()).append("/")
              .append(player.getMaxEnergy()).append(").\n");
            sb.append("  The quest is now LOCKED - talk to a spirit in ")
              .append(getLocationName(quest.getLocationId()))
              .append(" to unlock a quest again!\n");
            sb.append("  ").append(narrateQuestOutcome(quest, player, false));
        }
        return sb.toString();
    }

    /**
     * Re-enables an NPC quest request in the given area after a
     * failed quest: finds an NPC in that area, clears its spoken
     * mark, and re-spots it so its request reappears on the global
     * board (the player must speak to it again to re-unlock quests).
     *
     * @param player     the failing player
     * @param locationId the quest's area
     */
    private void reenableNpcRequest(Player player, int locationId) {
        NonPlayerCharacter[] all = listNpcs();
        for (int i = 0; i < all.length; i++) {
            if (all[i].getLocationId() == locationId) {
                player.clearSpokenNpc(all[i].getId());
                if (!isNpcSpotted(all[i].getId())
                        && spottedCount < spottedNpcIds.length) {
                    spottedLocIds[spottedCount] = locationId;
                    spottedNpcIds[spottedCount] = all[i].getId();
                    spottedCount++;
                }
                return; // re-enable one NPC per failure
            }
        }
    }

    /**
     * Returns true when every quest in the world is completed.
     *
     * @return true if all quests are done (vacuously true if none exist)
     */
    public boolean allQuestsCompleted() {
        if (questCount == 0) {
            return true;
        }
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null && !quests[i].isCompleted()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether ANY single location's ecoHealth has reached 0
     * (ecological collapse of one region). If so, the campaign ends
     * in instant defeat, naming the fallen location.
     *
     * @return the collapsed Location, or null when all regions
     *         still have ecoHealth > 0
     */
    public Location findCollapsedLocation() {
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location
                    && ((Location) elements[i]).getEcoHealth() <= 0) {
                return (Location) elements[i];
            }
        }
        return null;
    }

    /**
     * Returns true when the campaign must end in instant defeat:
     * any single location collapsed to 0 ecoHealth OR the explorer
     * hit 0 energy.
     *
     * @param energy the explorer's current energy
     * @return true when a forced defeat ending is required
     */
    public boolean isForcedDefeat(int energy) {
        return energy <= 0 || findCollapsedLocation() != null;
    }

    /**
     * Chance that completing a quest spawns a brand-new
     * AI-generated quest. Kept RARE (17%) so quests stay meaningful
     * instead of flooding the board.
     */
    private static final int QUEST_SPAWN_CHANCE = 17; // percent

    /**
     * Maximum simultaneous open quest-request board entries. New
     * spawns are suppressed while the board is at this cap so
     * requests never flood.
     */
    private static final int MAX_ACTIVE_REQUESTS = 3;

    /**
     * Permanently raises the stat a completed quest tested by +1
     * (capped at the stat cap of 10) as an extra quest reward.
     *
     * @param player the completing player
     * @param stat   "STR", "AGI", "LCK", or "WIS"
     * @return a change-summary text like " | Strength +1 (now 4)",
     *         or null when already at the cap
     */
    private String boostQuestStat(Player player, String stat) {
        String statName;
        int code;
        if ("AGI".equals(stat)) {
            statName = "Agility";
            code = Player.BOOST_AGI;
        } else if ("LCK".equals(stat)) {
            statName = "Luck";
            code = Player.BOOST_LCK;
        } else if ("WIS".equals(stat)) {
            statName = "Wisdom";
            code = Player.BOOST_WIS;
        } else {
            statName = "Strength";
            code = Player.BOOST_STR;
        }
        int after = player.boostStat(code);
        if (after < 0) {
            return null; // already at the cap
        }
        return " | " + statName + " +1 (now " + after + ")";
    }

    /**
     * Rolls the quest-spawn chance and, on success, generates a
     * brand-new quest via ILMU AI (or the procedural fallback when
     * offline) and adds it to the world. Returns the announcement
     * line for the event log, or "" when no quest spawned.
     *
     * @param player the player whose progress scales the difficulty
     * @return the log line, or ""
     */
    private String spawnGeneratedQuest(Player player) {
        if ((int) (Math.random() * 100) >= QUEST_SPAWN_CHANCE) {
            return "";
        }
        // Request cap: suppress new spawns while the board is full
        // so open requests never flood.
        int active = countActiveRequests(player);
        if (active >= MAX_ACTIVE_REQUESTS) {
            return "";
        }
        Quest fresh = generateNewQuest(player);
        if (fresh == null || !addQuest(fresh)) {
            return "";
        }
        return "\n  * NEW QUEST APPEARED! #" + fresh.getQuestId() + ": '"
                + fresh.getTitle() + "' at "
                + getLocationName(fresh.getLocationId())
                + " (requires " + fresh.statDisplayName()
                + " >= " + fresh.getDifficulty() + ", +"
                + fresh.getEcoReward() + " eco, +" + fresh.getXpReward()
                + " XP). Talk to the spirits there to unlock it!";
    }

    /**
     * Counts the current active (spotted, unspoken) quest-request
     * board entries for the player.
     *
     * @param player the player
     * @return the active request count
     */
    public int countActiveRequests(Player player) {
        return getQuestRequestBoard(player, new Location[60],
                new NonPlayerCharacter[60]);
    }

    /**
     * Generates a brand-new quest for the world. With AI online the
     * title comes from ILMU AI (piped straight into the quest); the
     * stat, difficulty, and rich rewards are rolled procedurally so
     * gameplay stays balanced. Offline, everything is procedural.
     * Rewards are generous: eco 20-40, XP 3-5 (quests feel rewarding).
     *
     * @param player the player whose level scales the difficulty
     * @return the new quest, or null when the world has no locations
     */
    public Quest generateNewQuest(Player player) {
        Location[] locs = listLocations();
        if (locs.length == 0) {
            return null;
        }
        Location target = locs[(int) (Math.random() * locs.length)];
        // Procedural core: stat, difficulty, rich rewards.
        String[] stats = { "STR", "AGI", "LCK", "WIS" };
        String stat = stats[(int) (Math.random() * stats.length)];
        // PROGRESSIVE TURN-BASED DIFFICULTY: early quests are
        // approachable (2-3), mid-game medium (4-6), late-game
        // demanding (7-12) so the campaign ramps up with the turn
        // count instead of the player's level.
        int difficulty = rollQuestRequirementForTurn(player.getTurnCount());
        int ecoReward = 20 + (int) (Math.random() * 21); // 20-40
        int xpReward = 3 + (int) (Math.random() * 3);    // 3-5
        int hpPenalty = 8 + (int) (Math.random() * 9);   // 8-16
        // AI title when online; procedural template otherwise.
        // Titles must be SHORT and SIMPLE: 2-3 everyday words.
        // The prompt states the exact scaled skill requirement so
        // AI-generated flavour matches the backend check.
        String title = askAIOrFallback(
                "Invent ONE short quest title for an eco-quest RPG. Use ONLY "
                + "2-3 simple everyday words (like 'Clean the River', 'Plant "
                + "New Trees', 'Fix Broken Fence'). No quotes, no fancy or "
                + "complicated words. Setting: '" + target.getName()
                + "' (" + target.getBiome() + " biome, ecoHealth "
                + target.getEcoHealth() + "/100). This is a TURN "
                + player.getTurnCount() + " quest requiring "
                + statDisplayName(stat) + " >= " + difficulty
                + " (early-game quests are easy, late-game quests are "
                + "hard). "
                + "Answer with the title ONLY.",
                proceduralQuestTitle(target, stat));
        // Sanitise: one line, strip quotes, cap length.
        title = sanitiseQuestTitle(title);
        return new Quest(nextQuestId(), title, target.getId(), stat,
                difficulty, ecoReward, xpReward, hpPenalty, false);
    }

    /**
     * Returns the next free quest id (highest id + 1).
     *
     * @return the next quest id
     */
    private int nextQuestId() {
        int max = 0;
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null && quests[i].getQuestId() > max) {
                max = quests[i].getQuestId();
            }
        }
        return max + 1;
    }

    /**
     * Builds a procedural quest title from location lore (the
     * offline fallback for AI quest generation).
     *
     * @param loc  the quest's location
     * @param stat the tested stat code
     * @return a template title
     */
    private String proceduralQuestTitle(Location loc, String stat) {
        // Short, plain, simple titles: 2-3 everyday words max.
        String[] simple = { "Clean the River", "Plant New Trees",
                "Fix Broken Fence", "Rescue Injured Deer",
                "Clear Forest Trash", "Save the Birds", "Heal the Soil",
                "Stop the Loggers", "Dig New Pond", "Move Fallen Trees",
                "Feed Hungry Animals", "Repair Old Trail", "Water Dry Roots",
                "Build Bird Nests", "Free Trapped Fox" };
        return simple[(int) (Math.random() * simple.length)];
    }

    /**
     * Cleans an AI-produced quest title: first line only, quotes
     * stripped, trimmed, capped at 60 characters.
     *
     * @param raw the raw AI reply
     * @return the sanitised title
     */
    private String sanitiseQuestTitle(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "A New Task in the Wilds";
        }
        String t = raw.trim();
        int nl = t.indexOf('\n');
        if (nl >= 0) {
            t = t.substring(0, nl).trim();
        }
        t = t.replace("\"", "").replace("'", "").trim();
        if (t.length() > 60) {
            t = t.substring(0, 60);
        }
        if (t.isEmpty()) {
            return "A New Task in the Wilds";
        }
        return t;
    }

    /**
     * CAMPS at the current location: a quick field camp that
     * recovers a SMALL amount of energy (+18) anywhere - no
     * ecoHealth requirement - followed by the turn event. Used by
     * the GUI's CAMP action card.
     *
     * @param player the camping player
     * @return the outcome text for the event log
     * @throws GameValidationException when energy is already full
     */
    public String campAtLocation(Player player)
            throws GameValidationException {
        if (player.getEnergy() >= player.getMaxEnergy()) {
            throw new GameValidationException(
                    "Your energy is already full - no need to camp.");
        }
        int energyBefore = player.getEnergy();
        player.rest(CAMP_ENERGY_RECOVERY);
        return "Quick camp at your current spot -> Energy +"
                + CAMP_ENERGY_RECOVERY + " (" + energyBefore + " -> "
                + player.getEnergy() + "/" + player.getMaxEnergy() + ")\n"
                + triggerTurnEvent(player);
    }

    /** Energy recovered by the quick CAMP action (+18). */
    public static final int CAMP_ENERGY_RECOVERY = 18;

    /** Energy recovered by the full REST action (was +25, now +40). */
    public static final int REST_ENERGY_RECOVERY = 40;

    // ------------------------------------------------------------------
    // Turn events
    // ------------------------------------------------------------------

    /**
     * Runs the post-action turn event (called after EVERY Explorer
     * action: travel, training, quest attempt, CAMP, REST, talk).
     * Every region is vulnerable - there is no safe zone, and no
     * action skips this check (anti-cheese: spamming cheap actions
     * still degrades the world). The event mix ramps with the turn
     * count (extended early game through Turn 30):
     * <ul>
     *   <li>~26% (early) to 40%+ (late) chance an environmental
     *       hazard (illegal logging, drought, pollution spill,
     *       wildfire...) strikes a RANDOM location for 3-6 (early),
     *       7-12 (mid), or 13-20 (late) base ecoHealth loss, clamped
     *       at 0.</li>
     *   <li>18% chance a personal hazard (rough terrain, sudden
     *       storm, fatigue) drains one random stat by 1 (clamped at
     *       1) AND saps 5-10 energy. High Agility can dodge it.</li>
     *   <li>Blessing and calm travel fill the rest.</li>
     * </ul>
     * Also advances the player's turn counter. Every outcome is
     * reported in the ultra-clear before -> after change format.
     *
     * @param player the acting player
     * @return the turn event outcome text (for the event log)
     */
    public String triggerTurnEvent(Player player) {
        if (player == null) {
            return "";
        }
        player.incrementTurn();
        int ecoChance = ecoDegradeChanceForTurn(player.getTurnCount());
        int roll = (int) (Math.random() * 100);
        StringBuilder sb = new StringBuilder();
        sb.append("  [Turn ").append(player.getTurnCount()).append("] ");
        if (roll < ecoChance) {
            sb.append(applyEcoDegradation(player));
        } else if (roll < ecoChance + STAT_DRAIN_CHANCE) {
            sb.append(applyStatDrain(player));
        } else if (roll < ecoChance + STAT_DRAIN_CHANCE
                + BLESSING_CHANCE) {
            int heal = 5 + (int) (Math.random() * 11); // 5-15
            player.rest(heal);
            sb.append("BLESSING! +").append(heal).append(" energy (")
              .append(player.getEnergy()).append("/")
              .append(player.getMaxEnergy()).append(").");
        } else {
            sb.append("Calm travel. Nothing happens.");
        }
        // UNIVERSAL QUEST-REQUEST SPAWN HOOK: rolls on EVERY player
        // action (travel, train, camp, rest, speak, quest attempt)
        // since they all end with this turn event - not just
        // Explore. ~20% per turn; new NPC quests update the global
        // board immediately via the sighting system.
        sb.append(rollNpcRequestSpawn(player));
        return sb.toString();
    }

    /**
     * Chance per turn that a new NPC quest request appears somewhere
     * in the world (rolled in the universal end-of-turn hook so it
     * applies to every action, not just Explore). Kept balanced at
     * ~20%.
     */
    private static final int REQUEST_SPAWN_CHANCE = 20; // percent

    /**
     * Rolls the per-turn quest-request spawn: picks a random
     * location and, when below the active-request cap, spots a new
     * (unspoken, unspotted) resident NPC so its request appears on
     * the global board. Returns an announcement line, or "".
     *
     * @param player the acting player (for the board cap)
     * @return the log line, or ""
     */
    private String rollNpcRequestSpawn(Player player) {
        if ((int) (Math.random() * 100) >= REQUEST_SPAWN_CHANCE) {
            return "";
        }
        // Respect the active-request cap so the board never floods.
        if (countActiveRequests(player) >= MAX_ACTIVE_REQUESTS) {
            return "";
        }
        Location[] locs = listLocations();
        if (locs.length == 0) {
            return "";
        }
        // Collect NPCs not yet spotted anywhere (up to 2 new spots
        // per roll for variety).
        NonPlayerCharacter[] all = listNpcs();
        NonPlayerCharacter[] candidates = new NonPlayerCharacter[all.length];
        int candCount = 0;
        for (int i = 0; i < all.length; i++) {
            if (!isNpcSpotted(all[i].getId())) {
                candidates[candCount] = all[i];
                candCount++;
            }
        }
        if (candCount == 0) {
            return "";
        }
        int spots = Math.min(candCount, 1 + (int) (Math.random() * 2));
        StringBuilder announce = new StringBuilder();
        for (int s = 0; s < spots; s++) {
            NonPlayerCharacter npc =
                    candidates[(int) (Math.random() * candCount)];
            if (npc == null || isNpcSpotted(npc.getId())
                    || spottedCount >= spottedNpcIds.length) {
                continue;
            }
            spottedLocIds[spottedCount] = npc.getLocationId();
            spottedNpcIds[spottedCount] = npc.getId();
            spottedCount++;
            if (announce.length() == 0) {
                announce.append("\n  * QUEST REQUEST! ");
            } else {
                announce.append("\n  * QUEST REQUEST! ");
            }
            announce.append(npc.getName()).append(" is waiting in ")
              .append(getLocationName(npc.getLocationId()))
              .append(" with a new quest - travel there to speak with them!");
        }
        return announce.toString();
    }

    /** Chance (percent) per turn of an eco-degradation event at the
     *  LATE-game ceiling (harsh anti-cheese pressure). */
    private static final int ECO_DEGRADE_CHANCE = 40;

    /**
     * Returns the eco-degradation trigger chance for the turn count:
     * a gentle ~26% through the extended early game (turns 1-30),
     * ramping through the mid game (31-60) to the full 40% late-game
     * ceiling (61+). Keeps early turns survivable while punishing
     * late stalling.
     *
     * @param turnCount the player's current turn count
     * @return the trigger chance in percent
     */
    private static int ecoDegradeChanceForTurn(int turnCount) {
        if (turnCount <= 30) {
            // Early game: gentle ~26% trigger rate.
            return 26;
        }
        if (turnCount <= 60) {
            // Mid game: 26% -> 40% linear ramp across turns 31-60.
            return 26 + (turnCount - 30) * 14 / 30;
        }
        // Late game: full ceiling.
        return ECO_DEGRADE_CHANCE;
    }

    /** Chance (percent) per turn of a personal stat-drain hazard
     *  that ALSO saps energy (harsh anti-cheese punishment). */
    private static final int STAT_DRAIN_CHANCE = 18;

    /**
     * Applies a personal hazard (rough terrain, sudden storm,
     * fatigue) that drains one random stat by 1, clamped at minimum
     * 1. High Agility gives a dodge chance to avoid the drain
     * entirely. Returns a change-summary log line.
     *
     * @param player the affected player
     * @return the change summary text
     */
    private String applyStatDrain(Player player) {
        String[] hazards = { "Rough terrain", "A sudden storm", "Deep fatigue" };
        String hazard = hazards[(int) (Math.random() * hazards.length)];
        // Agility dodge (CAPPED): 3% dodge chance per Agility point,
        // capped at 40% even at max Agility - the player can never
        // become fully immune to negative stat events.
        int dodgeChance = Math.min(40, player.getAgility() * 3);
        boolean dodged = (int) (Math.random() * 100) < dodgeChance;
        if (dodged) {
            return "HAZARD! " + hazard + " - but your AGILITY ("
                    + player.getAgility() + ", " + dodgeChance
                    + "% dodge, capped 40%) let you avoid it! No stat change.";
        }
        String statName;
        int before;
        int after;
        // Pick a random stat; re-roll if already at the floor of 1.
        while (true) {
            int pick = (int) (Math.random() * 4);
            if (pick == 0 && player.getStrength() > 1) {
                before = player.getStrength();
                player.drainStrength();
                after = player.getStrength();
                statName = "Strength";
                break;
            }
            if (pick == 1 && player.getWisdom() > 1) {
                before = player.getWisdom();
                player.drainWisdom();
                after = player.getWisdom();
                statName = "Wisdom";
                break;
            }
            if (pick == 2 && player.getAgility() > 1) {
                before = player.getAgility();
                player.drainAgility();
                after = player.getAgility();
                statName = "Agility";
                break;
            }
            if (pick == 3 && player.getLuck() > 1) {
                before = player.getLuck();
                player.drainLuck();
                after = player.getLuck();
                statName = "Luck";
                break;
            }
            if (player.getStrength() <= 1 && player.getWisdom() <= 1
                    && player.getAgility() <= 1 && player.getLuck() <= 1) {
                // All stats floored: the hazard still saps energy.
                int sap = 5 + (int) (Math.random() * 6); // 5-10
                int energyBefore = player.getEnergy();
                player.takeDamage(sap);
                return "HAZARD! " + hazard + " -> Energy -" + sap + " ("
                        + energyBefore + " -> " + player.getEnergy() + "/"
                        + player.getMaxEnergy() + ") - your stats are all "
                        + "at the floor (1).";
            }
        }
        // Harsh punishment: the hazard ALSO saps 5-10 energy on top
        // of the stat loss (anti-cheese pressure).
        int sap = 5 + (int) (Math.random() * 6); // 5-10
        int energyBefore = player.getEnergy();
        player.takeDamage(sap);
        return "HAZARD! " + hazard + " -> " + statName + " -1 ("
                + before + " -> " + after + "), Energy -" + sap + " ("
                + energyBefore + " -> " + player.getEnergy() + "/"
                + player.getMaxEnergy() + ").";
    }

    /**
     * Names of the random eco-degradation hazards.
     */
    private static final String[] ECO_HAZARDS = {
        "Illegal logging creeps into", "A long drought withers",
        "A pollution spill poisons", "A wildfire threatens",
        "Poachers disturb", "A flash flood erodes"
    };

    /**
     * Rolls the BASE ecoHealth damage for a hazard strike, scaled
     * progressively by the turn count (BEFORE Wisdom mitigation).
     * Early game runs through Turn 30 so players have plenty of time
     * to explore, train, and talk before pressure builds:
     * <ul>
     *   <li>Early game (turns 1-30): gentle 3-6 damage.</li>
     *   <li>Mid game (turns 31-60): moderate 7-12 damage.</li>
     *   <li>Late game (turns 61+): severe 13-20 damage, escalating
     *       toward 20 in deep late game.</li>
     * </ul>
     *
     * @param turnCount the player's current turn count
     * @return the base ecoHealth damage before mitigation
     */
    public static int rollEcoDamageForTurn(int turnCount) {
        if (turnCount <= 30) {
            // Early game: 3-6.
            return 3 + (int) (Math.random() * 4);
        }
        if (turnCount <= 60) {
            // Mid game: 7-12.
            return 7 + (int) (Math.random() * 6);
        }
        // Late game: 13-20, with the very top of the band reached as
        // turns climb deep into the late campaign.
        return 13 + (int) (Math.random() * 8);
    }

    /**
     * Rolls the required stat value for a NEWLY GENERATED quest,
     * scaled progressively by the turn count:
     * <ul>
     *   <li>Early game (turns 1-30): low, accessible 2-3 -
     *       completable reliably after minimal training.</li>
     *   <li>Mid game (turns 31-60): medium 4-6 - needs focused stat
     *       training.</li>
     *   <li>Late game (turns 61+): challenging 7-10, +1 per extra 10
     *       turns past 61 (capped at 12 by the Quest contract).</li>
     * </ul>
     *
     * @param turnCount the player's current turn count
     * @return the required stat value (2-12)
     */
    public static int rollQuestRequirementForTurn(int turnCount) {
        if (turnCount <= 30) {
            // Early game: 2-3.
            return 2 + (int) (Math.random() * 2);
        }
        if (turnCount <= 60) {
            // Mid game: 4-6.
            return 4 + (int) (Math.random() * 3);
        }
        // Late game: 7-10 base, +1 per extra 10 turns past 61,
        // capped at 12.
        int base = 7 + (int) (Math.random() * 4); // 7-10
        int nudge = Math.min(2, (turnCount - 61) / 10);
        return Math.min(12, base + nudge);
    }

    /**
     * Applies an eco-degradation event to a random location (all
     * regions are vulnerable - no safe zones): picks a hazard,
     * rolls 5-15 damage, clamps ecoHealth at 0, and returns a
     * change-summary log line.
     *
     * @param player the acting player (for narration context)
     * @return the event description for the event log
     */
    private String applyEcoDegradation(Player player) {
        // Collect location indices into a scratch array (plain
        // array, no Collections).
        int locCount = countLocations();
        if (locCount == 0) {
            return "The winds carry warnings, but there is no land here.";
        }
        Location[] targets = new Location[locCount];
        int filled = 0;
        for (int i = 0; i < elementCount && filled < locCount; i++) {
            if (elements[i] instanceof Location) {
                targets[filled] = (Location) elements[i];
                filled++;
            }
        }
        Location target = targets[(int) (Math.random() * filled)];
        String hazard = ECO_HAZARDS[(int) (Math.random() * ECO_HAZARDS.length)];
        // PROGRESSIVE TURN-BASED DAMAGE SCALING (before Wisdom
        // mitigation): gentle early game, ramping mid, severe late
        // game so stalling is punished.
        int rawDamage = rollEcoDamageForTurn(player.getTurnCount());
        // WISDOM PASSIVE: -1 damage mitigated per 2 points of
        // Wisdom, but at least 1 damage always gets through.
        int mitigation = Math.min(player.getWisdom() / 2,
                rawDamage - 1);
        int damage = rawDamage - mitigation;
        int before = target.getEcoHealth();
        target.adjustEcoHealth(-damage);
        int after = target.getEcoHealth();
        StringBuilder sb = new StringBuilder();
        sb.append("ECO ALERT! ").append(hazard).append(' ')
          .append(target.getName()).append(" -> EcoHealth -").append(rawDamage);
        if (mitigation > 0) {
            sb.append(" (Wisdom mitigated -").append(mitigation)
              .append(" eco damage!)");
        }
        sb.append(" (").append(before).append(" -> ").append(after)
          .append("/100, ").append(target.getHealthBand()).append(").");
        if (before > 0 && after == 0) {
            sb.append(" This place is in real trouble!");
        }
        // Optional AI narration for the hazard: one short punchy line.
        String prompt = "Narrate this environmental hazard in exactly 1 SHORT "
                + "punchy sentence of plain, direct English (no poetry, no "
                + "riddles, no metaphors). Hazard: " + hazard.toLowerCase()
                + " hit the place '" + target.getName() + "' ("
                + target.getBiome() + " biome). Its ecoHealth dropped from "
                + before + " to " + after + " out of 100.";
        String fallback = " The land just took a hit - help it fast!";
        sb.append(askAIOrFallback(prompt, fallback));
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // AI narration helpers (all fail soft to offline text)
    // ------------------------------------------------------------------

    /**
     * Central AI call. Returns the AI reply, or the offline fallback
     * text when the service is unavailable. Never throws.
     *
     * @param prompt          the narration request
     * @param offlineFallback text to show if the AI is unavailable
     * @return the narration text (AI or fallback)
     */
    public String askAIOrFallback(String prompt, String offlineFallback) {
        if (aiHelper == null) {
            return offlineFallback;
        }
        try {
            String reply = aiHelper.askAI(prompt);
            if (reply != null && !reply.trim().isEmpty()) {
                return reply.trim();
            }
            return offlineFallback;
        } catch (AIServiceException ase) {
            System.out.println("  [AI offline] " + ase.getMessage());
            return offlineFallback;
        }
    }

    /**
     * Narrates a quest attempt outcome (success or failure).
     *
     * @param quest  the quest
     * @param player the attempting player
     * @param success whether the attempt succeeded
     * @return narration text
     */
    public String narrateQuestOutcome(Quest quest, Player player, boolean success) {
        Location loc = getLocation(quest.getLocationId());
        String worldContext = "World: the quest '" + quest.getTitle()
                + "' at location '" + (loc == null ? "unknown" : loc.getName())
                + "' (" + (loc == null ? "unknown" : loc.getBiome())
                + " biome, ecoHealth " + (loc == null ? "?" : loc.getEcoHealth())
                + "/100).";
        String outcome = success
                ? "The attempt SUCCEEDED and the location's ecoHealth rose by " + quest.getEcoReward() + "."
                : "The attempt FAILED and the adventurer lost " + quest.getHpPenalty() + " energy.";
        String prompt = "Narrate the outcome of this eco-quest attempt in 1-2 SHORT "
                + "punchy sentences of plain, direct English (no poetry, no riddles, "
                + "no metaphors - just what the player did and what changed). "
                + worldContext + " " + outcome
                + " The adventurer is " + player.getUsername()
                + " (Strength " + player.getStrength() + ", Wisdom "
                + player.getWisdom() + ", Agility " + player.getAgility()
                + ", Luck " + player.getLuck() + ").";
        String fallback = success
                ? "You " + shortQuestVerb(quest) + " - " + (loc == null ? "the land"
                : loc.getName()) + " EcoHealth jumped +" + quest.getEcoReward() + "!"
                : "The task beat you this time. You lost " + quest.getHpPenalty()
                + " energy - heal up and try again!";
        return askAIOrFallback(prompt, fallback);
    }

    /**
     * Returns a short, concrete action phrase for a quest title so
     * success narrations stay punchy ("You cleared the trail...").
     *
     * @param quest the quest
     * @return a short verb phrase
     */
    private String shortQuestVerb(Quest quest) {
        String title = quest.getTitle().toLowerCase();
        if (title.startsWith("clear")) {
            return "cleared the blockage";
        }
        if (title.startsWith("plant")) {
            return "planted new saplings";
        }
        if (title.startsWith("read")) {
            return "read the signs right";
        }
        if (title.startsWith("swing") || title.startsWith("cross")) {
            return "made the crossing";
        }
        return "got the job done";
    }

    /**
     * Produces the in-character hint an NPC gives when talked to,
     * describing the EXACT quest that this conversation unlocks (the
     * quest is selected BEFORE the dialogue is generated so the two
     * can never mismatch).
     *
     * @param npc         the NPC being consulted
     * @param player      the consulting player
     * @param handedQuest the exact quest this conversation unlocks
     *                    (already selected by talkToNpc), or null
     *                    when none is available
     * @return the hint text
     */
    public String getNpcHint(NonPlayerCharacter npc, Player player,
            Quest handedQuest) {
        Location loc = getLocation(npc.getLocationId());
        // The dialogue MUST describe the exact quest being unlocked:
        // its real title, required stat, required value, and eco
        // reward - passed straight from the Quest object.
        String prompt = "Speak in character as a spirit in an eco-quest RPG. "
                + "Use 1-2 SHORT punchy sentences of plain, direct English "
                + "(strictly NO poetry, NO riddles, NO archaic words, NO metaphors). "
                + "You are '" + npc.getName() + "' (personality: "
                + npc.getPersonality() + "), guardian of '"
                + (loc == null ? "your home" : loc.getName())
                + "' (" + (loc == null ? "unknown" : loc.getBiome())
                + " biome, ecoHealth " + (loc == null ? "?" : loc.getEcoHealth()) + "/100). "
                + "Lore: " + npc.getDescription() + " "
                + (handedQuest == null
                ? "There are no open tasks right now. "
                : "You are handing over this EXACT quest - describe IT and "
                + "ONLY it, using its real details: title '"
                + handedQuest.getTitle() + "', requires "
                + handedQuest.statDisplayName() + " >= "
                + handedQuest.getDifficulty() + ", heals this land by +"
                + handedQuest.getEcoReward() + " ecoHealth. ")
                + "Tell the adventurer " + player.getUsername()
                + " exactly what to do next.";
        String fallback = npc.getName() + " says: \""
                + (handedQuest == null
                ? "All quiet here right now. Come back if things look bad.\""
                : "Glad you're here! We need someone to '"
                + handedQuest.getTitle() + "'. It needs "
                + statLongName(handedQuest.getRequiredStat()) + " "
                + handedQuest.getDifficulty() + " or higher - and it heals "
                + "this land by +" + handedQuest.getEcoReward()
                + " ecoHealth. Give it a shot!\"")
                + "\"";
        return askAIOrFallback(prompt, fallback);
    }

    /**
     * Selects the single quest this NPC conversation unlocks: the
     * first open, undiscovered quest at the NPC's location, or (when
     * none remains) a freshly generated quest anchored to the NPC's
     * area and added to the world. Returns null only when the world
     * has no locations.
     *
     * @param npc    the NPC being spoken to
     * @param player the speaking player (turn count scales fresh
     *               quest difficulty)
     * @return the exact quest to hand over, or null
     */
    private Quest selectQuestForConversation(NonPlayerCharacter npc,
            Player player) {
        // The SINGLE first open, undiscovered quest at this NPC's
        // location - one conversation unlocks one quest.
        for (int i = 0; i < questCount; i++) {
            Quest q = quests[i];
            if (q != null && !q.isCompleted()
                    && q.getLocationId() == npc.getLocationId()
                    && !player.hasDiscovered(q.getQuestId())) {
                return q;
            }
        }
        // No undiscovered quests left at this location: generate
        // exactly ONE fresh quest, anchored to the NPC's area so the
        // hand-over makes sense.
        Quest fresh = generateNewQuest(player);
        if (fresh == null) {
            return null;
        }
        Quest relocated = new Quest(nextQuestId(),
                fresh.getTitle(), npc.getLocationId(),
                fresh.getRequiredStat(), fresh.getDifficulty(),
                fresh.getEcoReward(), fresh.getXpReward(),
                fresh.getHpPenalty(), false);
        addQuest(relocated);
        return relocated;
    }

    /**
     * Returns the plain-English name of a stat code, for simpler
     * narration text. STR -> strength, AGI -> agility, LCK -> luck,
     * WIS -> wisdom.
     *
     * @param stat "STR", "AGI", "LCK", or "WIS"
     * @return the lowercase stat name
     */
    public String statLongName(String stat) {
        if ("AGI".equals(stat)) {
            return "agility";
        }
        if ("LCK".equals(stat)) {
            return "luck";
        }
        if ("WIS".equals(stat)) {
            return "wisdom";
        }
        return "strength";
    }

    /**
     * Returns the GUI display name of a stat code: STR -> Strength,
     * AGI -> Agility, LCK -> Luck, WIS -> Wisdom.
     *
     * @param stat "STR", "AGI", "LCK", or "WIS"
     * @return the display stat name
     */
    public String statDisplayName(String stat) {
        if ("AGI".equals(stat)) {
            return "Agility";
        }
        if ("LCK".equals(stat)) {
            return "Luck";
        }
        if ("WIS".equals(stat)) {
            return "Wisdom";
        }
        return "Strength";
    }

    /**
     * Returns the id of the first wild location - the spawn point
     * for new Explorers (every region is vulnerable; there is no
     * safe zone).
     *
     * @return the first location id, or 0 when the world is empty
     */
    public int getFirstSpawnLocationId() {
        Location[] locs = listLocations();
        if (locs.length == 0) {
            return 0;
        }
        return locs[0].getId();
    }

    /**
     * RESTS the player at a location (+25 energy) after validating
     * that the location exists and is healthy enough (ecoHealth
     * >= 60). All regions follow the standard resting rule - there
     * is no safe zone. Also fires the per-turn event. Used by the
     * GUI.
     *
     * @param player     the resting player
     * @param locationId the chosen location id
     * @return the outcome text for the event log
     * @throws GameValidationException when the location is unknown or
     *                                 too wounded to rest at
     */
    /** The location the explorer currently stands at (0 = none).
     *  Set by the GUI on travel; REST is restricted to exactly this
     *  location. */
    private int explorerLocationId = 0;

    /**
     * Sets the explorer's current location id (called by the GUI
     * whenever the explorer travels). REST is only possible at
     * exactly this location.
     *
     * @param locationId the new location id (0 = nowhere)
     */
    public void setExplorerLocation(int locationId) {
        this.explorerLocationId = locationId;
    }

    /**
     * Returns the explorer's current location id (0 = nowhere).
     *
     * @return the current location id
     */
    public int getExplorerLocation() {
        return explorerLocationId;
    }

    /**
     * RESTS at the explorer's CURRENT location only (+40 energy,
     * full recovery). The location must be exactly where the player
     * stands AND healthy enough (ecoHealth >= 60); otherwise a
     * GameValidationException guides the player. CAMP is the weaker
     * anywhere-alternative.
     *
     * @param player     the resting player
     * @param locationId the location to rest at (must equal the
     *                   explorer's current location)
     * @return the outcome text for the event log
     * @throws GameValidationException when resting elsewhere or at a
     *                                 wounded location
     */
    public String restAtLocation(Player player, int locationId)
            throws GameValidationException {
        Location loc = getLocation(locationId);
        if (loc == null) {
            throw new GameValidationException("There is no location with id "
                    + locationId + ".");
        }
        if (locationId != explorerLocationId) {
            throw new GameValidationException("You can only REST where you "
                    + "stand! You are currently at "
                    + (explorerLocationId == 0 ? "nowhere"
                    : getLocationName(explorerLocationId))
                    + " - travel to " + loc.getName() + " first (or CAMP "
                    + "where you are).");
        }
        if (!loc.canRest()) {
            throw new GameValidationException(loc.getName()
                    + " is too wounded to shelter you (needs ecoHealth >= 60, it has "
                    + loc.getEcoHealth() + "). Heal it with quests first - "
                    + "or CAMP for a small boost.");
        }
        int energyBefore = player.getEnergy();
        player.rest(REST_ENERGY_RECOVERY);
        return "Rest at " + loc.getName()
                + " -> Energy +" + REST_ENERGY_RECOVERY + " ("
                + energyBefore + " -> "
                + player.getEnergy() + "/" + player.getMaxEnergy() + ")\n"
                + triggerTurnEvent(player);
    }

    /**
     * TRAINS a random stat for the player (with the 20% failure
     * chance built into Player.trainRandomStat) and fires the
     * per-turn event. Used by the GUI.
     *
     * @param player the training player
     * @return the outcome text for the event log
     * @throws GameValidationException when the player is too tired to
     *                                 train (energy <= 15)
     */
    public String trainStat(Player player) throws GameValidationException {
        String result = player.trainRandomStat();
        if (result == null) {
            if (player.getEnergy() <= Player.TRAIN_ENERGY_MIN) {
                throw new GameValidationException(
                        "You are too exhausted to train (energy must be above "
                        + Player.TRAIN_ENERGY_MIN + "). Rest at a healthy location first.");
            }
            throw new GameValidationException("All your stats are already at the cap of "
                    + Player.STAT_CAP + " - nothing left to train.");
        }
        String narration = narrateTraining(player, result);
        return result + "\n  " + narration + "\n"
                + triggerTurnEvent(player);
    }

    /**
     * Talks to an NPC: reveals EXACTLY ONE quest for that single
     * conversation (1 NPC = 1 quest, never several), returns the
     * in-character hint, and fires the per-turn event. If the NPC's
     * area has multiple open quests, only the first undiscovered one
     * is unlocked by this conversation; the remaining quests wait
     * for other conversations. When the NPC's area has no open
     * undiscovered quests left, talking generates ONE brand-new
     * quest (AI or procedural) and hands it over. The NPC is marked
     * as spoken so it cannot be talked to again this visit.
     *
     * @param player the talking player
     * @param npcId  the NPC element id
     * @return the hint plus the single quest announcement
     * @throws GameValidationException when the NPC does not exist,
     *                                 is unspotted, or was already
     *                                 spoken to this visit
     */
    public String talkToNpc(Player player, int npcId)
            throws GameValidationException {
        WorldElement element = findElementById(npcId);
        if (!(element instanceof NonPlayerCharacter)) {
            throw new GameValidationException("There is no NPC with id " + npcId + ".");
        }
        NonPlayerCharacter npc = (NonPlayerCharacter) element;
        if (!isNpcSpotted(npcId)) {
            throw new GameValidationException(npc.getName()
                    + " is not around right now. Explore again later.");
        }
        if (player.hasSpokenTo(npcId)) {
            throw new GameValidationException("You already spoke with "
                    + npc.getName() + " during this visit.");
        }
        // Mark spoken + resolve the board entry FIRST so this NPC
        // can never hand out a second quest this visit.
        player.markNpcSpoken(npcId);
        resolveSighting(npcId);
        // SELECT THE ACTUAL QUEST FIRST: the exact Quest object this
        // conversation unlocks (its title, stat, required value, and
        // reward are then passed VERBATIM into the dialogue so the
        // NPC's speech can never describe a different quest).
        Quest handOver = selectQuestForConversation(npc, player);
        if (handOver != null) {
            player.discoverQuest(handOver.getQuestId());
        }
        // NOW generate the dialogue from the exact quest fields.
        String hint = getNpcHint(npc, player, handOver);
        StringBuilder sb = new StringBuilder();
        // Clean display name: no doubled "the Role" suffix (fix for
        // "Lily the Guide the Firefly Guide").
        sb.append(npc.getDisplayName()).append(" says:\n  ")
          .append(hint).append('\n');
        if (handOver != null) {
            sb.append("  * QUEST LEARNED! You can now attempt:\n");
            sb.append("      Quest #").append(handOver.getQuestId()).append(": ")
              .append(handOver.getTitle()).append(" (requires ")
              .append(handOver.statDisplayName()).append(" >= ")
              .append(handOver.getDifficulty()).append(", heals +")
              .append(handOver.getEcoReward()).append(" ecoHealth)\n");
        } else {
            sb.append("  (No new tasks to learn here.)\n");
        }
        sb.append(triggerTurnEvent(player));
        return sb.toString();
    }

    /**
     * Chance that any given NPC is spotted at its home location
     * during a visit. Kept RARE (18%) so new quest requests feel
     * meaningful instead of flooding the board.
     */
    private static final int NPC_SPOT_CHANCE = 18;

    /**
     * Per-location spotted-NPC lists (parallel plain arrays: ids of
     * location/NPC pairs). A sighting persists in the global board
     * until the player speaks to that NPC, so requests remain
     * visible from ANY area. Multiple NPCs (and their quests) can
     * be listed for the same location at once.
     */
    private final int[] spottedLocIds = new int[60];
    private final int[] spottedNpcIds = new int[60];
    private int spottedCount = 0;

    /**
     * Rolls the presence check for every NPC assigned to the given
     * location. Each resident NPC has a 65% chance to be spotted
     * this visit. Sightings ACCUMULATE: a resident already on the
     * board (spotted on an earlier visit, still unspoken) stays
     * listed even if this visit's roll misses - requests never
     * flicker off the board. Sightings for OTHER locations are
     * always kept so requests stay visible from anywhere. Called
     * when an Explorer travels to a location.
     *
     * @param locationId the just-visited location id
     * @return plain array of the NPCs newly spotted THIS visit (may be empty)
     */
    public NonPlayerCharacter[] rollNpcPresence(int locationId) {
        NonPlayerCharacter[] all = listNpcs();
        int residents = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].getLocationId() == locationId) {
                residents++;
            }
        }
        NonPlayerCharacter[] result = new NonPlayerCharacter[residents];
        int filled = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].getLocationId() == locationId
                    && !isNpcSpotted(all[i].getId())
                    && (int) (Math.random() * 100) < NPC_SPOT_CHANCE
                    && spottedCount < spottedNpcIds.length) {
                spottedLocIds[spottedCount] = locationId;
                spottedNpcIds[spottedCount] = all[i].getId();
                spottedCount++;
                result[filled] = all[i];
                filled++;
            }
        }
        return java.util.Arrays.copyOf(result, filled);
    }

    /**
     * Returns true if the NPC has an active (unspoken) sighting on
     * the global board, from any location.
     *
     * @param npcId the NPC element id
     * @return true if its location was visited and the NPC was spotted
     */
    public boolean isNpcSpotted(int npcId) {
        for (int i = 0; i < spottedCount; i++) {
            if (spottedNpcIds[i] == npcId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Removes an NPC's sighting from the global board - called when
     * the player speaks to that NPC, so its request entry is
     * resolved and disappears from everywhere.
     *
     * @param npcId the NPC element id
     */
    public void resolveSighting(int npcId) {
        int kept = 0;
        for (int i = 0; i < spottedCount; i++) {
            if (spottedNpcIds[i] != npcId) {
                spottedLocIds[kept] = spottedLocIds[i];
                spottedNpcIds[kept] = spottedNpcIds[i];
                kept++;
            }
        }
        spottedCount = kept;
    }

    /**
     * Returns the NPCs with active, unspoken sightings at the given
     * location - the "ready to talk" list for the SPEAK gating and
     * the global quest request board. Multiple NPCs can be ready in
     * the same location at once.
     *
     * @param player     the visiting player
     * @param locationId the location id
     * @return plain array of unspoken spotted NPCs (may be empty)
     */
    public NonPlayerCharacter[] getReadyNpcs(Player player, int locationId) {
        NonPlayerCharacter[] all = listNpcs();
        int ready = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].getLocationId() == locationId
                    && isNpcSpotted(all[i].getId())
                    && !player.hasSpokenTo(all[i].getId())) {
                ready++;
            }
        }
        NonPlayerCharacter[] result = new NonPlayerCharacter[ready];
        int filled = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].getLocationId() == locationId
                    && isNpcSpotted(all[i].getId())
                    && !player.hasSpokenTo(all[i].getId())) {
                result[filled] = all[i];
                filled++;
            }
        }
        return result;
    }

    /**
     * Returns ALL active quest-request board entries across the
     * entire map: every spotted, unspoken NPC that has at least one
     * open (completed-or-not) quest at its location OR that simply
     * wants to talk. Visible from ANY area so the player always
     * knows which area to travel to next. Entries are returned as
     * plain arrays of locations and NPCs (parallel indices).
     *
     * @param player the player whose spoken NPCs are excluded
     * @param locsOut  output array filled with the entry locations
     * @param npcsOut  output array filled with the entry NPCs
     * @return the number of entries written into the parallel arrays
     */
    public int getQuestRequestBoard(Player player, Location[] locsOut,
            NonPlayerCharacter[] npcsOut) {
        int entries = 0;
        NonPlayerCharacter[] all = listNpcs();
        for (int i = 0; i < all.length && entries < locsOut.length; i++) {
            NonPlayerCharacter npc = all[i];
            if (!isNpcSpotted(npc.getId()) || player.hasSpokenTo(npc.getId())) {
                continue;
            }
            npcsOut[entries] = npc;
            locsOut[entries] = getLocation(npc.getLocationId());
            entries++;
        }
        return entries;
    }

    /**
     * Returns a plain array of all locations (freshly filled, size
     * exactly countLocations) for the GUI tables and maps.
     *
     * @return a Location[] snapshot
     */
    public Location[] listLocations() {
        Location[] result = new Location[countLocations()];
        int filled = 0;
        for (int i = 0; i < elementCount && filled < result.length; i++) {
            if (elements[i] instanceof Location) {
                result[filled] = (Location) elements[i];
                filled++;
            }
        }
        return result;
    }

    /**
     * Returns a plain array of all NPCs (freshly filled) for the GUI
     * tables.
     *
     * @return a NonPlayerCharacter[] snapshot
     */
    public NonPlayerCharacter[] listNpcs() {
        NonPlayerCharacter[] result = new NonPlayerCharacter[countNpcs()];
        int filled = 0;
        for (int i = 0; i < elementCount && filled < result.length; i++) {
            if (elements[i] instanceof NonPlayerCharacter) {
                result[filled] = (NonPlayerCharacter) elements[i];
                filled++;
            }
        }
        return result;
    }

    /**
     * Returns a plain array of all quests (freshly filled) for the
     * GUI tables.
     *
     * @return a Quest[] snapshot
     */
    public Quest[] listQuests() {
        Quest[] result = new Quest[questCount];
        for (int i = 0; i < questCount; i++) {
            result[i] = quests[i];
        }
        return result;
    }

    /**
     * Returns the average ecoHealth across all locations (0 when the
     * world has no locations).
     *
     * @return the average ecoHealth
     */
    public double getAverageEcoHealth() {
        int locCount = countLocations();
        if (locCount == 0) {
            return 0.0;
        }
        long sum = 0;
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                sum += ((Location) elements[i]).getEcoHealth();
            }
        }
        return (double) sum / locCount;
    }

    /**
     * Returns the 4-tier eco status band text matching the GUI's
     * badge scheme: THRIVING (75+), VULNERABLE (45-74), UNSTABLE
     * (20-44), CRITICAL (below 20).
     *
     * @param eco the ecoHealth value (0-100)
     * @return the band label
     */
    public static String ecoBandText(int eco) {
        if (eco >= 75) {
            return "THRIVING";
        }
        if (eco >= 45) {
            return "VULNERABLE";
        }
        if (eco >= 20) {
            return "UNSTABLE";
        }
        return "CRITICAL";
    }

    /**
     * Returns a compact world summary for the GUI status bar.
     *
     * @return "X locations | Y NPCs | Z quests (D done) | avg ecoHealth A/100"
     */
    public String getWorldSummary() {
        int done = 0;
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null && quests[i].isCompleted()) {
                done++;
            }
        }
        return countLocations() + " locations | " + countNpcs() + " NPCs | "
                + questCount + " quests (" + done + " done) | avg ecoHealth "
                + String.format("%.1f", getAverageEcoHealth()) + "/100";
    }

    /**
     * Narrates a training session.
     *
     * @param player the training player
     * @param result the mechanical training outcome text
     * @return narration text
     */
    public String narrateTraining(Player player, String result) {
        String prompt = "Narrate a training scene in an eco-quest RPG in 1-2 SHORT "
                + "punchy sentences of plain, direct English (no poetry, no riddles, "
                + "no metaphors). Say what the player trained and how it went. "
                + "Adventurer " + player.getUsername() + " trained (energy now "
                + player.getEnergy() + "/" + player.getMaxEnergy() + ", Strength "
                + player.getStrength() + ", Wisdom " + player.getWisdom()
                + ", Agility " + player.getAgility() + ", Luck "
                + player.getLuck() + "). "
                + "Mechanical outcome: " + result;
        String fallback = result != null && result.startsWith("FAIL")
                ? "Training flopped today. No stat change - rest up and try again."
                : "Solid session! Your stats ticked up. Keep it going!";
        return askAIOrFallback(prompt, fallback);
    }

    /**
     * Generates a new quest idea for a location (Storyteller tool).
     *
     * @param location the location to ideate for
     * @return a quest idea in "title|stat|difficulty" form, or free text offline
     */
    public String generateQuestIdea(Location location) {
        String prompt = "Design ONE eco-quest for a conservation RPG (UN SDG 13/15). "
                + "Location: '" + location.getName() + "' in region " + location.getRegion()
                + ", " + location.getBiome() + " biome, ecoHealth "
                + location.getEcoHealth() + "/100. Lore: " + location.getDescription() + " "
                + "Answer on EXACTLY one line in this pipe-delimited format "
                + "(nothing before or after):\n"
                + "title|STAT|difficulty\n"
                + "where STAT is STR, AGI, or LCK and difficulty is an integer 1-12. "
                + "The title must be under 60 characters and reference the location's lore.";
        String fallback = "Restore the " + location.getBiome() + " of " + location.getName()
                + "|" + (location.getEcoHealth() < 50 ? "STR" : "AGI") + "|"
                + Math.max(1, Math.min(12, (100 - location.getEcoHealth()) / 8));
        return askAIOrFallback(prompt, fallback);
    }

    /**
     * Returns the simple introduction story shown when an Explorer
     * logs in. It is the DnD-style opening of the campaign: what
     * happened to the world, and what the player must do. With AI
     * configured, the story is generated; offline it uses a fixed
     * opening. Both versions include the real state of the world
     * (location count, average ecoHealth, open quests).
     *
     * @param player the starting player
     * @return the intro story text
     */
    public String getIntroStory(Player player) {
        int locCount = countLocations();
        long ecoSum = 0;
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                ecoSum += ((Location) elements[i]).getEcoHealth();
            }
        }
        // Note: no fixed quest total - quests are an open-ended pool
        // that Storytellers can grow anytime.
        String worldState = "The wild lands have " + locCount
                + " location(s) with average ecoHealth "
                + (locCount == 0 ? 0 : ecoSum / locCount) + "/100.";
        String prompt = "Write the short INTRO STORY of a simple DnD-style eco RPG. "
                + "Use 4-6 SHORT punchy sentences of plain, direct English "
                + "(strictly NO poetry, NO riddles, NO archaic words). "
                + "Setting: the wild lands are hurt - storms, dirty water, "
                + "vanishing animals. The spirits of the land (NPCs) are asking "
                + "for help. The hero is " + player.getUsername()
                + ", a new explorer. "
                + "The story must say: 1) what happened to the world, 2) travel to "
                + "locations and talk to the spirits you meet - they give you "
                + "quests, 3) finishing quests heals the land, 4) the road is "
                + "dangerous so watch your energy. End with a call to adventure. "
                + worldState
                + " Do NOT mention any total number of quests - new ones can "
                + "appear anytime.";
        String fallback = "The wild lands are in trouble - storms, dirty water, "
                + "and animals moving away.\n\n"
                + "You are " + player.getUsername() + ", a new explorer ready to help.\n"
                + "Your stats: Strength, Wisdom, Agility, and Luck.\n"
                + "TRAVEL to a location and look around. You might spot a spirit "
                + "there - or you might not.\n"
                + "TALK to any spirit you meet: they hand out quests.\n"
                + "FINISH quests to heal the land - but only in the area where "
                + "the quest was given. Watch your energy - the road can hurt "
                + "you, and the wilds themselves can take damage.\n\n"
                + "Grab your gear - the wilds are waiting. " + worldState;
        return askAIOrFallback(prompt, fallback);
    }

    // ------------------------------------------------------------------
    // Conclusion
    // ------------------------------------------------------------------

    /**
     * Concludes the adventure: summarises completed and unfinished
     * quests, calculates average ecoHealth, determines the Ending
     * Tier, asks AIHelper for ONE 3-4 sentence concluding paragraph,
     * and exports campaign_ending_report.txt via FileManager.
     *
     * @param player      the concluding player
     * @param fileManager the file manager used for the export
     * @return the full ending text shown in the console
     */
    public String concludeAdventure(Player player, FileManager fileManager) {
        StringBuilder report = new StringBuilder();
        report.append("=====================================================================\n");
        report.append("      GUARDIANS OF THE WILDS - CAMPAIGN ENDING REPORT\n");
        report.append("             Explorer: ").append(player.getUsername()).append('\n');
        report.append("=====================================================================\n\n");

        // Quest summary.
        int completed = 0;
        int unfinished = 0;
        report.append("--- COMPLETED QUESTS ---\n");
        for (int i = 0; i < questCount; i++) {
            Quest q = quests[i];
            if (q.isCompleted()) {
                completed++;
                report.append("  [done] ").append(q.getTitle())
                      .append(" (").append(getLocationName(q.getLocationId())).append(")\n");
            }
        }
        if (completed == 0) {
            report.append("  (none)\n");
        }
        report.append("\n--- UNFINISHED QUESTS ---\n");
        for (int i = 0; i < questCount; i++) {
            Quest q = quests[i];
            if (!q.isCompleted()) {
                unfinished++;
                report.append("  [open] ").append(q.getTitle())
                      .append(" (").append(getLocationName(q.getLocationId())).append(")\n");
            }
        }
        if (unfinished == 0) {
            report.append("  (none - all quests complete!)\n");
        }

        // World health.
        int locCount = countLocations();
        long ecoSum = 0;
        int thrivingCount = 0;
        int criticalCount = 0;
        int vulnerableCount = 0; // includes moderate (25-74)
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                int eco = ((Location) elements[i]).getEcoHealth();
                ecoSum += eco;
                if (eco >= 75) {
                    thrivingCount++;
                } else if (eco < 25) {
                    criticalCount++;
                } else {
                    vulnerableCount++;
                }
            }
        }
        double avgEco = locCount == 0 ? 0.0 : (double) ecoSum / locCount;
        String healthBand = locCount == 0 ? "Unknown"
                : bandForAverage(avgEco);
        report.append("\n--- WORLD HEALTH ---\n");
        report.append(String.format("  Average ecoHealth: %.1f / 100 (%s) across %d location(s)%n",
                avgEco, healthBand, locCount));
        report.append(String.format("  Thriving: %d | Vulnerable/Moderate: %d | Critical: %d%n",
                thrivingCount, vulnerableCount, criticalCount));
        // Per-location real state (accurate final world snapshot).
        report.append("  Final state of every region:\n");
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                Location loc = (Location) elements[i];
                report.append(String.format("    - %s (%s): ecoHealth %d/100 [%s]%n",
                        loc.getName(), loc.getBiome(), loc.getEcoHealth(),
                        ecoBandText(loc.getEcoHealth())));
            }
        }        // Energy is clamped to [0, maxEnergy] and shown against the
        // player's ACTUAL max (never a hardcoded /100).
        report.append(String.format("  Final Energy: %d/%d (clamped) | Turns taken: %d%n",
                player.getEnergy(), player.getMaxEnergy(),
                player.getTurnCount()));
        report.append(String.format("  Final stats: STR %d | WIS %d | AGI %d | LCK %d%n",
                player.getStrength(), player.getWisdom(),
                player.getAgility(), player.getLuck()));
        report.append(String.format("  Ending trigger: %s%n",
                findCollapsedLocation() != null
                        ? "DEFEAT (" + findCollapsedLocation().getName()
                        + " collapsed to 0 ecoHealth)"
                        : player.getEnergy() <= 0
                        ? "COLLAPSE (energy reached 0)"
                        : "VOLUNTARY (player concluded the expedition)"));

        // Dynamic ending tier: driven by the ecological state of ALL
        // locations (thriving / mixed / vulnerable / critical / collapse).
        String endingTier = determineDynamicEndingTier(locCount,
                thrivingCount, criticalCount, player.getHp());
        // Stats-based heroic variant: a dominant stat >= 8 appends a
        // Stat Mastery Epilogue to the ending.
        String masteryEpilogue = statMasteryEpilogue(player);
        // Speed / pacing tier (Swift Guardian / Steady Protector /
        // Enduring Warden) - included for successful campaigns.
        Location collapsedLoc = findCollapsedLocation();
        boolean defeated = collapsedLoc != null || player.getHp() <= 0;
        String pacing = defeated ? null : pacingTitle(player.getTurnCount());
        String fullEndingTitle = endingTier
                + (masteryEpilogue == null ? "" : "\n  " + masteryEpilogue)
                + (pacing == null ? "" : "\n  " + pacing);
        report.append("\n--- ENDING TIER ---\n");
        report.append("  ").append(fullEndingTitle).append('\n');

        // ONE AI concluding paragraph (3-4 short sentences).
        String questContext = buildQuestContextForPrompt(completed, unfinished);
        String prompt = "Write the ending paragraph (exactly 3-4 SHORT punchy "
                + "sentences of plain, direct English - no poetry, no riddles) "
                + "of an eco-quest RPG story. The explorer " + player.getUsername()
                + " ended with " + player.getEnergy() + "/"
                + player.getMaxEnergy() + " energy after "
                + player.getTurnCount() + " turns. " + questContext + " The world's average ecoHealth is "
                + String.format("%.1f", avgEco) + "/100. "
                + "The ending tier is '" + endingTier + "'."
                + (masteryEpilogue == null ? "" : " The hero's epilogue is '"
                + masteryEpilogue + "'.")
                + " Say what the player achieved and end with hope.";
        String fallbackParagraph = "The expedition of " + player.getUsername()
                + " is over. " + (completed > 0
                ? completed + " quest(s) done - the land is measurably healthier."
                : "No quests were done - the land still needs help.")
                + " World ecoHealth finished at " + String.format("%.1f", avgEco)
                + "/100 (" + healthBand.toLowerCase() + ") - "
                + thrivingCount + " thriving, " + criticalCount + " critical."
                + (masteryEpilogue == null ? "" : " The hero earned the epilogue '"
                + masteryEpilogue + "'.")
                + " The wilds will remember this.";
        String aiParagraph = askAIOrFallback(prompt, fallbackParagraph);
        report.append("\n--- THE CHRONICLER'S TALE ---\n");
        report.append("  ").append(aiParagraph).append("\n");
        report.append("\n");
        report.append("Generated: ").append(java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
              .append('\n');
        report.append("=====================================================================\n");

        boolean exported = fileManager != null
                && fileManager.exportCampaignEndingReport(report.toString());
        report.append(exported ? "" : "");
        String consoleText = report.toString();
        if (exported) {
            consoleText += "[Saved to " + FileManager.ENDING_REPORT_FILE + "]\n";
        } else {
            consoleText += "[! Could not save the ending report to file]\n";
        }
        return consoleText;
    }

    /**
     * Determines the dynamic campaign ending from the ecological
     * state of every location plus the explorer's survival:
     * <ul>
     *   <li>ALL THRIVING (every location >= 75): True Guardian /
     *       Utopia ending.</li>
     *   <li>MIXED (at least one thriving, others not): Hopeful
     *       Restoration ending.</li>
     *   <li>ALL VULNERABLE (no thriving, most 25-74): Fragile
     *       Balance ending.</li>
     *   <li>ALL CRITICAL (all or nearly all < 25, or collapse at 0
     *       energy): Ecological Collapse ending.</li>
     * </ul>
     *
     * @param locCount       total location count
     * @param thrivingCount  locations with ecoHealth >= 75
     * @param criticalCount  locations with ecoHealth < 25
     * @param energy         the explorer's final energy (0 = collapse)
     * @return the ending tier label with flavour text
     */
    private String determineDynamicEndingTier(int locCount, int thrivingCount,
            int criticalCount, int energy) {
        // Instant defeat: a single region collapsed to 0 ecoHealth -
        // name the fallen location.
        Location collapsed = findCollapsedLocation();
        if (collapsed != null) {
            return "TIER: ECOLOGICAL COLLAPSE (DEFEAT) - " + collapsed.getName()
                    + " fell to 0 ecoHealth and the wilds could not hold on. "
                    + "The campaign ends in failure - but a new guardian can "
                    + "try again.";
        }
        if (locCount == 0) {
            return "TIER: QUIET TRAIL - An empty world; nothing was saved, "
                    + "nothing was lost.";
        }
        if (energy <= 0) {
            return "TIER: ECOLOGICAL COLLAPSE - The explorer collapsed at "
                    + "zero energy before the wilds could recover. The wilds "
                    + "fell silent... but seeds can still grow.";
        }
        // All (or nearly all: no thriving and every location critical
        // except at most one) locations critical.
        if (criticalCount >= locCount - (locCount > 2 ? 1 : 0)
                && thrivingCount == 0 && criticalCount > 0) {
            return "TIER: ECOLOGICAL COLLAPSE - Nearly every region fell "
                    + "critical. The land is on its knees - it needs a new "
                    + "guardian, fast.";
        }
        // All thriving: utopia.
        if (thrivingCount == locCount) {
            return "TIER: TRUE GUARDIAN (UTOPIA) - Every region thrives! "
                    + "The wilds are whole again, and they sing the "
                    + "explorer's name.";
        }
        // Mixed: at least one thriving region.
        if (thrivingCount > 0) {
            return "TIER: HOPEFUL RESTORATION - " + thrivingCount + " of "
                    + locCount + " regions thrive while others still heal. "
                    + "The wilds are on their way back.";
        }
        // No thriving; mostly vulnerable/moderate.
        if (criticalCount <= locCount / 2) {
            return "TIER: FRAGILE BALANCE - No region thrives yet, but most "
                    + "still stand. The wilds hold on - barely.";
        }
        // Mostly critical but not collapse.
        return "TIER: FRAGILE BALANCE (CRITICAL EDGE) - Most regions are "
                + "critical and the rest wobble. The wilds are one bad "
                + "season from collapse.";
    }

    /**
     * Returns the Speed / Pacing title for the campaign ending based
     * on the explorer's total turn count:
     * <ul>
     *   <li>Fast Victory (<= 30 turns): Swift Guardian</li>
     *   <li>Medium Victory (31-55 turns): Steady Protector</li>
     *   <li>Slow Victory (>= 56 turns): Enduring Warden</li>
     * </ul>
     *
     * @param turnCount the explorer's total turn count
     * @return the pacing title line
     */
    public String pacingTitle(int turnCount) {
        if (turnCount <= 30) {
            return "PACING: SWIFT GUARDIAN - Fast Victory! The wilds were "
                    + "healed in " + turnCount + " turns (30 or fewer).";
        }
        if (turnCount <= 55) {
            return "PACING: STEADY PROTECTOR - Medium Victory. The wilds "
                    + "were healed over " + turnCount + " steady turns.";
        }
        return "PACING: ENDURING WARDEN - Slow Victory. The wilds took "
                + turnCount + " long turns, but the guardian never gave up.";
    }

    /**
     * Threshold at which a dominant stat earns a mastery epilogue.
     */
    private static final int STAT_MASTERY_THRESHOLD = 8;

    /**
     * Returns the Stats-Based Heroic Epilogue for the explorer's
     * dominant stat when it reaches the mastery threshold (>= 8):
     * Strength -> Titan of the Wilds, Wisdom -> Sage of the Canopy,
     * Agility -> Phantom Ranger, Luck -> Fortune's Chosen. Returns
     * null when no stat qualifies (ties favour the highest stat in
     * STR, WIS, AGI, LCK order).
     *
     * @param player the concluding player
     * @return the epilogue line, or null
     */
    public String statMasteryEpilogue(Player player) {
        int str = player.getStrength();
        int wis = player.getWisdom();
        int agi = player.getAgility();
        int lck = player.getLuck();
        int best = Math.max(Math.max(str, wis), Math.max(agi, lck));
        if (best < STAT_MASTERY_THRESHOLD) {
            return null;
        }
        if (best == str) {
            return "EPILOGUE: TITAN OF THE WILDS - Unmatched Strength ("
                    + str + ") moved mountains and cleared every trail.";
        }
        if (best == wis) {
            return "EPILOGUE: SAGE OF THE CANOPY - Peerless Wisdom ("
                    + wis + ") read the land like an open book.";
        }
        if (best == agi) {
            return "EPILOGUE: PHANTOM RANGER - Legendary Agility ("
                    + agi + ") danced past every hazard unharmed.";
        }
        return "EPILOGUE: FORTUNE'S CHOSEN - Uncanny Luck (" + lck
                + ") turned every setback into a windfall.";
    }

    /**
     * Builds the completed/unfinished quest summary for the AI prompt.
     *
     * @param completed   number of completed quests
     * @param unfinished  number of unfinished quests
     * @return a prompt fragment
     */
    private String buildQuestContextForPrompt(int completed, int unfinished) {
        StringBuilder sb = new StringBuilder();
        sb.append("Quests completed: ").append(completed).append('.');
        sb.append(" Quests left unfinished: ").append(unfinished).append('.');
        for (int i = 0; i < questCount && i < 6; i++) {
            Quest q = quests[i];
            sb.append(" ['").append(q.getTitle()).append("': ")
              .append(q.isCompleted() ? "done" : "open").append(']');
        }
        return sb.toString();
    }

    /**
     * Maps an average ecoHealth to a health band label.
     *
     * @param avg the average ecoHealth
     * @return the band label
     */
    private String bandForAverage(double avg) {
        if (avg >= 80) {
            return "Thriving";
        }
        if (avg >= 60) {
            return "Stable";
        }
        if (avg >= 40) {
            return "Strained";
        }
        if (avg >= 20) {
            return "Wounded";
        }
        return "Dying";
    }

    /**
     * Returns the ending CLASS for the current world/player state so
     * the GUI can pick the matching ending artwork mood:
     * 0 = True Guardian (all thriving), 1 = Hopeful Restoration
     * (mixed), 2 = Fragile Balance (all vulnerable), 3 = Ecological
     * Collapse (all critical or energy 0).
     *
     * @param energy the explorer's final energy (0 = collapse)
     * @return the ending class index 0-3
     */
    public int getEndingClass(int energy) {
        int locCount = countLocations();
        int thriving = 0;
        int critical = 0;
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                int eco = ((Location) elements[i]).getEcoHealth();
                if (eco >= 75) {
                    thriving++;
                } else if (eco < 25) {
                    critical++;
                }
            }
        }
        // A single collapsed region (0 ecoHealth) forces the
        // collapse ending.
        if (energy <= 0 || findCollapsedLocation() != null
                || (locCount > 0 && critical >= locCount
                - (locCount > 2 ? 1 : 0) && thriving == 0 && critical > 0)) {
            return 3; // Ecological Collapse
        }
        if (locCount > 0 && thriving == locCount) {
            return 0; // True Guardian (utopia)
        }
        if (thriving > 0) {
            return 1; // Hopeful Restoration (mixed)
        }
        return 2; // Fragile Balance (all vulnerable)
    }
}
