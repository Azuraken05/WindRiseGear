# WindRise Minecraft Plugin Suite

A collection of 11 custom **Paper / Purpur 26.3** plugins built with **Java 25** and **Gradle** (Kotlin DSL). All player-facing UIs use **chest-style inventory GUIs, items, and plain commands** for full **Java + Bedrock (Geyser/Floodgate)** compatibility — no anvil/sign inputs, dialogs, or hotbar-key requirements.

> **New to installing these plugins?** See the step-by-step **[Server Folder Setup Guide (`SETUP.md`)](SETUP.md)** for the `plugins/` layout, resource pack setup, configuration tips, and in-game setup commands.

## Plugins Overview

| Plugin | Version | Folder | Dependencies | Summary |
|---|---|---|---|---|
| **WindRiseGear** | `1.5.0` | `./` (root) | `Vault` *(soft: `PlaceholderAPI`, `Jobs`, `GriefPrevention`)* | 3-tier Armor Shop, Central Hub & 11 clickable NPCs, 7-day Daily Rewards, `/leaderboard`, and 5–50 Wave Events |
| **WindRiseDungeons** | `1.4.2` | `WindRiseDungeons/` | *(soft: `Vault`, `DiscordSRV`, `WindRiseGear`)* | Balanced infinite multi-team-isolated dungeon with 12 themes, `.schem` arenas, glowing Treasure Chests, 49 Ancient Tomes, 20 Relics, animated Nether Portals, fire protection, and Floor 50+ OP Bosses |
| **WindRiseBossEvents** | `1.2.0` | `WindRiseBossEvents/` | *(soft: `HarbingerBosses`, `MahoragaBoss`, `MetaBoss`, `WindRiseBosses`, `DiscordSRV`)* | Hourly Philippine Time (`Asia/Manila`) random Boss Arena spawns with 5-min join window, 20s reminder, 25-min despawn, and DiscordSRV alerts |
| **WindRiseBosses** | `1.3.0` | `BossesUpdate/WindRiseBosses/` | *(soft: `BossWeapons`)* | Custom folklore bosses **El Silbón** (`1300 HP`, Marrow Barrage) & **Krampus** (`1400 HP`, Coal Meteor Rain & Blizzard Vortex) with live BossBars, overhead HP, custom outfits, inverted whistle cues, ambush teleports, chain pull, Naughty List Mark, Phase 2 minions, and clean `BossWeapons` hand-off |
| **WindRiseBossWeapons** | `3.2.0` | `WindRiseBossWeapons/` | *(soft: `WindRiseSafeZones`, `WindRiseBosses`, `WorldGuard`, `GriefPrevention`)* | 53 buffed Mythic boss weapons with lore-accurate skills, `Infinity` on all boss bows, Unbreakable Mythic Boss Armor passives, centered per-bow crosshairs, Pillager/Illager skin proxy + unique boss skills, admin skill spam, Java + Bedrock controls, and Universal `/pity` |
| **ClassMage** | `2.1.0` | `WindRiseClassMage/` | *(soft: `AuraSkills`, `WindRiseSafeZones`, `WorldGuard`, `GriefPrevention`)* | 14 Mage classes, 112 spells, 56 passive perks, Lv. 50 cap, 50% reduced mana costs, chat-based spell switching, admin skill spam, and drop-in upgrade preserving `data.yml` |
| **WindRisePets** | `1.2.1` | `WindRisePets/` | *(soft: `Vault`, `EssentialsC`, `DiscordSRV`)* | Wandering Trader **Azurara** in Central, 63 custom 3D companion pets (23 Mythics with endgame buffs), 60 Soft / 75 Hard Pity gacha, safe 54-slot `/pets trade`, Java + Bedrock `ItemDisplay` visibility, and DiscordSRV Mythic pull alerts |
| **WindRiseWorldEvents** | `1.1.0` | `WindRiseWorldEvents/` | *(soft: `Vault`, `EssentialsC`, `DiscordSRV`, `WindRiseSafeZones`, `WorldGuard`, `GriefPrevention`)* | 8 Wilderness World Events every 25m + Wandering Seelies every 12m, 18 Custom Weighted Fish, automatic 15-min hourly Fishing Tournaments (`$50k/$25k/$10k`), and DiscordSRV announcements |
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

