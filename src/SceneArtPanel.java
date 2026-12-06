/**
 * SceneArtPanel.java
 *
 * A custom Swing panel that renders the illustrated scenes of the
 * game. For each scene (intro banner, good ending, bad ending) it
 * first tries to load an external PNG from the assets/ folder
 * (assets/intro.png, assets/ending_good.png, assets/ending_bad.png);
 * if the file is missing or unreadable, it paints a rich
 * Graphics2D-illustrated eco-fantasy landscape directly in Java, so
 * the screen always displays a finished scene with zero external
 * dependencies.
 *
 * The painted fallbacks are deterministic (seeded Random) so they
 * look identical every launch and never flicker.
 *
 * @author Guardians of the Wilds
 */

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;
import javax.swing.JPanel;

public class SceneArtPanel extends JPanel {

    /** Scene identifiers. */
    public static final int SCENE_INTRO = 0;
    public static final int SCENE_ENDING_GOOD = 1;
    public static final int SCENE_ENDING_BAD = 2;
    /** True Guardian (utopia) ending - golden thriving world. */
    public static final int SCENE_ENDING_UTOPIA = 3;
    /** Ecological Collapse ending - scorched, grey, dead world. */
    public static final int SCENE_ENDING_COLLAPSE = 4;

    /** Which scene this panel renders. */
    private final int scene;

    /** Preferred painting size. */
    private static final int ART_W = 640;
    private static final int ART_H = 280;

    /** The loaded PNG, or null when falling back to painting. */
    private BufferedImage loadedImage;

    /** Title text drawn on the scene. */
    private final String title;

    /**
     * Creates a scene panel.
     *
     * @param scene SCENE_INTRO, SCENE_ENDING_GOOD, or SCENE_ENDING_BAD
     * @param title short title drawn over the art
     */
    public SceneArtPanel(int scene, String title) {
        this.scene = scene;
        this.title = title;
        setPreferredSize(new Dimension(ART_W, ART_H));
        loadedImage = tryLoadPng(assetPathFor(scene));
    }

    /**
     * Maps a scene constant to its asset file path.
     *
     * @param scene the scene constant
     * @return the relative path of the PNG asset
     */
    private static String assetPathFor(int scene) {
        if (scene == SCENE_ENDING_GOOD) {
            return "assets/ending_good.png";
        }
        if (scene == SCENE_ENDING_BAD) {
            return "assets/ending_bad.png";
        }
        if (scene == SCENE_ENDING_UTOPIA) {
            return "assets/ending_utopia.png";
        }
        if (scene == SCENE_ENDING_COLLAPSE) {
            return "assets/ending_collapse.png";
        }
        return "assets/intro.png";
    }

