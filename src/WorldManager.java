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

    /** All stat-check quests. */
    private final Quest[] quests = new Quest[50];
    private int questCount = 0;

    /** Chance weights for the turn event dice. */
    private static final int HAZARD_CHANCE = 30;   // percent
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
    public boolean addElement(WorldElement element) {
        if (element == null || elementCount >= elements.length) {
            return false;
        }
        elements[elementCount] = element;
        elementCount++;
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
     * Adds a quest to the array.
     *
     * @param quest the quest to add
     * @return true if added
     */
    public boolean addQuest(Quest quest) {
        if (quest == null || questCount >= quests.length) {
            return false;
        }
        quests[questCount] = quest;
        questCount++;
        return true;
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
     * the player's base stat plus a random luck bonus (0 up to LCK,
     * roughly half the luck stat on average); success requires the
     * roll to meet or beat the difficulty. Success heals the
     * location's ecoHealth and marks the quest complete; failure
     * damages the player's HP.
     *
     * @param player the attempting player
     * @param quest  the quest being attempted
     * @return a human-readable multi-line outcome summary
     */
    public String attemptQuest(Player player, Quest quest) {
        if (player == null || quest == null || quest.isCompleted()) {
            return "  That quest cannot be attempted.";
        }
        Location loc = getLocation(quest.getLocationId());

        int base;
        if ("AGI".equals(quest.getRequiredStat())) {
            base = player.getAgility();
        } else if ("LCK".equals(quest.getRequiredStat())) {
            base = player.getLuck();
        } else {
            base = player.getStrength();
        }
        int luckBonus = (int) (Math.random() * (player.getLuck() + 1));
        int roll = base + luckBonus;
        boolean success = roll >= quest.getDifficulty();

        StringBuilder sb = new StringBuilder();
        sb.append("  [Quest Check] ").append(quest.getRequiredStat())
          .append(" ").append(base).append(" + luck bonus ").append(luckBonus)
          .append(" = ").append(roll).append(" vs difficulty ")
          .append(quest.getDifficulty()).append('\n');

        if (success) {
            quest.setCompleted(true);
            if (loc != null) {
                loc.adjustEcoHealth(quest.getEcoReward());
                sb.append("  SUCCESS! The wilds breathe easier: ")
                  .append(loc.getName()).append(" gains +").append(quest.getEcoReward())
                  .append(" ecoHealth (now ").append(loc.getEcoHealth()).append("/100).\n");
            } else {
                sb.append("  SUCCESS! The quest is complete.\n");
            }
            sb.append("  Narration: ").append(narrateQuestOutcome(quest, player, true));
        } else {
            player.takeDamage(quest.getHpPenalty());
            sb.append("  FAILURE! You lose ").append(quest.getHpPenalty())
              .append(" HP (now ").append(player.getHp()).append("/100).\n");
            sb.append("  Narration: ").append(narrateQuestOutcome(quest, player, false));
        }
        return sb.toString();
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

    // ------------------------------------------------------------------
    // Turn events
    // ------------------------------------------------------------------

    /**
     * Runs the post-action turn event: 30% environmental hazard
     * (mini-check/damage), 30% nature blessing (+HP), 40% calm
     * travel. Also advances the player's turn counter.
     *
     * @param player the acting player
     * @return the turn event outcome text
     */
    public String triggerTurnEvent(Player player) {
        if (player == null) {
            return "";
        }
        player.incrementTurn();
        int roll = (int) (Math.random() * 100);
        StringBuilder sb = new StringBuilder();
        if (roll < HAZARD_CHANCE) {
            // Environmental hazard: a luck mini-check decides severity.
            int check = player.getLuck() + (int) (Math.random() * 6);
            if (check >= 6) {
                sb.append("  [Turn ").append(player.getTurnCount())
                  .append("] A sudden storm floods the trail - but your instincts ")
                  .append("keep you safe. (Hazard weathered, no damage)");
            } else {
                int damage = 5 + (int) (Math.random() * 11); // 5-15
                player.takeDamage(damage);
                sb.append("  [Turn ").append(player.getTurnCount())
                  .append("] Environmental hazard! Smoke on the horizon and unstable ")
                  .append("ground take their toll: -").append(damage)
                  .append(" HP (now ").append(player.getHp()).append("/100).");
            }
        } else if (roll < HAZARD_CHANCE + BLESSING_CHANCE) {
            int heal = 5 + (int) (Math.random() * 11); // 5-15
            player.rest(heal);
            sb.append("  [Turn ").append(player.getTurnCount())
              .append("] Nature's blessing: a clear spring and birdsong restore ")
              .append("your spirit: +").append(heal).append(" HP (now ")
              .append(player.getHp()).append("/100).");
        } else {
            sb.append("  [Turn ").append(player.getTurnCount())
              .append("] Calm travel: the path is quiet, the canopy hums softly. Nothing happens.");
        }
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
                : "The attempt FAILED and the adventurer lost " + quest.getHpPenalty() + " HP.";
        String prompt = "Narrate the outcome of this eco-quest attempt in 3-4 short, "
                + "simple sentences (easy English, no difficult words). "
                + worldContext + " " + outcome
                + " The adventurer is " + player.getUsername()
                + " (STR " + player.getStrength() + ", AGI " + player.getAgility()
                + ", LCK " + player.getLuck() + ").";
        String fallback = success
                ? "You finish the task with tired hands, and the land looks better already - "
                + "cleaner water and more birdsong."
                : "The task is too hard this time. You get hurt, but you learn "
                + "what the wilds still need.";
        return askAIOrFallback(prompt, fallback);
    }

    /**
     * Produces the in-character hint an NPC gives when talked to.
     *
     * @param npc    the NPC being consulted
     * @param player the consulting player
     * @return the hint text
     */
    public String getNpcHint(NonPlayerCharacter npc, Player player) {
        Location loc = getLocation(npc.getLocationId());
        // Talking to an NPC reveals every open quest at their home
        // location, so the player learns exactly what to do next.
        Quest openQuest = null;
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null && !quests[i].isCompleted()
                    && quests[i].getLocationId() == npc.getLocationId()) {
                player.discoverQuest(quests[i].getQuestId());
                if (openQuest == null) {
                    openQuest = quests[i];
                }
            }
        }
        String prompt = "Speak in character as a folklore spirit in an eco-quest RPG. "
                + "Use 2-3 short, simple sentences (easy English). "
                + "You are '" + npc.getName() + "', the " + npc.getRoleTitle()
                + " (personality: " + npc.getPersonality() + "), guardian of '"
                + (loc == null ? "your home" : loc.getName())
                + "' (" + (loc == null ? "unknown" : loc.getBiome())
                + " biome, ecoHealth " + (loc == null ? "?" : loc.getEcoHealth()) + "/100). "
                + "Lore: " + npc.getDescription() + " "
                + (openQuest == null ? ""
                : "There is an open quest here: '" + openQuest.getTitle()
                + "' testing " + openQuest.getRequiredStat()
                + " at difficulty " + openQuest.getDifficulty() + ". ")
                + "Give the adventurer " + player.getUsername()
                + " one short in-character hint about healing this land.";
        String fallback = "The " + npc.getRoleTitle() + " looks at you and says: \""
                + (openQuest == null
                ? "The land is quiet for now, little one. Rest, and listen to the wind.\""
                : "You want to help? Good. We need someone to '"
                + openQuest.getTitle() + "' here. It will test your "
                + statLongName(openQuest.getRequiredStat())
                + ". Try it when you feel ready.\"")
                + "\"";
        return askAIOrFallback(prompt, fallback);
    }

    /**
     * Returns the plain-English name of a stat code, for simpler
     * narration text.
     *
     * @param stat "STR", "AGI", or "LCK"
     * @return "strength", "agility", or "luck"
     */
    public String statLongName(String stat) {
        if ("AGI".equals(stat)) {
            return "agility";
        }
        if ("LCK".equals(stat)) {
            return "luck";
        }
        return "strength";
    }

    /**
     * Narrates a training session.
     *
     * @param player the training player
     * @param result the mechanical training outcome text
     * @return narration text
     */
    public String narrateTraining(Player player, String result) {
        String prompt = "Narrate a training scene in an eco-quest RPG in 2-3 short, "
                + "simple sentences (easy English, no difficult words). "
                + "Adventurer " + player.getUsername() + " trained hard (HP now "
                + player.getHp() + "/100, STR " + player.getStrength() + ", AGI "
                + player.getAgility() + ", LCK " + player.getLuck() + "). "
                + "Mechanical outcome: " + result;
        String fallback = "You practise until your arms and legs ache. You are tired, "
                + "but a little stronger. The wilds need strong helpers.";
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
        int openQuests = 0;
        for (int i = 0; i < questCount; i++) {
            if (quests[i] != null && !quests[i].isCompleted()) {
                openQuests++;
            }
        }
        String worldState = "The world has " + locCount + " location(s), "
                + "average ecoHealth " + (locCount == 0 ? 0 : ecoSum / locCount) + "/100, "
                + "and " + openQuests + " open quest(s).";
        String prompt = "Write the short INTRO STORY of a simple DnD-style eco RPG. "
                + "Use 5-7 short, simple sentences (easy English). "
                + "Setting: the wild lands are hurt - storms, dirty water, and disappearing "
                + "animals. The spirits of the land (NPCs) are asking for help. "
                + "The hero is " + player.getUsername() + ", a new explorer. "
                + "Story must say: 1) what happened to the world, 2) that talking to NPCs "
                + "reveals quests, 3) finishing quests heals the land, 4) be careful - the "
                + "road is dangerous. End with a call to adventure. " + worldState;
        String fallback = "Long ago, the wild lands were green and full of life.\n"
                + "Then the storms came. The water turned dark, the trees grew weak, "
                + "and the animals began to leave.\n"
                + "The old spirits of the land did not sleep - they waited.\n"
                + "They waited for someone like you.\n\n"
                + "You are " + player.getUsername() + ", a new explorer with a strong heart.\n"
                + "Walk to the locations. Talk to the spirits who live there.\n"
                + "They will tell you what the land needs - that is how you find quests.\n"
                + "Finish the quests and the land will heal, step by step.\n"
                + "But be careful: the road is hard, and you can get hurt.\n\n"
                + "Your story starts now. " + worldState;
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
        for (int i = 0; i < elementCount; i++) {
            if (elements[i] instanceof Location) {
                ecoSum += ((Location) elements[i]).getEcoHealth();
            }
        }
        double avgEco = locCount == 0 ? 0.0 : (double) ecoSum / locCount;
        String healthBand = locCount == 0 ? "Unknown"
                : bandForAverage(avgEco);
        report.append("\n--- WORLD HEALTH ---\n");
        report.append(String.format("  Average ecoHealth: %.1f / 100 (%s) across %d location(s)%n",
                avgEco, healthBand, locCount));
        report.append(String.format("  Final HP: %d/100 | Turns taken: %d%n",
                player.getHp(), player.getTurnCount()));

        // Ending tier: blend quest completion and world health.
        int totalQuests = completed + unfinished;
        double completionRatio = totalQuests == 0 ? 1.0 : (double) completed / totalQuests;
        double tierScore = completionRatio * 50 + (avgEco / 100.0) * 50
                + (player.getHp() > 0 ? 0 : -10);
        String endingTier = determineEndingTier(tierScore, player.getHp());
        report.append("\n--- ENDING TIER ---\n");
        report.append("  ").append(endingTier).append('\n');

        // ONE AI concluding paragraph (3-4 sentences).
        String questContext = buildQuestContextForPrompt(completed, unfinished);
        String prompt = "Write the ending paragraph (exactly 3-4 short, simple sentences, "
                + "easy English) of an eco-quest RPG story. The explorer " + player.getUsername()
                + " ended with " + player.getHp() + "/100 HP after " + player.getTurnCount()
                + " turns. " + questContext + " The world's average ecoHealth is "
                + String.format("%.1f", avgEco) + "/100. "
                + "The ending tier is '" + endingTier + "'. Close the story with hope.";
        String fallbackParagraph = "The story of " + player.getUsername() + " ends here. "
                + (completed > 0 ? completed + " quest(s) were done, and the land is healthier. "
                : "No quests were done, so the land still waits for help. ")
                + "The world's ecoHealth is " + String.format("%.1f", avgEco)
                + "/100 (" + healthBand.toLowerCase() + "). "
                + "The wilds will remember this journey. New guardians will come.";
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
     * Determines the Ending Tier from the blended tier score and
     * whether the explorer survived.
     *
     * @param tierScore blended score (quest completion + world health)
     * @param hp        final HP of the explorer
     * @return the ending tier label with flavour text
     */
    private String determineEndingTier(double tierScore, int hp) {
        if (hp <= 0) {
            return "TIER: FADING FOOTPRINTS - The explorer fell before the wilds could fully heal, "
                    + "but every seed planted still grows.";
        }
        if (tierScore >= 85) {
            return "TIER: GUARDIAN OF THE GROVE - A near-perfect restoration; the wilds sing the explorer's name.";
        }
        if (tierScore >= 65) {
            return "TIER: WILD WARDEN - Great work done, though scars remain on the land and the map.";
        }
        if (tierScore >= 45) {
            return "TIER: STEADY SAPLING - A promising start; the next guardian has real ground to gain.";
        }
        if (tierScore >= 25) {
            return "TIER: WANDERING SEED - The journey mattered more than the harvest this time.";
        }
        return "TIER: QUIET TRAIL - The wilds barely noticed the passage; much remains to be done.";
    }
}