### 4. WindRiseBosses (`1.3.0`)
- **El Silbón (The Whistler):** `1300 HP`, `8 Armor`, `14` attack / `11` slam damage, `1.35x` scaled `Wither Skeleton` wearing a matching brown poncho outfit (`windrise:silbon`), live BossBar + overhead `❤ cur/max` HP display, **inverted whistle sound** (quiet when close, loud when far), look-away teleport ambush, **Bone Sack Slam** (`Darkness` + `Slowness II`), **Marrow Barrage**, and Phase 2 `<50% HP` spawning **3 Restless Bones** minions. Drops the **Sack of Whistling Bones** (right-click Bone Shockwave), `15–25` Diamonds, and `500` XP.
- **Krampus (The Yule Punisher):** `1400 HP`, `10 Armor`, `16` attack / `10` chain / `8.5` ring / `10` lightning damage, `1.35x` scaled `Piglin Brute` with live BossBar + overhead `❤ cur/max` HP display, **Chain Pull**, **3-hit Birch Rod Flurry** (hunger strip + `Weakness I`), **Naughty List Mark** (`1.25×` damage taken), **Coal Meteor Rain**, **Blizzard Vortex**, and Phase 2 `<40% HP` with frost-fire ring, **2 Coal Imp** vexes, and arena lightning. Drops **Krampus's Birch Rod** (`Slowness II` + Fire), **Lump of Cursed Coal** (right-click Frost-Ember Nova), `20–35` Diamonds, and `750` XP.
- **Anti-Cheese & Auto-Integration:** Blocks suffocation/fall/drowning/cramming and boat trapping, auto-cleans BossBars & minions on death/unload/shutdown, uses modern `windrise:` `item_model` + legacy `CustomModelData` (`1001–2004`), cleanly hands off `silbon_sack` & `krampus_rod` abilities when `BossWeapons` is loaded (preventing double-firing), and works with both `WindRiseBossEvents` and `/leaderboard`.
- **Resource Pack & Assets:** See `BossesUpdate/WindRiseBosses_RP/`, `BossesUpdate/tools/BuildBossPacks.java`, and **[BossesUpdate/DEPLOY.md](BossesUpdate/DEPLOY.md)**.
- **Commands:** `/wrboss spawn <silbon|krampus> [x y z]` · `/wrboss give <player> <silbon_sack|krampus_rod|cursed_coal|silbon_hat|krampus_horns|rusted_chains>` · `/wrboss mobilemode` · `/wrboss killall` · `/wrboss reload`

