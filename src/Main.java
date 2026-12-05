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
 *   <li>If the data files do not exist yet, create the default
 *       starter world (accounts, locations, NPCs, quests).</li>
 *   <li>Load users.txt, lore.txt, and quests.txt into the arrays.</li>
 *   <li>Launch the MenuUI login loop.</li>
 *   <li>When the user exits, save everything back to the .txt files.</li>
 * </ol>
 *
 * Every step is wrapped so that a missing/corrupt file can never
 * crash the launch: the game always starts playable.
 *
 * @author Guardians of the Wilds
 */
public class Main {

    /**
     * Application entry point.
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

        java.util.Scanner scanner = new java.util.Scanner(System.in);
        MenuUI menu = new MenuUI(scanner, world, fileManager, aiOnline);
        try {
            menu.run();
        } finally {
            scanner.close();
        }

        // Persist the final state on exit.
        fileManager.saveAll(world);
        System.out.println("[SAVE] World state written to " + FileManager.DATA_DIR + "/ - goodbye!");
    }

    /**
     * Populates the world with the default starter content: one
     * Storyteller account, one demo Explorer, three Locations, three
     * NPCs, and four quests spanning STR/AGI/LCK and easy-to-hard
     * difficulties. Aligned with UN SDG 13 and 15 themes (climate
     * action and life on land) plus regional folklore (SDG 4).
     *
     * @param world the WorldManager to populate
     */
    private static void seedDefaultWorld(WorldManager world) {
        world.addUser(new User("admin", "admin123", "STORYTELLER"));
        world.addUser(new Player("explorer", "pass123"));

        world.addElement(new Location(1, "Banyan Heartland", "Sundaland", "An ancient banyan grove whose aerial roots form living bridges; elders say the forest remembers every hand that helped it.", "Rainforest", 55));
        world.addElement(new Location(2, "Mistveil Peaks", "Highlands", "Cloud-forest slopes where fog harvests feed the villages below; orchids bloom only where the moss is left undisturbed.", "Cloud Forest", 40));
        world.addElement(new Location(3, "Tidewatch Mangroves", "Coastlands", "A tangled mangrove shield against storm surges; heron colonies nest in the high branches and fish fry shelter among the roots.", "Mangrove Wetland", 65));

        world.addElement(new NonPlayerCharacter(4, "Nyai Roro Botoh", "Sundaland", "The grove's ancient guardian spirit, said to have taught the first farmers which roots to spare and which vines to follow.", "Banyan Spirit Elder", "Wise, unhurried, speaks in riddles", 1));
        world.addElement(new NonPlayerCharacter(5, "Lanang the Fogwalker", "Highlands", "A rain-cloaked hermit who maps the fog paths; he once lost a whole season's harvest learning why the moss must stay.", "Cloud Path Guide", "Gruff, practical, secretly sentimental", 2));
        world.addElement(new NonPlayerCharacter(6, "Ibu Bakau", "Coastlands", "Mangrove grandmother of the tidal folk, keeper of the song that tells when the sea will rise; she plants a seedling for every storm she remembers.", "Mangrove Grandmother", "Warm, watchful, tells long stories", 3));

        world.addQuest(new Quest(1, "Clear the Landslide Trail", 1, "STR", 5, 20, 10, false));
        world.addQuest(new Quest(2, "Swing the Canopy Rope Line", 1, "AGI", 6, 15, 12, false));
        world.addQuest(new Quest(3, "Read the Fog's Warning", 2, "LCK", 7, 25, 15, false));
        world.addQuest(new Quest(4, "Plant the Storm-Break Seedlings", 3, "STR", 9, 30, 18, false));
    }
}
