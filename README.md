# Guardians of the Wilds: Eco-Quest RPG

A **Java Swing GUI** eco-folklore RPG aligned with **UN SDG 4 (Quality
Education)**, **SDG 13 (Climate Action)**, and **SDG 15 (Life on Land)**.

You play an **Explorer** travelling a living world of Locations, folklore
NPCs, and stat-check quests. Talking to NPCs reveals quests; succeeding at
them heals each Location's `ecoHealth` - the real victory condition. A
**Storyteller** (admin) builds the world and can ask the built-in **ILMU AI**
helper for quest ideas and narration. Every AI call has an offline fallback,
so the game is **100% playable without internet or an API key**.

Built with **pure Java SE**: no external libraries, no database, no
collections framework. All state lives in fixed-size **plain arrays**
persisted to pipe-delimited `.txt` files.

---

## 1. Architecture: Swing frontend + pure-Java backend

```
┌──────────────────────────────────────────────────────────────┐
│  FRONTEND (UI only, no game rules)                           │
│  GameUI.java ── login, explorer dashboard, storyteller       │
│                 dashboard, ending dialog, action buttons     │
│  SceneArtPanel.java ── intro/ending scenes (PNG or           │
│                 Graphics2D-illustrated fallback)             │
│  Main.java ── boots backend, launches GUI on the EDT via     │
│                 SwingUtilities.invokeLater                   │
└──────────────┬───────────────────────────────────────────────┘
               │ method calls only (SwingWorker → EDT callbacks)
┌──────────────▼───────────────────────────────────────────────┐
│  BACKEND (zero Swing/AWT imports - fully UI-independent)     │
│  WorldManager.java ── User[20], WorldElement[100], Quest[50] │
│                 plain arrays + userCount/elementCount/       │
│                 questCount counters; CRUD with manual        │
│                 for-loops and left-shift deletion; quest     │
│                 attempts, turn events, eco-degradation,      │
│                 training, endings                            │
│  FileManager.java ── users.txt / lore.txt / quests.txt       │
│                 load+save, report exporters                  │
│  AIHelper.java ── HttpURLConnection chat completions;        │
│                 hand-built JSON, indexOf/substring parsing;  │
│                 config.txt; ai_log.txt                       │
│  User→Player, WorldElement→Location/NonPlayerCharacter,      │
│  Quest, GameValidationException, AIServiceException          │
└──────────────────────────────────────────────────────────────┘
```

Key design rules:
- **WorldManager knows nothing about Swing.** The GUI calls backend
  methods (all validation, RNG, AI narration, and state changes
  happen there) and only *renders* the returned text.
- Long actions (AI calls) run on a **SwingWorker thread**; results
  and UI updates post back to the **Event Dispatch Thread**, so the
  GUI never freezes. `GameValidationException` is caught per action
  and shown as a friendly dialog - invalid input never crashes.
- The backend is still **instantly testable headless** (see
  `test/BackendIntegrationTest.java` - 18 checks covering every
  GUI-called method).

## 2. Project layout

```
GuardiansOfTheWilds/
├── README.md
├── run.bat / run.sh            # compile + launch helpers
├── src/                        # the 16 shipped source files
│   ├── Main.java               # entry point, seeds first-run world
│   ├── GameUI.java             # Swing GUI (all screens)
│   ├── SceneArtPanel.java      # illustrated scenes + PNG loader
│   ├── WorldManager.java       # game engine (plain arrays)
│   ├── FileManager.java        # .txt persistence + reports
│   ├── AIHelper.java           # ILMU AI HTTP client
│   ├── AIServiceException.java # checked AI failure
│   ├── GameValidationException.java  # checked invalid-action
│   ├── User.java / Player.java # accounts; Player: energy/XP/level
│   ├── WorldElement.java / Location.java / NonPlayerCharacter.java
│   └── Quest.java
├── test/                       # dev-only harnesses (not compiled by run.bat)
│   ├── BackendIntegrationTest.java
│   └── GuiComponentTest.java
├── config.txt                  # optional: API_KEY / API_URL / MODEL
├── assets/                     # optional: intro.png, ending_good.png,
│                               #   ending_bad.png (Graphics2D
│                               #   fallback renders if missing)
└── data/                       # created on first run
    ├── users.txt  lore.txt  quests.txt
    ├── world_impact_report.txt
    └── campaign_ending_report.txt
```

## 3. How to run

Requires JDK 11+ (tested on JDK 25).

**Windows:** double-click `run.bat` (or run it in cmd).
**Git Bash / Linux / macOS:** `./run.sh`
or manually:
```
javac -encoding UTF-8 -d out src/*.java
java -cp out Main
```
Launch from the project root (file paths are relative). The window
closing automatically saves the world.

## 4. Default accounts (created on first run)

| Username   | Password   | Role                  |
|------------|------------|-----------------------|
| `admin`    | `admin123` | STORYTELLER (admin)   |
| `explorer` | `pass123`  | EXPLORER (player)     |

New Explorer accounts can be registered from the login screen.

## 5. .txt file formats

All fields are `|`-delimited; empty lines are skipped; unknown lines
warn but never crash the loader.

### data/users.txt

