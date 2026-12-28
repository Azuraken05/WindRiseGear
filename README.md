# WindRise Minecraft Plugin Suite

A collection of 8 custom **Paper / Purpur 26.3** plugins built with **Java 25** and **Gradle** (Kotlin DSL). All player-facing UIs use **chest-style inventory GUIs, items, and plain commands** for full **Java + Bedrock (Geyser/Floodgate)** compatibility — no anvil/sign inputs, dialogs, or hotbar-key requirements.

> **New to installing these plugins?** See the step-by-step **[Server Folder Setup Guide (`SETUP.md`)](SETUP.md)** for the `plugins/` layout, resource pack setup, configuration tips, and in-game setup commands.

## Plugins Overview

| Plugin | Version | Folder | Dependencies | Summary |
|---|---|---|---|---|
| **WindRiseGear** | `1.5.0` | `./` (root) | `Vault` *(soft: `PlaceholderAPI`, `Jobs`, `GriefPrevention`)* | 3-tier Armor Shop, Central Hub & 11 clickable NPCs, 7-day Daily Rewards, `/leaderboard`, and 5–50 Wave Events |
| **WindRiseDungeons** | `1.4.2` | `WindRiseDungeons/` | *(soft: `Vault`, `DiscordSRV`, `WindRiseGear`)* | Balanced infinite multi-team-isolated dungeon with 12 themes, `.schem` arenas, glowing Treasure Chests, 49 Ancient Tomes, 20 Relics, animated Nether Portals, fire protection, and Floor 50+ OP Bosses |
| **WindRiseBossEvents** | `1.2.0` | `WindRiseBossEvents/` | *(soft: `HarbingerBosses`, `MahoragaBoss`, `MetaBoss`, `WindRiseBosses`, `DiscordSRV`)* | Hourly Philippine Time (`Asia/Manila`) random Boss Arena spawns with 5-min join window, 20s reminder, 25-min despawn, and DiscordSRV alerts |
| **WindRiseBosses** | `1.2.0` | `BossesUpdate/WindRiseBosses/` | *(soft: `BossWeapons`)* | Custom folklore bosses **El Silbón** & **Krampus** with live BossBars, overhead HP, El Silbón poncho outfit, inverted whistle cues, ambush teleports, chain pull, Naughty List Mark, Phase 2 minions, `/wrboss mobilemode`, and clean `BossWeapons` hand-off |
| **WindRiseBossWeapons** | `2.2.0` | `WindRiseBossWeapons/` | *(soft: `WindRiseSafeZones`, `WindRiseBosses`, `WorldGuard`, `GriefPrevention`)* | Mythic stats, lore-accurate Passive/`[Use]`/`[Ult]` skills for all 53 boss weapons, Java + Bedrock/mobile controls, and Universal Boss Weapon Pity system |
| **WindRiseBuilds** | `1.0.0` | `WindRiseBuilds/` | None (zero external deps) | Lag-free Sponge `.schem` (v2/v3) paster with async chunk preloading, batched placement, disk-backed undo, and cancel |
| **WindRiseSafeZones** | `1.0.0` | `WindRiseSafeZones/` | None | Configurable square safe zones blocking natural hostile mob spawns while keeping custom boss/wave spawns working |
| **WindRiseSecurity** | `1.0.0` | `WindRiseSecurity/` | *(soft: `floodgate`, `Geyser-Spigot`, `BossWeapons`, `WindRiseBosses`, `WindRiseDungeons`, `WindRiseGear`)* | PBKDF2 Java Login/Register with Floodgate Bedrock auto-login, Boss-Safe Anti-Lag, and Exploit Guard (complements `GrimAC`) |

---

## Plugin Details & Commands

### 1. WindRiseGear (`1.5.0`)
- **3-Tier Armor Smith (`/wgear`):** Buy individual pieces or full sets of **WindWalker** (Iron), **StormGuard** (Diamond), and **WindRise** (Netherite, requires **Boss Cores**).
  - `/wgear` · `/wgear buy <piece>` · `/wgear give <player> <item>` · `/wgear reload`
- **Central Hub & NPCs (`/central`, `/menu`):**
  - `/central` (configurable warmup/cooldown) · `/central set` · `/central radius <n>` · `/central menu`
  - `/menu` · `/menu item` (undroppable, kept-on-death Server Menu star)
  - `/central npc <spawn <type> | remove [type] | list>`
  - **11 Hub NPC types:** `armor`, `mage`, `jobs`, `wave`, `rankings`, `shop`, `daily`, `rtp`, `dungeon`, `boss`, `guide`
  - Central Zone perks: Speed boost, no PvP, no hunger, no fall damage.