    /**
     * Best-effort PNG loader; returns null (painting fallback) when
     * the asset does not exist or cannot be decoded.
     *
     * @param path the asset path
     * @return the image, or null
     */
    private static BufferedImage tryLoadPng(String path) {
        try {
            File file = new File(path);
            if (!file.exists() || !file.isFile()) {
                return null;
            }
            return ImageIO.read(file);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Paints the scene: the loaded PNG scaled to fit, or the
     * hand-drawn Graphics2D landscape fallback.
     *
     * @param g the graphics context
     */
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (loadedImage != null) {
                g2.drawImage(loadedImage, 0, 0, w, h, this);
                drawTitle(g2, w);
            } else {
                if (scene == SCENE_ENDING_GOOD) {
                    paintGoodEnding(g2, w, h);
                } else if (scene == SCENE_ENDING_BAD) {
                    paintBadEnding(g2, w, h);
                } else if (scene == SCENE_ENDING_UTOPIA) {
                    paintUtopiaEnding(g2, w, h);
                } else if (scene == SCENE_ENDING_COLLAPSE) {
                    paintCollapseEnding(g2, w, h);
                } else {
                    paintIntro(g2, w, h);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    /**
     * Draws the title banner text over the scene.
     *
     * @param g2 the graphics context
     * @param w  panel width
     */
    private void drawTitle(Graphics2D g2, int w) {
        if (title == null || title.isEmpty()) {
            return;
        }
        g2.setFont(new Font("Serif", Font.BOLD, 26));
        int tw = g2.getFontMetrics().stringWidth(title);
        g2.setColor(new Color(0, 0, 0, 120));
        g2.fillRoundRect(w / 2 - tw / 2 - 14, 12, tw + 28, 40, 12, 12);
        g2.setColor(Color.WHITE);
        g2.drawString(title, w / 2 - tw / 2, 40);
    }

    // ------------------------------------------------------------------
    // Intro scene: wounded-but-hopeful wilds, sun, river, spirits
    // ------------------------------------------------------------------

    /**
     * Paints the intro landscape: layered hills, a sun, a river,
     * stylised trees, and drifting spirit orbs.
     *
     * @param g2 the graphics context
     * @param w  width
     * @param h  height
     */
    private void paintIntro(Graphics2D g2, int w, int h) {
        // Sky gradient: dawn over the wilds.
        g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(255, 214, 170),
                0, h, new Color(253, 243, 203)));
        g2.fillRect(0, 0, w, h);

        // Sun.
        g2.setColor(new Color(255, 166, 87));
        g2.fillOval(w - 150, 40, 70, 70);
        g2.setColor(new Color(255, 205, 130));
        g2.fillOval(w - 140, 50, 50, 50);

        // Clouds.
        Random rng = new Random(42);
        g2.setColor(new Color(255, 255, 255, 190));
        for (int i = 0; i < 5; i++) {
            int cx = rng.nextInt(w - 120);
            int cy = 20 + rng.nextInt(60);
            g2.fillOval(cx, cy, 70, 18);
            g2.fillOval(cx + 22, cy - 10, 50, 16);
        }

        // Layered hills.
        paintHills(g2, w, h, new Color(126, 200, 137), 0.55f);
        paintHills(g2, w, h, new Color(85, 170, 105), 0.68f);
        paintHills(g2, w, h, new Color(56, 128, 84), 0.80f);

        // River winding through.
        g2.setColor(new Color(120, 190, 230));
        int[] riverX = {w / 6, w / 4, w / 3, w / 2, w - w / 3, w - w / 5};
        int[] riverY = {h, h - 40, h - 70, h - 90, h - 60, h - 30};
        for (int i = 0; i < riverX.length - 1; i++) {
            g2.setStroke(new java.awt.BasicStroke(14 - i, java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(120, 190, 230, 230));
            g2.drawLine(riverX[i], riverY[i], riverX[i + 1], riverY[i + 1]);
        }

        // Trees (some healthy, some bare - the wounded wilds).
        Random treeRng = new Random(7);
        for (int i = 0; i < 12; i++) {
            int tx = 20 + treeRng.nextInt(w - 40);
            int groundY = (int) (h * (0.80f + treeRng.nextFloat() * 0.12f));
            boolean healthy = treeRng.nextBoolean();
            paintTree(g2, tx, groundY, 18 + treeRng.nextInt(14), healthy);
        }

        // Spirit orbs drifting (the waiting NPCs).
        Random orbRng = new Random(11);
        for (int i = 0; i < 7; i++) {
            int ox = 30 + orbRng.nextInt(w - 60);
            int oy = (int) (h * 0.35f) + orbRng.nextInt((int) (h * 0.35f));
            int r = 5 + orbRng.nextInt(5);
            g2.setColor(new Color(255, 250, 205, 150));
            g2.fillOval(ox - r, oy - r, r * 2, r * 2);
            g2.setColor(new Color(255, 255, 255, 110));
            g2.fillOval(ox - r / 2, oy - r / 2, r, r);
        }

        drawTitle(g2, w);
    }

    // ------------------------------------------------------------------
    // Good ending: thriving green world, birds, bright sun
    // ------------------------------------------------------------------

    /**
     * Paints the good ending: lush hills, full-canopy trees, birds,
     * and a bright sun.
     *
     * @param g2 the graphics context
     * @param w  width
     * @param h  height
     */
    private void paintGoodEnding(Graphics2D g2, int w, int h) {
        g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(150, 220, 255),
                0, h, new Color(230, 250, 200)));
        g2.fillRect(0, 0, w, h);

        g2.setColor(new Color(255, 224, 102));
        g2.fillOval(w / 2 - 45, 30, 90, 90);
        g2.setColor(new Color(255, 240, 160));
        g2.fillOval(w / 2 - 32, 42, 64, 64);

        paintHills(g2, w, h, new Color(150, 216, 150), 0.6f);
        paintHills(g2, w, h, new Color(104, 190, 120), 0.74f);
        paintHills(g2, w, h, new Color(72, 160, 96), 0.86f);

        Random treeRng = new Random(21);
        for (int i = 0; i < 14; i++) {
            int tx = 20 + treeRng.nextInt(w - 40);
            int groundY = (int) (h * (0.86f + treeRng.nextFloat() * 0.10f));
            paintTree(g2, tx, groundY, 20 + treeRng.nextInt(14), true);
        }

        // Birds.
        g2.setColor(new Color(60, 60, 60));
        Random birdRng = new Random(5);
        for (int i = 0; i < 6; i++) {
            int bx = 40 + birdRng.nextInt(w - 80);
            int by = 40 + birdRng.nextInt(70);
            g2.setStroke(new java.awt.BasicStroke(2));
            g2.drawArc(bx - 8, by - 6, 8, 8, 200, 140);
            g2.drawArc(bx, by - 6, 8, 8, -140, 140);
        }

        drawTitle(g2, w);
    }

    // ------------------------------------------------------------------
    // Bad ending: scorched grey-brown world, smoke, dead trees
    // ------------------------------------------------------------------

    /**
     * Paints the bad ending: ashen sky, scorched hills, bare trees,
     * and drifting smoke.
     *
     * @param g2 the graphics context
     * @param w  width
     * @param h  height
     */
    private void paintBadEnding(Graphics2D g2, int w, int h) {
        g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(120, 110, 105),
                0, h, new Color(90, 80, 70)));
        g2.fillRect(0, 0, w, h);

