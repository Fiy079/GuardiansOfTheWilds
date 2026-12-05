# Guardians of the Wilds: Eco-Quest RPG

A console-based (text-only) eco-folklore RPG aligned with **UN SDG 4 (Quality
Education)**, **SDG 13 (Climate Action)**, and **SDG 15 (Life on Land)**.

You play an **Explorer** travelling a living world of Locations, folklore
NPCs, and stat-check quests. Succeeding at quests heals each Location's
`ecoHealth` - the real victory condition. A **Storyteller** (admin) builds
the world and can ask the built-in AI helper for quest ideas. Every AI
narration has an offline fallback, so the game is **100% playable without
an internet connection or API key**.

Built with plain Java SE only: **no Collections framework (no ArrayList,
HashMap, ...), no external libraries (no Gson/Jackson), no database.**
All state lives in fixed-size plain arrays with manual counters and is
persisted to pipe-delimited `.txt` files.

---

## 1. Project layout

```
GuardiansOfTheWilds/
├── README.md
├── run.sh                 # compile + run helper (Git Bash / Linux / macOS)
├── run.bat                # compile + run helper (Windows cmd)
├── src/
│   ├── Main.java                 # entry point, seeding, load/save
│   ├── MenuUI.java               # login + Storyteller + Explorer menus
│   ├── User.java                 # base account (STORYTELLER/EXPLORER)
│   ├── Player.java               # EXPLORER with HP/STR/AGI/LCK/turns
│   ├── WorldElement.java         # abstract lore parent
│   ├── Location.java             # WorldElement + biome + ecoHealth
│   ├── NonPlayerCharacter.java   # WorldElement + role/personality/home
│   ├── Quest.java                # stat-check quest
│   ├── WorldManager.java         # arrays, CRUD, gameplay engine
│   ├── FileManager.java          # .txt load/save + report exports
│   ├── AIHelper.java             # manual-JSON HTTP AI client
│   └── AIServiceException.java   # checked AI failure exception
├── config.txt             # optional: AI service settings (see section 5)
└── data/                  # created on first run
    ├── users.txt
    ├── lore.txt
    ├── quests.txt
    ├── world_impact_report.txt
    └── campaign_ending_report.txt
```

## 2. How to compile and run

Requires JDK 11+ (uses `new String(..., StandardCharsets)`); tested on
JDK 25.

**Windows (cmd):**
```
run.bat
```
or manually:
```
javac -d out src/*.java
java -cp out Main
```
**Git Bash / Linux / macOS:**
```
./run.sh
```

The game runs from the project root (file paths are relative), so always
launch with the project folder as the working directory.

## 3. Default accounts (created on first run)

| Username  | Password | Role       |
|-----------|----------|------------|
| `admin`   | `admin123` | STORYTELLER (admin) |
| `explorer`| `pass123`  | EXPLORER (player)   |

New Explorer accounts can also be registered from the login menu.

## 4. .txt file formats

All data files live in `data/` and use `|` (pipe) as the field delimiter.
Empty lines are skipped; unknown lines produce a warning but never crash
the loader. `#` comment lines are allowed only in `config.txt`.

### data/users.txt

Storyteller (3 fields):
```
username|password|STORYTELLER
```
Explorer / Player (8 fields - the longer line is what marks a Player):
```
username|password|EXPLORER|hp|strength|agility|luck|turnCount
```
Example:
```
admin|admin123|STORYTELLER
explorer|pass123|EXPLORER|100|3|3|2|0
```

### data/lore.txt

One world element per line, **prefixed for polymorphism**: `LOC|` for
Locations, `NPC|` for NonPlayerCharacters. Ids are reassigned
sequentially (1..N) by the program after every load/save.

Location (7 fields):
```
LOC|id|name|region|description|biome|ecoHealth
```
NonPlayerCharacter (8 fields):
```
NPC|id|name|region|description|roleTitle|personality|locationId
```
Example:
```
LOC|1|Banyan Heartland|Sundaland|An ancient banyan grove...|Rainforest|55
NPC|4|Nyai Roro Botoh|Sundaland|The grove's ancient guardian...|Banyan Spirit Elder|Wise, unhurried, speaks in riddles|1
```

### data/quests.txt

```
questId|title|locationId|requiredStat|difficulty|ecoReward|hpPenalty|isCompleted
```
`requiredStat` is `STR`, `AGI`, or `LCK` (anything else normalises to
`STR`); `difficulty` is clamped to 1-12; `isCompleted` is `true`/`false`.
Example:
```
1|Clear the Landslide Trail|1|STR|5|20|10|false
```

