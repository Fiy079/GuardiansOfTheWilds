/**
 * MenuUI.java
 *
 * All console interaction: the login menu, the Storyteller (Admin)
 * menu, and the Explorer (Player) menu with its adventure sub-menu.
 *
 * Input safety: a single shared Scanner reads nextLine() only;
 * every number is parsed inside try-catch so bad input can never
 * crash the program. AI narration is wrapped in try/catch
 * AIServiceException fallbacks (via WorldManager.askAIOrFallback)
 * so the game runs 100% offline.
 *
 * UN SDG alignment: SDG 4 - all educational eco- and folklore text
 * is surfaced through these menus.
 *
 * @author Guardians of the Wilds
 */

import java.util.Scanner;

public class MenuUI {

    /** The one and only keyboard scanner (nextLine() only). */
    private final Scanner scanner;

    /** World state engine. */
    private final WorldManager world;

    /** Persistence layer, used for the report export menu action. */
    private final FileManager fileManager;

    /** AI state flag for menu cosmetics (set once at startup). */
    private final boolean aiOnline;

    /** True once the keyboard stream has closed (EOF). */
    private boolean inputClosed = false;

    /**
     * Constructs the menu system.
     *
     * @param scanner     the shared keyboard scanner
     * @param world       the world manager
     * @param fileManager the file manager
     * @param aiOnline    whether AI narration is configured
     */
    public MenuUI(Scanner scanner, WorldManager world, FileManager fileManager, boolean aiOnline) {
        this.scanner = scanner;
        this.world = world;
        this.fileManager = fileManager;
        this.aiOnline = aiOnline;
    }

    // ------------------------------------------------------------------
    // Safe input helpers
    // ------------------------------------------------------------------

    /**
     * Reads a whole line from the console, never null. When the input
     * stream is closed (EOF), sets inputClosed so loops can terminate
     * instead of spinning on empty re-prompts.
     *
     * @return the trimmed line ("" if the stream is closed)
     */
    private String readLine() {
        try {
            String line = scanner.nextLine();
            if (line == null) {
                inputClosed = true;
                return "";
            }
            return line.trim();
        } catch (Exception e) {
            inputClosed = true;
            return "";
        }
    }

    /**
     * Safely reads an integer. Re-prompts until the user enters a
     * valid number; invalid input never crashes the program, and a
     * closed input stream returns the cancel value instead of
     * looping forever.
     *
     * @param message the prompt shown to the user
     * @param min     minimum accepted value
     * @param max     maximum accepted value
     * @return a validated integer in [min, max], or 0 at end-of-input
     */
    private int readInt(String message, int min, int max) {
        while (true) {
            if (inputClosed) {
                return 0;
            }
            System.out.print(message + " > ");
            String raw = readLine();
            if (inputClosed) {
                return 0;
            }
            try {
                int value = Integer.parseInt(raw);
                if (value >= min && value <= max) {
                    return value;
                }
                System.out.println("  ! Please enter a number between " + min + " and " + max + ".");
            } catch (NumberFormatException nfe) {
                if (raw.isEmpty()) {
                    System.out.println("  ! Please enter a number (input was empty).");
                } else {
                    System.out.println("  ! '" + raw + "' is not a valid number - try again.");
                }
            }
        }
    }

    /**
     * Safely reads a non-empty text value. Returns "EOF" once the
     * input stream has closed so callers fail fast.
     *
     * @param message the prompt shown to the user
     * @return the entered text (never empty while input is open)
     */
    private String readText(String message) {
        while (true) {
            if (inputClosed) {
                return "EOF";
            }
            System.out.print(message + " > ");
            String value = readLine();
            if (inputClosed) {
                return "EOF";
            }
            if (!value.isEmpty()) {
                if (value.indexOf('|') >= 0) {
                    System.out.println("  ! The '|' character is reserved - please avoid it.");
                    continue;
                }
                return value;
            }
            System.out.println("  ! Input cannot be empty.");
        }
    }

    // ------------------------------------------------------------------
    // Banners
    // ------------------------------------------------------------------