Storyteller (3 fields):
```
username|password|STORYTELLER
```
Explorer / Player (11 fields - the length marks a Player):
```
username|password|EXPLORER|energy|str|nat|wis|turns|xp|level|discoveredQuestIds
```
`discoveredQuestIds` is a comma-separated list of quest ids learned
from NPCs (e.g. `1,2`). Older 9-field lines still load (xp/level
default to 0/1).

### data/lore.txt

Polymorphic via prefixes (this is what makes mixed
Location/NPC loading work):
```
LOC|id|name|region|description|biome|ecoHealth
NPC|id|name|region|description|roleTitle|personality|locationId
```
Ids are re-assigned sequentially (1..N) after every load/save.

### data/quests.txt

```
questId|title|locationId|requiredStat|difficulty|ecoReward|xpReward|hpPenalty|isCompleted
```
`requiredStat` is `STR`, `AGI` (displayed as **Nature**), or `LCK`
(displayed as **Wisdom**); difficulty is clamped 1-12; `isCompleted`
is `true`/`false`. Older 8-field lines still load (xpReward = 2).

### Generated reports

- `data/world_impact_report.txt` - Storyteller "Export World Impact
  Report": all locations with ecoHealth bands, NPCs, quests, and
  world summary statistics.
- `data/campaign_ending_report.txt` - written on Conclude Adventure:
  quest summary, average ecoHealth, Ending Tier, and the AI (or
  offline) concluding paragraph.

### ai_log.txt (project root)

Append-only log of every AI prompt/reply pair with timestamps.

## 6. config.txt - ILMU AI setup (optional)

Without `config.txt` the game runs fully offline with hand-written
fallback narration. With it:

```
# Guardians of the Wilds AI configuration
API_KEY=your-api-key-here
API_URL=https://api.ilmu.ai/v1/chat/completions
MODEL=ilmu-glm-5.3-flash
```

| Key       | Meaning                              | Default |
|-----------|--------------------------------------|---------|
| `API_KEY` | Bearer token (**required** for AI)  | none (offline) |
| `API_URL` | Chat-completions endpoint           | OpenAI-compatible default |
| `MODEL`   | Model name in the request body      | `gpt-4o-mini` |

Failure handling (missing file, empty key, network error, non-2xx
HTTP): `AIHelper` throws the checked `AIServiceException`, every
call site catches it, the login screen badge shows **ILMU AI:
OFFLINE**, and fallback narration takes over. No feature is blocked
by the AI being down.

## 7. Gameplay rules

**Stats.** New Explorers: Energy 100, Strength 3, Nature 3, Wisdom 2
(each capped at 10). XP: each quest grants XP; every 3 XP = one
level-up (+5 max energy, +10 energy heal).

**Quest discovery (storyline).** Quests only appear in your quest
list after you **talk to the NPC spirits** at the quest's location -
they reveal the task and which stat it tests.

**Quest attempt.** Roll = base stat + random wisdom bonus (0..WIS).
Success needs roll >= difficulty. Success heals the location, grants
XP; failure costs energy.

**Per-turn eco-degradation.** After EVERY explorer action, a 32%
chance that a hazard (illegal logging, drought, pollution spill,
wildfire, poachers, flash flood) strikes a RANDOM location for 5-15
ecoHealth damage (clamped at 0), logged as an `ECO ALERT` in the
event log with optional AI narration. Also: 30% nature blessing
(+energy), 38% calm travel.

**Training.** Costs 15 energy, randomly raises STR/NAT/WIS by +1
(up to cap 10), with a **20% failure chance** (exhaustion, storm,
distraction) - a failure grants nothing but still advances the turn
(and its degradation check).

**Resting.** +25 energy, only at Locations with ecoHealth >= 60.

**Ending tiers.** Blended from quest completion + average world
ecoHealth (with an HP=0 override): Guardian of the Grove >= 85,
Wild Warden >= 65, Steady Sapling >= 45, Wandering Seed >= 25,
Quiet Trail below, and Fading Footprints when the explorer falls.
The ending screen shows the good or bad illustrated scene based on
average ecoHealth >= 50.

## 8. Technical compliance notes

- **Plain arrays only.** `User[20]`, `WorldElement[100]`, `Quest[50]`
  in `WorldManager` (+ small scratch arrays like `discoveredQuests`
  in `Player`), with manual counters; search/add/update/delete via
  manual `for` loops; deletion shifts slots left and re-indexes ids.
  No `java.util` collection types anywhere in the shipped sources.
- **No external libraries.** JSON is hand-built with `StringBuilder`
  and parsed with `indexOf()`/`substring()`; HTTP via
  `java.net.HttpURLConnection`.
- **Text persistence.** All state loads from / saves to
  pipe-delimited `.txt` files; both reports export to `.txt`.
- **Custom exceptions.** `AIServiceException` (AI failures) and
  `GameValidationException` (invalid actions), both caught at the
  GUI layer and shown as friendly dialogs.
- **Swing GUI on the EDT.** `Main` uses
  `SwingUtilities.invokeLater`; AI/network work runs on
  `SwingWorker` background threads.
- **Zero-dependency art.** `SceneArtPanel` paints full eco-fantasy
  landscapes with `Graphics2D` (seeded, deterministic) whenever the
  optional `assets/*.png` files are absent.

UN SDG alignment: eco-degradation and quest healing teach SDG 13/15
dynamics, NPC folklore and educational lore serve SDG 4, and the
World Impact Report doubles as a classroom-ready summary.