- **Daily Login Rewards (`/daily`):** 7-day streak chest GUI with money, items, and a Day 7 Boss Core + Totem.
- **Leaderboards (`/leaderboard`):** Cached Top 10 boards with player heads and personal rank — **Richest Players**, **Most Boss Kills** (tracks custom bosses including Harbinger, Mahoraga, M.E.T.A., El Silbón, Krampus, and Dungeon OP Bosses), **Most Waves Cleared**, **Deepest Dungeon** (reads `WindRiseDungeons/data.yml`), **Highest Job Level**, and optional **Class Level** placeholder.
- **Wave Events (`/wave`):** Weighted random event lengths (`5`, `15`, `20`, `35`, `50` waves), scaling mobs/HP/damage, buffs & armor from Wave 10, mini-boss every 5 waves, final boss with minions, milestones, and Boss Core rewards.
  - `/wave join` · `/wave setcenter` · `/wave radius <n>` · `/wave start [waves]` · `/wave stop`

### 2. WindRiseDungeons (`1.4.2`)
- Every solo player or party (`1–4` players) gets a **separate isolated instance** inside the void world `windrise_dungeons` with **balanced dungeon scaling** for smoother solo & party progression.
- **Keep Inventory** + **3 shared team lives** (wipe returns safely with all earned loot).
- **12 Procedural Themes** (`51×51×14` regular chambers, `61×61×18` OP Boss Cathedrals) with Gothic buttresses, hanging chain chandeliers, and 8 layouts.
- **Schematic Arena Support:** Drop Sponge `.schem` (v2/v3) files into `plugins/WindRiseDungeons/schematics/`. A connected-component floor analyzer automatically finds valid player, boss, exit portal, and 12 mob spawns, with void-rescue safety and pooled instance reuse.
- **Glowing Treasure Chests & Drop Announcements:** Cleared floors with drops spawn a physical glowing `CHEST` in front of the Exit Portal opening a **per-player 27-slot Chest GUI** (zero loot stealing, auto-claims on close/advance/leave/disconnect) with party, server-wide rare drop, and optional DiscordSRV Mythic drop alerts.
- **Expanded Loot & Enchantments:** Regular-floor Treasure Chests, **49 Ancient Tomes** (up to `Sharpness VII`, `Protection VI`, `Power VII`, `Wind Burst III`, `Density V`, `Breach IV`, `Lunge III`, `Mending`), **10 Named Mini-Boss Relics**, **10 Unbreakable OP Boss Mythic Relics** with active combat & wearable passive effects, plus Wind Charges, Netherite Upgrade Templates, Netherite Ingots, and Heavy Cores.
- **Animated Exit Portals:** Sealed with bars during combat, then ignite with real `NETHER_PORTAL` blocks (intercepted safely so players advance floors instead of entering the Nether).
- **Arena Protection:** Cancels Blaze fireball ignition/yield, block burning, fire spread, block explosions, leaf decay, and ice/snow melting inside `windrise_dungeons`.
- **Progression:** Checkpoints every 10 floors, Mini-Boss every 10th floor, **3-Phase OP Sovereign Boss** every 50th floor (`50`, `100`, `150+`) with virtual HP scaling beyond Minecraft's `1024` HP cap, enchanted armor, Shadow Lunge chase AI, and optional DiscordSRV clear alerts.
- **Commands:** `/dungeon` *(aliases: `/dg`, `/tower`)* · `/dungeon start [floor] [arena]` · `/dungeon arenas` · `/dungeon invite <player>` · `/dungeon accept` · `/dungeon leave` · `/dungeon top` · `/dungeon setexit` · `/dungeon testloot <floor>` · `/dungeon reload`

### 3. WindRiseBossEvents (`1.2.0`)
- Automatically spawns a random boss from **HarbingerBosses**, **MahoragaBoss**, **MetaBoss**, and **WindRiseBosses** (`silbon`, `krampus`) via reflection (no compile-time dependency on those plugins).
- **Philippine Time (`Asia/Manila`, UTC+8) Wall-Clock Schedule:**
  - Opens a **5-minute join window** at `:55` PHT every hour (default).
  - Guaranteed **20-second re-notification** (plus configurable reminders) with chat, title, and bell sound.
  - Boss spawns at `:00` PHT and **despawns after 25 minutes** if undefeated (with a 5-minute warning).
- Optional **DiscordSRV** broadcasts for countdown, boss spawn, player deaths in the arena, boss defeat, and despawn.
- **Commands:** `/boss` *(aliases: `/bossevent`, `/bevent`)* · `/boss join` · `/boss status` · `/boss list` · `/boss setspawn` · `/boss setjoin` · `/boss spawn [now] [id]` · `/boss stop` · `/boss reload`