    /**
     * Prints the big game banner.
     */
    private void printBanner() {
        System.out.println("=====================================================================");
        System.out.println("        GUARDIANS OF THE WILDS : ECO-QUEST RPG");
        System.out.println("   UN SDG 4 (Education) - SDG 13 (Climate) - SDG 15 (Life on Land)");
        System.out.println("=====================================================================");
        System.out.println("  AI Narration: " + (aiOnline ? "ONLINE" : "OFFLINE (fallback narration active)"));
        System.out.println("=====================================================================");
    }

    /**
     * Prints a section header inside a menu.
     *
     * @param title the section title
     */
    private void printSection(String title) {
        System.out.println();
        System.out.println("---------------------------------------------------------------------");
        System.out.println("  " + title);
        System.out.println("---------------------------------------------------------------------");
    }

    // ------------------------------------------------------------------
    // Login flow
    // ------------------------------------------------------------------

    /**
     * Runs the login/register loop, dispatching to the role menu.
     * Returns when the user chooses to exit from the login screen.
     */
    public void run() {
        printBanner();
        while (true) {
            System.out.println();
            System.out.println("  [1] Login");
            System.out.println("  [2] Create a new EXPLORER (player) account");
            System.out.println("  [3] Exit");
            int choice = readInt("Choose", 1, 3);
            if (choice == 0) {
                // Input stream closed (EOF): exit gracefully.
                System.out.println("  (input closed - exiting)");
                return;
            }
            if (choice == 1) {
                doLogin();
            } else if (choice == 2) {
                createExplorerAccount();
            } else {
                System.out.println("  Farewell, guardian. The wilds will remember you.");
                return;
            }
        }
    }

    /**
     * Prompts for credentials and dispatches to the correct menu.
     */
    private void doLogin() {
        printSection("LOGIN");
        System.out.print("Username > ");
        String username = readLine();
        System.out.print("Password > ");
        String password = readLine();
        User user = world.findUser(username);
        if (user == null || !user.getPassword().equals(password)) {
            System.out.println("  ! Invalid username or password.");
            return;
        }
        System.out.println("  Welcome back, " + user.getUsername() + " (" + user.getRole() + ")!");
        if (user.getRole().equalsIgnoreCase("STORYTELLER")) {
            runStorytellerMenu(user);
        } else {
            Player player;
            if (user instanceof Player) {
                player = (Player) user;
            } else {
                // Legacy EXPLORER line without stats: upgrade in memory.
                player = new Player(user.getUsername(), user.getPassword());
                world.updateUser(player);
            }
            printIntroStory(player);
            runExplorerMenu(player);
        }
    }

    /**
     * Shows the DnD-style opening story when an Explorer logs in
     * (first login gets the full story; later logins get a short
     * "previously" recap with the same world state).
     *
     * @param player the starting player
     */
    private void printIntroStory(Player player) {
        printSection("YOUR STORY BEGINS");
        if (player.getTurnCount() == 0) {
            String story = world.getIntroStory(player);
            System.out.println();
            for (int i = 0; i < story.length(); i++) {
                System.out.print(story.charAt(i));
            }
            System.out.println();
        } else {
            System.out.println("  You wake up on the road again. The wilds still need you.");
            System.out.println("  Talk to the spirits to find quests. Finish quests to heal the land.");
            System.out.println("  (Turns so far: " + player.getTurnCount() + ", HP "
                    + player.getHp() + "/100)");
        }
        System.out.println();
        System.out.println("  Press ENTER to continue...");
        readLine();
    }

    /**
     * Registers a fresh Explorer account.
     */
    private void createExplorerAccount() {
        printSection("NEW EXPLORER");
        System.out.println("  A new guardian-to-be steps onto the trail...");
        System.out.print("Choose a username > ");
        String username = readLine();
        if (username.isEmpty()) {
            System.out.println("  ! Username cannot be empty - account not created.");
            return;
        }
        if (username.indexOf('|') >= 0) {
            System.out.println("  ! The '|' character is reserved - account not created.");
            return;
        }
        if (world.findUser(username) != null) {
            System.out.println("  ! That username already exists.");
            return;
        }
        System.out.print("Choose a password > ");
        String password = readLine();
        if (password.isEmpty() || password.indexOf('|') >= 0) {
            System.out.println("  ! Password cannot be empty or contain '|' - account not created.");
            return;
        }
        Player player = new Player(username, password);
        if (world.addUser(player)) {
            System.out.println("  Explorer '" + username + "' created: 100 HP, STR 3, AGI 3, LCK 2.");
        } else {
            System.out.println("  ! The adventurer roster is full - account not created.");
        }
    }

