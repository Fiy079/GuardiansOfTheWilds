/**
 * BackendIntegrationTest.java - exercises every backend method the
 * Swing GUI calls, headless. Verifies: quest discovery gating,
 * attempt validation, XP/level, eco-degradation events, training
 * failure chance, rest validation, ending report, persistence.
 * Test harness only - not shipped with the game.
 */
public class BackendIntegrationTest {
    static int passed = 0;
    static int failed = 0;

    /**
     * Runs all checks.
     *
     * @param args unused
     * @throws Exception on unexpected errors
     */
    public static void main(String[] args) throws Exception {
        java.io.File dataDir = new java.io.File("data");
        deleteRecursively(dataDir);

        FileManager fm = new FileManager();
        AIHelper ai = null;
        try {
            ai = new AIHelper();
        } catch (AIServiceException e) {
            System.out.println("AI offline for test: " + e.getMessage());
        }
        WorldManager world = new WorldManager(ai);
        fm.loadUsers(world);
        fm.loadLore(world);
        fm.loadQuests(world);
        if (world.getUserCount() == 0) {
            seedLikeMain(world);
        }

        // --- login lookup ---
        Player p = (Player) world.findUser("explorer");
        check("explorer loads as Player", p != null);

        // --- 4-stat system ---
        check("new explorer has 4 stats",
                p.getStrength() == 3 && p.getWisdom() == 2
                && p.getAgility() == 2 && p.getLuck() == 2);

        // --- no safe zone: first location is a standard wild region ---
        check("first spawn location is wild (Banyan, eco 55)",
                world.getFirstSpawnLocationId() == 1
                && world.getLocation(1).getEcoHealth() == 55);

        // --- every location is vulnerable to degradation ---
        // (no Base Camp: any location can be hit)
        boolean allVulnerable = true;
        for (int i = 0; i < 120; i++) {
            world.triggerTurnEvent(p);
        }
        // The seeded locations may now be wounded - that proves
        // vulnerability (a locked 100 would have stayed 100).
        int wounded = 0;
        Location[] allLocs = world.listLocations();
        for (int i = 0; i < allLocs.length; i++) {
            if (allLocs[i].getEcoHealth() < 55) {
                wounded++;
            }
        }
        check("wild locations take degradation damage (no safe zone)",
                wounded > 0);
        // Restore for later deterministic checks.
        world.getLocation(1).setEcoHealth(55);
        world.getLocation(2).setEcoHealth(40);
        world.getLocation(3).setEcoHealth(65);

        // --- stat-drain turn event fires sometimes ---
        int drains = 0;
        for (int i = 0; i < 300; i++) {
            String ev = world.triggerTurnEvent(p);
            if (ev.contains("HAZARD!")) {
                drains++;
            }
        }
        System.out.println("    stat drains: " + drains + "/300 turns");
        check("stat-drain hazard fires (~15%)", drains > 15);

        // --- agility dodge softens stat drains (capped at 40%) ---
        Player dodgy = new Player("dodgy", "x");
        // CAPPED DODGE VERIFICATION: raise agility to max (10) via
        // boosts, then confirm the dodge chance never exceeds 40
        // (10 * 3 = 30 <= cap) and that hazards still sometimes hit
        // (no full immunity).
        for (int i = 0; i < 20; i++) {
            dodgy.boostStat(Player.BOOST_AGI);
        }
        boolean dodgeSeen = false;
        boolean hazardHit = false;
        for (int i = 0; i < 600; i++) {
            String ev = world.triggerTurnEvent(dodgy);
            if (ev.contains("capped 40%") && ev.contains("let you avoid it")) {
                dodgeSeen = true;
            }
            if (ev.contains("HAZARD!") && ev.contains("-1 (")) {
                hazardHit = true;
            }
        }
        check("capped agility dodge message appears in hazards",
                dodgeSeen);
        check("even max-agility players still take stat hazards (no immunity)",
                hazardHit);
        check("dodge helper applies reduced damage",
                dodgy.takeDamageWithDodge(0) == 0);

        // --- training trains all 4 stats (incl. AGI and LCK) ---
        boolean sawAgi = false;
        boolean sawLck = false;
        for (int i = 0; i < 80; i++) {
            Player fresh = new Player("trainer" + i, "x");
            fresh.rest(100);
            for (int t = 0; t < 4; t++) {
                String r = fresh.trainRandomStat();
                if (r != null && r.contains("AGI +1")) {
                    sawAgi = true;
                }
                if (r != null && r.contains("LCK +1")) {
                    sawLck = true;
                }
                fresh.rest(100);
            }
        }
        check("training can raise Agility", sawAgi);
        check("training can raise Luck", sawLck);

        // --- quest discovery gating ---
        boolean threw = false;
        try {
            world.attemptQuest(p, world.findQuestById(1));
        } catch (GameValidationException gve) {
            threw = true;
        }
        check("undiscovered quest attempt throws", threw);

    // --- BUG 1 verification: global board shows requests from
    // OTHER areas while the player stands elsewhere ---
    // Spot Adam (id 5) at location 1 (Area 1) while the player
    // "stands" at location 2 (Area 2).
    boolean spottedAdam = false;
    for (int i = 0; i < 60 && !spottedAdam; i++) {
        world.rollNpcPresence(1);
        spottedAdam = world.isNpcSpotted(5);
    }
    // The player stands at Area 2 (Mistveil Peaks).
    world.setExplorerLocation(2);
    Location[] boardLocs = new Location[60];
    NonPlayerCharacter[] boardNpcs = new NonPlayerCharacter[60];
    int entries = world.getQuestRequestBoard(p, boardLocs, boardNpcs);
    boolean area1RequestVisibleWhileAtArea2 = false;
    for (int i = 0; i < entries; i++) {
        if (boardNpcs[i].getId() == 5
                && boardLocs[i] != null && boardLocs[i].getId() == 1) {
            area1RequestVisibleWhileAtArea2 = true;
        }
    }
    System.out.println("    board entries while at Area 2: " + entries);
    check("BUG 1: Area 1 request visible while standing in Area 2",
            area1RequestVisibleWhileAtArea2);
    // Speaking from Area 2 to an Area 1 NPC is impossible: the
    // ready list at Area 2 must NOT contain the Area 1 NPC.
    NonPlayerCharacter[] readyAtArea2 = world.getReadyNpcs(p, 2);
    boolean area1NpcNotSpeakableFromArea2 = true;
    for (int i = 0; i < readyAtArea2.length; i++) {
        if (readyAtArea2[i].getId() == 5) {
            area1NpcNotSpeakableFromArea2 = false;
        }
    }
    check("BUG 1: SPEAK gating excludes Area 1 NPC while at Area 2",
            area1NpcNotSpeakableFromArea2);

    // --- board accumulates: re-rolling never wipes an unspoken
    // sighting (requests don't flicker off) ---
    int boardBefore = world.getQuestRequestBoard(p,
            new Location[60], new NonPlayerCharacter[60]);
    for (int i = 0; i < 5; i++) {
        world.rollNpcPresence(2); // re-roll Area 2 repeatedly
    }
    int boardAfter = world.getQuestRequestBoard(p,
            new Location[60], new NonPlayerCharacter[60]);
    check("sightings accumulate (re-visits never wipe the board)",
            boardAfter >= boardBefore && world.isNpcSpotted(5));

    // --- BUG 2 verification: 1 NPC conversation = exactly 1
    // quest (two NPCs in Area 1 -> two talks -> two quests) ---
    // Travel to Area 1: both NPCs (Adam=5, Maya=6) spotted.
    world.setExplorerLocation(1);
    boolean spottedMaya = false;
    for (int i = 0; i < 60 && !spottedMaya; i++) {
        world.rollNpcPresence(1);
        spottedMaya = world.isNpcSpotted(6);
    }
    p.resetSpokenNpcs();
    int questsKnownBefore = countDiscovered(p, world);
    // Talk #1: Adam unlocks exactly ONE quest.
    String talk1 = world.talkToNpc(p, 5);
    int learnedTalk1 = countDiscovered(p, world) - questsKnownBefore;
    System.out.println("    quests unlocked by talk #1: " + learnedTalk1);
    check("BUG 2: first conversation unlocks EXACTLY one quest",
            learnedTalk1 == 1 && talk1.contains("QUEST LEARNED"));
    check("talk #1 output lists exactly one quest line",
            countQuestLearnedLines(talk1) == 1);
    check("BUG 2: talk #1 NPC marked spoken", p.hasSpokenTo(5));
    // Adam's sighting is resolved: off the board; Maya (same area)
    // still waiting.
    check("talk #1 removes only that NPC from the board",
            !world.isNpcSpotted(5) && world.isNpcSpotted(6));

    // Talk #2: Maya unlocks exactly ONE more quest.
    int questsKnownAfterTalk1 = countDiscovered(p, world);
    String talk2 = world.talkToNpc(p, 6);
    int learnedTalk2 = countDiscovered(p, world) - questsKnownAfterTalk1;
    System.out.println("    quests unlocked by talk #2: " + learnedTalk2);
    check("BUG 2: second conversation (other NPC) unlocks exactly one more",
            learnedTalk2 == 1 && talk2.contains("QUEST LEARNED"));

    // --- second talk to same NPC this visit throws ---
    threw = false;
    try {
        world.talkToNpc(p, 5); // already spoken this visit
    } catch (GameValidationException gve) {
        threw = true;
    }
    check("second talk to same NPC this visit throws", threw);

    // --- travel resets spoken state ---
    p.resetSpokenNpcs();
    check("resetSpokenNpcs clears the visit", !p.hasSpokenTo(5));

    // After reset, spoken state clears but resolved sightings
    // stay resolved until RE-SPOTTED (by a visit or the new
    // per-turn request spawn). The invariant: the ready list can
    // ONLY contain NPCs that are currently spotted AND unspoken
    // this visit - a spoken NPC never appears, even if the
    // universal spawn hook re-spots others.
    NonPlayerCharacter[] readyBefore = world.getReadyNpcs(p, 1);
    boolean readyListValid = true;
    for (int i = 0; i < readyBefore.length; i++) {
        if (p.hasSpokenTo(readyBefore[i].getId())
                || !world.isNpcSpotted(readyBefore[i].getId())) {
            readyListValid = false;
        }
    }
    check("ready list contains only spotted, unspoken NPCs",
            readyListValid);
    // A fresh visit re-rolls: NPCs can become ready again.
        boolean anyReady = false;
        for (int i = 0; i < 40 && !anyReady; i++) {
            world.rollNpcPresence(1);
            anyReady = world.getReadyNpcs(p, 1).length > 0;
        }
        check("a fresh visit re-spots NPCs (ready again)",
                anyReady);

        // --- max out stats so the quest attempt succeeds ---
        int strBeforeQuest = p.getStrength();
        for (int i = 0; i < 30; i++) {
            p.rest(100);
            if (p.getStrength() >= 8) {
                break;
            }
            p.trainRandomStat();
        }
        // --- LOCATION LOCK: quest attempt from the wrong area throws ---
        // The player stands at Area 1; quest 3 targets Area 2 ->
        // must throw BEFORE completing anything. Discover quest 3
        // first so the location check (not the discovery check)
        // is what fires.
        world.setExplorerLocation(1);
        p.discoverQuest(3);
        int xpBefore = p.getXp();
        int quest3countBefore = world.getQuestCount();
        threw = false;
        String lockMsg = null;
        try {
            world.attemptQuest(p, world.findQuestById(3));
        } catch (GameValidationException gve) {
            threw = true;
            lockMsg = gve.getMessage();
        }
        check("BUG: wrong-location attempt throws", threw);
        check("lock message tells the player to travel",
                lockMsg != null && lockMsg.contains("You must travel to")
                && lockMsg.contains("Mistveil Peaks"));
        check("wrong-location attempt grants nothing",
                !world.findQuestById(3).isCompleted()
                && p.getXp() == xpBefore && world.getQuestCount() == quest3countBefore);
        // Attempting from the RIGHT area works (quest 1 is at Area 1
        // where the player stands).
        world.setExplorerLocation(1);
        int levelBefore = p.getLevel();
        int ecoBefore = world.getLocation(1).getEcoHealth();
        int strAfterAttempt = p.getStrength();
        String attempt = world.attemptQuest(p, world.findQuestById(1));
        if (attempt.contains("QUEST COMPLETE")) {
            passed++;
            System.out.println("  [PASS] quest attempt succeeded (high stats)");
            check("XP granted on success", p.getXp() > xpBefore
                    || p.getLevel() > levelBefore);
            check("quest marked completed", world.findQuestById(1).isCompleted());
            // Quest 1 rewards eco +30 (richer rewards).
            check("ecoHealth healed by the richer reward",
                    world.getLocation(1).getEcoHealth()
                    == Math.min(100, ecoBefore + 30));
            check("success message uses before/after format",
                    attempt.contains("(" + ecoBefore + " -> "));
            check("stat boost reward granted (+1 tested stat)",
                    p.getStrength() == Math.min(Player.STAT_CAP,
                            strAfterAttempt + 1));
            check("quest completion can spawn a new quest announcement",
                    !attempt.contains("NEW QUEST APPEARED")
                    || world.getQuestCount() > 4);
        } else {
            failed++;
            System.out.println("  [FAIL] quest attempt failed despite high stats");
        }
        // Skill-check log alignment: the log must name the exact
        // stat + required value shown on the quest card.
        String cardText = world.findQuestById(2).getFormattedCard();
        String cardStat = world.findQuestById(2).statDisplayName();
        int cardDiff = world.findQuestById(2).getDifficulty();
        check("quest card shows 'Requires: <Stat> >= N'",
                cardText.contains("Requires: " + cardStat + " >= " + cardDiff));
        // Attempt quest 2 from the right area and check the log line
        // names the same stat and value.
        world.setExplorerLocation(1);
        boolean quest2Done = false;
        for (int i = 0; i < 8 && !quest2Done; i++) {
            Player tryP = new Player("skillCheck" + i, "x");
            tryP.discoverQuest(2);
            String logText = world.attemptQuest(tryP, world.findQuestById(2));
            if (logText.contains("QUEST COMPLETE")
                    || logText.contains("QUEST FAILED")) {
                quest2Done = true;
                check("event log names the exact same stat as the card",
                        logText.contains("Requires " + cardStat)
                        && logText.contains(">= " + cardDiff));
            }
        }
        // WIS quests must also display and log correctly.
        Quest wisQuest = new Quest(9999, "Test Wisdom Quest", 1, "WIS",
                3, 20, 3, 5, false);
        check("Wisdom stat display is 'Wisdom (WIS)'",
                wisQuest.statDisplayName().equals("Wisdom (WIS)")
                && wisQuest.getFormattedCard().contains(
                        "Requires: Wisdom (WIS) >= 3"));

        // --- training failure chance statistical check ---
        // Uses FRESH players each trial so stat caps never mask the
        // failure roll (a capped player returns null, not FAIL).
        int fails = 0;
        int trials = 60;
        for (int i = 0; i < trials; i++) {
            Player fresh = new Player("probe" + i, "x");
            fresh.rest(100);
            String r = fresh.trainRandomStat();
            if (r != null && r.startsWith("FAIL:")) {
                fails++;
            }
        }
        System.out.println("    training failures: " + fails + "/" + trials);
        check("training failure fires sometimes (luck-adjusted ~18%)",
                fails > 2);

        // --- eco degradation statistical check ---
        // Uses throwaway players so the real explorer's turn counter
        // is untouched; degradation still strikes world locations.
        int events = 0;
        for (int i = 0; i < 200; i++) {
            Player probe = new Player("probeTurn" + i, "x");
            String ev = world.triggerTurnEvent(probe);
            if (ev.contains("ECO ALERT")) {
                events++;
            }
        }
        System.out.println("    eco alerts: " + events + "/200 turns");
        check("eco degradation fires at the early-game rate (~26%)",
                events > 30 && events < 70);
        // Late-game probes (turn 70+) hit the full 40% ceiling.
        int lateEvents = 0;
        for (int i = 0; i < 200; i++) {
            Player probe = new Player("probeLate" + i, "x");
            for (int t = 0; t < 70; t++) {
                probe.incrementTurn();
            }
            String ev = world.triggerTurnEvent(probe);
            if (ev.contains("ECO ALERT")) {
                lateEvents++;
            }
        }
        System.out.println("    late eco alerts: " + lateEvents + "/200 turns");
        check("eco degradation fires at the late-game rate (~40%)",
                lateEvents > 60 && lateEvents < 105);

        // --- REST restricted to the current location ---
        // Stand nowhere: resting anywhere must throw.
        world.setExplorerLocation(0);
        threw = false;
        try {
            world.restAtLocation(p, 1);
        } catch (GameValidationException gve) {
            threw = true;
        }
        check("rest while standing nowhere throws", threw);
        // Stand at location 1: resting at location 3 must throw.
        world.setExplorerLocation(1);
        threw = false;
        try {
            world.restAtLocation(p, 3);
        } catch (GameValidationException gve) {
            threw = true;
        }
        check("rest at a NON-current location throws", threw);
        // Stand at a healthy current location: full rest works.
        world.getLocation(1).setEcoHealth(70);
        int energyBefore = p.getEnergy();
        p.takeDamage(30);
        String restHere = world.restAtLocation(p, 1);
        check("full rest at the current location works (+40)",
                restHere.contains("+" + WorldManager.REST_ENERGY_RECOVERY));
        check("rest actually restores +40 energy",
                p.getEnergy() == Math.min(p.getMaxEnergy(), energyBefore - 30
                        + WorldManager.REST_ENERGY_RECOVERY));

        // --- CAMP: quick +18 anywhere, no eco requirement ---
        p.takeDamage(30);
        int campBefore = p.getEnergy();
        String camp = world.campAtLocation(p);
        check("camp recovers +18 energy anywhere",
                camp.contains("+" + WorldManager.CAMP_ENERGY_RECOVERY)
                && camp.contains("(" + campBefore + " -> "
                        + Math.min(p.getMaxEnergy(), campBefore
                        + WorldManager.CAMP_ENERGY_RECOVERY)));
        threw = false;
        try {
            p.rest(100);
            world.campAtLocation(p); // already full
        } catch (GameValidationException gve) {
            threw = true;
        }
        check("camp at full energy throws", threw);
        p.takeDamage(10);

        // --- unhealthy-location rest still throws ---
        world.setExplorerLocation(2); // Mistveil, eco 40 (unhealthy)
        threw = false;
        try {
            world.restAtLocation(p, 2);
        } catch (GameValidationException gve) {
            threw = true;
        }
        check("rest at unhealthy current location throws", threw);

        // --- unlimited quests: array auto-expansion ---
        int questCountBefore = world.getQuestCount();
        int capacityBefore = world.getQuestCapacity();
        while (world.getQuestCount() < capacityBefore + 5) {
            world.addQuest(world.generateNewQuest(p));
        }
        check("quest array auto-expands past its capacity",
                world.getQuestCount() > capacityBefore
                && world.getQuestCapacity() > capacityBefore);
        check("all expanded quests are intact",
                world.findQuestById(capacityBefore + 5) != null);

        // --- AI/procedural quest generation creates valid quests ---
        Quest generated = world.generateNewQuest(p);
        check("generated quest has valid fields",
                generated != null && generated.getTitle().length() > 3
                && generated.getEcoReward() >= 20 && generated.getEcoReward() <= 40
                && generated.getXpReward() >= 3 && generated.getXpReward() <= 5
                && generated.getDifficulty() >= 1
                && generated.getDifficulty() <= 12);

        // --- PROGRESSIVE TURN-BASED ECO DAMAGE SCALING ---
        // Roll the curve many times per tier and confirm every value
        // lands in its band, and that the tiers actually differ.
        // EXTENDED EARLY GAME: gentle through Turn 30, mid 31-60,
        // severe 61+.
        boolean earlyOk = true;
        boolean midOk = true;
        boolean lateOk = true;
        int earlyMax = 0;
        int lateMin = 100;
        for (int i = 0; i < 2000; i++) {
            int early = WorldManager.rollEcoDamageForTurn(5);
            int earlyEdge = WorldManager.rollEcoDamageForTurn(30);
            int mid = WorldManager.rollEcoDamageForTurn(45);
            int late = WorldManager.rollEcoDamageForTurn(70);
            if (early < 3 || early > 6) {
                earlyOk = false;
            }
            if (earlyEdge < 3 || earlyEdge > 6) {
                earlyOk = false;
            }
            if (mid < 7 || mid > 12) {
                midOk = false;
            }
            if (late < 13 || late > 20) {
                lateOk = false;
            }
            if (early > earlyMax) {
                earlyMax = early;
            }
            if (late < lateMin) {
                lateMin = late;
            }
        }
        check("eco damage early game (turns 5 AND 30): 3-6 only",
                earlyOk && earlyMax >= 5);
        check("eco damage mid game (turn 45): 7-12 only", midOk);
        check("eco damage late game (turn 70): 13-20 only",
                lateOk && lateMin <= 14);
        check("late-game damage exceeds early-game damage",
                lateMin > earlyMax || (earlyMax == 6 && lateMin >= 13));

        // --- PROGRESSIVE TURN-BASED QUEST DIFFICULTY SCALING ---
        // Extended early game: 2-3 through Turn 30, mid 4-6 (31-60),
        // late 7-12 (61+).
        boolean qEarlyOk = true;
        boolean qMidOk = true;
        boolean qLateOk = true;
        int qEarlyMax = 0;
        int qLateMin = 100;
        for (int i = 0; i < 2000; i++) {
            int qEarly = WorldManager.rollQuestRequirementForTurn(3);
            int qEarlyEdge = WorldManager.rollQuestRequirementForTurn(30);
            int qMid = WorldManager.rollQuestRequirementForTurn(45);
            int qLate = WorldManager.rollQuestRequirementForTurn(70);
            if (qEarly < 2 || qEarly > 3) {
                qEarlyOk = false;
            }
            if (qEarlyEdge < 2 || qEarlyEdge > 3) {
                qEarlyOk = false;
            }
            if (qMid < 4 || qMid > 6) {
                qMidOk = false;
            }
            if (qLate < 7 || qLate > 12) {
                qLateOk = false;
            }
            if (qEarly > qEarlyMax) {
                qEarlyMax = qEarly;
            }
            if (qLate < qLateMin) {
                qLateMin = qLate;
            }
        }
        check("quest requirement early game (turns 3 AND 30): 2-3 only",
                qEarlyOk && qEarlyMax >= 3);
        check("quest requirement mid game (turn 45): 4-6 only", qMidOk);
        check("quest requirement late game (turn 70): 7-12 only",
                qLateOk && qLateMin <= 8);
        // Very late game pushes toward the top of the band.
        int veryLateMin = 100;
        for (int i = 0; i < 500; i++) {
            int v = WorldManager.rollQuestRequirementForTurn(80);
            if (v < veryLateMin) {
                veryLateMin = v;
            }
            if (v > 12) {
                qLateOk = false;
            }
        }
        check("very late game (turn 80) scales upward but caps at 12",
                qLateOk && veryLateMin >= 8);
        // Generated quests use the player's TURN (not level): a
        // high-level but low-turn player still gets easy quests.
        Player lowTurnHighLevel = new Player("lowturn", "x", 100, 3, 2, 2, 2,
                0, 30, 9);
        boolean lowTurnQuestsEasy = true;
        for (int i = 0; i < 300; i++) {
            Quest q = world.generateNewQuest(lowTurnHighLevel);
            if (q.getDifficulty() > 3) {
                lowTurnQuestsEasy = false;
            }
        }
        check("generated quests scale by TURN not level (lvl 9, turn 0 -> 2-3)",
                lowTurnQuestsEasy);

        // --- BUG 2: NPC dialogue matches the EXACT unlocked quest ---
        // Talk to an NPC and verify the dialogue (offline fallback)
        // names the same quest title/stat/requirement announced in
        // the QUEST LEARNED line below it.
        WorldManager matchWorld = new WorldManager(null);
        seedLikeMain(matchWorld);
        Player matchP = (Player) matchWorld.findUser("explorer");
        matchWorld.setExplorerLocation(1);
        boolean adamSpotted = false;
        for (int r = 0; r < 60 && !adamSpotted; r++) {
            matchWorld.rollNpcPresence(1);
            adamSpotted = matchWorld.isNpcSpotted(5); // Adam
        }
        if (adamSpotted) {
            String talk = matchWorld.talkToNpc(matchP, 5);
            // Extract the QUEST LEARNED line's title.
            String learnedTitle = extractQuestTitle(talk);
            // The offline fallback dialogue must mention that exact
            // title (offline world = deterministic fallback text).
            check("BUG 2: NPC dialogue names the EXACT unlocked quest title",
                    learnedTitle != null
                    && talk.contains("We need someone to '" + learnedTitle + "'"));
            // The dialogue mentions the quest's exact requirement.
            Quest learned = null;
            Quest[] allQ = matchWorld.listQuests();
            for (int i = 0; i < allQ.length; i++) {
                if (allQ[i].getTitle().equals(learnedTitle)) {
                    learned = allQ[i];
                }
            }
            check("BUG 2: dialogue requirement matches the quest's stat+value",
                    learned != null && talk.contains(
                            matchWorld.statLongName(learned.getRequiredStat())
                            + " " + learned.getDifficulty() + " or higher"));
            // The announcement includes the exact required value.
            check("BUG 2: QUEST LEARNED shows exact stat >= value + reward",
                    talk.contains("requires " + learned.statDisplayName()
                    + " >= " + learned.getDifficulty())
                    && talk.contains("heals +" + learned.getEcoReward()
                    + " ecoHealth"));
            // The speech header uses the clean display name (no
            // doubled epithet: "Adam the Wanderer says:").
            check("BUG 3: talk header prints the clean NPC name",
                    talk.startsWith("Adam the Wanderer says:"));
        } else {
            check("BUG 2: NPC dialogue names the EXACT unlocked quest title",
                    false);
        }

        // --- Wisdom mitigation still applies on top of scaled damage ---
        // A WIS-10 player mitigates -5 on a late-game strike.
        Player wisTank = new Player("wistank", "x");
        for (int i = 0; i < 20; i++) {
            wisTank.boostStat(Player.BOOST_WIS);
        }
        int wisSeen = 0;
        for (int i = 0; i < 300; i++) {
            Location l = world.listLocations()[0];
            int beforeEco = l.getEcoHealth();
            // Directly exercise the hazard via a turn event on a
            // late-turn, high-Wisdom player.
            Player probe = new Player("wisprobe" + i, "x");
            for (int w = 0; w < 20; w++) {
                probe.boostStat(Player.BOOST_WIS);
            }
            for (int t = 0; t < 40; t++) {
                probe.incrementTurn();
            }
            String ev = world.triggerTurnEvent(probe);
            if (ev.contains("Wisdom mitigated -5")) {
                wisSeen++;
            }
            l.setEcoHealth(beforeEco);
        }
        System.out.println("    Wisdom -5 mitigations seen: " + wisSeen);
        check("Wisdom mitigation applies on scaled late-game damage",
                wisSeen > 10);
        // --- talking generates a fresh quest when the area's quests
        // are exhausted (keeps quests unlimited) ---
        int questsBeforeTalk = world.getQuestCount();
        // Drain location 1's undiscovered quests first.
        boolean drained = false;
        for (int d = 0; d < 30 && !drained; d++) {
            boolean undiscoveredLeft = false;
            Quest[] allQ = world.listQuests();
            for (int i = 0; i < allQ.length; i++) {
                if (allQ[i].getLocationId() == 1 && !allQ[i].isCompleted()
                        && !p.hasDiscovered(allQ[i].getQuestId())) {
                    undiscoveredLeft = true;
                }
            }
            if (!undiscoveredLeft) {
                drained = true;
                break;
            }
            // Discover one more via a conversation (fresh player so
            // the spoken-state never blocks).
            boolean respot = false;
            for (int r = 0; r < 40 && !respot; r++) {
                world.rollNpcPresence(1);
                respot = world.isNpcSpotted(6);
            }
            if (respot) {
                p.resetSpokenNpcs();
                world.talkToNpc(p, 6);
            } else {
                break;
            }
        }
        // Now every location-1 quest is discovered: one more talk
        // MUST generate exactly one fresh quest there.
        p.resetSpokenNpcs();
        boolean respotFinal = false;
        for (int r = 0; r < 40 && !respotFinal; r++) {
            world.rollNpcPresence(1);
            respotFinal = world.isNpcSpotted(6);
        }
        int afterFinal = -1;
        if (respotFinal) {
            int before = world.getQuestCount();
            String finalTalk = world.talkToNpc(p, 6);
            afterFinal = world.getQuestCount();
            check("exhausted-area talk generates EXACTLY one new quest",
                    afterFinal == before + 1
                    && finalTalk.contains("QUEST LEARNED"));
        } else {
            check("exhausted-area talk generates EXACTLY one new quest",
                    false);
        }

        // --- ending report ---
        String ending = world.concludeAdventure(p, fm);
        check("ending report produced", ending.contains("ENDING TIER"));
        check("ending report exported", new java.io.File(
                FileManager.ENDING_REPORT_FILE).exists());
        boolean impactOk = fm.exportWorldImpactReport(world);
        check("impact report exported", impactOk
                && new java.io.File(FileManager.IMPACT_REPORT_FILE).exists());

        // --- dynamic ending classes ---
        // Utopia: all locations thriving (>= 75).
        Location[] allLocsEnd = world.listLocations();
        for (int i = 0; i < allLocsEnd.length; i++) {
            allLocsEnd[i].setEcoHealth(80);
        }
        check("ending class 0 (utopia) when all thriving",
                world.getEndingClass(50) == 0);
        String utopiaEnding = world.concludeAdventure(p, null);
        check("utopia ending text names TRUE GUARDIAN",
                utopiaEnding.contains("TRUE GUARDIAN"));
        // Mixed: one thriving, others moderate.
        allLocsEnd[0].setEcoHealth(80);
        for (int i = 1; i < allLocsEnd.length; i++) {
            allLocsEnd[i].setEcoHealth(50);
        }
        check("ending class 1 (hopeful) when mixed thriving",
                world.getEndingClass(50) == 1);
        String hopefulEnding = world.concludeAdventure(p, null);
        check("hopeful ending text names HOPEFUL RESTORATION",
                hopefulEnding.contains("HOPEFUL RESTORATION"));
        // All vulnerable: none thriving, none critical.
        for (int i = 0; i < allLocsEnd.length; i++) {
            allLocsEnd[i].setEcoHealth(40);
        }
        check("ending class 2 (fragile) when all vulnerable",
                world.getEndingClass(50) == 2);
        String fragileEnding = world.concludeAdventure(p, null);
        check("fragile ending text names FRAGILE BALANCE",
                fragileEnding.contains("FRAGILE BALANCE"));
        // All critical: ecological collapse.
        for (int i = 0; i < allLocsEnd.length; i++) {
            allLocsEnd[i].setEcoHealth(10);
        }
        check("ending class 3 (collapse) when all critical",
                world.getEndingClass(50) == 3);
        String collapseEnding = world.concludeAdventure(p, null);
        check("collapse ending text names ECOLOGICAL COLLAPSE",
                collapseEnding.contains("ECOLOGICAL COLLAPSE"));
        // Zero energy forces the collapse ending regardless of world.
        for (int i = 0; i < allLocsEnd.length; i++) {
            allLocsEnd[i].setEcoHealth(80);
        }
        check("zero energy forces collapse class",
                world.getEndingClass(0) == 3);

        // --- stat mastery epilogues ---
        Player titan = new Player("titan", "x");
        for (int i = 0; i < 20; i++) {
            titan.boostStat(Player.BOOST_STR);
        }
        String titanEpilogue = world.statMasteryEpilogue(titan);
        check("STR >= 8 earns TITAN OF THE WILDS epilogue",
                titanEpilogue != null && titanEpilogue.contains("TITAN OF THE WILDS"));
        Player sage = new Player("sage", "x");
        for (int i = 0; i < 20; i++) {
            sage.boostStat(Player.BOOST_WIS);
        }
        check("WIS >= 8 earns SAGE OF THE CANOPY epilogue",
                world.statMasteryEpilogue(sage) != null
                && world.statMasteryEpilogue(sage).contains("SAGE OF THE CANOPY"));
        Player phantom = new Player("phantom", "x");
        for (int i = 0; i < 20; i++) {
            phantom.boostStat(Player.BOOST_AGI);
        }
        check("AGI >= 8 earns PHANTOM RANGER epilogue",
                world.statMasteryEpilogue(phantom) != null
                && world.statMasteryEpilogue(phantom).contains("PHANTOM RANGER"));
        Player chosen = new Player("chosen", "x");
        for (int i = 0; i < 20; i++) {
            chosen.boostStat(Player.BOOST_LCK);
        }
        check("LCK >= 8 earns FORTUNE'S CHOSEN epilogue",
                world.statMasteryEpilogue(chosen) != null
                && world.statMasteryEpilogue(chosen).contains("FORTUNE'S CHOSEN"));
        check("no epilogue when all stats < 8",
                world.statMasteryEpilogue(p) == null
                || maxStat(p) >= 8);
        // Epilogue is appended to the saved report when earned.
        Player luckyHero = new Player("luckyhero", "x");
        for (int i = 0; i < 20; i++) {
            luckyHero.boostStat(Player.BOOST_LCK);
        }
        String masteryEnding = world.concludeAdventure(luckyHero, fm);
        check("mastery epilogue appended to the ending report",
                masteryEnding.contains("EPILOGUE:"));

        // --- NEW: failed quest becomes unavailable until re-unlocked ---
        WorldManager failWorld = new WorldManager(null);
        seedLikeMain(failWorld);
        Player failP = (Player) failWorld.findUser("explorer");
        failWorld.setExplorerLocation(1);
        // Discover a low-stat-blocking quest and force a failure:
        // quest 1 needs STR 5; a fresh player has STR 3 + luck 2 so
        // failures are possible. Discover it directly.
        failP.discoverQuest(1);
        // Keep luck at minimum to make failure likely: try repeatedly
        // until a failure occurs (max 20 tries; each failure re-locks
        // so re-discover between tries).
        boolean sawFail = false;
        String failResult = null;
        try {
            for (int i = 0; i < 30 && !sawFail; i++) {
                failP.discoverQuest(1);
                failResult = failWorld.attemptQuest(failP,
                        failWorld.findQuestById(1));
                if (failResult.contains("QUEST FAILED")) {
                    sawFail = true;
                }
                if (failResult.contains("QUEST COMPLETE")) {
                    // The attempt succeeded (high roll): stop looping
                    // - the quest is now completed and re-attempting
                    // would throw. Use a fresh world for the failure
                    // scenario instead.
                    WorldManager retryWorld = new WorldManager(null);
                    seedLikeMain(retryWorld);
                    Player retryP = (Player) retryWorld.findUser("explorer");
                    retryWorld.setExplorerLocation(1);
                    // Give the player minimum stats so failure is
                    // guaranteed on the difficulty-5 STR quest.
                    for (int d = 0; d < 20; d++) {
                        retryP.drainStrength();
                        retryP.drainWisdom();
                        retryP.drainAgility();
                        retryP.drainLuck();
                    }
                    retryP.discoverQuest(1);
                    failWorld = retryWorld;
                    failP = retryP;
                    failResult = retryWorld.attemptQuest(retryP,
                            retryWorld.findQuestById(1));
                    if (failResult.contains("QUEST FAILED")) {
                        sawFail = true;
                    }
                }
            }
        } catch (GameValidationException gve) {
            // A completed-quest throw ends the loop; the result so
            // far is still valid for the checks below.
        }
        check("quest failure observed", sawFail);
        if (sawFail) {
            check("failed quest is hidden from the board (undiscovered)",
                    !failP.hasDiscovered(1));
            check("failure message explains the re-lock",
                    failResult.contains("LOCKED")
                    && failResult.contains("talk to a spirit"));
            // The NPC request in that area was re-enabled: an NPC at
            // location 1 must be spotted (ready to talk again).
            NonPlayerCharacter[] readyAfterFail =
                    failWorld.getReadyNpcs(failP, 1);
            check("failure re-enables an NPC request in that area",
                    readyAfterFail.length >= 1);
            // Spam-retry is impossible: attempting the re-locked
            // quest throws the not-discovered exception.
            threw = false;
            try {
                failWorld.attemptQuest(failP, failWorld.findQuestById(1));
            } catch (GameValidationException gve) {
                threw = true;
            }
            check("spam-retry of the failed quest is blocked", threw);
        }

        // --- NEW: any single location at 0 ecoHealth forces defeat ---
        WorldManager ecoWorld = new WorldManager(null);
        seedLikeMain(ecoWorld);
        Player ecoP = (Player) ecoWorld.findUser("explorer");
        check("no collapse with healthy locations",
                ecoWorld.findCollapsedLocation() == null
                && !ecoWorld.isForcedDefeat(50));
        ecoWorld.getLocation(2).setEcoHealth(0); // Mistveil collapses
        Location fallen = ecoWorld.findCollapsedLocation();
        check("collapsed location detected (Mistveil Peaks)",
                fallen != null && fallen.getName().equals("Mistveil Peaks"));
        check("forced defeat triggered by one collapse",
                ecoWorld.isForcedDefeat(50));
        String defeatEnding = ecoWorld.concludeAdventure(ecoP, null);
        check("defeat ending names the fallen location",
                defeatEnding.contains("Mistveil Peaks")
                && defeatEnding.contains("ECOLOGICAL COLLAPSE"));
        check("defeat ending names the DEFEAT trigger",
                defeatEnding.contains("DEFEAT")
                && defeatEnding.contains("collapsed to 0 ecoHealth"));

        // --- NEW: pacing tiers in the ending ---
        check("pacing: SWIFT GUARDIAN at <= 30 turns",
                world.pacingTitle(20).contains("SWIFT GUARDIAN"));
        check("pacing: STEADY PROTECTOR at 31-55 turns",
                world.pacingTitle(45).contains("STEADY PROTECTOR"));
        check("pacing: ENDURING WARDEN at >= 56 turns",
                world.pacingTitle(70).contains("ENDURING WARDEN"));
        // A pacing line appears in a successful (non-defeat) ending.
        WorldManager paceWorld = new WorldManager(null);
        seedLikeMain(paceWorld);
        Player paceP = (Player) paceWorld.findUser("explorer");
        Location[] paceLocs = paceWorld.listLocations();
        for (int i = 0; i < paceLocs.length; i++) {
            paceLocs[i].setEcoHealth(80);
        }
        String paceEnding = paceWorld.concludeAdventure(paceP, null);
        check("pacing title included in a successful ending",
                paceEnding.contains("PACING:")
                && (paceEnding.contains("SWIFT GUARDIAN")
                || paceEnding.contains("STEADY PROTECTOR")
                || paceEnding.contains("ENDURING WARDEN")));

        // --- NEW: default world has 4 locations and 8 NPCs ---
        check("default world has 4 locations",
                ecoWorld.countLocations() == 4);
        check("default world has 8 NPCs (2 per area)",
                ecoWorld.countNpcs() == 8);
        // Exactly 2 NPCs per location.
        boolean twoPerArea = true;
        Location[] allLocsNpc = ecoWorld.listLocations();
        NonPlayerCharacter[] allNpcList = ecoWorld.listNpcs();
        for (int i = 0; i < allLocsNpc.length; i++) {
            int count = 0;
            for (int n = 0; n < allNpcList.length; n++) {
                if (allNpcList[n].getLocationId() == allLocsNpc[i].getId()) {
                    count++;
                }
            }
            if (count != 2) {
                twoPerArea = false;
            }
        }
        check("exactly 2 NPCs assigned to each of the 4 locations",
                twoPerArea);

        // --- persistence round trip with new fields ---
        fm.saveAll(world);
        WorldManager reloaded = new WorldManager(null);
        fm.loadUsers(reloaded);
        fm.loadLore(reloaded);
        fm.loadQuests(reloaded);
        Player p2 = (Player) reloaded.findUser("explorer");
        check("player persists with XP", p2 != null && p2.getXp() >= 0);
        check("discovered quests persist", p2 != null && p2.hasDiscovered(1));
        check("completed quest persists", reloaded.findQuestById(1).isCompleted());
        check("4 stats persist (STR/WIS/AGI/LCK round trip)",
                p2 != null && p2.getStrength() == p.getStrength()
                && p2.getWisdom() == p.getWisdom()
                && p2.getAgility() == p.getAgility()
                && p2.getLuck() == p.getLuck());

        // --- legacy Nature-format line still loads ---
        Player legacy = Player.fromFileString(
                "oldexplorer|pw|EXPLORER|80|3|4|2|7|0|1|1,2");
        check("legacy 11-field line loads (Nature -> Agility)",
                legacy != null && legacy.getAgility() == 4
                && legacy.getWisdom() == 2 && legacy.getLuck() == 2);

        // --- energy clamping: corrupted 120 in a save never displays
        // above the max ---
        Player corrupted = new Player("corrupt", "x", 120, 3, 2, 2, 2, 0, 0, 1);
        check("corrupted energy 120 clamps to max (100)",
                corrupted.getEnergy() == 100 && corrupted.getHp() == 100);
        Player negative = new Player("neg", "x", -20, 3, 2, 2, 2, 0, 0, 1);
        check("negative energy clamps to 0", negative.getEnergy() == 0);
        Player leveled = new Player("lvl", "x", 999, 3, 2, 2, 2, 0, 0, 3);
        check("max energy LOCKED at 100 even at level 3",
                leveled.getMaxEnergy() == 100 && leveled.getEnergy() == 100);
        // Level-ups never raise max energy (fix for 20/105 display).
        Player leveler = new Player("leveler", "x");
        for (int i = 0; i < 30; i++) {
            leveler.gainXp(10);
        }
        check("max energy stays 100 after many level-ups",
                leveler.getLevel() > 3 && leveler.getMaxEnergy() == 100);
        // NPC display names never double the role title.
        NonPlayerCharacter lily = new NonPlayerCharacter(12,
                "Lily the Guide", "Volcanic Lowlands", "A young guide.",
                "Firefly Guide", "Bright, energetic", 4);
        check("NPC display name has no doubled role (Lily the Guide)",
                lily.getDisplayName().equals("Lily the Guide"));
        NonPlayerCharacter adam = new NonPlayerCharacter(5,
                "Adam", "Sundaland", "A drifter.", "Trail Scout",
                "Friendly", 1);
        check("short NPC name still appends the role once",
                adam.getDisplayName().equals("Adam the Trail Scout"));

        // --- per-turn quest-request spawn fires on EVERY action ---
        // Simulate non-explore actions via triggerTurnEvent (the
        // universal end-of-turn hook used by train/camp/rest/speak/
        // quest). To keep the board from saturating at the cap, the
        // player periodically travels to spotted NPCs and speaks
        // with them (resolving requests), like real gameplay.
        WorldManager freshWorld = new WorldManager(null);
        seedLikeMain(freshWorld);
        Player freshP = (Player) freshWorld.findUser("explorer");
        int requestsSeen = 0;
        for (int i = 0; i < 400; i++) {
            int before = freshWorld.countActiveRequests(freshP);
            freshWorld.triggerTurnEvent(freshP);
            int after = freshWorld.countActiveRequests(freshP);
            if (after > before) {
                requestsSeen++;
            }
            // Resolve requests like a real player: every 10 turns,
            // travel to a spotted NPC's area and speak to it.
            if (i % 10 == 9) {
                Location[] locs = freshWorld.listLocations();
                for (int l = 0; l < locs.length; l++) {
                    NonPlayerCharacter[] ready =
                            freshWorld.getReadyNpcs(freshP, locs[l].getId());
                    if (ready.length > 0) {
                        freshWorld.setExplorerLocation(locs[l].getId());
                        freshP.resetSpokenNpcs();
                        try {
                            freshWorld.talkToNpc(freshP, ready[0].getId());
                        } catch (GameValidationException gve) {
                            // unspotted/unexpected: ignore
                        }
                        break;
                    }
                }
            }
        }
        System.out.println("    request spawns in 400 turns: " + requestsSeen);
        // The per-turn ROLL is 20%; the effective rate is lower in a
        // tiny 4-NPC world because the board cap and candidate
        // availability throttle it (by design). The requirement is
        // that spawns fire from ANY action via the universal turn
        // hook - not only Explore - which the >0-with-resolution
        // count proves (an Explore-only hook would yield 0 here
        // since this loop never calls rollNpcPresence).
        check("quest requests spawn from the universal turn hook (any action)",
                requestsSeen > 10);
        // The spawn honours the active-request cap (max 3).
        check("active requests capped at 3",
                freshWorld.countActiveRequests(freshP) <= 3);

        // --- quest titles stay simple (2-3 everyday words) ---
        boolean titlesSimple = true;
        for (int i = 0; i < 30; i++) {
            Quest gen = freshWorld.generateNewQuest(freshP);
            String t = gen.getTitle();
            String[] words = t.split("\\s+");
            if (words.length > 4 || t.length() > 30) {
                titlesSimple = false;
            }
        }
        check("generated quest titles stay short and simple",
                titlesSimple);
        check("seeded quest names are simple",
                !world.findQuestById(1).getTitle().contains("Landslide")
                && world.findQuestById(4).getTitle().equals("Plant New Trees"));

        // --- ending report accuracy ---
        Player ender = new Player("ender", "x");
        world.setExplorerLocation(0);
        String report = world.concludeAdventure(ender, null);
        check("ending report shows real max energy (no /100 HP)",
                !report.contains("/100 HP")
                && report.contains("Final Energy: "
                + ender.getEnergy() + "/" + ender.getMaxEnergy()));
        check("ending report lists every region's real state",
                report.contains("Final state of every region")
                && report.contains("[THRIVING]") || report.contains("[VULNERABLE]")
                || report.contains("[UNSTABLE]") || report.contains("[CRITICAL]"));
        check("ending report names the trigger reason",
                report.contains("VOLUNTARY")
                || report.contains("COLLAPSE"));

        System.out.println();
        System.out.println("PASSED: " + passed + "  FAILED: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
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

    /**
     * Counts how many quests the player has discovered, using the
     * world's quest list.
     *
     * @param player the player
     * @param world  the world holding the quests
     * @return the discovered-quest count
     */
    static int countDiscovered(Player player, WorldManager world) {
        Quest[] quests = world.listQuests();
        int count = 0;
        for (int i = 0; i < quests.length; i++) {
            if (player.hasDiscovered(quests[i].getQuestId())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Counts the "Quest #" announcement lines in a talk result.
     *
     * @param talk the talk output text
     * @return the number of quest-learned lines
     */
    static int countQuestLearnedLines(String talk) {
        if (talk == null) {
            return 0;
        }
        int count = 0;
        int idx = talk.indexOf("Quest #");
        while (idx >= 0) {
            count++;
            idx = talk.indexOf("Quest #", idx + 7);
        }
        return count;
    }

    /**
     * Returns the player's highest stat value.
     *
     * @param player the player
     * @return the max of STR/WIS/AGI/LCK
     */
    static int maxStat(Player player) {
        return Math.max(Math.max(player.getStrength(), player.getWisdom()),
                Math.max(player.getAgility(), player.getLuck()));
    }

    /**
     * Extracts the quest title from a talk result's QUEST LEARNED
     * line ("Quest #N: <title> (requires ...").
     *
     * @param talk the talk output
     * @return the title, or null
     */
    static String extractQuestTitle(String talk) {
        if (talk == null) {
            return null;
        }
        int idx = talk.indexOf("Quest #");
        while (idx >= 0) {
            int colon = talk.indexOf(": ", idx);
            int lparen = talk.indexOf(" (requires", colon);
            if (colon >= 0 && lparen > colon) {
                return talk.substring(colon + 2, lparen).trim();
            }
            idx = talk.indexOf("Quest #", idx + 7);
        }
        return null;
    }

    /**
     * Seeds a world identical to Main's default starter content.
     *
     * @param world the manager to seed
     */
    static void seedLikeMain(WorldManager world) {
        world.addUser(new User("admin", "admin123", "STORYTELLER"));
        world.addUser(new Player("explorer", "pass123"));
        // Four wild regions - no Base Camp / safe zone.
        world.addElement(new Location(1, "Banyan Heartland", "Sundaland",
                "An ancient banyan grove.", "Rainforest", 55));
        world.addElement(new Location(2, "Mistveil Peaks", "Highlands",
                "Cloud-forest slopes.", "Cloud Forest", 40));
        world.addElement(new Location(3, "Tidewatch Mangroves", "Coastlands",
                "A tangled mangrove shield.", "Mangrove Wetland", 65));
        world.addElement(new Location(4, "Emberflow Valley", "Volcanic Lowlands",
                "A warm valley of black soil.", "Volcanic Meadow", 50));
        // Two simple-named NPCs per location (8 total).
        world.addElement(new NonPlayerCharacter(5, "Adam the Wanderer", "Sundaland",
                "A cheerful drifter.", "Trail Scout", "Friendly, curious", 1));
        world.addElement(new NonPlayerCharacter(6, "Maya the Herbalist", "Sundaland",
                "A plant healer.", "Plant Healer", "Gentle, calm", 1));
        world.addElement(new NonPlayerCharacter(7, "Leo the Ranger", "Highlands",
                "A mountain ranger.", "Peak Ranger", "Brisk, dutiful", 2));
        world.addElement(new NonPlayerCharacter(8, "Sara the Scout", "Highlands",
                "A young scout.", "Cloud Reader", "Sharp, quick", 2));
        world.addElement(new NonPlayerCharacter(9, "Noah the Tracker", "Coastlands",
                "A mud-flat tracker.", "Tide Tracker", "Patient, quiet", 3));
        world.addElement(new NonPlayerCharacter(10, "Ella the Botanist", "Coastlands",
                "A shore-plant scholar.", "Seed Scholar", "Studious, kind", 3));
        world.addElement(new NonPlayerCharacter(11, "Owen the Warden", "Volcanic Lowlands",
                "A valley warden.", "Valley Warden", "Steady, fair", 4));
        world.addElement(new NonPlayerCharacter(12, "Lily the Guide", "Volcanic Lowlands",
                "A young guide.", "Firefly Guide", "Bright, energetic", 4));
        world.addQuest(new Quest(1, "Clear the Trail", 1, "STR", 5, 30, 4, 10, false));
        world.addQuest(new Quest(2, "Cross the Rope Line", 1, "AGI", 6, 25, 3, 12, false));
        world.addQuest(new Quest(3, "Read the Fog Signs", 2, "LCK", 7, 35, 4, 15, false));
        world.addQuest(new Quest(4, "Plant New Trees", 3, "STR", 9, 40, 5, 18, false));
        world.addQuest(new Quest(5, "Test the Hot Springs", 4, "WIS", 6, 30, 4, 12, false));
    }

    /**
     * Deletes a file or folder tree.
     *
     * @param f the target
     */
    static void deleteRecursively(java.io.File f) {
        if (f.isDirectory()) {
            java.io.File[] children = f.listFiles();
            if (children != null) {
                for (int i = 0; i < children.length; i++) {
                    deleteRecursively(children[i]);
                }
            }
        }
        if (f.exists()) {
            f.delete();
        }
    }
}