### 5. WindRiseBossWeapons (`3.2.0`)
*(Replaces legacy `BossWeapons-1.0.0*.jar` — declares `name: BossWeapons` in `plugin.yml`.)*
- **All 53 Buffed Boss Weapons (Auto-Upgraded In-Place):** Matches primary and secondary drops from all 53 bosses (HarbingerBosses, Mahoraga, M.E.T.A., El Silbón, and Krampus) via PDC, `windrise:` `item_model`, or display name. Existing weapons auto-upgrade to buffed Mythic stats on join, hold, pickup, click, or `/bw upgrade` while preserving `item_model`, `CustomModelData`, names, and enchants. **All 27 custom boss bows include `Infinity`.**
- **Unbreakable Mythic Boss Armor Passives (`ArmorPassiveEngine`):** Passive-only set abilities exclusively on Unbreakable Mythic Boss Armor (e.g., Wally West full 4-piece infinite Speed XV), spawnable via `/bw givearmor <boss> [player]`.
- **Lore-Accurate Skills & Protection:** Unique **Passive**, **Primary `[Use]`**, and **Ultimate `[Ult]`** skills (including lore-accurate **Thanos Snap** dusting 50% of mobs within 26m and a **3-minute Childe Foul Legacy**), admin skill-spam support (`admin-spam-skills: true`), multi-hit i-frame safety, hostile-only targeting, zero block grief, and `WindRiseSafeZones` / `WorldGuard` / `GriefPrevention` support.
- **Custom Bow Crosshairs (`BowCrosshairHandler`):** Centered open-hole Java custom bitmap reticles (`ascent: 20`) aligned with the crosshair `+`, with clean unmodified aiming for Bedrock players.
- **Boss Visual Proxy & Enhanced Skills (`BossVisualHelper`, `BossSkillEnhancer`):** Hides underlying mob bodies/faces on humanoid bosses wearing full `windrise:*` armor and attaches invisible marker `ArmorStand` skin proxies for `Pillager`/`Illager`/`Witch` bosses, plus extra unique telegraphed boss skills with balanced HP/toughness scaling.
- **Java & Bedrock/Mobile Controls:** Right-Click (`[Use]`), Shift+Right-Click / Offhand Swap (`F`) / Double-Tap Use (auto-detected on Bedrock) / `/skill` (`[Ult]`), live 1-line ActionBar cooldown HUD, and `/bw mobilemode` toggle.
- **Universal Boss Weapon Pity (`/pity`):** Shared across all 53 bosses for every participant dealing `≥10` damage (persisted in `plugins/BossWeapons/pity.yml`):
  - **Kills 1–5:** `5%` bonus drop chance
  - **Soft Pity Kills 6–9:** `20% / 35% / 50% / 65%`
  - **Hard Pity Kill 10:** `100%` guaranteed Mythic weapon from that boss
- **Commands:** `/bw` *(alias: `/bossweapon`)* `<info | list | pity [player] | setpity <player> <n> | give <boss> [player] | givearmor <boss> [player] | upgrade | mobilemode | reload>` · `/skill` *(aliases: `/ult`, `/ultimate`)* · `/pity` *(alias: `/bosspity`)* `[player]`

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

### 9. ClassMage (`2.1.0`)
*(Drop-in replacement for legacy `ClassMage` — preserves existing `data.yml`, Wands, and Mage Orbs.)*
- **14 Mage Classes & 112 Spells:** `Fire`, `Frost`, `Storm`, `Earth`, `Nature`, `Shadow`, `Holy`, `Arcane`, `Blood`, `Chrono`, `Void`, `Wind`, `Water`, and `Celestial` — each with **8 unique spells** unlocking up to Lv. 42.
- **56 Passive Perks & Lv. 50 Cap:** Each class unlocks **4 permanent passive perks** at Lv. 1, 15, 30, and 45 (`perks-enabled: true`).
- **Quality of Life & Mana Balance:** **50% lower mana costs** across all spells (`mana-cost-multiplier: 0.50`), optional `AuraSkills` mana integration, chat-based spell switching (Sneak + Right-Click, Left-Click Air, or `F`), `safezone-block-offensive: true`, and admin skill-spam mode (`admin-spam-skills: true`).
- **Commands:** `/mage` *(aliases: `/class`, `/spells`, `/perks`)* `[spells | perks | wand | orb | select <class> | xp <player> <amount> | setclass <player> <class> | reload]` · `/mageorb <player> [amount]`

### 10. WindRisePets (`1.2.1`)
- **Wandering Trader Azurara & Gacha:** Meet **Azurara** in `/central` (`/pets settrader`) to roll **63 custom 3D voxel companion pets** (5 Chiikawa, 7 Sanrio, Paimon, Totoro, Jiji, Calcifer, Soot Sprites, Doraemon, Anpanman, Kirby, Pikachu, Eevee & all Eeveelutions, plus more — 23 Mythics total). Single roll `$25,000`, 10-roll `$225,000`, **Soft Pity at 60 rolls** (`+6%/roll`), **Hard Pity at 75 rolls**, and `25%` duplicate refund.
- **Passive Companion Buffs & Leveling:** Summoned pets follow players with real passive buffs — the **23 Mythic Pets** scale up to endgame bonuses (`Luck V`, `Haste IV`, `Speed IV`, `Strength III`, `Resistance III`, `Regen III`, plus bonus max hearts).
- **Scam-Proof Pet Trading (`/pets trade`):** Safe 54-slot trade GUI with `/pets accept` and `/pets decline`.
- **Full Java + Bedrock Visibility:** Uses `minecraft:paper` + `ItemDisplay` (`FIXED` transform) with Geyser `windrise_pets.json` mappings so custom 3D pets render properly for both Java and Bedrock players.
- **DiscordSRV Alerts:** Announces Mythic gacha pulls to your configured Discord channel.
- **Commands:** `/pets` *(aliases: `/pet`, `/azurara`)* `[trade <player> | accept | decline | settrader | spawnazurara | give <player> <petId> | setpity <player> <n> | reload]`

