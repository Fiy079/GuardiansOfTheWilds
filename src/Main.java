/**
 * Main.java
 *
 * Entry point for Guardians of the Wilds: Eco-Quest RPG.
 *
 * Startup sequence:
 * <ol>
 *   <li>Create a FileManager (which creates the data folder).</li>
 *   <li>Create a WorldManager with an AIHelper if config.txt
 *       loads successfully; otherwise run fully offline.</li>
 *   <li>Load users.txt, lore.txt, and quests.txt into the plain
 *       arrays; if nothing was loaded (first run), seed the default
 *       starter world and save it.</li>
 *   <li>Launch the Swing GUI on the Event Dispatch Thread via
 *       SwingUtilities.invokeLater.</li>
 * </ol>
 *
 * The backend (WorldManager / FileManager / AIHelper) contains no
 * Swing imports; the GUI (GameUI / SceneArtPanel) contains no game
 * rules. When the window closes, the world is saved automatically.
 *
 * @author Guardians of the Wilds
 */
public class Main {

    /**
     * Application entry point. Boots the backend, then hands control
     * to the Swing GUI on the Event Dispatch Thread.
     *
     * @param args unused command-line arguments
     */
    public static void main(String[] args) {
        FileManager fileManager = new FileManager();

        // Try to bring AI narration online; fall back to offline mode.
        AIHelper aiHelper = null;
        boolean aiOnline = false;
        try {
            aiHelper = new AIHelper(); // throws if config.txt is missing/empty
            aiOnline = true;
            System.out.println("[AI] Narration service configured - online mode active.");
        } catch (AIServiceException ase) {
            System.out.println("[AI] Offline mode: " + ase.getMessage());
        }

        WorldManager world = new WorldManager(aiHelper);

        // Load persisted state (if the data files exist).
        fileManager.loadUsers(world);
        fileManager.loadLore(world);
        fileManager.loadQuests(world);

        // First run: nothing was loaded, so create and save the
        // default starter world.
        if (world.getUserCount() == 0 && world.getElementCount() == 0) {
            seedDefaultWorld(world);
            fileManager.saveAll(world);
            System.out.println("[SETUP] First run detected - default starter world created.");
        }

        System.out.println("[LOAD] " + world.getUserCount() + " account(s), "
                + world.getElementCount() + " lore entr(ies), "
                + world.getQuestCount() + " quest(s) loaded.");

        // Launch the GUI on the Event Dispatch Thread.
        final WorldManager wm = world;
        final FileManager fm = fileManager;
        final boolean online = aiOnline;
        javax.swing.SwingUtilities.invokeLater(() -> {
            GameUI ui = new GameUI(wm, fm, online);
            ui.show();
        });
    }

    /**
     * Populates the world with the default starter content: one
     * Storyteller account, one demo Explorer, FOUR Locations, TWO
     * NPCs per location (8 total), and four quests spanning all four
     * stats (STR/WIS/AGI/LCK) at varied difficulties.
     *
     * @param world the WorldManager to populate
     */
    private static void seedDefaultWorld(WorldManager world) {
        world.addUser(new User("admin", "admin123", "STORYTELLER"));
        world.addUser(new Player("explorer", "pass123"));

        // Four wild regions - every location is vulnerable to
        // eco-degradation (no safe zone; higher challenge).
        world.addElement(new Location(1, "Banyan Heartland", "Sundaland", "An ancient banyan grove whose aerial roots form living bridges; elders say the forest remembers every hand that helped it.", "Rainforest", 55));
        world.addElement(new Location(2, "Mistveil Peaks", "Highlands", "Cloud-forest slopes where fog harvests feed the villages below; orchids bloom only where the moss is left undisturbed.", "Cloud Forest", 40));
        world.addElement(new Location(3, "Tidewatch Mangroves", "Coastlands", "A tangled mangrove shield against storm surges; heron colonies nest in the high branches and fish fry shelter among the roots.", "Mangrove Wetland", 65));
        world.addElement(new Location(4, "Emberflow Valley", "Volcanic Lowlands", "A warm valley of black soil and hot springs where fig trees grow fast; fireflies light the paths after every rain.", "Volcanic Meadow", 50));

        // Two simple-named NPCs in each of the four locations
        // (8 total).
        world.addElement(new NonPlayerCharacter(5, "Adam the Wanderer", "Sundaland", "A cheerful drifter who walks the whole grove and notes everything that changes from season to season.", "Trail Scout", "Friendly, curious, chatty", 1));
        world.addElement(new NonPlayerCharacter(6, "Maya the Herbalist", "Sundaland", "A plant healer who mixes banyan sap and rainwater to treat sick animals and tired travelers.", "Plant Healer", "Gentle, calm, precise", 1));
        world.addElement(new NonPlayerCharacter(7, "Leo the Ranger", "Highlands", "A mountain ranger who patrols the fog lines and repairs the moss paths after every storm.", "Peak Ranger", "Brisk, dutiful, warm-hearted", 2));
        world.addElement(new NonPlayerCharacter(8, "Sara the Scout", "Highlands", "A young scout who reads cloud shapes to predict the next storm before it arrives.", "Cloud Reader", "Sharp, quick, optimistic", 2));
        world.addElement(new NonPlayerCharacter(9, "Noah the Tracker", "Coastlands", "A mud-flat tracker who follows crab trails and heron calls to find where the mangroves need help most.", "Tide Tracker", "Patient, quiet, observant", 3));
        world.addElement(new NonPlayerCharacter(10, "Ella the Botanist", "Coastlands", "A shore-plant scholar who catalogs every mangrove seedling and nurses the weak ones in her raft garden.", "Seed Scholar", "Studious, kind, meticulous", 3));
        world.addElement(new NonPlayerCharacter(11, "Owen the Warden", "Volcanic Lowlands", "A valley warden who keeps the hot springs clean and settles disputes between farmers and wildlife.", "Valley Warden", "Steady, fair, protective", 4));
        world.addElement(new NonPlayerCharacter(12, "Lily the Guide", "Volcanic Lowlands", "A young guide who leads travelers safely along the firefly paths by night.", "Firefly Guide", "Bright, energetic, brave", 4));

        // Starting quests with rich rewards; many more are generated
        // dynamically via AI (and procedurally offline) as the
        // explorer talks to spirits and completes quests - the pool
        // is unlimited. Titles stay short and simple. One quest per
        // stat (STR/AGI/LCK/WIS) at varied difficulties.
        world.addQuest(new Quest(1, "Clear the Trail", 1, "STR", 5, 30, 4, 10, false));
        world.addQuest(new Quest(2, "Cross the Rope Line", 1, "AGI", 6, 25, 3, 12, false));
        world.addQuest(new Quest(3, "Read the Fog Signs", 2, "LCK", 7, 35, 4, 15, false));
        world.addQuest(new Quest(4, "Plant New Trees", 3, "STR", 9, 40, 5, 18, false));
        world.addQuest(new Quest(5, "Test the Hot Springs", 4, "WIS", 6, 30, 4, 12, false));
    }
}
