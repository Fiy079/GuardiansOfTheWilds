# Guardians of the Wilds: Eco-Quest RPG

A **Java Swing GUI** eco-folklore RPG aligned with **UN SDG 4 (Quality
Education)**, **SDG 13 (Climate Action)**, and **SDG 15 (Life on Land)**.

You play an **Explorer** travelling a living world of wild regions,
folklore NPCs, and stat-check quests. The **Quest Requests radar**
(upper-right) always shows which NPCs across the whole map are waiting
with new quests; travel to their area, speak with them to unlock one
quest per conversation, then complete quests *in that same area* to
heal its EcoHealth. A **Storyteller** (admin) builds the world and can
ask the built-in **ILMU AI** helper for quest ideas and narration.
Every AI call has an offline fallback, so the game is **100% playable
without internet or an API key**.

Built with **pure Java SE**: no external libraries, no database, no
collections framework. All state lives in fixed-size **plain arrays**
persisted to pipe-delimited `.txt` files — with **per-account campaign
files** so every Explorer's progress is fully isolated.

---

## 1. Game Overview & Rules

### The World

- **4 default wild locations** (Banyan Heartland, Mistveil Peaks,
  Tidewatch Mangroves, Emberflow Valley), each with its own biome and
  starting EcoHealth (0–100). **Every region is vulnerable** — there
  is no safe zone.
- **2 NPCs per area** (8 total — e.g. Adam the Wanderer and Maya the
  Herbalist in Banyan Heartland). New NPCs are spotted randomly as
  you explore (~18% per visit, plus a ~20% chance after *any* action
  for a new quest request to appear somewhere in the world).

### Dashboard Layout (Quarters)

The Explorer dashboard splits 50/50 left/right; the right half splits
again 50/50 vertically:

- **Left half:** Character stats, World EcoHealth table, Known Quests
  table, and the RPG Action Deck.
- **Upper-right quarter:** the **Global Quest Requests radar** —
  every NPC waiting with a quest, *from any area*, formatted
  `> Adam the Wanderer has a Quest Request in Banyan Heartland —
  Travel there to speak!` (the `>` marks your current area).
- **Lower-right quarter:** the **Turn-by-Turn Event Log** — every
  action prints a clearly separated turn block
  (`= [ TURN 5: TRAIN ] =`) with bulleted outcome lines and exact
  before → after numbers, bolded headers for the newest turn.

### Quests (Unlimited, Location-Locked, One-Per-Conversation)

- Talking to an NPC unlocks **exactly one quest** per conversation;
  a second NPC in the same area requires a second conversation.
- Quests are **location-locked**: you can only attempt a quest while
  standing in its target area (the quest table shows
  `READY HERE` or `TRAVEL TO <Area>`).
- **Failing a quest re-locks it** (hidden from your board) until you
  speak to an NPC in that area again — no spam-retrying.
- New quests are **generated dynamically** (AI-titled or procedural)
  at a rare, capped rate so the pool is effectively unlimited
  without flooding the board.
- Completing a quest grants rich rewards: EcoHealth +20–40, EXP
  +3–5, and a permanent **+1 to the tested stat**.

### Camp vs. Rest (Energy Recovery)

| Action | Energy | Where |
|--------|--------|-------|
| **CAMP** | **+18** | anywhere, any time |
| **REST** | **+40** | only your current area, and only if its EcoHealth ≥ 60 |

### Harsh Turn Events (Anti-Cheese)

*Every* action (Explore, Train, Camp, Rest, Speak, Quest) advances a
turn and rolls the hazard table — idling or spamming cheap actions
still degrades the world:

- **40%** environmental hazard strikes a random location for
  **−10 to −20 EcoHealth** (softened by Wisdom — below).
- **18%** personal hazard (rough terrain / storm / fatigue): **−1 to
  a random stat AND −5 to −10 energy**, dodgeable by Agility.
- **22%** blessing (+5–15 energy), **20%** calm travel.

## 2. Stats & Passives

New Explorers start with Energy 100, STR 3, WIS 2, AGI 2, LCK 2.
Each stat caps at 10 (completing a quest permanently raises its
tested stat by +1). Energy sits in [0, maxEnergy], where maxEnergy =
100 + 5 per level above 1; EXP is earned per quest, with a level-up
every 3 EXP.

| Stat | Skill Checks | Passive |
|------|--------------|---------|
| **Strength** | STR quest rolls (physical work) | — |
| **Wisdom** | WIS quest rolls | **Mitigates eco damage**: −1 damage per 2 WIS from every environmental hazard (at least 1 always lands), logged as `Wisdom mitigated -3 eco damage!` |
| **Agility** | AGI quest rolls | **Capped hazard dodge**: 3% per point to fully dodge stat/energy hazards, hard-capped at 40% — never full immunity |
| **Luck** | LCK quest rolls | **Bonus roll points** on every skill check (0..LCK) plus better training success and favorable outcomes |

A compact **Stats guide** (menu bar → `Stats`, next to `Help`)
summarises all four passives in-game.

## 3. Multiple Campaign Endings

Concluding (voluntarily, at 0 Energy, **or the instant any single
location hits 0 EcoHealth**) evaluates the whole world:

**EcoHealth tiers:**

