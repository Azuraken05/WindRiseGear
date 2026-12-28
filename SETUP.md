# WindRise Plugin Suite — Server Folder Setup Guide

This guide walks server owners through the exact `plugins/` folder layout, resource pack setup, configuration steps, and in-game setup commands for all 8 WindRise plugins.

---

## 1. Requirements

- **Server Software:** Paper or Purpur **26.3**
- **Java Runtime:** **Java 25** (JDK 25 to build)
- **Required Dependency (for `WindRiseGear`):**
  - `Vault` (or `VaultUnlocked`) + an economy plugin (e.g., EssentialsC / EssentialsX)
- **Optional Soft-Dependencies:**
  - `PlaceholderAPI` + `Jobs` (for Job Level rankings on `/leaderboard`)
  - `GriefPrevention` (compatibility only; no block edits required)
  - `DiscordSRV` (for `WindRiseBossEvents` and `WindRiseDungeons` Discord alerts)
  - `HarbingerBosses`, `MahoragaBoss`, `MetaBoss`, `WindRiseBosses` (boss pools for `WindRiseBossEvents`)
  - `Geyser` + `Floodgate` (supported out of the box via chest GUIs, plain commands & Bedrock `.mcpack` + `custom_mappings`)

---

## 2. Server `plugins/` Folder Layout

After copying the compiled JARs into your server's `plugins/` folder and starting the server once, your folder layout should look like this:

```text
server/
├── server.properties               # Java resource-pack URL + SHA-1 (optional, for custom boss textures)
└── plugins/
    ├── WindRiseGear-1.5.0.jar
    ├── WindRiseGear/
    │   ├── config.yml              # Prices, armor tiers, hub menu, guide, rankings, waves, daily rewards
    │   └── data.yml                # Auto-saved player data, Central location, Wave arena, boss/wave stats
    │
    ├── WindRiseDungeons-1.4.2.jar
    ├── WindRiseDungeons/
    │   ├── config.yml              # Scaling, rewards, loot chances, broadcasts, Discord alerts, schematics
    │   ├── data.yml                # Auto-saved dungeon exit, best floors, player names
    │   └── schematics/             # Optional: drop Sponge .schem (v2/v3) arena files here
    │       ├── example-arena.schem
    │       └── ...
    │
    ├── WindRiseBossEvents-1.2.0.jar
    ├── WindRiseBossEvents/
    │   ├── config.yml              # Timezone (Asia/Manila), countdown, despawn timer, boss pool, Discord
    │   └── data.yml                # Auto-saved boss spawn point & /boss join location
    │
    ├── WindRiseBosses-1.2.0.jar
    ├── WindRiseBosses/
    │   └── config.yml              # El Silbon & Krampus stats, cooldowns, drops, sounds, messages
    │
    ├── WindRiseBossWeapons-2.2.0.jar  # Remove any legacy BossWeapons-1.0.0*.jar!
    ├── BossWeapons/
    │   ├── config.yml              # Damage scale, cooldowns, mobile controls, protection, pity system
    │   ├── pity.yml                # Auto-saved per-player Boss Weapon Pity progress & stats
    │   └── players.yml             # Auto-saved Mobile Mode toggles
    │
    ├── WindRiseBuilds-1.0.0.jar
    ├── WindRiseBuilds/
    │   ├── config.yml              # max-ms-per-tick & confirm timeout
    │   ├── schematics/             # Place Sponge .schem (v2/v3) build files here to paste
    │   │   ├── lobby.schem
    │   │   └── ...
    │   └── undo/
    │       └── last.bin            # Auto-created compressed undo snapshot of the last paste
    │
    ├── WindRiseSafeZones-1.0.0.jar
    │   └── config.yml              # Square safe zones blocking natural hostile mob spawns
    │
    ├── WindRiseSecurity-1.0.0.jar
    ├── WindRiseSecurity/
    │   ├── config.yml              # Auth (Bedrock auto-login), Boss-Safe Anti-Lag, Exploit Guard
    │   └── auth.yml                # Auto-saved PBKDF2-SHA256 salted password hashes & sessions
    │
    └── Geyser-Spigot/              # Optional (for Bedrock/mobile custom boss textures)
        ├── packs/
        │   └── <your-bedrock-pack>.mcpack
        └── custom_mappings/
            ├── windrise_weapons.json
            └── windrise_armor.json
```

> **Note:** You can install any combination of these plugins independently. You do **not** need all 8 if you only want specific features (`WindRiseGear` automatically reads `WindRiseDungeons/data.yml` for **Deepest Dungeon** rankings, `WindRiseBossEvents` automatically detects `WindRiseBosses`, and `WindRiseBosses` automatically hands off weapon abilities when `BossWeapons` is installed).

---

## 3. Step-by-Step Installation

