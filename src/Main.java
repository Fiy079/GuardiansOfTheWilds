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
     * Storyteller account, one demo Explorer, three Locations, three
     * NPCs, and four quests spanning STR/AGI/LCK (displayed as
     * Strength/Nature/Wisdom) and easy-to-hard difficulties.
     *
     * @param world the WorldManager to populate
     */
    private static void seedDefaultWorld(WorldManager world) {
        world.addUser(new User("admin", "admin123", "STORYTELLER"));
        world.addUser(new Player("explorer", "pass123"));

        // All wild regions - every location is vulnerable to
        // eco-degradation (no safe zone; higher challenge).
        world.addElement(new Location(1, "Banyan Heartland", "Sundaland", "An ancient banyan grove whose aerial roots form living bridges; elders say the forest remembers every hand that helped it.", "Rainforest", 55));
        world.addElement(new Location(2, "Mistveil Peaks", "Highlands", "Cloud-forest slopes where fog harvests feed the villages below; orchids bloom only where the moss is left undisturbed.", "Cloud Forest", 40));
        world.addElement(new Location(3, "Tidewatch Mangroves", "Coastlands", "A tangled mangrove shield against storm surges; heron colonies nest in the high branches and fish fry shelter among the roots.", "Mangrove Wetland", 65));

        world.addElement(new NonPlayerCharacter(4, "Nyai Roro Botoh", "Sundaland", "The grove's ancient guardian spirit, said to have taught the first farmers which roots to spare and which vines to follow.", "Banyan Spirit Elder", "Wise, unhurried, speaks in riddles", 1));
        world.addElement(new NonPlayerCharacter(5, "Si Kancil the Quick", "Sundaland", "A tiny mouse-deer trickster who knows every hidden trail in the grove; he trades secrets for kindness.", "Grove Trickster", "Cheeky, fast-talking, helpful", 1));
        world.addElement(new NonPlayerCharacter(6, "Lanang the Fogwalker", "Highlands", "A rain-cloaked hermit who maps the fog paths; he once lost a whole season's harvest learning why the moss must stay.", "Cloud Path Guide", "Gruff, practical, secretly sentimental", 2));
        world.addElement(new NonPlayerCharacter(7, "Ibu Bakau", "Coastlands", "Mangrove grandmother of the tidal folk, keeper of the song that tells when the sea will rise; she plants a seedling for every storm she remembers.", "Mangrove Grandmother", "Warm, watchful, tells long stories", 3));

        // Starting quests with rich rewards; many more are generated
        // dynamically via AI (and procedurally offline) as the
        // explorer talks to spirits and completes quests - the pool
        // is unlimited.
        world.addQuest(new Quest(1, "Clear the Landslide Trail", 1, "STR", 5, 30, 4, 10, false));
        world.addQuest(new Quest(2, "Swing the Canopy Rope Line", 1, "AGI", 6, 25, 3, 12, false));
        world.addQuest(new Quest(3, "Read the Fog's Warning", 2, "LCK", 7, 35, 4, 15, false));
        world.addQuest(new Quest(4, "Plant the Storm-Break Seedlings", 3, "STR", 9, 40, 5, 18, false));
    }
}