    // ------------------------------------------------------------------
    // Storyteller (Admin) menu
    // ------------------------------------------------------------------

    /**
     * The Storyteller (Admin) menu loop.
     *
     * @param user the logged-in storyteller
     */
    private void runStorytellerMenu(User user) {
        while (true) {
            System.out.println();
            System.out.println("---------------------------------------------------------------------");
            System.out.println("  STORYTELLER MENU - " + user.getUsername()
                    + "  (AI: " + (aiOnline ? "online" : "offline") + ")");
            System.out.println("---------------------------------------------------------------------");
            System.out.println("  [1] Add Location");
            System.out.println("  [2] Add NPC");
            System.out.println("  [3] Create Stat-Check Quest");
            System.out.println("  [4] Delete Lore Entry");
            System.out.println("  [5] AI Quest Idea Generator");
            System.out.println("  [6] Export World Impact Report to .txt");
            System.out.println("  [7] Save & Logout");
            int choice = readInt("Choose", 1, 7);
            if (choice == 0) {
                return; // input closed
            }
            if (choice == 1) {
                addLocation();
            } else if (choice == 2) {
                addNpc();
            } else if (choice == 3) {
                addQuest();
            } else if (choice == 4) {
                deleteLoreEntry();
            } else if (choice == 5) {
                aiQuestIdea();
            } else if (choice == 6) {
                exportImpactReport();
            } else {
                System.out.println("  World state saved. Logged out.");
                return;
            }
        }
    }

    /**
     * Menu action: adds a Location after collecting its fields.
     */
    private void addLocation() {
        printSection("ADD LOCATION");
        if (world.getElementCount() >= world.getElements().length) {
            System.out.println("  ! The world's lore is full - delete an entry first.");
            return;
        }
        if (world.countLocations() >= 80) {
            System.out.println("  ! The location limit has been reached.");
            return;
        }
        String name = readText("Location name");
        String region = readText("Region (e.g. Sundaland)");
        System.out.print("Description (eco/folklore lore text) > ");
        String description = readLine();
        if (description.isEmpty()) {
            description = "A quiet corner of the wilds awaiting its story.";
        }
        String biome = readText("Biome (e.g. Rainforest, Wetland, Highlands)");
        int ecoHealth = readInt("Starting ecoHealth (0-100)", 0, 100);
        int id = world.getElementCount() + 1;
        Location loc = new Location(id, name, region, description, biome, ecoHealth);
        if (world.addElement(loc)) {
            System.out.println("  Added location #" + id + ": " + name + " (" + biome + ").");
        } else {
            System.out.println("  ! Could not add the location.");
        }
    }

    /**
     * Menu action: adds an NPC bound to an existing Location.
     */
    private void addNpc() {
        printSection("ADD NPC");
        if (world.getElementCount() >= world.getElements().length) {
            System.out.println("  ! The world's lore is full - delete an entry first.");
            return;
        }
        if (world.countLocations() == 0) {
            System.out.println("  ! Add a Location first - every NPC needs a home.");
            return;
        }
        String name = readText("NPC name");
        String region = readText("Region");
        System.out.print("Description (folklore backstory) > ");
        String description = readLine();
        if (description.isEmpty()) {
            description = "A quiet keeper of old stories.";
        }
        String roleTitle = readText("Role title (e.g. River Spirit Elder)");
        System.out.print("Personality (one line) > ");
        String personality = readLine();
        if (personality.isEmpty()) {
            personality = "Wise and gentle";
        }
        listLocations();
        int locationId = readInt("Home location id", 1, world.getElementCount());
        if (world.getLocation(locationId) == null) {
            System.out.println("  ! No location with that id exists - NPC not added.");
            return;
        }
        int id = world.getElementCount() + 1;
        NonPlayerCharacter npc = new NonPlayerCharacter(id, name, region, description,
                roleTitle, personality, locationId);
        if (world.addElement(npc)) {
            System.out.println("  Added NPC #" + id + ": " + name + " the " + roleTitle
                    + " at " + world.getLocationName(locationId) + ".");
        } else {
            System.out.println("  ! Could not add the NPC.");
        }
    }