| Ending | Condition |
|--------|-----------|
| **TRUE GUARDIAN (Utopia)** | every location Thriving (≥ 75) |
| **HOPEFUL RESTORATION** | some locations Thriving, others healing |
| **FRAGILE BALANCE** | none Thriving, most Vulnerable (25–74) |
| **ECOLOGICAL COLLAPSE (DEFEAT)** | all/nearly all Critical (< 25), **any single location at 0**, or the explorer at 0 Energy — the fallen region is named |

**Stat Mastery variants** (appended when a dominant stat ≥ 8):
*Titan of the Wilds* (STR), *Sage of the Canopy* (WIS),
*Phantom Ranger* (AGI), *Fortune's Chosen* (LCK).

**Turn-Pacing titles** (successful campaigns):

| Turns | Title |
|-------|-------|
| ≤ 30 | **Swift Guardian** — Fast Victory |
| 31–55 | **Steady Protector** — Medium Victory |
| ≥ 56 | **Enduring Warden** — Slow Victory |

Each ending shows matching `Graphics2D`-illustrated artwork (golden
utopia / hopeful / fragile / ash-grey collapse) and exports
`data/campaign_ending_report.txt` with the full world state, the
player's real final stats, and the ending trigger.

## 4. Per-Account Campaigns (Save-File Isolation)

Every Explorer's progress is **fully isolated**:

- `data/users.txt` — all accounts (stats, EXP, level, discovered
  quest ids).
- `data/campaign_<username>.txt` — that player's own world snapshot:
  every location's EcoHealth, every quest's completed flag, and their
  discovered quests.
- **Registering a new account starts a brand-new campaign**: default
  EcoHealth, no completed or discovered quests, Turn 1 on the first
  action — zero leftovers from any prior account.
- Logging back in restores that account's own saved progress.
- Shared world content (locations/NPCs) lives in `data/lore.txt` and
  `data/quests.txt` (the Storyteller's world design).

## 5. Architecture

```
┌──────────────────────────────────────────────────────────────┐
│  FRONTEND (UI only, no game rules)                           │
│  GameUI.java ── login/register, explorer dashboard (quarter  │
│    split), storyteller workshop, ending dialogs, animated    │
│    counters (up AND down, javax.swing.Timer ~400ms), action  │
│    deck, loading banner, per-account save/load triggers      │
│  SceneArtPanel.java ── intro/utopia/collapse/ending scenes   │
│  Main.java ── boots backend, launches GUI on the EDT         │
└──────────────┬───────────────────────────────────────────────┘
               │ SwingWorker calls (loading banner + disabled
               │ deck while running)
┌──────────────▼───────────────────────────────────────────────┐
│  BACKEND (zero Swing imports)                                │
│  WorldManager.java ── plain arrays + counters; quest rolls   │
│    (stat + luck bonus), location lock, failure re-lock,      │
│    turn events (hazards/wisdom mitigation/agility dodge),    │
│    dynamic endings, pacing, campaign snapshots               │
│  Player.java ── 4 stats + energy/EXP/level, clamped energy,  │
│    discovery ledger, per-visit spoken NPCs                  │
│  Quest.java / Location.java / NonPlayerCharacter.java        │
│  FileManager.java ── users/lore/quests .txt + reports        │
│  AIHelper.java ── ILMU AI over HttpURLConnection; strict     │
│    system prompt (only STR/WIS/AGI/LCK; Dex etc. forbidden)  │
│  AIServiceException / GameValidationException                │
└──────────────────────────────────────────────────────────────┘
```

## 6. Running

Requires JDK 11+ (tested on JDK 25). From the project root:

- **Windows:** `run.bat`
- **Git Bash / Linux / macOS:** `./run.sh`
- or `javac -encoding UTF-8 -d out src/*.java && java -cp out Main`

Default accounts (created on first run): `admin`/`admin123`
(Storyteller) and `explorer`/`pass123` (Explorer).

## 7. File Formats

- **users.txt**: `username|password|role|energy|str|wis|agi|lck|turns|xp|level|discoveredIds`
- **lore.txt**: `LOC|id|name|region|description|biome|ecoHealth` or
  `NPC|id|name|region|description|roleTitle|personality|locationId`
- **quests.txt**: `questId|title|locationId|requiredStat|difficulty|ecoReward|xpReward|hpPenalty|isCompleted`
- **campaign_<username>.txt**: `L|id|ecoHealth`, `Q|id|completed`,
  `D|questId` lines (one player's isolated progress)
- **config.txt** (optional): `API_KEY=...`, `API_URL=...`,
  `MODEL=...` — without it the game runs fully offline with
  hand-written fallback narration
- Reports: `data/world_impact_report.txt`,
  `data/campaign_ending_report.txt`, `ai_log.txt`

## 8. Technical Compliance

- **Plain arrays only** — `User[20]`, `WorldElement[100]`,
  `Quest[]` (auto-expanding via `Arrays.copyOf`), counters, manual
  loops, left-shift deletion. Zero `java.util` collections.
- **No external libraries** — hand-built JSON, `indexOf`/`substring`
  parsing, `HttpURLConnection`.
- **Text persistence** — all state in pipe-delimited `.txt`.
- **Custom exceptions** — `AIServiceException`, `GameValidationException`.
- **Swing on the EDT** — `SwingUtilities.invokeLater`, background
  `SwingWorker`s for AI/network actions.

UN SDG alignment: hazards and quest healing teach SDG 13/15
dynamics, NPC folklore and educational lore serve SDG 4, and the
World Impact Report doubles as a classroom-ready summary.
