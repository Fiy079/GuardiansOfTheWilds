
/**
 * GameUI.java
 *
 * The Java Swing front end of Guardians of the Wilds. It is a thin,
 * UI-only layer: every rule, validation, AI narration, and file save
 * runs through the pure-Java backend (WorldManager + FileManager),
 * which has no Swing imports at all.
 *
 * Screens:
 * <ul>
 *   <li>Login / Register - with the illustrated intro scene banner
 *       (assets/intro.png or the Graphics2D fallback) and a live
 *       ILMU AI Online/Offline badge</li>
 *   <li>Explorer Dashboard - stats panel, eco bars, quests table,
 *       event log, and action buttons (Travel, Train, Talk to NPC,
 *       Attempt Quest, World Map, Conclude)</li>
 *   <li>Storyteller Dashboard - forms and tables for Locations,
 *       NPCs, Quests, world stats, and report export</li>
 *   <li>Campaign Ending dialog - illustrated ending scene (good or
 *       bad by average ecoHealth), the AI/offline narrative, final
 *       stats, and report export</li>
 * </ul>
 *
 * All game actions run on a worker thread so the GUI never freezes
 * during AI/network calls; results are posted back to the Event
 * Dispatch Thread.
 *
 * @author Guardians of the Wilds
 */

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

public class GameUI {

    /** Shared backend engine (UI-independent). */
    private final WorldManager world;

    /** Shared persistence layer. */
    private final FileManager fileManager;

    /** True when ILMU AI narration is configured and reachable. */
    private boolean aiOnline;

    /** The application frame. */
    private final JFrame frame;

    /** Card container switching between screens. */
    private final JPanel screens;

    /** Status badge label on the login screen. */
    private JLabel aiBadge;

    // Explorer dashboard widgets.
    private Player player;
    private JLabel explorerTitle;
    private JLabel levelLabel;
    private JProgressBar energyBar;
    private JProgressBar strBar;
    private JProgressBar wisBar;
    private JProgressBar agiBar;
    private JProgressBar lckBar;
    private JLabel turnsLabel;
    private JTable questTable;
    private DefaultTableModel questModel;
    private javax.swing.JTextPane eventLog;
    private JTable ecoTable;
    private DefaultTableModel ecoModel;

    /** Id of the location the explorer currently stands at (0 = none). */
    private int currentLocationId = 0;

    /** The dynamic "Speak with Local NPC" action card. */
    private ActionCard speakCard;

    /** The loading banner shown while a background action runs. */
    private JLabel loadingBanner;

    /** True once the intro/welcome message has been logged this session. */
    private boolean introLogged = false;

    /** True once the forced/manual campaign ending has been shown. */
    private boolean endingShown = false;

    /** The current-location banner at the top of the explorer screen. */
    private JLabel locationBanner;

    /** The low-energy warning label next to the Energy bar. */
    private JLabel energyWarning;

    /** The Quest Requests / Local Sightings radar list model. */
    private DefaultListModel<String> radarModel;
    private JList<String> radarList;

    /** Previous values for smooth animated counters (0 = none yet). */
    private int lastEnergyShown = -1;
    private int lastStrShown = -1;
    private int lastWisShown = -1;
    private int lastAgiShown = -1;
    private int lastLckShown = -1;
    private int lastLevelShown = -1;
    /** Previous ecoHealth values per location id (plain array of [id,value] pairs). */
    private int[] ecoLastIds = new int[60];
    private int[] ecoLastValues = new int[60];
    private int ecoLastCount = 0;