    /**
     * Menu action: creates a stat-check quest.
     */
    private void addQuest() {
        printSection("CREATE STAT-CHECK QUEST");
        if (world.getQuestCount() >= world.getQuests().length) {
            System.out.println("  ! The quest ledger is full.");
            return;
        }
        if (world.countLocations() == 0) {
            System.out.println("  ! Add a Location first - every quest happens somewhere.");
            return;
        }
        String title = readText("Quest title");
        listLocations();
        int locationId = readInt("Location id", 1, world.getElementCount());
        if (world.getLocation(locationId) == null) {
            System.out.println("  ! No location with that id exists - quest not created.");
            return;
        }
        System.out.println("  Tested stat: [1] STR  [2] AGI  [3] LCK");
        int statChoice = readInt("Choose stat", 1, 3);
        String requiredStat = statChoice == 2 ? "AGI" : (statChoice == 3 ? "LCK" : "STR");
        int difficulty = readInt("Difficulty (1-12)", 1, 12);
        int ecoReward = readInt("EcoHealth reward on success (1-40)", 1, 40);
        int hpPenalty = readInt("HP penalty on failure (0-30)", 0, 30);
        int id = world.getQuestCount() + 1;
        Quest quest = new Quest(id, title, locationId, requiredStat,
                difficulty, ecoReward, hpPenalty, false);
        if (world.addQuest(quest)) {
            System.out.println("  Added quest #" + id + ": " + title + " (tests " + requiredStat
                    + ", difficulty " + difficulty + ") at "
                    + world.getLocationName(locationId) + ".");
        } else {
            System.out.println("  ! Could not add the quest.");
        }
    }

    /**
     * Menu action: deletes a lore entry by id (with cascades for
     * locations, handled inside WorldManager).
     */
    private void deleteLoreEntry() {
        printSection("DELETE LORE ENTRY");
        if (world.getElementCount() == 0) {
            System.out.println("  ! The world has no lore entries yet.");
            return;
        }
        listAllLore();
        int id = readInt("Entry id to delete (0 to cancel)", 0, world.getElementCount());
        if (id == 0) {
            System.out.println("  Cancelled - nothing deleted.");
            return;
        }
        String result = world.deleteElementById(id);
        if (result == null) {
            System.out.println("  ! No lore entry with id " + id + " exists.");
        } else {
            System.out.println("  " + result);
        }
    }

    /**
     * Menu action: asks the AI for a quest idea for an existing
     * location, then offers to save it as a real quest.
     */
    private void aiQuestIdea() {
        printSection("AI QUEST IDEA GENERATOR");
        if (world.countLocations() == 0) {
            System.out.println("  ! Add a Location first - there is nothing to ideate for.");
            return;
        }
        listLocations();
        int locationId = readInt("Location id (0 to cancel)", 0, world.getElementCount());
        if (locationId == 0) {
            System.out.println("  Cancelled.");
            return;
        }
        Location loc = world.getLocation(locationId);
        if (loc == null) {
            System.out.println("  ! No location with that id exists.");
            return;
        }
        System.out.println("  Consulting the spirits for a quest idea for '"
                + loc.getName() + "'...");
        String idea = world.generateQuestIdea(loc);
        // AI call happened without an exception if we got something
        // other than the offline fallback shape - either way mark it.
        System.out.println("  IDEA: " + idea);
        System.out.println();
        // Offer to turn the idea into a real quest.
        String[] parsed = parseQuestIdea(idea);
        if (parsed != null) {
            System.out.println("  Parsed: title='" + parsed[0] + "', stat=" + parsed[1]
                    + ", difficulty=" + parsed[2]);
            System.out.println("  [1] Create this quest now  [2] Discard the idea");
            int choice = readInt("Choose", 1, 2);
            if (choice == 1) {
                int ecoReward = readInt("EcoHealth reward on success (1-40)", 1, 40);
                int hpPenalty = readInt("HP penalty on failure (0-30)", 0, 30);
                int id = world.getQuestCount() + 1;
                Quest quest = new Quest(id, parsed[0], locationId, parsed[1],
                        Integer.parseInt(parsed[2]), ecoReward, hpPenalty, false);
                if (world.addQuest(quest)) {
                    System.out.println("  Added quest #" + id + " from the AI idea.");
                } else {
                    System.out.println("  ! The quest ledger is full - idea discarded.");
                }
            } else {
                System.out.println("  Idea discarded.");
            }
        } else {
            System.out.println("  ! Could not parse the idea into title|stat|difficulty.");
            System.out.println("    You can still create a quest by hand via menu option 3.");
        }
    }