        // Dim sun behind smoke.
        g2.setColor(new Color(200, 160, 120, 160));
        g2.fillOval(w / 2 - 40, 34, 80, 80);

        paintHills(g2, w, h, new Color(100, 92, 84), 0.6f);
        paintHills(g2, w, h, new Color(84, 76, 68), 0.74f);
        paintHills(g2, w, h, new Color(66, 60, 54), 0.86f);

        Random treeRng = new Random(9);
        for (int i = 0; i < 12; i++) {
            int tx = 20 + treeRng.nextInt(w - 40);
            int groundY = (int) (h * (0.86f + treeRng.nextFloat() * 0.10f));
            paintTree(g2, tx, groundY, 18 + treeRng.nextInt(12), false);
        }

        // Smoke plumes.
        Random smokeRng = new Random(3);
        g2.setColor(new Color(70, 64, 60, 120));
        for (int i = 0; i < 4; i++) {
            int sx = 60 + smokeRng.nextInt(w - 120);
            for (int j = 0; j < 6; j++) {
                int rr = 10 + j * 6;
                g2.fillOval(sx - rr / 2 + smokeRng.nextInt(14) - 7,
                        h - 120 - j * 22, rr, rr);
            }
        }

        drawTitle(g2, w);
    }

    // ------------------------------------------------------------------
    // Utopia ending: golden-hour thriving world, radiant light, flocks
    // ------------------------------------------------------------------

    /**
     * Paints the True Guardian (utopia) ending: a golden-hour sky,
     * radiant sun rays, lush hills, full-canopy trees, birds, and
     * glowing blossoms - every region thriving.
     *
     * @param g2 the graphics context
     * @param w  width
     * @param h  height
     */
    private void paintUtopiaEnding(Graphics2D g2, int w, int h) {
        // Golden-hour sky.
        g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(255, 236, 170),
                0, h, new Color(224, 245, 190)));
        g2.fillRect(0, 0, w, h);

        // Radiant sun with rays.
        int sunX = w / 2;
        int sunY = 60;
        g2.setColor(new Color(255, 246, 200, 90));
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * 2 * i / 12;
            int rayLen = 90 + (i % 3) * 20;
            g2.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND));
            g2.drawLine(sunX, sunY,
                    (int) (sunX + Math.cos(angle) * rayLen),
                    (int) (sunY + Math.sin(angle) * rayLen));
        }
        g2.setColor(new Color(255, 222, 90));
        g2.fillOval(sunX - 38, sunY - 38, 76, 76);
        g2.setColor(new Color(255, 244, 170));
        g2.fillOval(sunX - 28, sunY - 28, 56, 56);

        // Lush hills.
        paintHills(g2, w, h, new Color(170, 222, 150), 0.6f);
        paintHills(g2, w, h, new Color(122, 200, 128), 0.74f);
        paintHills(g2, w, h, new Color(86, 172, 104), 0.86f);

        // Full-canopy trees everywhere.
        Random treeRng = new Random(21);
        for (int i = 0; i < 16; i++) {
            int tx = 20 + treeRng.nextInt(w - 40);
            int groundY = (int) (h * (0.86f + treeRng.nextFloat() * 0.10f));
            paintTree(g2, tx, groundY, 20 + treeRng.nextInt(14), true);
        }

        // Glowing blossoms.
        Random bloomRng = new Random(8);
        for (int i = 0; i < 14; i++) {
            int bx = 30 + bloomRng.nextInt(w - 60);
            int by = (int) (h * (0.62f)) + bloomRng.nextInt((int) (h * 0.32f));
            int r = 3 + bloomRng.nextInt(3);
            g2.setColor(new Color(255, 255, 190, 170));
            g2.fillOval(bx - r, by - r, r * 2, r * 2);
        }

        // Bird flocks.
        g2.setColor(new Color(70, 60, 40));
        Random birdRng = new Random(5);
        g2.setStroke(new BasicStroke(2));
        for (int i = 0; i < 8; i++) {
            int bx = 40 + birdRng.nextInt(w - 80);
            int by = 40 + birdRng.nextInt(60);
            g2.drawArc(bx - 8, by - 6, 8, 8, 200, 140);
            g2.drawArc(bx, by - 6, 8, 8, -140, 140);
        }

        drawTitle(g2, w);
    }

    // ------------------------------------------------------------------
    // Collapse ending: dead grey-brown world, bare trees, no life
    // ------------------------------------------------------------------

    /**
     * Paints the Ecological Collapse ending: an ash-grey sky, a
     * nearly extinguished sun, barren cracked earth, bare trees,
     * drifting ash, and no living thing in sight.
     *
     * @param g2 the graphics context
     * @param w  width
     * @param h  height
     */
    private void paintCollapseEnding(Graphics2D g2, int w, int h) {
        // Ash-grey sky.
        g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(96, 90, 88),
                0, h, new Color(64, 58, 56)));
        g2.fillRect(0, 0, w, h);

        // Nearly extinguished sun - a faint ember.
        g2.setColor(new Color(150, 90, 60, 120));
        g2.fillOval(w / 2 - 30, 40, 60, 60);
        g2.setColor(new Color(110, 60, 40, 90));
        g2.fillOval(w / 2 - 20, 50, 40, 40);

        // Barren hills.
        paintHills(g2, w, h, new Color(88, 80, 76), 0.6f);
        paintHills(g2, w, h, new Color(70, 63, 60), 0.74f);
        paintHills(g2, w, h, new Color(54, 49, 47), 0.86f);

        // Bare, dead trees.
        Random treeRng = new Random(13);
        for (int i = 0; i < 14; i++) {
            int tx = 20 + treeRng.nextInt(w - 40);
            int groundY = (int) (h * (0.86f + treeRng.nextFloat() * 0.10f));
            paintTree(g2, tx, groundY, 18 + treeRng.nextInt(12), false);
        }

        // Cracked earth lines.
        g2.setColor(new Color(40, 36, 34, 150));
        g2.setStroke(new BasicStroke(1));
        Random crackRng = new Random(7);
        for (int i = 0; i < 8; i++) {
            int cx = 40 + crackRng.nextInt(w - 80);
            int cy = (int) (h * 0.88f) + crackRng.nextInt((int) (h * 0.08f));
            g2.drawLine(cx, cy, cx + 30 + crackRng.nextInt(30),
                    cy + 4 + crackRng.nextInt(6));
            g2.drawLine(cx, cy, cx - 20 - crackRng.nextInt(20), cy + 3);
        }

        // Drifting ash particles.
        Random ashRng = new Random(2);
        g2.setColor(new Color(180, 175, 170, 110));
        for (int i = 0; i < 40; i++) {
            int ax = ashRng.nextInt(w);
            int ay = ashRng.nextInt((int) (h * 0.8f));
            g2.fillOval(ax, ay, 3, 3);
        }

        drawTitle(g2, w);
    }

    // ------------------------------------------------------------------
    // Shared painting helpers
    // ------------------------------------------------------------------

    /**
     * Paints one layer of rolling hills along the bottom of the
     * scene using a seeded sine-based silhouette.
     *
     * @param g2    the graphics context
     * @param w     width
     * @param h     height
     * @param color hill color
     * @param topFrac  vertical fraction where the hill tops sit
     */
    private void paintHills(Graphics2D g2, int w, int h, Color color, float topFrac) {
        int baseY = (int) (h * topFrac);
        int amp = (int) (h * 0.07f);
        int phase = (int) (topFrac * 100);
        // Point count: every 8px step plus the exact right edge plus
        // two bottom corners (sized generously, trimmed on draw).
        int steps = w / 8 + 1;
        int[] xPoints = new int[steps + 4];
        int[] yPoints = new int[steps + 4];
        int idx = 0;
        for (int x = 0; x <= w; x += 8) {
            xPoints[idx] = x;
            yPoints[idx] = baseY + (int) (amp * Math.sin((x + phase * 12) / 90.0));
            idx++;
        }
        if (xPoints[idx - 1] != w) {
            // Close the silhouette exactly at the right edge.
            xPoints[idx] = w;
            yPoints[idx] = baseY;
            idx++;
        }
        xPoints[idx] = w;
        yPoints[idx] = h;
        idx++;
        xPoints[idx] = 0;
        yPoints[idx] = h;
        idx++;
        g2.setColor(color);
        g2.fillPolygon(java.util.Arrays.copyOf(xPoints, idx),
                java.util.Arrays.copyOf(yPoints, idx), idx);
    }

    /**
     * Paints a stylised tree: trunk plus either a full layered
     * canopy (healthy) or bare branches (wounded).
     *
     * @param g2       the graphics context
     * @param x        trunk base x
     * @param y        ground line y
     * @param size     overall size in pixels
     * @param healthy  true = green canopy, false = bare branches
     */
    private void paintTree(Graphics2D g2, int x, int y, int size, boolean healthy) {
        g2.setColor(new Color(92, 64, 51));
        g2.fillRect(x - size / 14, y - size, size / 7, size);
        if (healthy) {
            g2.setColor(new Color(60, 145, 78));
            g2.fillOval(x - size / 2, y - size - size / 2, size, size / 2 + 4);
            g2.setColor(new Color(76, 170, 94));
            g2.fillOval(x - size / 2 + 4, y - size - size / 2 - 6, size - 8, size / 3 + 6);
        } else {
            g2.setColor(new Color(110, 96, 84));
            g2.setStroke(new java.awt.BasicStroke(2));
            g2.drawLine(x, y - size, x - size / 4, y - size - size / 4);
            g2.drawLine(x, y - size, x + size / 4, y - size - size / 4);
            g2.drawLine(x, y - size - size / 3, x - size / 5, y - size - size / 2);
            g2.drawLine(x, y - size - size / 3, x + size / 5, y - size - size / 2);
        }
    }
}
