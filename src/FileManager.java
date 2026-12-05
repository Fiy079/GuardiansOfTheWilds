/**
 * FileManager.java
 *
 * Handles ALL text-file persistence for Guardians of the Wilds:
 * <ul>
 *   <li>users.txt - one account per line, pipe-delimited</li>
 *   <li>lore.txt  - world elements, prefixed LOC| or NPC| so the
 *                   polymorphic WorldElement subclasses can be
 *                   reconstructed on load</li>
 *   <li>quests.txt - one quest per line, pipe-delimited</li>
 * </ul>
 *
 * It also exports the two generated reports:
 * <ul>
 *   <li>world_impact_report.txt (Storyteller)</li>
 *   <li>campaign_ending_report.txt (Conclude Adventure)</li>
 * </ul>
 *
 * All data files live in a "data" subfolder that is created on first
 * run; the load methods fill the arrays held by WorldManager.
 *
 * @author Guardians of the Wilds
 */

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class FileManager {

    /** Folder that holds all mutable game data. */
    public static final String DATA_DIR = "data";

    /** Accounts file (relative to DATA_DIR). */
    public static final String USERS_FILE = DATA_DIR + "/users.txt";

    /** World lore file (relative to working directory). */
    public static final String LORE_FILE = DATA_DIR + "/lore.txt";

    /** Quests file (relative to working directory). */
    public static final String QUESTS_FILE = DATA_DIR + "/quests.txt";

    /** Exported storyteller report file. */
    public static final String IMPACT_REPORT_FILE = DATA_DIR + "/world_impact_report.txt";

    /** Exported campaign ending report file. */
    public static final String ENDING_REPORT_FILE = DATA_DIR + "/campaign_ending_report.txt";

    /** Timestamp format used in exported reports. */
    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Makes sure the data folder exists. Called before any load/save.
     */
    public FileManager() {
        File dir = new File(DATA_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    /**
     * Loads accounts into the WorldManager's user array. Lines with
     * 8+ fields are Players (EXPLORER), other valid 3-field lines are
     * base Users (STORYTELLER or legacy EXPLORER without stats).
     *
     * @param wm the WorldManager whose arrays are filled
     */
    public void loadUsers(WorldManager wm) {
        File file = new File(USERS_FILE);
        if (!file.exists()) {
            return;
        }
        try (BufferedReader br = new BufferedReader(
                new java.io.FileReader(file, StandardCharsets.UTF_8))) {
            String line = br.readLine();
            while (line != null && wm.getUserCount() < wm.getUsers().length) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    User user = parseUser(trimmed);
                    if (user != null) {
                        wm.getUsers()[wm.getUserCount()] = user;
                        wm.setUserCount(wm.getUserCount() + 1);
                    }
                }
                line = br.readLine();
            }
        } catch (IOException ioe) {
            System.out.println("  ! Could not read users.txt: " + ioe.getMessage());
        }
    }

    /**
     * Parses one users.txt line into a User or Player.
     *
     * @param line the trimmed line
     * @return the account, or null if malformed
     */
    private User parseUser(String line) {
        String[] parts = line.split("\\|");
        if (parts.length < 3) {
            return null;
        }
        if (parts[2].trim().equalsIgnoreCase("EXPLORER") && parts.length >= 8) {
            Player player = Player.fromFileString(line);
            if (player != null) {
                return player;
            }
        }
        return User.fromFileString(line);
    }

    /**
     * Loads the polymorphic world elements into the WorldManager's
     * element array. Each lore.txt line starts with LOC| or NPC|;
     * anything else is skipped with a warning.
     *
     * @param wm the WorldManager whose arrays are filled
     */
    public void loadLore(WorldManager wm) {
        File file = new File(LORE_FILE);
        if (!file.exists()) {
            return;
        }
        try (BufferedReader br = new BufferedReader(
                new java.io.FileReader(file, StandardCharsets.UTF_8))) {
            String line = br.readLine();
            while (line != null && wm.getElementCount() < wm.getElements().length) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    WorldElement element = parseLoreLine(trimmed);
                    if (element != null) {
                        wm.getElements()[wm.getElementCount()] = element;
                        wm.setElementCount(wm.getElementCount() + 1);
                    }
                }
                line = br.readLine();
            }
        } catch (IOException ioe) {
            System.out.println("  ! Could not read lore.txt: " + ioe.getMessage());
        }
    }

    /**
     * Parses one lore.txt line into a Location or NonPlayerCharacter
     * based on its LOC|/NPC| prefix.
     *
     * @param line the trimmed line
     * @return the element, or null if the prefix is unknown
     */
    private WorldElement parseLoreLine(String line) {
        if (line.startsWith("LOC|")) {
            return Location.fromFilePayload(line.substring(4));
        }
        if (line.startsWith("NPC|")) {
            return NonPlayerCharacter.fromFilePayload(line.substring(4));
        }
        System.out.println("  ! Skipping unknown lore line: " + line);
        return null;
    }

    /**
     * Loads quests into the WorldManager's quest array.
     *
     * @param wm the WorldManager whose arrays are filled
     */
    public void loadQuests(WorldManager wm) {
        File file = new File(QUESTS_FILE);
        if (!file.exists()) {
            return;
        }
        try (BufferedReader br = new BufferedReader(
                new java.io.FileReader(file, StandardCharsets.UTF_8))) {
            String line = br.readLine();
            while (line != null && wm.getQuestCount() < wm.getQuests().length) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    Quest quest = Quest.fromFileString(trimmed);
                    if (quest != null) {
                        wm.getQuests()[wm.getQuestCount()] = quest;
                        wm.setQuestCount(wm.getQuestCount() + 1);
                    }
                }
                line = br.readLine();
            }
        } catch (IOException ioe) {
            System.out.println("  ! Could not read quests.txt: " + ioe.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Saving
    // ------------------------------------------------------------------

    /**
     * Writes all accounts back to users.txt.
     *
     * @param users the account array
     * @param count number of occupied slots
     */
    public void saveUsers(User[] users, int count) {
        writeLines(USERS_FILE, users, count);
    }

    /**
     * Writes all world elements back to lore.txt, prefixing each
     * line with LOC| or NPC| based on the concrete class so the
     * file round-trips polymorphically.
     *
     * @param elements the element array
     * @param count    number of occupied slots
     */
    public void saveLore(WorldElement[] elements, int count) {
        writeLines(LORE_FILE, elements, count);
    }

    /**
     * Writes all quests back to quests.txt.
     *
     * @param quests the quest array
     * @param count  number of occupied slots
     */
    public void saveQuests(Quest[] quests, int count) {
        writeLines(QUESTS_FILE, quests, count);
    }

    /**
     * Persists the whole game state (users, lore, quests).
     *
     * @param wm the WorldManager holding current state
     */
    public void saveAll(WorldManager wm) {
        saveUsers(wm.getUsers(), wm.getUserCount());
        saveLore(wm.getElements(), wm.getElementCount());
        saveQuests(wm.getQuests(), wm.getQuestCount());
    }

    /**
     * Generic writer that serialises every occupied slot of an array
     * of objects implementing the line protocol (User, WorldElement,
     * and Quest all expose a suitable toFileString/formatForFile via
     * an ad-hoc interface-free callback through overloading - see
     * the three typed wrappers above and formatElement below).
     *
     * @param path   destination file
     * @param array  source array (typed wrappers keep this usable)
     * @param count  occupied slot count
     */
    private void writeLines(String path, Object[] array, int count) {
        try (BufferedWriter bw = new BufferedWriter(
                new FileWriter(path, StandardCharsets.UTF_8))) {
            for (int i = 0; i < count && i < array.length; i++) {
                Object obj = array[i];
                if (obj == null) {
                    continue;
                }
                bw.write(formatObject(obj));
                bw.newLine();
            }
        } catch (IOException ioe) {
            System.out.println("  ! Could not write " + path + ": " + ioe.getMessage());
        }
    }

    /**
     * Serialises one persisted object to its file line.
     *
     * @param obj a User, WorldElement, or Quest
     * @return the pipe-delimited line
     */
    private String formatObject(Object obj) {
        if (obj instanceof WorldElement) {
            return formatElement((WorldElement) obj);
        }
        if (obj instanceof User) {
            return ((User) obj).toFileString();
        }
        if (obj instanceof Quest) {
            return ((Quest) obj).formatForFile();
        }
        return obj.toString();
    }

    /**
     * Serialises one world element with its LOC|/NPC| prefix.
     *
     * @param element the element to serialise
     * @return the prefixed lore.txt line
     */
    private String formatElement(WorldElement element) {
        if (element instanceof Location) {
            return "LOC|" + element.formatForFile();
        }
        if (element instanceof NonPlayerCharacter) {
            return "NPC|" + element.formatForFile();
        }
        return element.formatForFile();
    }

    // ------------------------------------------------------------------
    // Reports
    // ------------------------------------------------------------------

    /**
     * Exports the Storyteller's World Impact Report, summarising every
     * location's ecoHealth, every NPC, every quest, and overall world
     * statistics.
     *
     * @param wm the WorldManager holding current state
     * @return true if the file was written successfully
     */
    public boolean exportWorldImpactReport(WorldManager wm) {
        StringBuilder sb = new StringBuilder();
        sb.append("=====================================================================\n");
        sb.append("         GUARDIANS OF THE WILDS - WORLD IMPACT REPORT\n");
        sb.append("         UN SDG 13 (Climate) & SDG 15 (Life on Land) Monitor\n");
        sb.append("=====================================================================\n");
        sb.append("Generated: ").append(LocalDateTime.now().format(TS)).append("\n\n");

        int locCount = 0;
        int npcCount = 0;
        long ecoSum = 0;
        sb.append("--- LOCATIONS ---\n");
        if (wm.getElementCount() == 0) {
            sb.append("  (no locations recorded)\n");
        }
        for (int i = 0; i < wm.getElementCount(); i++) {
            WorldElement element = wm.getElements()[i];
            if (element instanceof Location) {
                Location loc = (Location) element;
                locCount++;
                ecoSum += loc.getEcoHealth();
                sb.append(String.format("  [%d] %s (%s, %s) - ecoHealth %d/100 (%s)%n",
                        loc.getId(), loc.getName(), loc.getRegion(), loc.getBiome(),
                        loc.getEcoHealth(), loc.getHealthBand()));
            }
        }
        sb.append("\n--- NON-PLAYER CHARACTERS ---\n");
        boolean anyNpc = false;
        for (int i = 0; i < wm.getElementCount(); i++) {
            WorldElement element = wm.getElements()[i];
            if (element instanceof NonPlayerCharacter) {
                NonPlayerCharacter npc = (NonPlayerCharacter) element;
                npcCount++;
                anyNpc = true;
                sb.append(String.format("  [%d] %s the %s - home: %s%n",
                        npc.getId(), npc.getName(), npc.getRoleTitle(),
                        wm.getLocationName(npc.getLocationId())));
            }
        }
        if (!anyNpc) {
            sb.append("  (no NPCs recorded)\n");
        }

        sb.append("\n--- QUESTS ---\n");
        if (wm.getQuestCount() == 0) {
            sb.append("  (no quests recorded)\n");
        }
        int completed = 0;
        for (int i = 0; i < wm.getQuestCount(); i++) {
            Quest q = wm.getQuests()[i];
            if (q.isCompleted()) {
                completed++;
            }
            sb.append(String.format("  [%d] %s (Location: %s, tests %s, diff %d) - %s%n",
                    q.getQuestId(), q.getTitle(), wm.getLocationName(q.getLocationId()),
                    q.getRequiredStat(), q.getDifficulty(),
                    q.isCompleted() ? "COMPLETED" : "OPEN"));
        }

        sb.append("\n--- WORLD SUMMARY ---\n");
        sb.append(String.format("  Locations: %d | NPCs: %d | Quests: %d (completed: %d)%n",
                locCount, npcCount, wm.getQuestCount(), completed));
        if (locCount > 0) {
            sb.append(String.format("  Average ecoHealth: %.1f / 100%n", (double) ecoSum / locCount));
        } else {
            sb.append("  Average ecoHealth: n/a (no locations)\n");
        }
        sb.append("=====================================================================\n");
        return writeReport(IMPACT_REPORT_FILE, sb.toString());
    }

    /**
     * Writes the fully composed campaign ending report (produced by
     * WorldManager.concludeAdventure) to campaign_ending_report.txt.
     *
     * @param content the pre-composed report text
     * @return true if the file was written successfully
     */
    public boolean exportCampaignEndingReport(String content) {
        return writeReport(ENDING_REPORT_FILE, content);
    }

    /**
     * Low-level report writer used by both exporters.
     *
     * @param path    destination file
     * @param content the report body
     * @return true on success
     */
    private boolean writeReport(String path, String content) {
        try (BufferedWriter bw = new BufferedWriter(
                new FileWriter(path, StandardCharsets.UTF_8))) {
            bw.write(content);
            return true;
        } catch (IOException ioe) {
            System.out.println("  ! Could not write report " + path + ": " + ioe.getMessage());
            return false;
        }
    }
}