    /**
     * Parses an AI (or fallback) quest idea line of the form
     * title|STAT|difficulty into its three parts.
     *
     * @param idea the raw idea line
     * @return {title, stat, difficulty} or null if unparseable
     */
    private String[] parseQuestIdea(String idea) {
        if (idea == null) {
            return null;
        }
        String trimmed = idea.trim();
        // Tolerate surrounding prose by cutting at the first newline.
        int nl = trimmed.indexOf('\n');
        if (nl >= 0) {
            trimmed = trimmed.substring(0, nl).trim();
        }
        String[] parts = trimmed.split("\\|");
        if (parts.length < 3) {
            return null;
        }
        String title = parts[0].trim();
        String stat = parts[1].trim().toUpperCase();
        if (!stat.equals("STR") && !stat.equals("AGI") && !stat.equals("LCK")) {
            return null;
        }
        int difficulty;
        try {
            difficulty = Integer.parseInt(parts[2].trim().replaceAll("[^0-9]", ""));
        } catch (NumberFormatException nfe) {
            return null;
        }
        if (difficulty < 1) {
            difficulty = 1;
        }
        if (difficulty > 12) {
            difficulty = 12;
        }
        if (title.isEmpty() || title.length() > 70) {
            return null;
        }
        return new String[]{title, stat, String.valueOf(difficulty)};
    }

    /**
     * Menu action: exports world_impact_report.txt.
     */
    private void exportImpactReport() {
        printSection("EXPORT WORLD IMPACT REPORT");
        boolean ok = fileManager.exportWorldImpactReport(world);
        if (ok) {
            System.out.println("  Report exported to " + FileManager.IMPACT_REPORT_FILE + "!");
        } else {
            System.out.println("  ! Report export failed (see message above).");
        }
    }

    // ------------------------------------------------------------------
    // Explorer (Player) menu
    // ------------------------------------------------------------------

    /**
     * The Explorer (Player) menu loop.
     *
     * @param player the logged-in player
     */
    private void runExplorerMenu(Player player) {
        // Auto-conclude if the world is already fully healed at login.
        if (world.allQuestsCompleted() && world.getQuestCount() > 0) {
            System.out.println("  Every quest in the world is complete!");
            concludeAndReport(player);
            return;
        }
        while (true) {
            System.out.println();
            System.out.println("---------------------------------------------------------------------");
            System.out.println("  EXPLORER MENU - " + player.getUsername() + "  HP "
                    + player.getHp() + "/100  (AI: " + (aiOnline ? "online" : "offline") + ")");
            System.out.println("---------------------------------------------------------------------");
            System.out.println("  [1] View Character Sheet");
            System.out.println("  [2] Continue Adventure");
            System.out.println("  [3] Train Random Stat (-15 HP, +1 stat)");
            System.out.println("  [4] Conclude Adventure");
            System.out.println("  [5] Save & Logout");
            int choice = readInt("Choose", 1, 5);
            if (choice == 0) {
                return; // input closed
            }
            if (choice == 1) {
                printSection("CHARACTER SHEET");
                System.out.println(player.getCharacterSheet());
            } else if (choice == 2) {
                runAdventureMenu(player);
                if (player.isDefeated() || world.allQuestsCompleted()) {
                    // Auto-conclude triggers.
                    if (player.isDefeated()) {
                        System.out.println("  Your HP has reached 0 - the adventure ends here.");
                    } else {
                        System.out.println("  All quests are complete - the wilds are healed!");
                    }
                    concludeAndReport(player);
                    return;
                }
            } else if (choice == 3) {
                trainStat(player);
                if (player.isDefeated()) {
                    System.out.println("  Your HP has reached 0 - the adventure ends here.");
                    concludeAndReport(player);
                    return;
                }
            } else if (choice == 4) {
                concludeAndReport(player);
                return;
            } else {
                System.out.println("  Progress saved. Logged out.");
                return;
            }
        }
    }