    /**
     * Builds the UI around the shared backend.
     *
     * @param world       the world manager
     * @param fileManager the file manager
     * @param aiOnline    whether AI narration is configured
     */
    public GameUI(WorldManager world, FileManager fileManager, boolean aiOnline) {
        this.world = world;
        this.fileManager = fileManager;
        this.aiOnline = aiOnline;

        frame = new JFrame("Guardians of the Wilds: Eco-Quest RPG");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                exitGame();
            }
        });

        screens = new JPanel(new CardLayout());
        screens.add(buildLoginScreen(), "LOGIN");
        screens.add(buildExplorerScreen(), "EXPLORER");
        screens.add(buildStorytellerScreen(), "STORYTELLER");
        frame.setContentPane(screens);
        frame.setJMenuBar(buildMenuBar());

        frame.setSize(980, 640);
        frame.setLocationRelativeTo(null);
    }

    /**
     * Shows the main window. The explorer dashboard's main split
     * divider self-centres at 50% via its component listener once
     * the layout is realised.
     */
    public void show() {
        frame.setVisible(true);
    }

    /** The explorer dashboard's main horizontal split pane. */
    private JSplitPane explorerSplit;

    // ------------------------------------------------------------------
    // Shared helpers
    // ------------------------------------------------------------------

    /**
     * Switches the visible screen by card name.
     *
     * @param name "LOGIN", "EXPLORER", or "STORYTELLER"
     */
    private void showScreen(String name) {
        ((CardLayout) screens.getLayout()).show(screens, name);
    }

    /**
     * Saves the world and exits.
     */
    private void exitGame() {
        // Save the logged-in player's campaign snapshot, then all
        // shared account/world files.
        if (player != null) {
            world.savePlayerCampaign(player);
        }
        fileManager.saveAll(world);
        System.out.println("[SAVE] World state written to data/ - goodbye!");
        System.exit(0);
    }

    /**
     * Appends a line to the explorer event log (must be called on
     * the EDT).
     *
     * @param text the line to append
     */
    private void log(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        appendStyled(text.trim() + "\n\n",
                new javax.swing.text.SimpleAttributeSet());
        eventLog.setCaretPosition(eventLog.getDocument().getLength());
    }

    /**
     * Runs a game action on a worker thread and posts the result to
     * the event log on the EDT as a clearly separated, bulleted TURN
     * BLOCK. Validation problems surface as friendly dialogs instead
     * of crashes.
     *
     * @param actionName short label for the turn header (e.g.
     *                   "TRAIN", "CAMP", "ATTEMPT QUEST")
     * @param action     the backend call producing log text
     * @param onDone     optional callback run on the EDT with the
     *                   result text (may be null)
     */
    private void runAction(final String actionName, final GameAction action,
            final ResultHandler onDone) {
        setBusy(true);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                try {
                    return action.run();
                } catch (final GameValidationException gve) {
                    final String msg = gve.getMessage();
                    SwingUtilities.invokeLater(() -> {
                        setBusy(false);
                        JOptionPane.showMessageDialog(frame, msg,
                                "Not possible", JOptionPane.WARNING_MESSAGE);
                    });
                    return null;
                } catch (Exception e) {
                    final String msg = "Unexpected error: " + e.getMessage();
                    SwingUtilities.invokeLater(() -> {
                        setBusy(false);
                        JOptionPane.showMessageDialog(frame, msg,
                                "Error", JOptionPane.ERROR_MESSAGE);
                    });
                    return null;
                }
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    String result = get();
                    if (result != null) {
                        logTurnBlock(actionName, result);
                        if (onDone != null) {
                            onDone.handle(result);
                        }
                        // Forced defeat endings: 0 energy OR any single
                        // location collapsed to 0 ecoHealth - both end
                        // the expedition immediately.
                        if (player != null && !endingShown
                                && world.isForcedDefeat(player.getEnergy())) {
                            endingShown = true;
                            Location fallen = world.findCollapsedLocation();
                            if (fallen != null) {
                                logTurnBlock("ECOLOGICAL COLLAPSE",
                                        "DEFEAT! " + fallen.getName()
                                        + " has fallen to 0 ecoHealth - the "
                                        + "wilds could not hold on. The "
                                        + "expedition is over.");
                            } else {
                                logTurnBlock("COLLAPSE",
                                        "ENERGY 0! You collapse from exhaustion "
                                        + "- the expedition is over.");
                            }
                            guarded("CONCLUDE",
                                    () -> world.concludeAdventure(player,
                                    fileManager), endingResult ->
                                    showEndingDialog(endingResult));
                        }
                    }
                } catch (Exception e) {
                    log("Error: " + e.getMessage());
                }
            }
        }.execute();
    }

    /** Callback interface for backend actions returning text. */
    private interface GameAction {
        /**
         * Runs the backend call.
         *
         * @return log text
         * @throws Exception on validation or runtime failure
         */
        String run() throws Exception;
    }

    /** Callback interface receiving an action result on the EDT. */
    private interface ResultHandler {
        /**
         * Handles the result text.
         *
         * @param result the action result text
         */
        void handle(String result);
    }

    /** Busy flag guard so the user cannot stack actions. */
    private boolean busy = false;

    /**
     * Enables/disables all action cards while a worker runs, and
     * shows/hides the "Loading, please wait..." banner so the player
     * always knows the game is processing and never double-clicks.
     *
     * @param value true = busy
     */
    private void setBusy(boolean value) {
        busy = value;
        if (loadingBanner != null) {
            loadingBanner.setVisible(value);
            if (value) {
                loadingBanner.setText("\u23F3 Loading, please wait...");
            }
        }
        if (deckPanel != null) {
            deckPanel.setEnabled(!value);
            for (int i = 0; i < deckPanel.getComponentCount(); i++) {
                Component c = deckPanel.getComponent(i);
                if (c instanceof ActionCard) {
                    ((ActionCard) c).setCardEnabled(!value);
                }
            }
            deckPanel.revalidate();
            deckPanel.repaint();
        }
    }

    /** The action-deck panel (disabled wholesale while busy). */
    private JPanel deckPanel;

    /**
     * Runs the action only when not already busy, logging its result
     * as a labelled turn block.
     *
     * @param actionName short label for the turn header
     * @param action     the action
     * @param onDone     the result handler
     */
    private void guarded(String actionName, GameAction action, ResultHandler onDone) {
        if (busy) {
            return;
        }
        runAction(actionName, action, onDone);
    }

    /**
     * Logs one action's result as a clearly separated TURN BLOCK:
     * a divider header with the turn number and action name
     * ( ================= [ TURN 5: TRAIN ] ================= ),
     * then each outcome line bulleted
     * ( \u2022 Action Result / \u2022 World Event / \u2022 New Quest Alert ).
     * The newest block's header is tinted via a styled document so
     * the player immediately sees the turn they just played, and the
     * log auto-scrolls to the top of that block.
     *
     * @param actionName short label (e.g. "TRAIN")
     * @param result     the raw multi-line action result
     */
    private void logTurnBlock(String actionName, String result) {
        if (result == null || result.isEmpty() || eventLog == null) {
            return;
        }
        int turn = player == null ? 0 : player.getTurnCount();
        // Remember the log length BEFORE appending so we can scroll
        // the newest block to the top of the view.
        int blockStart = eventLog.getDocument().getLength();
        appendTurnHeader("= [ TURN " + turn + ": " + actionName + " ] =");
        // Split the raw result into lines; convert each outcome into
        // a clean bulleted line.
        String[] lines = result.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            appendTurnLine("* " + stripBullets(line));
        }
        try {
            // Auto-scroll so the top of the newest turn block is the
            // first thing the player sees.
            eventLog.setCaretPosition(Math.min(blockStart,
                    eventLog.getDocument().getLength()));
        } catch (IllegalArgumentException iae) {
            eventLog.setCaretPosition(0);
        }
    }

    /**
     * Appends a turn header line, tinted bold so the newest turn
     * stands out from older blocks.
     *
     * @param header the header text
     */
    private void appendTurnHeader(String header) {
        javax.swing.text.MutableAttributeSet attrs =
                new javax.swing.text.SimpleAttributeSet();
        javax.swing.text.StyleConstants.setBold(attrs, true);
        javax.swing.text.StyleConstants.setForeground(attrs,
                new Color(34, 84, 54));
        appendStyled("\n" + header + "\n", attrs);
    }

    /**
     * Appends a bulleted outcome line in normal style.
     *
     * @param line the line text
     */
    private void appendTurnLine(String line) {
        appendStyled(line + "\n",
                new javax.swing.text.SimpleAttributeSet());
    }

    /**
     * Appends styled text to the event log.
     *
     * @param text  the text
     * @param attrs the style attributes
     */
    private void appendStyled(String text, javax.swing.text.AttributeSet attrs) {
        try {
            eventLog.getDocument().insertString(
                    eventLog.getDocument().getLength(), text, attrs);
        } catch (javax.swing.text.BadLocationException ble) {
            // Never let logging break the game.
        }
    }

    /**
     * Strips any existing bullet/section prefixes from a raw result
     * line so the turn block never double-bullets.
     *
     * @param line the raw line
     * @return the cleaned line
     */
    private String stripBullets(String line) {
        String t = line;
        while (t.startsWith("\u2022") || t.startsWith("*")
                || t.startsWith("  ")) {
            if (t.startsWith("\u2022") || t.startsWith("*")) {
                t = t.substring(1).trim();
            } else {
                t = t.substring(2);
            }
        }
        return t;
    }

    /**
     * Formats an ecoHealth value as a colored progress bar.
     *
     * @param bar the bar to configure
     * @param eco the ecoHealth value (0-100)
     */
    private void styleEcoBar(JProgressBar bar, int eco) {
        bar.setValue(eco);
        bar.setString(eco + "/100");
        styleEcoBarColor(bar, eco);
    }

    /**
     * Colors an eco bar by health band without touching its value.
     *
     * @param bar the bar to color
     * @param eco the ecoHealth value (0-100)
     */
    private void styleEcoBarColor(JProgressBar bar, int eco) {
        if (eco >= 80) {
            bar.setForeground(new Color(46, 139, 87));
        } else if (eco >= 60) {
            bar.setForeground(new Color(110, 168, 62));
        } else if (eco >= 40) {
            bar.setForeground(new Color(214, 158, 46));
        } else if (eco >= 20) {
            bar.setForeground(new Color(206, 92, 46));
        } else {
            bar.setForeground(new Color(178, 55, 47));
        }
    }

    // ------------------------------------------------------------------
    // Smooth animated number counting (javax.swing.Timer based)
    // ------------------------------------------------------------------

    /**
     * Animates a progress bar's value smoothly from its current
     * value to the target, ticking step-by-step over ~400ms instead
     * of snapping. The bar's text is updated every tick.
     *
     * @param bar       the bar to animate
     * @param target    the final value
     * @param textFn    callback producing the bar label text for a
     *                  value (may be null for no text update)
     */
    private void animateBar(final JProgressBar bar, final int target,
            final java.util.function.IntFunction<String> textFn) {
        final int from = bar.getValue();
        if (from == target) {
            if (textFn != null) {
                bar.setString(textFn.apply(target));
            }
            return;
        }
        final int steps = Math.max(1, Math.abs(target - from));
        final int delayMs = Math.max(4, 400 / steps); // total ~400ms
        final javax.swing.Timer timer = new javax.swing.Timer(delayMs, null);
        timer.addActionListener(e -> {
            int value = bar.getValue();
            if (value == target) {
                timer.stop();
                return;
            }
            int next = value + (target > value ? 1 : -1);
            bar.setValue(next);
            if (textFn != null) {
                bar.setString(textFn.apply(next));
            }
            if (next == target) {
                timer.stop();
            }
        });
        timer.start();
    }

    /**
     * Animates a label's numeric text from a previous value to a
     * new one, ticking step-by-step over ~400ms (e.g. "Level 1" ->
     * "Level 2" ticks through intermediate numbers when the jump is
     * larger than 1).
     *
     * @param label     the label to animate
     * @param prefix    text before the number (e.g. "Level ")
     * @param fromValue the previously shown number
     * @param toValue   the new number
     */
    private void animateLabelNumber(final JLabel label, final String prefix,
            final int fromValue, final int toValue) {
        if (fromValue == toValue || fromValue < 0) {
            label.setText(prefix + toValue);
            return;
        }
        final int steps = Math.abs(toValue - fromValue);
        final int delayMs = Math.max(4, 400 / steps);
        final javax.swing.Timer timer = new javax.swing.Timer(delayMs, null);
        timer.addActionListener(e -> {
            String current = label.getText();
            int currentNum;
            try {
                currentNum = Integer.parseInt(
                        current.substring(prefix.length()).trim());
            } catch (NumberFormatException nfe) {
                currentNum = fromValue;
            }
            if (currentNum == toValue) {
                timer.stop();
                return;
            }
            int next = currentNum + (toValue > currentNum ? 1 : -1);
            label.setText(prefix + next);
            if (next == toValue) {
                timer.stop();
            }
        });
        timer.start();
    }

    /**
     * Remembers and returns the previous ecoHealth value for a
     * location id so the table can animate the change; stores the
     * new value as the new "previous".
     *
     * @param locationId the location id
     * @param newValue   the freshly read ecoHealth
     * @return the previously shown value (newValue when first seen)
     */
    private int swapEcoPrevious(int locationId, int newValue) {
        for (int i = 0; i < ecoLastCount; i++) {
            if (ecoLastIds[i] == locationId) {
                int prev = ecoLastValues[i];
                ecoLastValues[i] = newValue;
                return prev;
            }
        }
        if (ecoLastCount < ecoLastIds.length) {
            ecoLastIds[ecoLastCount] = locationId;
            ecoLastValues[ecoLastCount] = newValue;
            ecoLastCount++;
        }
        return newValue;
    }

    /**
     * Builds a styled section title label.
     *
     * @param text the title
     * @return the label
     */
    private JLabel sectionTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(new Font("SansSerif", Font.BOLD, 14));
        label.setForeground(new Color(34, 84, 54));
        return label;
    }

    // ------------------------------------------------------------------
    // Login / register screen
    // ------------------------------------------------------------------

    /**
     * Builds the welcome/login screen: intro art banner, AI badge,
     * and login/register forms.
     *
     * @return the panel
     */
    private JPanel buildLoginScreen() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(new Color(250, 248, 240));

        // Intro scene banner (PNG or Graphics2D fallback).
        panel.add(new SceneArtPanel(SceneArtPanel.SCENE_INTRO,
                "Guardians of the Wilds"), BorderLayout.NORTH);

        // Center: login + register side by side.
        JPanel center = new JPanel(new GridBagLayout());
        center.setBackground(new Color(250, 248, 240));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(6, 10, 6, 10);
        gc.gridx = 0;
        gc.gridy = 0;
        gc.anchor = GridBagConstraints.NORTHWEST;

        // Login card.
        JPanel loginCard = new JPanel(new GridBagLayout());
        loginCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Login"),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        final JTextField userField = new JTextField(14);
        final JPasswordField passField = new JPasswordField(14);
        addFormRow(loginCard, "Username:", userField, 0);
        addFormRow(loginCard, "Password:", passField, 1);
        JButton loginButton = new JButton("Login");
        loginButton.setBackground(new Color(46, 139, 87));
        loginButton.setForeground(Color.WHITE);
        loginButton.addActionListener(e -> doLogin(userField.getText().trim(),
                new String(passField.getPassword())));
        GridBagConstraints lc = new GridBagConstraints();
        lc.gridx = 0;
        lc.gridy = 2;
        lc.gridwidth = 2;
        lc.anchor = GridBagConstraints.CENTER;
        lc.insets = new Insets(8, 0, 0, 0);
        loginCard.add(loginButton, lc);

        // Register card.
        JPanel regCard = new JPanel(new GridBagLayout());
        regCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Register a new Explorer"),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        final JTextField newUserField = new JTextField(14);
        final JPasswordField newPassField = new JPasswordField(14);
        addFormRow(regCard, "Choose username:", newUserField, 0);
        addFormRow(regCard, "Choose password:", newPassField, 1);
        JButton regButton = new JButton("Create Explorer");
        regButton.addActionListener(e -> doRegister(newUserField.getText().trim(),
                new String(newPassField.getPassword())));
        GridBagConstraints rc = new GridBagConstraints();
        rc.gridx = 0;
        rc.gridy = 2;
        rc.gridwidth = 2;
        rc.anchor = GridBagConstraints.CENTER;
        rc.insets = new Insets(8, 0, 0, 0);
        regCard.add(regButton, rc);

        center.add(loginCard, gc);
        gc.gridx = 1;
        center.add(regCard, gc);

        panel.add(center, BorderLayout.CENTER);

        // South: AI status badge + hint text.
        JPanel south = new JPanel(new FlowLayout(FlowLayout.CENTER, 16, 6));
        south.setBackground(new Color(250, 248, 240));
        aiBadge = new JLabel();
        refreshAiBadge();
        south.add(aiBadge);
        JLabel hint = new JLabel("Default: admin / admin123 (Storyteller)  |  explorer / pass123 (Explorer)");
        hint.setForeground(new Color(110, 110, 110));
        south.add(hint);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * Adds a label + field row to a GridBag form panel.
     *
     * @param form  the form panel
     * @param label the row label
     * @param field the input field
     * @param row   the grid row
     */
    private void addFormRow(JPanel form, String label, Component field, int row) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(4, 4, 4, 4);
        form.add(new JLabel(label), gc);
        // Field column: weightx + HORIZONTAL fill so inputs stretch
        // to the full available width instead of squishing.
        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = row;
        gc.weightx = 1.0;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(4, 4, 4, 4);
        form.add(field, gc);
    }

    /**
     * Refreshes the AI online/offline badge.
     */
    private void refreshAiBadge() {
        if (aiBadge == null) {
            return;
        }
        if (aiOnline) {
            aiBadge.setText("ILMU AI: ONLINE");
            aiBadge.setForeground(new Color(30, 130, 60));
        } else {
            aiBadge.setText("ILMU AI: OFFLINE (fallback narration)");
            aiBadge.setForeground(new Color(150, 90, 30));
        }
    }

    /**
     * Handles the login button: validates credentials, then opens
     * the matching dashboard.
     *
     * @param username entered username
     * @param password entered password
     */
    private void doLogin(String username, String password) {
        if (username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Please fill in both fields.",
                    "Login", JOptionPane.WARNING_MESSAGE);
            return;
        }
        User user = world.findUser(username);
        if (user == null || !user.getPassword().equals(password)) {
            JOptionPane.showMessageDialog(frame, "Invalid username or password.",
                    "Login failed", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (user.getRole().equalsIgnoreCase("STORYTELLER")) {
            showScreen("STORYTELLER");
            refreshStorytellerTables();
        } else {
            Player p = user instanceof Player ? (Player) user
                    : new Player(user.getUsername(), user.getPassword());
            openExplorerDashboard(p);
        }
    }

    /**
     * Handles the register button: creates a new Explorer account.
     *
     * @param username chosen username
     * @param password chosen password
     */
    private void doRegister(String username, String password) {
        if (username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Please fill in both fields.",
                    "Register", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (username.indexOf('|') >= 0 || password.indexOf('|') >= 0) {
            JOptionPane.showMessageDialog(frame, "The '|' character is not allowed.",
                    "Register", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (world.findUser(username) != null) {
            JOptionPane.showMessageDialog(frame, "That username already exists.",
                    "Register", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Player fresh = new Player(username, password);
        if (world.addUser(fresh)) {
            // CAMPAIGN ISOLATION: the new account starts a brand-new
            // campaign - fresh world (default ecoHealth), no
            // completed/discovered quests, no NPC sightings - by
            // snapshotting the CURRENT seeded/default world state
            // into their own campaign file. Their turnCount starts
            // at 0 (their first action = Turn 1).
            world.restoreCampaignSnapshot(fresh, null);
            world.savePlayerCampaign(fresh);
            fileManager.saveAll(world);
            JOptionPane.showMessageDialog(frame,
                    "Explorer '" + username + "' created!\n"
                    + "A fresh campaign awaits: Energy 100, "
                    + "STR 3, WIS 2, AGI 2, LCK 2.",
                    "Welcome", JOptionPane.INFORMATION_MESSAGE);
        } else {
            JOptionPane.showMessageDialog(frame,
                    "The adventurer roster is full (max 20 accounts).",
                    "Register", JOptionPane.WARNING_MESSAGE);
        }
    }

    /**
     * Opens the Explorer dashboard for a player, showing the intro
     * story on first login.
     *
     * @param p the logged-in player
     */
    private void openExplorerDashboard(Player p) {
        // Save the PREVIOUS player's per-account campaign before
        // switching (so their progress never leaks into this one).
        if (player != null && player != p) {
            world.savePlayerCampaign(player);
            fileManager.saveAll(world);
        }
        this.player = p;
        // Load THIS player's own campaign snapshot: fresh world
        // state for a new account, restored progress for a
        // returning one - never another account's leftovers.
        world.loadPlayerCampaign(p);
        // Every login spawns at the first wild region - no safe
        // zone exists; all regions are vulnerable.
        this.currentLocationId = world.getFirstSpawnLocationId();
        world.setExplorerLocation(this.currentLocationId);
        this.endingShown = false;
        // Reset the animation baselines so this account's values
        // animate from the freshly loaded state.
        lastEnergyShown = -1;
        lastStrShown = -1;
        lastWisShown = -1;
        lastAgiShown = -1;
        lastLckShown = -1;
        lastLevelShown = -1;
        ecoLastCount = 0;
        showScreen("EXPLORER");
        eventLog.setText("");
        explorerTitle.setText(p.getUsername() + " the Explorer");
        refreshExplorerUi();
        // The welcome/intro appears in the log exactly once per
        // session - whether it's the AI story or the returning
        // player greeting.
        if (!introLogged) {
            introLogged = true;
            if (p.getTurnCount() == 0) {
                guarded("INTRO STORY", () -> world.getIntroStory(p), result -> {
                    log(result);
                    showNarrationDialog("Your Story Begins", result);
                });
            } else {
                log("You wake up on the road again. The wilds still need you.");
                log("Travel to a location, then speak with its spirits to find quests.");
            }
        }
    }

    // ------------------------------------------------------------------
    // Explorer dashboard
    // ------------------------------------------------------------------

    /**
     * Builds the Explorer dashboard: stats + eco bars + quests table
     * on the left, event log on the right, action buttons at the
     * bottom.
     *
     * @return the panel
     */
    private JPanel buildExplorerScreen() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBackground(new Color(250, 248, 240));

        // Header with a prominent current-location banner below it.
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(34, 84, 54));
        explorerTitle = new JLabel("Explorer");
        explorerTitle.setFont(new Font("Serif", Font.BOLD, 22));
        explorerTitle.setForeground(Color.WHITE);
        explorerTitle.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        header.add(explorerTitle, BorderLayout.WEST);
        JButton logout = new JButton("Save & Logout");
        logout.addActionListener(e -> {
            // Save this account's own campaign snapshot + accounts.
            if (player != null) {
                world.savePlayerCampaign(player);
            }
            fileManager.saveAll(world);
            player = null;
            showScreen("LOGIN");
        });
        JPanel logoutWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        logoutWrap.setBackground(new Color(34, 84, 54));
        logoutWrap.add(logout);
        header.add(logoutWrap, BorderLayout.EAST);

        // Current-location banner: a high-visibility badge strip that
        // always shows exactly where the explorer stands.
        locationBanner = new JLabel("\uD83D\uDCCD CURRENT AREA: -");
        locationBanner.setFont(new Font("SansSerif", Font.BOLD, 14));
        locationBanner.setForeground(Color.WHITE);
        locationBanner.setBackground(new Color(72, 100, 74));
        locationBanner.setOpaque(true);
        locationBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(28, 60, 40)),
                BorderFactory.createEmptyBorder(5, 14, 5, 14)));

        // Loading banner: visible whenever a background action runs.
        loadingBanner = new JLabel("\u23F3 Loading, please wait...");
        loadingBanner.setFont(new Font("SansSerif", Font.BOLD, 13));
        loadingBanner.setForeground(Color.WHITE);
        loadingBanner.setBackground(new Color(160, 110, 30));
        loadingBanner.setOpaque(true);
        loadingBanner.setBorder(BorderFactory.createEmptyBorder(4, 14, 4, 14));
        loadingBanner.setVisible(false);

        JPanel north = new JPanel(new BorderLayout());
        north.setOpaque(false);
        north.add(header, BorderLayout.NORTH);
        JPanel bannerRow = new JPanel(new BorderLayout());
        bannerRow.setOpaque(false);
        bannerRow.add(locationBanner, BorderLayout.CENTER);
        bannerRow.add(loadingBanner, BorderLayout.EAST);
        north.add(bannerRow, BorderLayout.SOUTH);
        panel.add(north, BorderLayout.NORTH);

        // Left: character + world.
        JPanel left = new JPanel();
        left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.Y_AXIS));
        left.setBackground(new Color(250, 248, 240));

        // Character card: clean stat bars only - Level, Energy,
        // Strength, Wisdom, Agility, Luck (no XP counter).
        JPanel charCard = new JPanel(new GridBagLayout());
        charCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Character"),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(2, 6, 2, 6);
        gc.anchor = GridBagConstraints.WEST;
        gc.gridx = 0;
        gc.gridy = 0;
        gc.gridwidth = 2;
        levelLabel = new JLabel("Level 1");
        levelLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        levelLabel.setForeground(new Color(34, 84, 54));
        charCard.add(levelLabel, gc);
        gc.gridwidth = 1;
        gc.gridy = 1;
        JPanel energyRow = new JPanel(new BorderLayout(4, 0));
        energyRow.setOpaque(false);
        energyRow.add(new JLabel("Energy:"), BorderLayout.WEST);
        energyWarning = new JLabel("\u26A0 LOW ENERGY!");
        energyWarning.setFont(new Font("SansSerif", Font.BOLD, 11));
        energyWarning.setForeground(new Color(206, 32, 32));
        energyWarning.setVisible(false);
        energyRow.add(energyWarning, BorderLayout.CENTER);
        charCard.add(energyRow, gc);
        energyBar = new JProgressBar(0, 100);
        energyBar.setStringPainted(true);
        energyBar.setPreferredSize(new Dimension(180, 14));
        gc.gridy = 2;
        gc.gridx = 1;
        charCard.add(energyBar, gc);
        gc.gridx = 0;
        gc.gridy = 3;
        charCard.add(new JLabel("Strength:"), gc);
        strBar = statBar();
        gc.gridx = 1;
        charCard.add(strBar, gc);
        gc.gridx = 0;
        gc.gridy = 4;
        charCard.add(new JLabel("Wisdom:"), gc);
        wisBar = statBar();
        gc.gridx = 1;
        charCard.add(wisBar, gc);
        gc.gridx = 0;
        gc.gridy = 5;
        charCard.add(new JLabel("Agility:"), gc);
        agiBar = statBar();
        gc.gridx = 1;
        charCard.add(agiBar, gc);
        gc.gridx = 0;
        gc.gridy = 6;
        charCard.add(new JLabel("Luck:"), gc);
        lckBar = statBar();
        gc.gridx = 1;
        charCard.add(lckBar, gc);
        gc.gridx = 0;
        gc.gridy = 7;
        gc.gridwidth = 2;
        turnsLabel = new JLabel("Turns: 0");
        turnsLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        turnsLabel.setForeground(new Color(110, 110, 110));
        charCard.add(turnsLabel, gc);
        left.add(charCard);

        // Eco health card.
        JPanel ecoCard = new JPanel(new BorderLayout(4, 4));
        ecoCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("World EcoHealth"),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        ecoModel = new DefaultTableModel(
                new Object[] { "Location", "Biome", "Eco", "Status" }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        ecoTable = new JTable(ecoModel);
        ecoTable.setRowHeight(22);
        ecoTable.getColumnModel().getColumn(2).setCellRenderer(new EcoCellRenderer());
        ecoTable.getColumnModel().getColumn(3).setCellRenderer(new EcoCellRenderer());
        ecoTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane ecoScroll = new JScrollPane(ecoTable);
        ecoScroll.setPreferredSize(new Dimension(320, 110));
        ecoCard.add(ecoScroll, BorderLayout.CENTER);
        left.add(ecoCard);

        // Quests card: only DISCOVERED quests are ever listed. The
        // table fills dynamically as NPCs reveal new tasks - no
        // locked rows, no "0/N" total count.
        JPanel questCard = new JPanel(new BorderLayout(4, 4));
        questCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Known Quests"),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        questModel = new DefaultTableModel(
                new Object[] { "#", "Title", "Location", "Requires", "Status" }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        questTable = new JTable(questModel);
        questTable.setRowHeight(22);
        questTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane questScroll = new JScrollPane(questTable);
        questScroll.setPreferredSize(new Dimension(320, 140));
        questCard.add(questScroll, BorderLayout.CENTER);
        left.add(questCard);

        // Right column: Quest Requests (upper-right quadrant) and
        // Event Log (lower-right quadrant), stacked with an EXACT
        // 50/50 vertical split via GridLayout(2,1) - each panel gets
        // exactly one quarter of the dashboard area and they stay
        // identical in size no matter how content grows.
        // A JTextPane so turn headers can be bolded/tinted.
        eventLog = new javax.swing.JTextPane();
        eventLog.setEditable(false);
        eventLog.setFont(new Font("Monospaced", Font.PLAIN, 12));
        eventLog.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        eventLog.setBackground(new Color(252, 251, 247));
        JScrollPane logScroll = new JScrollPane(eventLog);
        logScroll.setBorder(BorderFactory.createTitledBorder("Narration & Event Log"));

        // Quest Requests radar: which locations have spotted,
        // unspoken NPCs ready to talk. Large, legible panel with
        // generous font, padding, and row spacing.
        radarModel = new DefaultListModel<String>();
        radarList = new JList<String>(radarModel);
        radarList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        radarList.setFont(new Font("SansSerif", Font.BOLD, 14));
        radarList.setForeground(new Color(60, 50, 30));
        radarList.setBackground(new Color(248, 246, 238));
        radarList.setFixedCellHeight(28);
        radarList.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JScrollPane radarScroll = new JScrollPane(radarList);
        radarScroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(new Color(150, 110, 60), 2),
                        "Quest Requests / Local Sightings",
                        javax.swing.border.TitledBorder.DEFAULT_JUSTIFICATION,
                        javax.swing.border.TitledBorder.DEFAULT_POSITION,
                        new Font("SansSerif", Font.BOLD, 14),
                        new Color(120, 80, 30)),
                BorderFactory.createEmptyBorder(4, 4, 4, 4)));

        // EXACT 50/50 vertical split: GridLayout(2,1) gives both
        // panels identical height (filling the full right column),
        // so the radar is the top-right quarter and the log is the
        // bottom-right quarter of the dashboard.
        JPanel right = new JPanel(new GridLayout(2, 1, 0, 8));
        right.setBackground(new Color(250, 248, 240));
        right.add(radarScroll);
        right.add(logScroll);

        // Main split: the right column occupies exactly 50% of the
        // dashboard width (and the left column the other 50%).
        explorerSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        explorerSplit.setResizeWeight(0.5);
        explorerSplit.setBorder(null);
        explorerSplit.setDividerSize(6);
        // Keep the divider centred at exactly 50% whenever the pane
        // is resized or first realised (the user can still drag it
        // afterwards; resizeWeight keeps the 50/50 ratio on window
        // resizes).
        explorerSplit.addComponentListener(new java.awt.event.ComponentAdapter() {
            private boolean centred = false;

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (!centred && explorerSplit.getWidth() > 0) {
                    explorerSplit.setDividerLocation(0.5);
                    centred = true;
                }
            }
        });
        panel.add(explorerSplit, BorderLayout.CENTER);

        // Bottom: RPG Action Deck - styled action cards with emblems,
        // titles, flavor subtitles, hover highlights, and color
        // accents. The Speak card is shown only while the explorer
        // stands at a location with spotted, unspoken NPCs.
        deckPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 8));
        deckPanel.setBackground(new Color(38, 46, 38));
        deckPanel.setBorder(BorderFactory.createEmptyBorder(6, 4, 8, 4));
        deckPanel.add(new ActionCard("EXPLORE", "Set out on the trail",
                new Color(64, 112, 76), e -> doExplore()));
        deckPanel.add(new ActionCard("TRAIN", "Sharpen body and mind",
                new Color(92, 118, 168), e -> doTrain()));
        speakCard = new ActionCard("SPEAK", "Consult the local spirit",
                new Color(150, 110, 58), e -> doTalk());
        deckPanel.add(speakCard);
        deckPanel.add(new ActionCard("QUEST", "Undertake a known task",
                new Color(170, 92, 66), e -> doAttemptQuest()));
        deckPanel.add(new ActionCard("CAMP", "Quick rest, +18 energy",
                new Color(166, 148, 84), e -> doCamp()));
        deckPanel.add(new ActionCard("REST", "Full rest, +40 energy",
                new Color(104, 140, 92), e -> doRest()));
        deckPanel.add(new ActionCard("MAP", "Survey the wild lands",
                new Color(88, 100, 108), e -> doWorldMap()));
        deckPanel.add(new ActionCard("CONCLUDE", "Close the expedition",
                new Color(128, 62, 92), e -> doConclude()));
        panel.add(deckPanel, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * A single RPG action card: a custom-painted button showing an
     * emblem glyph, a bold title, and a short flavor subtitle, with
     * hover highlighting and a colored accent edge.
     */
    private class ActionCard extends javax.swing.JComponent {

        /** Card title, e.g. "EXPLORE". */
        private final String title;

        /** Flavor subtitle. */
        private final String subtitle;

        /** Emblem glyph (unicode symbol). */
        private final String emblem;

        /** Accent color for the edge and highlights. */
        private final Color accent;

        /** Click handler. */
        private final ActionListener handler;

        /** True while the mouse hovers over the card. */
        private boolean hover = false;

        /** True when the card is dimmed/disabled. */
        private boolean cardEnabled = true;

        /**
         * Builds an action card.
         *
         * @param title    the action title
         * @param subtitle the flavor subtitle
         * @param accent   the accent color
         * @param handler  the click handler
         */
        ActionCard(String title, String subtitle, Color accent, ActionListener handler) {
            this.title = title;
            this.subtitle = subtitle;
            this.accent = accent;
            this.handler = handler;
            this.emblem = emblemFor(title);
            setPreferredSize(new Dimension(128, 72));
            setCursor(new Cursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (cardEnabled && handler != null) {
                        handler.actionPerformed(new ActionEvent(
                                ActionCard.this, ActionEvent.ACTION_PERFORMED, title));
                    }
                }
            });
        }

        /**
         * Enables or disables (dims) the card.
         *
         * @param enabled true = interactive
         */
        void setCardEnabled(boolean enabled) {
            this.cardEnabled = enabled;
            repaint();
        }

        /**
         * Returns a unicode emblem glyph for an action title.
         *
         * @param title the action title
         * @return an emblem character
         */
        private String emblemFor(String title) {
            if (title.equals("EXPLORE")) {
                return "\u25B6";  // ▶ trail marker
            }
            if (title.equals("TRAIN")) {
                return "\u2691";  // ⚑
            }
            if (title.equals("SPEAK")) {
                return "\u2739";  // ✹ spirit star
            }
            if (title.equals("QUEST")) {
                return "\u2726";  // ✦
            }
            if (title.equals("CAMP")) {
                return "\u2618";  // ☘ small camp shamrock
            }
            if (title.equals("REST")) {
                return "\u263D";  // ☽ moon
            }
            if (title.equals("MAP")) {
                return "\u25CE";  // ◎ compass ring
            }
            return "\u2714";      // ✔
        }

        /**
         * Paints the card: rounded dark body, accent edge, emblem,
         * title, and subtitle, brightened on hover.
         *
         * @param g the graphics context
         */
        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                // Body.
                Color body = cardEnabled
                        ? new Color(52, 62, 54) : new Color(46, 50, 46);
                if (hover && cardEnabled) {
                    body = new Color(70, 86, 72);
                }
                g2.setColor(body);
                g2.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
                // Accent edge (left stripe + rim).
                g2.setColor(cardEnabled ? accent : accent.darker().darker());
                g2.fillRoundRect(0, 4, 5, h - 9, 3, 3);
                g2.setStroke(new BasicStroke(1f));
                g2.setColor(hover && cardEnabled ? accent.brighter()
                        : new Color(120, 130, 122));
                g2.drawRoundRect(0, 0, w - 1, h - 1, 14, 14);
                // Emblem.
                g2.setFont(new Font("SansSerif", Font.BOLD, 18));
                g2.setColor(cardEnabled ? accent.brighter() : accent.darker());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(emblem, (18 - fm.stringWidth(emblem) / 2), 26);
                // Title.
                g2.setFont(new Font("SansSerif", Font.BOLD, 13));
                g2.setColor(cardEnabled ? Color.WHITE : new Color(150, 150, 150));
                g2.drawString(title, 34, 24);
                // Subtitle (wrap to two lines if needed).
                g2.setFont(new Font("SansSerif", Font.PLAIN, 10));
                g2.setColor(cardEnabled
                        ? new Color(205, 210, 205) : new Color(130, 130, 130));
                String line1 = subtitle;
                String line2 = "";
                if (g2.getFontMetrics().stringWidth(subtitle) > w - 44) {
                    int cut = subtitle.lastIndexOf(' ', subtitle.length() / 2 + 4);
                    if (cut > 0) {
                        line1 = subtitle.substring(0, cut);
                        line2 = subtitle.substring(cut + 1);
                    }
                }
                g2.drawString(line1, 34, 40);
                if (!line2.isEmpty()) {
                    g2.drawString(line2, 34, 52);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /**
     * Builds a stat progress bar (0..10).
     *
     * @return the bar
     */
    private JProgressBar statBar() {
        JProgressBar bar = new JProgressBar(0, Player.STAT_CAP);
        bar.setStringPainted(true);
        bar.setPreferredSize(new Dimension(180, 16));
        bar.setForeground(new Color(90, 130, 190));
        return bar;
    }

    /**
     * Cell renderer that colors the Eco and Status columns by the
     * four stability bands: THRIVING (green), VULNERABLE (amber),
     * UNSTABLE (orange), CRITICAL (red).
     */
    private static class EcoCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean selected, boolean focus, int row, int col) {
            Component c = super.getTableCellRendererComponent(table, value,
                    selected, focus, row, col);
            // The Eco column value is the raw number; the Status
            // column is the badge text. Both map to the same bands.
            String text = String.valueOf(value);
            int eco;
            if (text.equals("THRIVING")) {
                eco = 90;
            } else if (text.equals("VULNERABLE")) {
                eco = 60;
            } else if (text.equals("UNSTABLE")) {
                eco = 30;
            } else if (text.equals("CRITICAL")) {
                eco = 10;
            } else {
                eco = 0;
                try {
                    eco = Integer.parseInt(text.replace("/100", "").trim());
                } catch (NumberFormatException nfe) {
                    // leave default
                }
            }
            setForeground(ecoBadgeColor(eco));
            setFont(getFont().deriveFont(col == 3 ? Font.BOLD : Font.PLAIN));
            setHorizontalAlignment(col == 3 ? CENTER : LEADING);
            return c;
        }
    }

    /**
     * Refreshes every explorer dashboard widget from the backend.
     * The quest table lists ONLY quests this player has discovered
     * (no locked rows, no total count); the Speak action card is
     * shown only while the player stands at a location with resident
     * NPCs.
     */
    private void refreshExplorerUi() {
        if (player == null) {
            return;
        }
        // Animated stat counters: tick UP or DOWN to the new value
        // instead of snapping. Max/floor values are set BEFORE the
        // animation starts so a mid-animation clamp can never abort
        // the countdown.
        animateLabelNumber(levelLabel, "Level ", lastLevelShown, player.getLevel());
        lastLevelShown = player.getLevel();

        // Configure the energy bar FIRST (max + color), then animate
        // the value change upward or downward.
        energyBar.setMaximum(player.getMaxEnergy());
        if (player.getEnergy() > 50) {
            energyBar.setForeground(new Color(70, 160, 90));
        } else if (player.getEnergy() > 20) {
            energyBar.setForeground(new Color(214, 158, 46));
        } else {
            energyBar.setForeground(new Color(178, 55, 47));
        }
        if (lastEnergyShown < 0) {
            // First paint for this account: set directly (nothing
            // to animate from yet).
            energyBar.setValue(player.getEnergy());
            energyBar.setString(player.getEnergy() + "/" + player.getMaxEnergy());
        } else {
            animateBar(energyBar, player.getEnergy(),
                    v -> v + "/" + player.getMaxEnergy());
        }
        lastEnergyShown = player.getEnergy();

        if (lastStrShown < 0) {
            strBar.setValue(player.getStrength());
        } else {
            animateBar(strBar, player.getStrength(), v -> String.valueOf(v));
        }
        lastStrShown = player.getStrength();
        if (lastWisShown < 0) {
            wisBar.setValue(player.getWisdom());
        } else {
            animateBar(wisBar, player.getWisdom(), v -> String.valueOf(v));
        }
        lastWisShown = player.getWisdom();
        if (lastAgiShown < 0) {
            agiBar.setValue(player.getAgility());
        } else {
            animateBar(agiBar, player.getAgility(), v -> String.valueOf(v));
        }
        lastAgiShown = player.getAgility();
        if (lastLckShown < 0) {
            lckBar.setValue(player.getLuck());
        } else {
            animateBar(lckBar, player.getLuck(), v -> String.valueOf(v));
        }
        lastLckShown = player.getLuck();

        Location here = currentLocationId > 0 ? world.getLocation(currentLocationId) : null;
        turnsLabel.setText("Turns: " + player.getTurnCount()
                + "  |  " + ecoBandSummary());

        // Current-location banner: always shows the exact area with
        // its live ecoHealth and band.
        if (locationBanner != null) {
            String bannerText;
            Color bannerColor;
            if (here == null) {
                bannerText = "\uD83D\uDCCD CURRENT AREA: -";
                bannerColor = new Color(72, 100, 74);
            } else {
                int eco = here.getEcoHealth();
                bannerText = "\uD83D\uDCCD CURRENT AREA: " + here.getName()
                        + "  \u2014  EcoHealth: " + eco + " ["
                        + ecoBadgeText(eco) + "]";
                bannerColor = eco <= 25 ? new Color(160, 46, 40)
                        : (ecoBadgeColor(eco).darker());
            }
            locationBanner.setText(bannerText);
            locationBanner.setBackground(bannerColor);
        }

        // Low-energy warning: visible while energy is at or below
        // 25% of max (but above 0).
        if (energyWarning != null) {
            int threshold = player.getMaxEnergy() / 4;
            energyWarning.setVisible(player.getEnergy() > 0
                    && player.getEnergy() <= threshold);
        }

        ecoModel.setRowCount(0);
        Location[] locs = world.listLocations();
        for (int i = 0; i < locs.length; i++) {
            // Critical-map warning prefix in the location name when
            // ecoHealth <= 25 (all regions are vulnerable).
            String name = locs[i].getName();
            if (locs[i].getEcoHealth() <= 25) {
                name = "\u26A0 CRITICAL! " + name;
            }
            ecoModel.addRow(new Object[] { name, locs[i].getBiome(),
                    locs[i].getEcoHealth(), ecoBadgeText(locs[i].getEcoHealth()) });
            // Animate the eco number in the table when it changed.
            // The animation targets the location by ID (re-resolving
            // the row each tick) so rebuilding the table can never
            // redirect a running countdown onto the wrong row.
            int prev = swapEcoPrevious(locs[i].getId(), locs[i].getEcoHealth());
            if (prev != locs[i].getEcoHealth()) {
                animateEcoTableCell(locs[i].getId(), prev,
                        locs[i].getEcoHealth());
            }
        }

        questModel.setRowCount(0);
        Quest[] quests = world.listQuests();
        Location currentArea = here;
        for (int i = 0; i < quests.length; i++) {
            Quest q = quests[i];
            if (!player.hasDiscovered(q.getQuestId())) {
                continue; // locked quests are never shown
            }
            Location target = world.getLocation(q.getLocationId());
            // Location-lock status: attemptable only when standing
            // in the quest's target area.
            boolean atTarget = currentArea != null && target != null
                    && currentArea.getName().trim().equalsIgnoreCase(
                            target.getName().trim());
            String status = q.isCompleted() ? "DONE"
                    : (atTarget ? "READY HERE" : "TRAVEL TO "
                            + (target == null ? "?" : target.getName()));
            questModel.addRow(new Object[] { q.getQuestId(), q.getTitle(),
                    world.getLocationName(q.getLocationId()),
                    q.statDisplayName() + " >= " + q.getDifficulty(), status });
        }

        // SPEAK card: only while unspoken, spotted NPCs remain at
        // the current location.
        NonPlayerCharacter[] ready = here == null ? new NonPlayerCharacter[0]
                : world.getReadyNpcs(player, here.getId());
        if (speakCard != null) {
            boolean atNpc = ready.length > 0;
            speakCard.setVisible(atNpc);
            speakCard.setCardEnabled(atNpc);
            if (atNpc) {
                speakCard.setToolTipText(ready.length + " spirit(s) here want a word: "
                        + npcNameList(ready));
            }
        }

        // Quest Requests board: GLOBALLY visible from anywhere -
        // shows every area with active, unspoken NPC sightings that
        // still have quests to reveal (multiple per area allowed).
        refreshRadar(locs);
        revalidateDeck();
    }

    /**
     * Builds a comma-separated NPC name list for tooltips.
     *
     * @param npcs the NPCs
     * @return "A, B and C"
     */
    private String npcNameList(NonPlayerCharacter[] npcs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < npcs.length; i++) {
            if (i > 0) {
                sb.append(i == npcs.length - 1 ? " and " : ", ");
            }
            sb.append(npcs[i].getName());
        }
        return sb.toString();
    }

    /**
     * Animates a location's ecoHealth number in the eco table,
     * ticking UP or DOWN step-by-step. The row is re-resolved from
     * the location id on EVERY tick (by matching the row's location
     * name), so rebuilding the table mid-animation can never
     * redirect the countdown onto the wrong row.
     *
     * @param locationId the location whose eco cell animates
     * @param from       the previous value
     * @param to         the new value
     */
    private void animateEcoTableCell(final int locationId, final int from,
            final int to) {
        if (from == to) {
            return;
        }
        final Location loc = world.getLocation(locationId);
        if (loc == null) {
            return;
        }
        final int steps = Math.abs(to - from);
        final int delayMs = Math.max(4, 400 / steps);
        final javax.swing.Timer timer = new javax.swing.Timer(delayMs, null);
        timer.addActionListener(e -> {
            int row = findEcoRowByName(loc.getName());
            if (row < 0) {
                timer.stop(); // table rebuilt without this location
                return;
            }
            Object current = ecoModel.getValueAt(row, 2);
            int currentNum;
            try {
                currentNum = Integer.parseInt(String.valueOf(current));
            } catch (NumberFormatException nfe) {
                currentNum = from;
            }
            if (currentNum == to) {
                timer.stop();
                ecoModel.setValueAt(ecoBadgeText(to), row, 3);
                return;
            }
            int next = currentNum + (to > currentNum ? 1 : -1);
            ecoModel.setValueAt(Integer.valueOf(next), row, 2);
            ecoModel.setValueAt(ecoBadgeText(next), row, 3);
            if (next == to) {
                timer.stop();
            }
        });
        timer.start();
    }

    /**
     * Finds the eco table row showing the given location name.
     *
     * @param name the location name
     * @return the row index, or -1
     */
    private int findEcoRowByName(String name) {
        for (int r = 0; r < ecoModel.getRowCount(); r++) {
            Object cell = ecoModel.getValueAt(r, 0);
            String value = String.valueOf(cell)
                    .replace("\u26A0 CRITICAL! ", "");
            if (value.equals(name)) {
                return r;
            }
        }
        return -1;
    }

    /**
     * Refreshes the global Quest Requests board: every spotted,
     * unspoken NPC across the ENTIRE map - NO location filtering.
     * Entries read "NPC has a Quest Request in Area - Travel there
     * to speak!" (or "speak with them here" for the player's
     * current area), visible from ANY area so the player always
     * knows where to travel next. Multiple NPCs waiting in the same
     * area each get their own entry.
     *
     * @param locs all locations (unused; board data comes from
     *             the world's global sighting state)
     */
    private void refreshRadar(Location[] locs) {
        if (radarModel == null || player == null) {
            return;
        }
        radarModel.clear();
        Location[] boardLocs = new Location[60];
        NonPlayerCharacter[] boardNpcs = new NonPlayerCharacter[60];
        int entries = world.getQuestRequestBoard(player, boardLocs, boardNpcs);
        for (int i = 0; i < entries; i++) {
            Location loc = boardLocs[i];
            NonPlayerCharacter npc = boardNpcs[i];
            String area = loc == null ? "unknown lands" : loc.getName();
            boolean here = loc != null && loc.getId() == currentLocationId;
            String marker = here ? "> " : "  ";
            String action = here
                    ? "speak with them here!"
                    : "Travel there to speak!";
            radarModel.addElement(marker + npc.getName()
                    + " has a Quest Request in " + area + " \u2014 "
                    + action);
        }
        if (radarModel.isEmpty()) {
            radarModel.addElement("  (No spirits spotted - travel and look "
                    + "around)");
        }
    }

    /**
     * Re-layouts the action deck after a visibility change.
     */
    private void revalidateDeck() {
        if (speakCard != null && speakCard.getParent() != null) {
            speakCard.getParent().revalidate();
            speakCard.getParent().repaint();
        }
    }

    /**
     * Returns the eco status badge text for a health value using the
     * four stability bands.
     *
     * @param eco the ecoHealth (0-100)
     * @return "THRIVING", "VULNERABLE", "UNSTABLE", or "CRITICAL"
     */
    private static String ecoBadgeText(int eco) {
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
     * Returns the badge color for a health value using the four
     * stability bands (green / amber / orange / red).
     *
     * @param eco the ecoHealth (0-100)
     * @return the badge color
     */
    private static Color ecoBadgeColor(int eco) {
        if (eco >= 75) {
            return new Color(46, 139, 87);
        }
        if (eco >= 45) {
            return new Color(196, 154, 28);
        }
        if (eco >= 20) {
            return new Color(214, 108, 34);
        }
        return new Color(186, 48, 42);
    }

    /**
     * Short world summary for the turns line: average eco band only
     * (no quest totals).
     *
     * @return e.g. "The wilds: VULNERABLE"
     */
    private String ecoBandSummary() {
        double avg = world.getAverageEcoHealth();
        int whole = (int) Math.round(avg);
        return "The wilds: " + ecoBadgeText(whole);
    }

    /**
     * Travel / explore: pick a location, arrive there (this rolls
     * which NPCs are spotted this visit and gates SPEAK), and log
     * the arrival + sightings + turn outcome as ONE travel event.
     */
    private void doExplore() {
        Location[] locs = world.listLocations();
        if (locs.length == 0) {
            JOptionPane.showMessageDialog(frame, "The world has no locations yet.",
                    "Explore", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String[] names = new String[locs.length];
        for (int i = 0; i < locs.length; i++) {
            names[i] = locs[i].getName() + " (" + locs[i].getBiome() + ", "
                    + ecoBadgeText(locs[i].getEcoHealth()) + " "
                    + locs[i].getEcoHealth() + "/100)";
        }
        Object pick = JOptionPane.showInputDialog(frame, "Travel where?",
                "Explore", JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
        if (pick == null) {
            return;
        }
        for (int i = 0; i < locs.length; i++) {
            if (names[i].equals(pick)) {
                final Location loc = locs[i];
                currentLocationId = loc.getId();
                world.setExplorerLocation(currentLocationId);
                // Fresh visit: clear the spoken-NPC list and roll who
                // is actually spotted on the map this visit. Sightings
                // accumulate onto the global board (visible from
                // anywhere) until spoken to.
                player.resetSpokenNpcs();
                final NonPlayerCharacter[] spotted =
                        world.rollNpcPresence(loc.getId());
                final String sighting = spotted.length == 0
                        ? "No spirits in sight this visit.\n"
                        : "SIGHTING! You spot " + npcNameList(spotted)
                        + (spotted.length == 1 ? " here" : " here") + ".\n";
                // One combined log entry: arrival + sightings + turn.
                guarded("EXPLORE", () -> "You travel to " + loc.getName() + ".\n"
                        + loc.getFormattedCard() + "\n"
                        + sighting
                        + world.triggerTurnEvent(player), result -> {
                    refreshExplorerUi();
                });
                return;
            }
        }
    }

    /**
     * Train a random stat (with 20% failure chance in backend).
     */
    private void doTrain() {
        guarded("TRAIN", () -> world.trainStat(player), result -> {
            refreshExplorerUi();
            showNarrationDialog("Training", result);
        });
    }

    /**
     * Talk to an NPC for the AI in-character hint (reveals quests).
     * Only offered for spotted, UNspoken NPCs at the explorer's
     * CURRENT location - the player must travel there first, and
     * each NPC can be talked to once per visit.
     */
    private void doTalk() {
        if (currentLocationId <= 0 || world.getLocation(currentLocationId) == null) {
            JOptionPane.showMessageDialog(frame,
                    "You are resting at camp. Travel to a wild location to meet "
                    + "its spirits.",
                    "Speak", JOptionPane.WARNING_MESSAGE);
            return;
        }
        // Only NPCs spotted this visit AND not yet spoken to.
        NonPlayerCharacter[] ready =
                world.getReadyNpcs(player, currentLocationId);
        if (ready.length == 0) {
            JOptionPane.showMessageDialog(frame,
                    "Nobody new to talk to here. Explore again - spirits come "
                    + "and go.",
                    "Speak", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String[] names = new String[ready.length];
        for (int i = 0; i < ready.length; i++) {
            // Clean display name: never doubles the role title.
            names[i] = ready[i].getDisplayName();
        }
        Object pick = ready.length == 1 ? names[0]
                : JOptionPane.showInputDialog(frame, "Talk to whom?",
                        "Speak with the Spirits", JOptionPane.QUESTION_MESSAGE,
                        null, names, names[0]);
        if (pick == null) {
            return;
        }
        for (int i = 0; i < ready.length; i++) {
            if (names[i].equals(pick)) {
                final NonPlayerCharacter npc = ready[i];
                guarded("SPEAK", () -> world.talkToNpc(player, npc.getId()), result -> {
                    refreshExplorerUi();
                    // One log entry happens centrally in runAction;
                    // the popup shows the same text in a bounded
                    // scrollable area.
                    showNarrationDialog(npc.getName() + " speaks", result);
                });
                return;
            }
        }
    }

    /**
     * Attempt a discovered quest.
     */
    /**
     * Attempt a discovered quest. Quests are LOCATION-LOCKED: only
     * quests whose target area matches the player's current area
     * are offered; quests elsewhere are listed with a clear
     * "Travel to X" hint so the player knows where to go. The
     * backend re-validates the lock and throws
     * GameValidationException on any mismatch.
     */
    private void doAttemptQuest() {
        Quest[] quests = world.listQuests();
        // Collect discovered, open quests split by location match.
        int here = 0;
        int elsewhere = 0;
        Location current = currentLocationId > 0
                ? world.getLocation(currentLocationId) : null;
        for (int i = 0; i < quests.length; i++) {
            Quest q = quests[i];
            if (q.isCompleted() || !player.hasDiscovered(q.getQuestId())) {
                continue;
            }
            Location target = world.getLocation(q.getLocationId());
            boolean atTarget = current != null && target != null
                    && current.getName().trim().equalsIgnoreCase(
                            target.getName().trim());
            if (atTarget) {
                here++;
            } else {
                elsewhere++;
            }
        }
        if (here + elsewhere == 0) {
            JOptionPane.showMessageDialog(frame,
                    "You know no quests yet.\nTravel and talk to the NPC spirits - "
                            + "they will tell you what the land needs.",
                    "Attempt Quest", JOptionPane.WARNING_MESSAGE);
            return;
        }
        // Attemptable list (current area only), each labelled with
        // its location and exact skill requirement.
        String[] names = new String[here];
        int filled = 0;
        for (int i = 0; i < quests.length; i++) {
            Quest q = quests[i];
            if (q.isCompleted() || !player.hasDiscovered(q.getQuestId())) {
                continue;
            }
            Location target = world.getLocation(q.getLocationId());
            boolean atTarget = current != null && target != null
                    && current.getName().trim().equalsIgnoreCase(
                            target.getName().trim());
            if (atTarget) {
                names[filled] = "#" + q.getQuestId() + " " + q.getTitle()
                        + " [Location: " + target.getName() + "] [Requires: "
                        + q.statDisplayName() + " >= " + q.getDifficulty() + "]";
                filled++;
            }
        }
        if (here == 0) {
            // Nothing attemptable here: show where to travel.
            StringBuilder away = new StringBuilder();
            for (int i = 0; i < quests.length && elsewhere > 0; i++) {
                Quest q = quests[i];
                if (q.isCompleted() || !player.hasDiscovered(q.getQuestId())) {
                    continue;
                }
                Location target = world.getLocation(q.getLocationId());
                if (target != null) {
                    away.append("\n  - Travel to ").append(target.getName())
                        .append(" for '").append(q.getTitle()).append('\'');
                }
            }
            JOptionPane.showMessageDialog(frame,
                    "No quests can be attempted from your current area"
                    + (current == null ? "" : " (" + current.getName() + ")")
                    + ".\nQuests are location-locked!" + away,
                    "Attempt Quest", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Object pick = here == 1 ? names[0]
                : JOptionPane.showInputDialog(frame, "Attempt which quest?",
                        "Attempt Quest", JOptionPane.QUESTION_MESSAGE,
                        null, names, names[0]);
        if (pick == null) {
            return;
        }
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(pick)) {
                final int id = Integer.parseInt(names[i].substring(1, names[i].indexOf(' ')));
                guarded("ATTEMPT QUEST", () -> world.attemptQuest(player, world.findQuestById(id))
                        + "\n" + world.triggerTurnEvent(player), result -> {
                            refreshExplorerUi();
                            showNarrationDialog("Quest Outcome", result);
                        });
                return;
            }
        }
    }

    /**
     * Rest at a healthy location.
     */
    /**
     * CAMP: a quick field camp at the CURRENT spot for +18 energy -
     * available anywhere, no ecoHealth requirement. The lighter
     * alternative to a full REST.
     */
    private void doCamp() {
        guarded("CAMP", () -> world.campAtLocation(player), result -> {
            refreshExplorerUi();
            showNarrationDialog("Quick Camp", result);
        });
    }

    /**
     * REST: a full +40 energy recovery, possible ONLY at the exact
     * location the explorer currently stands in (and only if that
     * location is healthy enough). The picker is therefore not a
     * world-wide list - it restates the current area.
     */
    private void doRest() {
        if (currentLocationId <= 0 || world.getLocation(currentLocationId) == null) {
            JOptionPane.showMessageDialog(frame,
                    "You are standing nowhere. Travel to a location first - "
                    + "or use CAMP for a quick boost.",
                    "Rest", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Location here = world.getLocation(currentLocationId);
        if (!here.canRest()) {
            JOptionPane.showMessageDialog(frame,
                    here.getName() + " is too wounded for a full rest "
                    + "(needs ecoHealth >= 60, it has " + here.getEcoHealth()
                    + ").\nHeal it with quests - or CAMP here for a quick +"
                    + WorldManager.CAMP_ENERGY_RECOVERY + " boost.",
                    "Rest", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(frame,
                "Full rest at your current area, " + here.getName() + "?\n"
                + "Energy +" + WorldManager.REST_ENERGY_RECOVERY
                + " (you have " + player.getEnergy() + "/"
                + player.getMaxEnergy() + ").",
                "Rest +" + WorldManager.REST_ENERGY_RECOVERY,
                JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        guarded("REST", () -> world.restAtLocation(player, here.getId()), result -> {
            refreshExplorerUi();
        });
    }

    /**
     * Shows a long narration/event text in a properly bounded modal
     * dialog: a wrapping read-only JTextArea inside a JScrollPane
     * capped at 520x320, so text of any length always fits the
     * screen with scrolling instead of overflowing.
     *
     * @param title dialog title
     * @param text  the narration/event text
     */
    private void showNarrationDialog(String title, String text) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font("Serif", Font.PLAIN, 13));
        area.setBackground(new Color(252, 251, 247));
        area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        area.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setPreferredSize(new Dimension(
                Math.min(520, Math.max(320, 340)),
                Math.min(320, Math.max(160, 200))));
        JOptionPane.showMessageDialog(frame, scroll, title,
                JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Shows the world map dialog: a scrollable list of location
     * cards, each with its lore, ecoHealth bar, and a color-coded
     * status badge (THRIVING/VULNERABLE/UNSTABLE/CRITICAL).
     */
    private void doWorldMap() {
        Location[] locs = world.listLocations();
        if (locs.length == 0) {
            JOptionPane.showMessageDialog(frame, "The world has no locations yet.");
            return;
        }
        JPanel map = new JPanel();
        map.setLayout(new javax.swing.BoxLayout(map, javax.swing.BoxLayout.Y_AXIS));
        map.setBackground(new Color(250, 248, 240));
        for (int i = 0; i < locs.length; i++) {
            final Location loc = locs[i];
            boolean critical = loc.getEcoHealth() <= 25;
            String title = loc.getName() + "  -  " + loc.getBiome()
                    + (critical ? "  \u26A0 CRITICAL!" : "");
            JPanel card = new JPanel(new BorderLayout(6, 2));
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createTitledBorder(title),
                    BorderFactory.createEmptyBorder(4, 8, 4, 8)));
            if (critical) {
                card.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(new Color(186, 48, 42), 2),
                        card.getBorder()));
            }
            JTextArea lore = new JTextArea(loc.getDescription());
            lore.setLineWrap(true);
            lore.setWrapStyleWord(true);
            lore.setEditable(false);
            lore.setBackground(card.getBackground());
            lore.setFont(new Font("SansSerif", Font.PLAIN, 12));
            // Status badge + bar row (with a red CRITICAL warning
            // marker on the badge when ecoHealth <= 25).
            JPanel statusRow = new JPanel(new BorderLayout(6, 2));
            statusRow.setBackground(card.getBackground());
            JLabel badge = new JLabel((critical ? "\u26A0 " : "")
                    + ecoBadgeText(loc.getEcoHealth()) + " ");
            badge.setOpaque(true);
            badge.setBackground(ecoBadgeColor(loc.getEcoHealth()));
            badge.setForeground(Color.WHITE);
            badge.setFont(new Font("SansSerif", Font.BOLD, 11));
            badge.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
            statusRow.add(badge, BorderLayout.WEST);
            JProgressBar bar = new JProgressBar(0, 100);
            bar.setStringPainted(true);
            bar.setString("ecoHealth " + loc.getEcoHealth() + "/100");
            styleEcoBar(bar, loc.getEcoHealth());
            statusRow.add(bar, BorderLayout.CENTER);
            card.add(lore, BorderLayout.CENTER);
            card.add(statusRow, BorderLayout.SOUTH);
            card.setMaximumSize(new Dimension(560, 130));
            map.add(card);
        }
        JScrollPane mapScroll = new JScrollPane(map);
        mapScroll.setPreferredSize(new Dimension(580, 330));
        JOptionPane.showMessageDialog(frame, mapScroll,
                "World Map & EcoHealth", JOptionPane.PLAIN_MESSAGE);
    }

    /**
     * Concludes the adventure (via the ending dialog).
     */
    private void doConclude() {
        endingShown = true;
        guarded("CONCLUDE", () -> world.concludeAdventure(player, fileManager),
                result -> showEndingDialog(result));
    }

    /**
     * Shows the campaign ending dialog with the illustrated scene
     * matching the dynamic ending class (utopia / hopeful / fragile
     * / collapse) and export button.
     *
     * @param reportText the full ending report text
     */
    private void showEndingDialog(String reportText) {
        // Ending class: 0 utopia, 1 hopeful, 2 fragile, 3 collapse.
        int endingClass = world.getEndingClass(player == null
                ? 0 : player.getEnergy());
        int scene;
        String banner;
        if (endingClass == 0) {
            scene = SceneArtPanel.SCENE_ENDING_UTOPIA;
            banner = "True Guardian - The Wilds Made Whole";
        } else if (endingClass == 1) {
            scene = SceneArtPanel.SCENE_ENDING_GOOD;
            banner = "Hopeful Restoration";
        } else if (endingClass == 2) {
            scene = SceneArtPanel.SCENE_ENDING_GOOD;
            banner = "Fragile Balance";
        } else {
            scene = SceneArtPanel.SCENE_ENDING_COLLAPSE;
            banner = "Ecological Collapse";
        }
        final JDialog dialog = new JDialog(frame, "The Adventure Ends", true);
        dialog.setLayout(new BorderLayout(0, 6));
        dialog.add(new SceneArtPanel(scene, banner), BorderLayout.NORTH);

        JTextArea text = new JTextArea(reportText);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(new Font("Serif", Font.PLAIN, 13));
        text.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        text.setCaretPosition(0);
        JScrollPane textScroll = new JScrollPane(text);
        textScroll.setPreferredSize(new Dimension(600, 300));
        dialog.add(textScroll, BorderLayout.CENTER);

        JPanel south = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 6));
        JButton export = new JButton("Export Ending Report");
        export.addActionListener(e -> {
            boolean ok = fileManager.exportCampaignEndingReport(reportText);
            JOptionPane.showMessageDialog(dialog, ok
                    ? "Saved to data/campaign_ending_report.txt"
                    : "Could not save the report.",
                    "Export", ok ? JOptionPane.INFORMATION_MESSAGE
                            : JOptionPane.ERROR_MESSAGE);
        });
        JButton close = new JButton("Return to Login");
        close.addActionListener(e -> {
            fileManager.saveAll(world);
            dialog.dispose();
            showScreen("LOGIN");
        });
        south.add(export);
        south.add(close);
        dialog.add(south, BorderLayout.SOUTH);

        dialog.setSize(720, 560);
        dialog.setLocationRelativeTo(frame);
        dialog.setVisible(true);
    }

    // ------------------------------------------------------------------
    // Storyteller dashboard
    // ------------------------------------------------------------------

    // Storyteller widgets.
    private JTable locTable;
    private DefaultTableModel locModel;
    private JTable npcTable;
    private DefaultTableModel npcModel;
    private JTable stQuestTable;
    private DefaultTableModel stQuestModel;
    private JLabel stStatsLabel;

    /**
     * Builds the Storyteller (admin) dashboard: world tables, entry
     * forms, AI quest idea generator, stats, and report export.
     *
     * @return the panel
     */
    private JPanel buildStorytellerScreen() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBackground(new Color(250, 248, 240));

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(84, 60, 34));
        JLabel title = new JLabel("Storyteller Workshop");
        title.setFont(new Font("Serif", Font.BOLD, 22));
        title.setForeground(Color.WHITE);
        title.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        header.add(title, BorderLayout.WEST);
        JButton logout = new JButton("Save & Logout");
        logout.addActionListener(e -> {
            fileManager.saveAll(world);
            showScreen("LOGIN");
        });
        JPanel logoutWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        logoutWrap.setBackground(new Color(84, 60, 34));
        logoutWrap.add(logout);
        header.add(logoutWrap, BorderLayout.EAST);
        panel.add(header, BorderLayout.NORTH);

        // Left: tables.
        JPanel left = new JPanel();
        left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.Y_AXIS));
        left.setBackground(new Color(250, 248, 240));

        locModel = new DefaultTableModel(
                new Object[] { "#", "Name", "Region", "Biome", "Eco", "Status" }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        locTable = new JTable(locModel);
        locTable.setRowHeight(22);
        locTable.getColumnModel().getColumn(4).setCellRenderer(new EcoCellRenderer());
        locTable.getColumnModel().getColumn(5).setCellRenderer(new EcoCellRenderer());
        locTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        left.add(tableCard("Locations", locTable, 150));

        npcModel = new DefaultTableModel(new Object[] { "#", "Name", "Role", "Home" }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        npcTable = new JTable(npcModel);
        npcTable.setRowHeight(22);
        npcTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        left.add(tableCard("NPCs", npcTable, 120));

        stQuestModel = new DefaultTableModel(
                new Object[] { "#", "Title", "Tests", "Diff", "Eco+", "XP", "Done" }, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        stQuestTable = new JTable(stQuestModel);
        stQuestTable.setRowHeight(22);
        stQuestTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        left.add(tableCard("Quests", stQuestTable, 130));

        // Right: forms.
        JPanel right = new JPanel();
        right.setLayout(new javax.swing.BoxLayout(right, javax.swing.BoxLayout.Y_AXIS));
        right.setBackground(new Color(250, 248, 240));
        right.add(buildLocationForm());
        right.add(buildNpcForm());
        right.add(buildQuestForm());

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.5);
        panel.add(split, BorderLayout.CENTER);

        // Bottom: stats + actions.
        JPanel south = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 6));
        south.setBackground(new Color(250, 248, 240));
        stStatsLabel = new JLabel();
        stStatsLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        stStatsLabel.setForeground(new Color(34, 84, 54));
        south.add(stStatsLabel);
        south.add(Box.createHorizontalStrut(18));
        JButton ideaButton = new JButton("AI Quest Idea");
        ideaButton.addActionListener(e -> doQuestIdea());
        south.add(ideaButton);
        JButton deleteButton = new JButton("Delete Lore Entry");
        deleteButton.addActionListener(e -> doDeleteLore());
        south.add(deleteButton);
        JButton reportButton = new JButton("Export World Impact Report");
        reportButton.setBackground(new Color(46, 139, 87));
        reportButton.setForeground(Color.WHITE);
        reportButton.addActionListener(e -> {
            boolean ok = fileManager.exportWorldImpactReport(world);
            if (ok) {
                JOptionPane.showMessageDialog(frame,
                        "Report saved to data/world_impact_report.txt",
                        "Export", JOptionPane.INFORMATION_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(frame, "Export failed.",
                        "Export", JOptionPane.ERROR_MESSAGE);
            }
        });
        south.add(reportButton);
        panel.add(south, BorderLayout.SOUTH);
        return panel;
    }

    /**
     * Wraps a table in a titled, scrollable card with fixed height.
     *
     * @param title  card title
     * @param table  the table
     * @param height preferred height
     * @return the card panel
     */
    private JPanel tableCard(String title, JTable table, int height) {
        JPanel card = new JPanel(new BorderLayout(4, 4));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(title),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(360, height));
        card.add(scroll, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, height + 40));
        return card;
    }

    /**
     * Builds the Add Location form card.
     *
     * @return the panel
     */
    private JPanel buildLocationForm() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Add Location"),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        // Text fields with proper column widths; weightx + HORIZONTAL
        // fill so they stretch to the full panel width and never
        // squish to zero.
        final JTextField nameF = new JTextField(16);
        final JTextField regionF = new JTextField(16);
        final JTextField biomeF = new JTextField(16);
        final JTextField ecoF = new JTextField(6);
        final JTextArea descF = new JTextArea(3, 16);
        descF.setLineWrap(true);
        descF.setWrapStyleWord(true);
        addFormRow(card, "Name:", nameF, 0);
        addFormRow(card, "Region:", regionF, 1);
        addFormRow(card, "Biome:", biomeF, 2);
        addFormRow(card, "EcoHealth 0-100:", ecoF, 3);
        // Lore: label + bounded scrollable area, full width.
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 4;
        gc.anchor = GridBagConstraints.NORTHWEST;
        gc.insets = new Insets(4, 4, 4, 4);
        card.add(new JLabel("Lore:"), gc);
        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = 4;
        gc.weightx = 1.0;
        gc.weighty = 1.0;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(4, 4, 4, 4);
        JScrollPane descScroll = new JScrollPane(descF);
        descScroll.setPreferredSize(new Dimension(220, 60));
        card.add(descScroll, gc);
        JButton add = new JButton("Create Location");
        add.addActionListener(e -> {
            try {
                String name = requireText(nameF.getText(), "Name");
                String region = requireText(regionF.getText(), "Region");
                String biome = requireText(biomeF.getText(), "Biome");
                int eco = requireInt(ecoF.getText(), "EcoHealth", 0, 100);
                String desc = descF.getText().trim();
                if (desc.isEmpty()) {
                    desc = "A quiet corner of the wilds awaiting its story.";
                }
                Location loc = new Location(world.getElementCount() + 1, name,
                        region, desc, biome, eco);
                if (world.addElement(loc)) {
                    fileManager.saveAll(world);
                    refreshStorytellerTables();
                    JOptionPane.showMessageDialog(frame, "Location '" + name + "' created.");
                    nameF.setText("");
                    regionF.setText("");
                    biomeF.setText("");
                    ecoF.setText("");
                    descF.setText("");
                } else {
                    throw new GameValidationException("The world's lore is full.");
                }
            } catch (GameValidationException gve) {
                JOptionPane.showMessageDialog(frame, gve.getMessage(),
                        "Invalid input", JOptionPane.WARNING_MESSAGE);
            }
        });
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 5;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.CENTER;
        gc.insets = new Insets(6, 4, 4, 4);
        card.add(add, gc);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 280));
        return card;
    }

    /**
     * Builds the Add NPC form card.
     *
     * @return the panel
     */
    private JPanel buildNpcForm() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Add NPC"),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        final JTextField nameF = new JTextField(12);
        final JTextField roleF = new JTextField(12);
        final JTextField persF = new JTextField(12);
        final JTextField homeF = new JTextField(4);
        addFormRow(card, "Name:", nameF, 0);
        addFormRow(card, "Role title:", roleF, 1);
        addFormRow(card, "Personality:", persF, 2);
        addFormRow(card, "Home location id:", homeF, 3);
        JButton add = new JButton("Create NPC");
        add.addActionListener(e -> {
            try {
                String name = requireText(nameF.getText(), "Name");
                String role = requireText(roleF.getText(), "Role title");
                String pers = persF.getText().trim();
                if (pers.isEmpty()) {
                    pers = "Wise and gentle";
                }
                int home = requireInt(homeF.getText(), "Home location id", 1,
                        Math.max(1, world.getElementCount()));
                if (world.getLocation(home) == null) {
                    throw new GameValidationException(
                            "No location with id " + home + " exists.");
                }
                NonPlayerCharacter npc = new NonPlayerCharacter(
                        world.getElementCount() + 1, name,
                        world.getLocation(home).getRegion(),
                        "A keeper of old stories.", role, pers, home);
                if (world.addElement(npc)) {
                    fileManager.saveAll(world);
                    refreshStorytellerTables();
                    JOptionPane.showMessageDialog(frame, "NPC '" + name + "' created.");
                    nameF.setText("");
                    roleF.setText("");
                    persF.setText("");
                    homeF.setText("");
                } else {
                    throw new GameValidationException("The world's lore is full.");
                }
            } catch (GameValidationException gve) {
                JOptionPane.showMessageDialog(frame, gve.getMessage(),
                        "Invalid input", JOptionPane.WARNING_MESSAGE);
            }
        });
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 4;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.CENTER;
        card.add(add, gc);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 220));
        return card;
    }

    /**
     * Builds the Create Quest form card.
     *
     * @return the panel
     */
    private JPanel buildQuestForm() {
        JPanel card = new JPanel(new GridBagLayout());
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Create Stat-Check Quest"),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        final JTextField titleF = new JTextField(12);
        final JTextField locF = new JTextField(4);
        final JTextField diffF = new JTextField(4);
        final JTextField ecoF = new JTextField(4);
        final JTextField xpF = new JTextField(4);
        final JTextField penF = new JTextField(4);
        final javax.swing.JComboBox<String> statBox = new javax.swing.JComboBox<>(
                new String[] { "STR", "WIS", "AGI", "LCK" });
        addFormRow(card, "Title:", titleF, 0);
        addFormRow(card, "Location id:", locF, 1);
        addFormRow(card, "Skill Check (STR/WIS/AGI/LCK):", statBox, 2);
        addFormRow(card, "Difficulty 1-12:", diffF, 3);
        addFormRow(card, "Eco reward 1-40:", ecoF, 4);
        addFormRow(card, "XP reward 1-5:", xpF, 5);
        addFormRow(card, "Energy penalty 0-30:", penF, 6);
        JButton add = new JButton("Create Quest");
        add.addActionListener(e -> {
            try {
                String title = requireText(titleF.getText(), "Title");
                int locId = requireInt(locF.getText(), "Location id", 1,
                        Math.max(1, world.getElementCount()));
                if (world.getLocation(locId) == null) {
                    throw new GameValidationException(
                            "No location with id " + locId + " exists.");
                }
                int diff = requireInt(diffF.getText(), "Difficulty", 1, 12);
                int eco = requireInt(ecoF.getText(), "Eco reward", 1, 40);
                int xp = requireInt(xpF.getText(), "XP reward", 1, 5);
                int pen = requireInt(penF.getText(), "Energy penalty", 0, 30);
                Quest quest = new Quest(world.getQuestCount() + 1, title, locId,
                        (String) statBox.getSelectedItem(), diff, eco, xp, pen, false);
                if (world.addQuest(quest)) {
                    fileManager.saveAll(world);
                    refreshStorytellerTables();
                    JOptionPane.showMessageDialog(frame, "Quest '" + title + "' created.");
                    titleF.setText("");
                    locF.setText("");
                    diffF.setText("");
                    ecoF.setText("");
                    xpF.setText("");
                    penF.setText("");
                } else {
                    throw new GameValidationException("The quest ledger is full.");
                }
            } catch (GameValidationException gve) {
                JOptionPane.showMessageDialog(frame, gve.getMessage(),
                        "Invalid input", JOptionPane.WARNING_MESSAGE);
            }
        });
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 7;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.CENTER;
        card.add(add, gc);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 300));
        return card;
    }

    /**
     * Validates that a text field is non-empty (throws
     * GameValidationException otherwise).
     *
     * @param value the raw field text
     * @param field the field name for the message
     * @return the trimmed value
     * @throws GameValidationException when empty or containing '|'
     */
    private String requireText(String value, String field)
            throws GameValidationException {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new GameValidationException(field + " cannot be empty.");
        }
        if (trimmed.indexOf('|') >= 0) {
            throw new GameValidationException(
                    field + " must not contain the '|' character.");
        }
        return trimmed;
    }

    /**
     * Validates and parses an int field within a range.
     *
     * @param value the raw field text
     * @param field the field name for the message
     * @param min   minimum allowed value
     * @param max   maximum allowed value
     * @return the parsed int
     * @throws GameValidationException when invalid or out of range
     */
    private int requireInt(String value, String field, int min, int max)
            throws GameValidationException {
        String trimmed = value == null ? "" : value.trim();
        int parsed;
        try {
            parsed = Integer.parseInt(trimmed);
        } catch (NumberFormatException nfe) {
            throw new GameValidationException(
                    field + " must be a number (got '" + trimmed + "').");
        }
        if (parsed < min || parsed > max) {
            throw new GameValidationException(
                    field + " must be between " + min + " and " + max + ".");
        }
        return parsed;
    }

    /**
     * Refreshes all storyteller tables and the stats line.
     */
    private void refreshStorytellerTables() {
        locModel.setRowCount(0);
        Location[] locs = world.listLocations();
        for (int i = 0; i < locs.length; i++) {
            locModel.addRow(new Object[] { locs[i].getId(), locs[i].getName(),
                    locs[i].getRegion(), locs[i].getBiome(), locs[i].getEcoHealth(),
                    ecoBadgeText(locs[i].getEcoHealth()) });
        }
        npcModel.setRowCount(0);
        NonPlayerCharacter[] npcs = world.listNpcs();
        for (int i = 0; i < npcs.length; i++) {
            npcModel.addRow(new Object[] { npcs[i].getId(), npcs[i].getName(),
                    npcs[i].getRoleTitle(), world.getLocationName(npcs[i].getLocationId()) });
        }
        stQuestModel.setRowCount(0);
        Quest[] quests = world.listQuests();
        for (int i = 0; i < quests.length; i++) {
            stQuestModel.addRow(new Object[] { quests[i].getQuestId(),
                    quests[i].getTitle(), quests[i].statDisplayName(),
                    quests[i].getDifficulty(), quests[i].getEcoReward(),
                    quests[i].getXpReward(), quests[i].isCompleted() ? "yes" : "-" });
        }
        if (stStatsLabel != null) {
            stStatsLabel.setText(world.getWorldSummary());
        }
    }

    /**
     * AI quest idea generator: asks the backend for an idea, parses
     * it, and offers to create the quest with one click.
     */
    private void doQuestIdea() {
        Location[] locs = world.listLocations();
        if (locs.length == 0) {
            JOptionPane.showMessageDialog(frame, "Add a Location first.");
            return;
        }
        String[] names = new String[locs.length];
        for (int i = 0; i < locs.length; i++) {
            names[i] = locs[i].getName();
        }
        Object pick = JOptionPane.showInputDialog(frame, "Generate an idea for which location?",
                "AI Quest Idea", JOptionPane.QUESTION_MESSAGE, null, names, names[0]);
        if (pick == null) {
            return;
        }
        Location target = null;
        for (int i = 0; i < locs.length; i++) {
            if (locs[i].getName().equals(pick)) {
                target = locs[i];
                break;
            }
        }
        if (target == null) {
            return;
        }
        final Location loc = target;
        guarded("AI QUEST IDEA", () -> world.generateQuestIdea(loc), idea -> {
            String[] parsed = parseQuestIdea(idea);
            if (parsed == null) {
                showNarrationDialog("AI Quest Idea", "The spirits whisper:\n" + idea);
                return;
            }
            int create = JOptionPane.showConfirmDialog(frame,
                    "Idea: " + parsed[0] + "\nStat: " + parsed[1]
                            + "\nDifficulty: " + parsed[2]
                            + "\n\nCreate this quest at " + loc.getName() + "?",
                    "AI Quest Idea", JOptionPane.YES_NO_OPTION);
            if (create == JOptionPane.YES_OPTION) {
                try {
                    Quest quest = new Quest(world.getQuestCount() + 1, parsed[0],
                            loc.getId(), parsed[1],
                            Integer.parseInt(parsed[2]), 20, 2, 12, false);
                    if (world.addQuest(quest)) {
                        fileManager.saveAll(world);
                        refreshStorytellerTables();
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(frame, "Could not create: "
                            + ex.getMessage());
                }
            }
        });
    }

    /**
     * Parses an AI quest idea line of the form title|STAT|difficulty.
     *
     * @param idea the raw idea text
     * @return {title, stat, difficulty} or null if unparseable
     */
    private String[] parseQuestIdea(String idea) {
        if (idea == null) {
            return null;
        }
        String trimmed = idea.trim();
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
        difficulty = Math.max(1, Math.min(12, difficulty));
        if (title.isEmpty() || title.length() > 70) {
            return null;
        }
        return new String[] { title, stat, String.valueOf(difficulty) };
    }

    /**
     * Deletes the selected lore entry (location cascade included).
     */
    private void doDeleteLore() {
        int[] ids = new int[2];
        Object[] options = { "Location", "NPC" };
        int kind = JOptionPane.showOptionDialog(frame, "Delete which kind of entry?",
                "Delete Lore", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                null, options, options[0]);
        JTable table = kind == 0 ? locTable : npcTable;
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(frame, "Select a row in the table first.");
            return;
        }
        int id = (int) table.getValueAt(row, 0);
        String result = world.deleteElementById(id);
        if (result == null) {
            JOptionPane.showMessageDialog(frame, "No entry with id " + id + " exists.");
            return;
        }
        fileManager.saveAll(world);
        refreshStorytellerTables();
        JOptionPane.showMessageDialog(frame, result);
    }

    // ------------------------------------------------------------------
    // Menu bar
    // ------------------------------------------------------------------

    /**
     * Builds the application menu bar (save, about).
     *
     * @return the menu bar
     */
    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();
        JMenu game = new JMenu("Game");
        JMenuItem save = new JMenuItem("Save World");
        save.addActionListener(e -> {
            fileManager.saveAll(world);
            JOptionPane.showMessageDialog(frame, "World saved to data/.");
        });
        JMenuItem exit = new JMenuItem("Exit");
        exit.addActionListener(e -> exitGame());
        game.add(save);
        game.add(exit);
        bar.add(game);

        // Stats passive guide: a compact button/menu right next to
        // Help summarising the 4 stats and their exact passives.
        JMenu stats = new JMenu("Stats");
        JMenuItem guide = new JMenuItem("Stats & Passives Guide");
        guide.addActionListener(e -> showStatsGuide());
        stats.add(guide);
        bar.add(stats);

        JMenu help = new JMenu("Help");
        JMenuItem about = new JMenuItem("About");
        about.addActionListener(e -> JOptionPane.showMessageDialog(frame,
                "Guardians of the Wilds: Eco-Quest RPG\n"
                        + "UN SDG 4 (Education) | SDG 13 (Climate) | SDG 15 (Life on Land)\n\n"
                        + "Swing GUI on a pure Java SE backend:\n"
                        + "plain arrays, .txt persistence, ILMU AI narration\n"
                        + "with full offline fallback.",
                "About", JOptionPane.INFORMATION_MESSAGE));
        help.add(about);
        bar.add(help);
        return bar;
    }

    /**
     * Shows the Stats & Passives guide: a clean, well-formatted
     * popup summarising all 4 stats and their exact gameplay
     * passives (Strength, Wisdom, Agility, Luck).
     */
    private void showStatsGuide() {
        StringBuilder sb = new StringBuilder();
        sb.append("STATS & PASSIVES GUIDE\n");
        sb.append("======================\n\n");
        sb.append("STRENGTH\n");
        sb.append("  Boosts Strength skill-check rolls and physical\n");
        sb.append("  quest success (heavy work: clearing, planting).\n\n");
        sb.append("WISDOM\n");
        sb.append("  Boosts Wisdom checks and reduces ecoHealth damage\n");
        sb.append("  from negative environmental events (-1 damage per\n");
        sb.append("  2 Wisdom, at least 1 always gets through).\n\n");
        sb.append("AGILITY\n");
        sb.append("  Boosts Agility checks and grants a capped chance\n");
        sb.append("  to dodge negative stat/energy hazards (3% per\n");
        sb.append("  point, max 40% - never full immunity).\n\n");
        sb.append("LUCK\n");
        sb.append("  Adds bonus roll points across skill checks and\n");
        sb.append("  improves favorable turn outcomes (better training\n");
        sb.append("  success and quest rolls).\n\n");
        sb.append("All stats train up to 10. Completing a quest\n");
        sb.append("permanently raises the stat it tested by +1!");
        JTextArea area = new JTextArea(sb.toString());
        area.setEditable(false);
        area.setCaretPosition(0);
        area.setFont(new Font("Monospaced", Font.PLAIN, 13));
        area.setBackground(new Color(252, 251, 247));
        area.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JScrollPane scroll = new JScrollPane(area);
        scroll.setPreferredSize(new Dimension(460, 340));
        JOptionPane.showMessageDialog(frame, scroll,
                "Stats & Passives Guide", JOptionPane.INFORMATION_MESSAGE);
    }

}