### 4. WindRiseBosses (`1.2.0`)
- **El Silbón (The Whistler):** `800 HP`, `10 Armor`, `13` attack / `10` slam damage, `1.35x` scaled `Wither Skeleton` wearing a matching brown poncho outfit (`windrise:silbon`), live BossBar + overhead `❤ cur/max` HP display, **inverted whistle sound** (quiet when close, loud when far), look-away teleport ambush, **Bone Sack Slam** (`Darkness` + `Slowness II`), and Phase 2 `<50% HP` spawning **3 Restless Bones** minions. Drops the **Sack of Whistling Bones** (right-click Bone Shockwave), `15–25` Diamonds, and `500` XP.
- **Krampus (The Yule Punisher):** `950 HP`, `12 Armor`, `15` attack / `9` chain / `7` ring / `8.5` lightning damage, `1.35x` scaled `Piglin Brute` with live BossBar + overhead `❤ cur/max` HP display, **Chain Pull**, **3-hit Birch Rod Flurry** (hunger strip + `Weakness I`), **Naughty List Mark** (`1.25×` damage taken), and Phase 2 `<40% HP` with frost-fire ring, **2 Coal Imp** vexes, and arena lightning. Drops **Krampus's Birch Rod** (`Slowness II` + Fire), **Lump of Cursed Coal** (right-click Frost-Ember Nova), `20–35` Diamonds, and `750` XP.
- **Anti-Cheese & Auto-Integration:** Blocks suffocation/fall/drowning/cramming and boat trapping, auto-cleans BossBars & minions on death/unload/shutdown, uses modern `windrise:` `item_model` + legacy `CustomModelData` (`1001–2004`), cleanly hands off `silbon_sack` & `krampus_rod` abilities when `BossWeapons` is loaded (preventing double-firing), and works with both `WindRiseBossEvents` and `/leaderboard`.
- **Resource Pack & Assets:** See `BossesUpdate/WindRiseBosses_RP/`, `BossesUpdate/tools/BuildBossPacks.java`, and **[BossesUpdate/DEPLOY.md](BossesUpdate/DEPLOY.md)**.
- **Commands:** `/wrboss spawn <silbon|krampus> [x y z]` · `/wrboss give <player> <silbon_sack|krampus_rod|cursed_coal|silbon_hat|krampus_horns|rusted_chains>` · `/wrboss mobilemode` · `/wrboss killall` · `/wrboss reload`

### 5. WindRiseBossWeapons (`2.2.0`)
*(Replaces legacy `BossWeapons-1.0.0*.jar` — declares `name: BossWeapons` in `plugin.yml`.)*
- **All 53 Boss Weapons (Auto-Upgraded In-Place):** Matches primary and secondary drops from all 53 bosses (HarbingerBosses, Mahoraga, M.E.T.A., El Silbón, and Krampus) via PDC, `windrise:` `item_model`, or display name. Existing weapons auto-upgrade to Mythic stats (`19.5–27.0` base DMG, bonus HP/Armor) on join, hold, pickup, click, or `/bw upgrade` while preserving `item_model`, `CustomModelData`, names, and enchants.
- **Lore-Accurate Skills & Protection:** Unique **Passive**, **Primary `[Use]`** (`24–36` DMG, `5–8s` CD), and **Ultimate `[Ult]`** (`42–65+` DMG, `16–24s` CD, `+15%` bonus vs bosses) with multi-hit i-frame safety, double-scaling prevention, hostile-only targeting, zero block grief, and `WindRiseSafeZones` / `WorldGuard` / `GriefPrevention` support.
- **Java & Bedrock/Mobile Controls:** Right-Click (`[Use]`), Shift+Right-Click / Offhand Swap (`F`) / Double-Tap Use (auto-detected on Bedrock) / `/skill` (`[Ult]`), live 1-line ActionBar cooldown HUD, and `/bw mobilemode` toggle.
- **Universal Boss Weapon Pity (`/pity`):** Shared across all 53 bosses for every participant dealing `≥10` damage (persisted in `plugins/BossWeapons/pity.yml`):
  - **Kills 1–5:** `5%` bonus drop chance
  - **Soft Pity Kills 6–9:** `20% / 35% / 50% / 65%`
  - **Hard Pity Kill 10:** `100%` guaranteed Mythic weapon from that boss
- **Commands:** `/bw` *(alias: `/bossweapon`)* `<info | list | pity [player] | setpity <player> <n> | give <boss> [player] | upgrade | mobilemode | reload>` · `/skill` *(aliases: `/ult`, `/ultimate`)* · `/pity` *(alias: `/bosspity`)* `[player]`

### 6. WindRiseBuilds (`1.0.0`)
- Standalone **Sponge Schematic (`.schem` v2/v3)** paster with a custom pure-Java GZIP NBT reader (no WorldEdit/FAWE required).
- Async file parsing & chunk preloading, time-budgeted batched placement (`max-ms-per-tick`), 30-second `confirm` safety step, disk-compressed undo (`plugins/WindRiseBuilds/undo/last.bin`), and live cancel.
- **Commands** (`windrisebuilds.admin`): `/wrbuild list` · `/wrbuild paste <name> [air] [confirm]` · `/wrbuild undo` · `/wrbuild cancel`