    /**
     * Menu action: trains a random stat and shows AI narration.
     *
     * @param player the training player
     */
    private void trainStat(Player player) {
        printSection("TRAIN RANDOM STAT");
        String result = player.trainRandomStat();
        if (result == null) {
            if (player.getHp() <= Player.TRAIN_HP_MIN) {
                System.out.println("  ! Too exhausted to train (HP must be above "
                        + Player.TRAIN_HP_MIN + "). Rest at a healthy location first.");
            } else {
                System.out.println("  ! All your stats are already at the cap of "
                        + Player.STAT_CAP + " - nothing left to train.");
            }
            return;
        }
        System.out.println("  " + result);
        String narration = world.narrateTraining(player, result);
        System.out.println("  Narration: " + narration);
        // Training counts as an action: run the turn event.
        System.out.println(world.triggerTurnEvent(player));
    }

    /**
     * The Continue Adventure sub-menu (one action per visit, then the
     * turn event fires and the sub-menu re-opens).
     *
     * @param player the adventuring player
     */
    private void runAdventureMenu(Player player) {
        while (true) {
            System.out.println();
            System.out.println("  ~~~ CONTINUE ADVENTURE ~~~  HP " + player.getHp() + "/100");
            System.out.println("  [1] Explore Locations & Talk to NPCs (AI in-character hints)");
            System.out.println("  [2] Attempt a Stat-Check Quest (AI outcome narration)");
            System.out.println("  [3] Rest +25 HP (only at Locations with ecoHealth >= 60)");
            System.out.println("  [4] Back to Explorer Menu");
            int choice = readInt("Choose", 1, 4);
            if (choice == 0) {
                return; // input closed
            }
            if (choice == 1) {
                exploreAndTalk(player);
                System.out.println(world.triggerTurnEvent(player));
            } else if (choice == 2) {
                attemptQuestFlow(player);
                if (!player.isDefeated()) {
                    System.out.println(world.triggerTurnEvent(player));
                }
            } else if (choice == 3) {
                restFlow(player);
                System.out.println(world.triggerTurnEvent(player));
            } else {
                return;
            }
            if (player.isDefeated()) {
                return; // handled by the caller
            }
        }
    }

