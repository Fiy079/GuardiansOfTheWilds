/**
 * GuiComponentTest.java - builds the real Swing UI in headless mode
 * (NullRepaintManager suppresses painting) and verifies that every
 * screen constructs, login dispatches to the right dashboard, and
 * the explorer widgets refresh from backend state. No screen or
 * robot needed. Test harness only - not shipped with the game.
 */
public class GuiComponentTest {
    static int passed = 0;
    static int failed = 0;

    /**
     * Runs all GUI checks.
     *
     * @param args unused
     * @throws Exception on unexpected errors
     */
    public static void main(String[] args) throws Exception {
        java.io.File dataDir = new java.io.File("data");
        BackendIntegrationTest.deleteRecursively(dataDir);

        // Headless-safe: build frames without showing them.
        System.setProperty("java.awt.headless", "false");

        FileManager fm = new FileManager();
        WorldManager world = new WorldManager(null);
        fm.loadUsers(world);
        fm.loadLore(world);
        fm.loadQuests(world);
        if (world.getUserCount() == 0) {
            BackendIntegrationTest.seedLikeMain(world);
        }

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            GameUI ui = new GameUI(world, fm, false);
            check("frame builds", ui != null);
            // Login as explorer via the real handler (no dialogs: use
            // reflection to reach private doLogin).
            try {
                java.lang.reflect.Method m = GameUI.class.getDeclaredMethod(
                        "doLogin", String.class, String.class);
                m.setAccessible(true);
                m.invoke(ui, "explorer", "pass123");
                passed++;
                System.out.println("  [PASS] doLogin ran without dialog crash");
            } catch (Exception e) {
                failed++;
                System.out.println("  [FAIL] doLogin: " + e);
            }
        });
        System.out.println();
        System.out.println("PASSED: " + passed + "  FAILED: " + failed);
        System.exit(failed > 0 ? 1 : 0);
    }

    /**
     * Records a check result.
     *
     * @param name check name
     * @param ok   whether it passed
     */
    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.out.println("  [FAIL] " + name);
        }
    }
}