1. **Get or build the JARs** (see [README.md](README.md#building-from-source)).
2. **Copy the `.jar` files** into `server/plugins/`.
3. **Start the server once** so every plugin generates its folder and default `config.yml`, then stop it if you want to edit configs or add schematics.
4. **Add your `.schem` files** (Sponge Schematic v2 or v3 — `.schem` files are not included in this public repo):
   - **WindRiseBuilds:** put builds to paste into `plugins/WindRiseBuilds/schematics/`.
   - **WindRiseDungeons:** *(optional)* put dungeon arena schematics into `plugins/WindRiseDungeons/schematics/`. If left empty, the plugin automatically uses its 12 built-in procedural dungeon themes.
5. **Add the Resource Pack (for `WindRiseBosses` custom textures & sounds):**
   - **Java:** Host your zipped resource pack (e.g. via GitHub Releases) and set `require-resource-pack=true`, `resource-pack=<DIRECT_HTTPS_URL>`, and `resource-pack-sha1=<SHA1>` in `server.properties`.
   - **Bedrock (Geyser):** Drop the matching `.mcpack` into `plugins/Geyser-Spigot/packs/` and the `windrise_weapons.json` / `windrise_armor.json` files into `plugins/Geyser-Spigot/custom_mappings/`.
   - See `BossesUpdate/DEPLOY.md` and `BossesUpdate/WindRiseBosses_RP/README_SOUNDS.txt` for details (vanilla fallback sounds work automatically without custom `.ogg` files).
6. **Check key `config.yml` options:**
   - `plugins/WindRiseGear/config.yml`:
     - Adjust `central.menu.classes-command`, `jobs-command`, `shop-command`, `rtp-command`, and `dungeon-command` (leave any command empty `""` to hide its button).
     - Adjust `central.npcs.wave-idle-command` and `boss-command`.
     - Adjust `rankings.placeholders.job-level` (default `%jobsr_user_totallevels%`) and `class-level` (default `""`).
   - `plugins/WindRiseBossEvents/config.yml`:
     - `schedule.timezone`: `"Asia/Manila"` (or change to your preferred IANA timezone, e.g. `"UTC"` or `"America/New_York"`).
     - `schedule.countdown-seconds`: `300` (5-minute join window).
     - `schedule.notify-at-seconds`: `[60, 20, 10, 5, 4, 3, 2, 1]`.
     - `schedule.despawn-timeout-minutes`: `25`.
     - `pool.include-windrisebosses`: `true`.
     - `discord.channel-name` / `discord.channel-id` / `discord.role-ping` (if using DiscordSRV).
   - `plugins/WindRiseDungeons/config.yml`:
     - `schematics.enabled`, `chance-regular-floor`, `use-on-op-boss`, `op-boss-schematics`.
     - `loot.relic-effects-enabled`, `regular-floor-chest-chance`, `broadcast-rare-drops`, `milestone-*`, `miniboss-*`.
     - `discord.enabled`, `channel-name`, `channel-id`, `mythic-drop-message`.
   - `plugins/WindRiseBosses/config.yml`:
     - `sounds.use-vanilla-fallback`: `true`.
     - Adjust `silbon.*` and `krampus.*` HP, armor, damage, cooldowns, drops, and messages.
   - `plugins/BossWeapons/config.yml` (`WindRiseBossWeapons`):
     - `settings.*`: `damage-scale`, `cooldown-mult`, `max-targets`, `auto-upgrade-on-hold`.
     - `mobile.*`: `double-tap-window-ms`, `auto-detect-bedrock`, `offhand-swap-ult`, `actionbar-hud`.
     - `protection.*`: `respect-safezones`, `allow-pvp-skills`.
     - `pity.*`: `enabled`, `hard-pity` (`10`), `soft-pity-start` (`6`), `base-chance` (`5.0`), `soft-pity-step` (`15.0`), `min-damage` (`10.0`), `broadcast-pity-drops`.
   - `plugins/WindRiseSecurity/config.yml`:
     - `auth.*`: `enabled`, `auto-login-bedrock` (`true`), `session-minutes` (`30`), `timeout-seconds` (`60`), `max-failed-attempts` (`5`), `lockout-minutes` (`5`), `max-accounts-per-ip` (`3`).
     - `lag.*`: `item-clear-interval-seconds` (`300`), `min-item-age-seconds` (`20`), `max-mobs-per-chunk` (`35`), `max-projectiles-per-chunk` (`25`), `redstone-clock-limit` (`45`).
     - `exploit.*`: `chat-cooldown-ms`, `command-cooldown-ms`, `max-book-pages`, `max-inv-clicks-per-sec`, `max-allowed-enchant-level` (`15`).
7. **Start the server** and check the console for clean enable messages from each plugin.

---

## 4. In-Game Setup Checklist (Run as OP / Admin)

### A. Paste Builds *(Optional — `WindRiseBuilds`)*
```text
/wrbuild list
/wrbuild paste <name>          # previews size & min/max coordinates
/wrbuild paste <name> confirm  # pastes within 30 seconds (no air erased by default)
```

### B. Set Up Central Hub & Safe Zone (`WindRiseGear` + `WindRiseSafeZones`)
```text
/central set                   # stand at hub spawn point
/central radius 90             # square radius for Speed + no-PvP/no-hunger/no-fall perks
/safezone add central 90       # blocks natural hostile mob spawns inside the same area
```

Spawn whichever clickable Hub NPCs you want (stand where the NPC should face):
```text
/central npc spawn armor       # Armor Smith (/wgear)
/central npc spawn mage        # Mage Master (/class)
/central npc spawn jobs        # Jobs Broker (/jobs browse)
/central npc spawn wave        # Wave Commander (/wave join)
/central npc spawn rankings    # Hall of Fame (/leaderboard)
/central npc spawn shop        # Server Shop (/shop)
/central npc spawn daily       # Daily Rewards (/daily)
/central npc spawn rtp         # Wilderness Explorer (/rtp)
/central npc spawn dungeon     # Dungeon Master (/dungeon)
/central npc spawn boss        # Boss Arena (/boss join)
/central npc spawn guide       # Server Guide GUI
```

### C. Set Up Wave Events Arena (`WindRiseGear`)
```text
/wave setcenter                # stand at the center of your wave arena
/wave radius 40                # set radius covering the fight area
/wave start 5                  # quick 5-wave test (/wave stop to cancel)
```

### D. Set Up Random Boss Arena (`WindRiseBossEvents` + `WindRiseBosses`)
```text
/boss setspawn                 # exact spot where bosses spawn
/boss setjoin                  # safe spot where /boss join teleports players
/boss list                     # verify detected bosses (incl. silbon & krampus)
/boss status                   # verify next scheduled PHT spawn time
/boss spawn now silbon         # instant test spawn (/boss stop to cancel)
/wrboss spawn krampus          # direct standalone test spawn (/wrboss killall to clear)
/wrboss give <player> silbon_sack
```

### E. Set Up Infinite Dungeons (`WindRiseDungeons`)
```text
/dungeon setexit               # stand at Central (or wherever teams return on wipe/leave)
/dungeon arenas                # list loaded schematic arenas (if any were added)
/dungeon start 1               # test Floor 1
/dungeon start 50              # test Floor 50 OP Boss
/dungeon testloot 50           # preview Floor 50 Mythic loot rolls
```

### F. Test Boss Weapons & Pity System (`WindRiseBossWeapons`)
```text
/bw list                       # list all 53 boss weapon IDs
/bw give childe                # give yourself a Mythic boss weapon (e.g. Delusion Unleashed)
/bw info                       # inspect Passive, [Use], and [Ult] of held weapon
/bw mobilemode                 # toggle Bedrock/mobile double-tap Ultimate trigger
/pity                          # check your shared Boss Weapon Pity progress
/bw setpity <player> 9         # test guaranteed 10/10 Mythic Pity Drop on next boss kill
```

### G. Set Up Security & Anti-Lag (`WindRiseSecurity`)
```text
/register <pass> <pass>        # Owner: join FIRST on your OP account to lock your username!
/lag                           # check live TPS, MSPT, RAM, chunks & top worlds
/wrsec status                  # verify Auth, Anti-Lag, and Exploit Guard status
/wrsec clearitems              # manually sweep old junk ground items (valuables protected)
/wrsec alts <player>           # check accounts sharing the same IP
/wrsec resetpass <player> <pw> # safely reset a forgotten password without losing progress
```

---

## 5. Permissions

| Plugin | Player Permission (default `true`) | Admin Permission (default `op`) |
|---|---|---|
| `WindRiseGear` | `windrisegear.use` | `windrisegear.admin` |
| `WindRiseDungeons` | `windrisedungeons.use` | `windrisedungeons.admin` |
| `WindRiseBossEvents` | `windrisebossevents.use` | `windrisebossevents.admin` |
| `WindRiseBosses` | — | `wrboss.admin` |
| `BossWeapons` (`WindRiseBossWeapons`) | `bossweapons.use` | `bossweapons.admin` |
| `WindRiseBuilds` | — | `windrisebuilds.admin` |
| `WindRiseSafeZones` | — | `windrisesafezones.admin` |
| `WindRiseSecurity` | `windrisesecurity.use` | `windrisesecurity.admin` *(+ `windrisesecurity.bypass`)* |

---

## 6. Safely Upgrading Plugins

1. Stop your server.
2. Delete only the old `.jar` file (e.g. `WindRiseDungeons-1.2.0.jar`) and drop the new `.jar` into `plugins/`.
3. **Do NOT delete `data.yml`, `pity.yml`, `players.yml`, or `auth.yml`** — they store your saved hub coordinates, boss/wave spawn points, leaderboards, daily streaks, dungeon checkpoints, Boss Weapon Pity progress, Mobile Mode toggles, and registered player accounts.
4. Either merge new options from the updated default `config.yml` or back up your old `config.yml`, regenerate a fresh one on startup, and copy your custom values over.
5. Start the server and run each plugin's `reload` command after any config edits.