    /**
     * Adventure action: shows location cards and lets the player
     * talk to a resident NPC for an AI in-character hint.
     *
     * @param player the exploring player
     */
    private void exploreAndTalk(Player player) {
        printSection("EXPLORE THE WILDS");
        if (world.countLocations() == 0) {
            System.out.println("  ! The world has no locations yet - ask a Storyteller to add some.");
            return;
        }
        listLocations();
        int locationId = readInt("Visit which location id (0 to cancel)", 0, world.getElementCount());
        if (locationId == 0) {
            System.out.println("  You linger at camp instead.");
            return;
        }
        Location loc = world.getLocation(locationId);
        if (loc == null) {
            System.out.println("  ! No location with that id exists.");
            return;
        }
        System.out.println(loc.getFormattedCard());
        // Show resident NPCs at this location.
        int residentCount = 0;
        for (int i = 0; i < world.getElementCount(); i++) {
            if (world.getElements()[i] instanceof NonPlayerCharacter) {
                NonPlayerCharacter npc = (NonPlayerCharacter) world.getElements()[i];
                if (npc.getLocationId() == locationId) {
                    if (residentCount == 0) {
                        System.out.println("  Residents:");
                    }
                    System.out.println("    [" + npc.getId() + "] " + npc.getName()
                            + " the " + npc.getRoleTitle());
                    residentCount++;
                }
            }
        }
        if (residentCount == 0) {
            System.out.println("  No residents here - the place is quiet.");
            return;
        }
        int npcId = readInt("Talk to which NPC id (0 to leave quietly)", 0, world.getElementCount());
        if (npcId == 0) {
            System.out.println("  You leave without a word, watching the canopy sway.");
            return;
        }
        WorldElement element = world.findElementById(npcId);
        if (!(element instanceof NonPlayerCharacter)
                || ((NonPlayerCharacter) element).getLocationId() != locationId) {
            System.out.println("  ! That NPC does not live here.");
            return;
        }
        NonPlayerCharacter npc = (NonPlayerCharacter) element;
        System.out.println(npc.getFormattedCard());
        System.out.println("  " + npc.getName() + " turns to speak...");
        // Remember which quests were known BEFORE, so we can print
        // only the newly revealed ones after the conversation.
        boolean[] knownBefore = new boolean[world.getQuestCount() + 1];
        for (int i = 0; i < world.getQuestCount(); i++) {
            Quest q = world.getQuests()[i];
            if (q != null && player.hasDiscovered(q.getQuestId())) {
                knownBefore[q.getQuestId()] = true;
            }
        }
        String hint = world.getNpcHint(npc, player);
        System.out.println("  " + hint);
        // Announce the quests this conversation just revealed.
        int revealed = 0;
        for (int i = 0; i < world.getQuestCount(); i++) {
            Quest q = world.getQuests()[i];
            if (q != null && !q.isCompleted()
                    && player.hasDiscovered(q.getQuestId())
                    && !knownBefore[q.getQuestId()]) {
                if (revealed == 0) {
                    System.out.println();
                    System.out.println("  * QUEST LEARNED! You can now attempt:");
                }
                System.out.println("      Quest #" + q.getQuestId() + ": " + q.getTitle()
                        + " (tests " + q.getRequiredStat() + ")");
                revealed++;
            }
        }
        if (revealed == 0) {
            System.out.println("  (No new tasks to learn here.)");
        }
    }

    /**
     * Adventure action: attempts an open quest with AI narration.
     * Only quests the player has learned about from NPCs are shown -
     * talk to the spirits first to find your path.
     *
     * @param player the attempting player
     */
    private void attemptQuestFlow(Player player) {
        printSection("ATTEMPT A STAT-CHECK QUEST");
        if (world.getQuestCount() == 0) {
            System.out.println("  ! The quest ledger is empty - ask a Storyteller to add quests.");
            return;
        }
        // First pass: count quests the player has discovered.
        int known = 0;
        for (int i = 0; i < world.getQuestCount(); i++) {
            Quest q = world.getQuests()[i];
            if (!q.isCompleted() && player.hasDiscovered(q.getQuestId())) {
                known++;
            }
        }
        if (known == 0) {
            System.out.println("  You know no quests yet.");
            System.out.println("  Travel the world and TALK TO THE NPC SPIRITS - they will");
            System.out.println("  tell you what the land needs. (Menu: Continue Adventure > Explore)");
            return;
        }
        // Second pass: print the known open quests.
        for (int i = 0; i < world.getQuestCount(); i++) {
            Quest q = world.getQuests()[i];
            if (!q.isCompleted() && player.hasDiscovered(q.getQuestId())) {
                System.out.println(q.getFormattedCard());
                System.out.println();
            }
        }
        int questId = readInt("Attempt which quest id (0 to cancel)", 0, world.getQuestCount());
        if (questId == 0) {
            System.out.println("  You decide the moment is not right.");
            return;
        }
        Quest quest = world.findQuestById(questId);
        if (quest == null) {
            System.out.println("  ! No quest with that id exists.");
            return;
        }
        if (quest.isCompleted()) {
            System.out.println("  ! That quest is already completed.");
            return;
        }
        if (!player.hasDiscovered(quest.getQuestId())) {
            System.out.println("  ! You have not heard about this quest yet - talk to the NPC");
            System.out.println("    spirits at its location first.");
            return;
        }
        System.out.println();
        System.out.println(world.attemptQuest(player, quest));
    }