### Generated reports (read-only exports)

- `data/world_impact_report.txt` - Storyteller menu option 6: every
  location's ecoHealth and band, all NPCs, all quests, and world summary
  statistics.
- `data/campaign_ending_report.txt` - written when an adventure is
  concluded (manually, or automatically when HP hits 0 / all quests are
  completed): quest summary, average ecoHealth, Ending Tier, and the AI
  (or offline) concluding paragraph.

### ai_log.txt (project root)

Append-only log written by AIHelper: every prompt/reply pair with a
timestamp, one block per call. Log failures never interrupt gameplay.

## 5. config.txt - AI setup (optional)

Create `config.txt` in the project root to enable AI narration. The file
is **not** created automatically; without it the game runs fully offline
with hand-written fallback narration.

```
# Guardians of the Wilds AI configuration
API_KEY=your-api-key-here
API_URL=https://api.openai.com/v1/chat/completions
MODEL=gpt-4o-mini
```

| Key      | Meaning                                                        | Default if omitted |
|----------|----------------------------------------------------------------|--------------------|
| `API_KEY`| Bearer token for the endpoint. **Required** - an empty key disables AI. | none (offline) |
| `API_URL`| Chat-completions endpoint URL (OpenAI-compatible)              | `https://api.openai.com/v1/chat/completions` |
| `MODEL`  | Model name sent in the request body                            | `gpt-4o-mini`     |

Behaviour when AI is unavailable (missing `config.txt`, empty/invalid
key, network failure, non-2xx HTTP): `AIHelper` throws the checked
`AIServiceException`, every call site catches it, prints a clear
`[AI offline]` notice, and shows the offline fallback narration.
No game feature is ever blocked by the AI being down.

## 6. Gameplay rules

**Stats.** New Explorers: 100 HP, STR 3, AGI 3, LCK 2. Each stat caps
at 10; HP caps at 100.

**Turn events.** After every player action (explore, quest attempt,
rest, training) a turn event fires: 30% environmental hazard (a luck
mini-check; failing costs 5-15 HP), 30% nature blessing (+5-15 HP),
40% calm travel (nothing happens).

**Quest attempt.** Roll = base stat (the quest's required stat) + a
random luck bonus (0..LCK). Success when roll >= difficulty. Success
marks the quest complete and heals the location's ecoHealth by the
quest's ecoReward; failure costs the player the quest's hpPenalty.

**Training.** Costs 15 HP, requires HP > 15, randomly raises STR, AGI,
or LCK by +1 (up to cap 10). Then a turn event fires.

**Resting.** +25 HP, only at Locations with ecoHealth >= 60 - heal the
land and it shelters you.

**Ending tiers.** At conclusion the game blends quest completion ratio
and average world ecoHealth (plus a penalty if the Explorer fell):
Guardian of the Grove >= 85, Wild Warden >= 65, Steady Sapling >= 45,
Wandering Seed >= 25, Quiet Trail below that; 0 HP is always
"Fading Footprints". The ending report is exported to
`data/campaign_ending_report.txt`.

**Automatic conclusion.** The adventure concludes automatically when HP
reaches 0 or when every quest in the world is completed (also checked at
login).

## 7. Technical notes (constraint compliance)

- **Plain arrays only.** `User[20]`, `WorldElement[100]`, `Quest[50]`
  in `WorldManager`, with `userCount` / `elementCount` / `questCount`.
  All search/add/update/delete is done with manual `for` loops;
  deletion shifts the array left and re-indexes ids. No
  `java.util.Collection` types anywhere.
- **No external libraries.** JSON request strings are built with
  `StringBuilder` and the assistant reply is parsed with
  `indexOf()`/`substring()` (see `AIHelper`). HTTP uses
  `java.net.HttpURLConnection`.
- **Safe console input.** One `Scanner` reading `nextLine()` only; all
  numbers are parsed inside try-catch loops that re-prompt instead of
  crashing (`MenuUI.readInt`).
- **Text persistence.** Everything loads from / saves to pipe-delimited
  `.txt` files via `FileManager`; reports export to `.txt`.

UN SDG alignment: quest healing and hazard events teach SDG 13/15
dynamics, NPC folklore and educational lore text serve SDG 4, and the
World Impact Report doubles as a classroom-ready summary of what the
class built and healed.