### 11. WindRiseWorldEvents (`1.1.0`)
- **8 Wilderness World Events (`/wevent`):** Runs automatically every `25 minutes` (plus **Wandering Seelies** every `12 minutes`) — **Blood Moon**, **Meteor Rift**, **Ley Line Outcrop**, **Wandering Seelie**, **Starfall Shower**, **Treasure Goblin Raid**, **Golden Harvest** (2x ores & crops), and **Abyssal Void Storm**.
- **Custom Weighted Fishing & Tournaments (`/fish`):** Catch **18 custom weighted fish species**, sell them with `/fish sell`, check records via `/fish top`, and compete in automatic **15-minute hourly Fishing Tournaments** (`$50,000` / `$25,000` / `$10,000` Top 3 + `$2,000` participation).
- **DiscordSRV Integration:** Broadcasts world events, fishing tournaments, winners, and Mythic fish catches.
- **Commands:** `/wevent` *(aliases: `/worldevent`, `/events`)* `[status | start <bloodmoon|meteor|leyline|seelie|starfall|goblin|harvest|voidstorm> | stop | reload]` · `/fish` *(aliases: `/fishing`, `/fishtourney`)* `[gui | sell | top | start | stop]`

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
- `BossesUpdate/WindRiseBosses/build/libs/WindRiseBosses-1.3.0.jar`
- `WindRiseBossWeapons/build/libs/BossWeapons-3.2.0.jar`
- `WindRiseClassMage/build/libs/ClassMage-2.1.0.jar`
- `WindRisePets/build/libs/WindRisePets-1.2.1.jar`
- `WindRiseWorldEvents/build/libs/WindRiseWorldEvents-1.1.0.jar`
- `WindRiseBuilds/build/libs/WindRiseBuilds-1.0.0.jar`
- `WindRiseSafeZones/build/libs/WindRiseSafeZones-1.0.0.jar`
- `WindRiseSecurity/build/libs/WindRiseSecurity-1.0.0.jar`

## Notes for Public Clones
- **Schematics, resource pack archives, keys, and local promo/build folders are excluded** from this repository (`.gitignore` ignores `*.schem`, `*.schematic`, `*.zip`, `*.mcpack`, `*.pem`, `/ShopUpdate/`, `/BossesUpdate/output/`, `/PatchV10Update/`, `/PatchV15Update/`, `/Pets/`, `/Reference Skin/`, `/Texture Update/`, `/TikTokPromo/`, and runtime `data.yml`/`pity.yml`/`players.yml`/`auth.yml`).
  - For **WindRiseBuilds**, place `.schem` files in `plugins/WindRiseBuilds/schematics/` on your server.
  - For **WindRiseDungeons**, place `.schem` files in `plugins/WindRiseDungeons/schematics/` (or leave empty to use the 12 built-in procedural dungeon themes).
  - For **WindRiseBosses**, source assets and the pack builder script live under `BossesUpdate/WindRiseBosses_RP/` and `BossesUpdate/tools/BuildBossPacks.java`.
- **Permissions:** Admin commands use `windrisegear.admin`, `windrisedungeons.admin`, `windrisebossevents.admin`, `wrboss.admin`, `bossweapons.admin`, `classmage.admin`, `windrisepets.admin`, `windriseevents.admin`, `windrisebuilds.admin`, `windrisesafezones.admin`, and `windrisesecurity.admin` (all default to `op`).