    /**
     * Adventure action: rests at a healthy location for +25 HP.
     *
     * @param player the resting player
     */
    private void restFlow(Player player) {
        printSection("REST AT A HEALTHY LOCATION");
        if (world.countLocations() == 0) {
            System.out.println("  ! The world has no locations yet.");
            return;
        }
        // Show only locations healthy enough to rest at.
        int healthyCount = 0;
        for (int i = 0; i < world.getElementCount(); i++) {
            if (world.getElements()[i] instanceof Location) {
                Location loc = (Location) world.getElements()[i];
                if (loc.canRest()) {
                    System.out.println("  [" + loc.getId() + "] " + loc.getName() + " ("
                            + loc.getBiome() + ") ecoHealth " + loc.getEcoHealth()
                            + "/100 - safe to rest");
                    healthyCount++;
                }
            }
        }
        if (healthyCount == 0) {
            System.out.println("  ! No location has ecoHealth >= 60 - the wilds are too wounded");
            System.out.println("    to shelter you. Complete quests to heal them first.");
            return;
        }
        int locationId = readInt("Rest at which location id (0 to cancel)", 0, world.getElementCount());
        if (locationId == 0) {
            System.out.println("  You press on without resting.");
            return;
        }
        Location loc = world.getLocation(locationId);
        if (loc == null || !loc.canRest()) {
            System.out.println("  ! That location is not healthy enough to rest at (needs ecoHealth >= 60).");
            return;
        }
        player.rest(25);
        System.out.println("  You sleep beneath the boughs of " + loc.getName()
                + " and wake restored: HP is now " + player.getHp() + "/100.");
    }

    // ------------------------------------------------------------------
    // Listing helpers
    // ------------------------------------------------------------------

    /**
     * Lists all locations as one-line entries.
     */
    private void listLocations() {
        System.out.println("  Locations:");
        int printed = 0;
        for (int i = 0; i < world.getElementCount(); i++) {
            if (world.getElements()[i] instanceof Location) {
                Location loc = (Location) world.getElements()[i];
                System.out.println("    [" + loc.getId() + "] " + loc.getName() + " ("
                        + loc.getRegion() + ", " + loc.getBiome() + ") ecoHealth "
                        + loc.getEcoHealth() + "/100 - " + loc.getHealthBand());
                printed++;
            }
        }
        if (printed == 0) {
            System.out.println("    (none)");
        }
    }

    /**
     * Lists every lore entry (locations and NPCs).
     */
    private void listAllLore() {
        for (int i = 0; i < world.getElementCount(); i++) {
            WorldElement element = world.getElements()[i];
            if (element instanceof Location) {
                Location loc = (Location) element;
                System.out.println("    [" + loc.getId() + "] LOCATION: " + loc.getName()
                        + " (" + loc.getBiome() + ", ecoHealth " + loc.getEcoHealth() + ")");
            } else if (element instanceof NonPlayerCharacter) {
                NonPlayerCharacter npc = (NonPlayerCharacter) element;
                System.out.println("    [" + npc.getId() + "] NPC: " + npc.getName() + " the "
                        + npc.getRoleTitle() + " (at " + world.getLocationName(npc.getLocationId()) + ")");
            }
        }
    }

    // ------------------------------------------------------------------
    // Conclusion
    // ------------------------------------------------------------------

    /**
     * Runs the adventure conclusion and shows the full report.
     *
     * @param player the concluding player
     */
    private void concludeAndReport(Player player) {
        printSection("CONCLUDE ADVENTURE");
        String report = world.concludeAdventure(player, fileManager);
        System.out.println(report);
        System.out.println("  The chronicle of " + player.getUsername()
                + " is closed. Returning to the login menu...");
    }
}