### 7. WindRiseSafeZones (`1.0.0`)
- Blocks natural hostile mob spawns inside configurable square zones while leaving `CUSTOM` / plugin spawns (bosses, waves, NPCs) untouched.
- **Commands** (`windrisesafezones.admin`): `/safezone add <name> <radius>` · `/safezone remove <name>` · `/safezone list` · `/safezone reload`

### 8. WindRiseSecurity (`1.0.0`)
- **Login / Register Auth:** PBKDF2-HMAC-SHA256 hashed & salted passwords (`auth.yml`), automatic **Floodgate/Bedrock auto-login**, 30-minute same-IP session restore, full unauthenticated lockdown + 60s timeout, brute-force IP lockout (`5` fails → `5m`), max accounts per IP (`3`), duplicate-login & capitalization spoof protection, and console password log filter.
- **Boss-Safe Anti-Lag:** 5-minute smart junk item cleaner (**never** deletes Boss Weapons, PDC/custom-model/enchanted items, Netherite, Diamonds, Shulkers, Totems, Elytra, or dungeon drops), natural/spawner/breeding chunk entity capper (`35` mobs / `25` projectiles — skips bosses, NPCs, pets, villagers, named mobs, and `windrise_dungeons`), runaway redstone clock guard, and live `/lag` (`/tps`).
- **Exploit Guard *(complements `GrimAC`)*:** Chat (`1s`) & command (`0.5s`) spam cooldowns (whitelisting auth & boss-skill commands), oversized book-crash & sign length caps, inventory click-flood limiter (`25`/s), and safe illegal-item sanitizer (caps hacked enchants `>15`, safely allowing WindRise's Sharpness/Protection/Efficiency X).
- **Commands:** `/register` *(alias: `/reg`)* `<pass> <pass>` · `/login` *(alias: `/l`)* `<pass>` · `/changepassword` *(alias: `/cpw`)* `<old> <new>` · `/logout` · `/lag` *(aliases: `/tps`, `/serverlag`)* · `/wrsec <status | tps | clearitems | alerts | alts <player> | resetpass <player> <newpass> | unregister <player> | forcelogin <player> | reload>`

---

## Building from Source

**Requirements:** **JDK 25** and **Gradle 9.x** (each plugin is a standalone Gradle project).

```powershell
# Build any plugin (run from its folder; root = WindRiseGear)
gradle clean build
```

For low-memory machines (Windows PowerShell):
```powershell
gradle clean build --no-daemon --max-workers=1 "-Dorg.gradle.jvmargs=-Xms128m -Xmx384m -XX:MaxMetaspaceSize=256m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC"
```

Output JARs are generated in each plugin's `build/libs/` directory:
- `build/libs/WindRiseGear-1.5.0.jar`
- `WindRiseDungeons/build/libs/WindRiseDungeons-1.4.2.jar`
- `WindRiseBossEvents/build/libs/WindRiseBossEvents-1.2.0.jar`
- `BossesUpdate/WindRiseBosses/build/libs/WindRiseBosses-1.2.0.jar`
- `WindRiseBossWeapons/build/libs/WindRiseBossWeapons-2.2.0.jar`
- `WindRiseBuilds/build/libs/WindRiseBuilds-1.0.0.jar`
- `WindRiseSafeZones/build/libs/WindRiseSafeZones-1.0.0.jar`
- `WindRiseSecurity/build/libs/WindRiseSecurity-1.0.0.jar`

## Notes for Public Clones
- **Schematics, resource pack archives, keys, and local promo/build folders are excluded** from this repository (`.gitignore` ignores `*.schem`, `*.schematic`, `*.zip`, `*.mcpack`, `*.pem`, `ShopUpdate/`, `BossesUpdate/output/`, `PatchV10Update/`, `Reference Skin/`, `TikTokPromo/`, and runtime `data.yml`/`pity.yml`/`players.yml`/`auth.yml`).
  - For **WindRiseBuilds**, place `.schem` files in `plugins/WindRiseBuilds/schematics/` on your server.
  - For **WindRiseDungeons**, place `.schem` files in `plugins/WindRiseDungeons/schematics/` (or leave empty to use the 12 built-in procedural dungeon themes).
  - For **WindRiseBosses**, source assets and the pack builder script live under `BossesUpdate/WindRiseBosses_RP/` and `BossesUpdate/tools/BuildBossPacks.java`.
- **Permissions:** Admin commands use `windrisegear.admin`, `windrisedungeons.admin`, `windrisebossevents.admin`, `wrboss.admin`, `bossweapons.admin`, `windrisebuilds.admin`, `windrisesafezones.admin`, and `windrisesecurity.admin` (all default to `op`).
