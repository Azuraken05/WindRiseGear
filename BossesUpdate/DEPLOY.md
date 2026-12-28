# WindRise Bosses Update — El Silbón & Krampus (`BossesUpdate/`)

Ready-to-deploy bundle containing **both new folklore bosses**, the updated **Boss Events** scheduler hook, pixel-art textures, **merged Java v9** & **Bedrock v4** resource packs, and updated **Geyser custom mappings**.

---

## Files to Upload (`BossesUpdate/output/`)

| File | Upload To |
|---|---|
| `WindRiseBosses-1.2.0.jar` | `server/plugins/` *(replaces `1.0.0` / `1.1.0` / `1.1.1`)* |
| `WindRiseBossEvents-1.2.0.jar` | `server/plugins/` *(replaces `WindRiseBossEvents-1.1.0.jar`)* |
| `WindRise-BossGear-Java-v9.zip` | Upload to GitHub Releases → update `server.properties` (see below) |
| `Geyser-Spigot/packs/WindRise-BossGear-Bedrock-v4.mcpack` | `server/plugins/Geyser-Spigot/packs/` *(replaces `v3.mcpack`)* |
| `Geyser-Spigot/custom_mappings/windrise_weapons.json` | `server/plugins/Geyser-Spigot/custom_mappings/` |
| `Geyser-Spigot/custom_mappings/windrise_armor.json` | `server/plugins/Geyser-Spigot/custom_mappings/` |

*(A standalone `WindRiseBosses_RP.zip` is also included if you ever want the new boss assets separately.)*

---

## `server.properties` Update (Java Resource Pack v9)

After uploading `WindRise-BossGear-Java-v9.zip` to your GitHub Releases (e.g., tag `V9`), update these two lines in `server.properties`:

```properties
require-resource-pack=true
resource-pack=https\://github.com/Azuraken05/texturePack/releases/download/V9/WindRise-BossGear-Java-v9.zip
resource-pack-sha1=50ed8da05286178b7f8bdb8cac8c968430c4edae
```

*(Exact SHA-1 hashes for all generated packs are saved in `output/SHA1_HASHES.txt`.)*

---

## What's Inside

### 1. El Silbón (The Whistler)
- **Visuals:** `1.35x` scaled `Wither Skeleton` wearing **El Silbón's Wide Hat** (`windrise:silbon_hat`, CMD `1001`), matching tattered brown poncho armor (`windrise:silbon`), and carrying the **Sack of Whistling Bones** (`windrise:silbon_sack`, CMD `1002`), trailing `ASH` & `SOUL` particles. Live BossBar + overhead `❤ cur/max` HP display.
- **Stats:** `800 HP` · `10 Armor` · `13 Attack Damage` · `10 Slam Damage` · White BossBar (`Phase I` / `Phase II`).
- **Signature Mechanics:**
  - **Inverted Whistle Sound:** Quiet when *close*, loud when *far*!
  - **Stalk & Ambush:** Teleports behind targeted players who look away too long.
  - **Bone Sack Slam:** AoE bone block explosion + `Darkness` (3s) + `Slowness II` (4s).
  - **Phase 2 (< 50% HP):** Speed boost, faster whistles, summons **3 Restless Bones** minions.
- **Drops:** **Sack of Whistling Bones** (right-click launches Bone Shockwave; handed off automatically to `WindRiseBossWeapons 2.2.0` when installed), `15–25` Diamonds, `500` XP.

### 2. Krampus (The Yule Punisher)
- **Visuals:** `1.35x` scaled `Piglin Brute` wearing **Krampus Horns** (`windrise:krampus_horns`, CMD `2001`), wielding **Krampus's Birch Rod** (`windrise:krampus_rod`, CMD `2002`) and **Rusted Chains** (`windrise:rusted_chains`, CMD `2003`), trailing `SNOWFLAKE`, `FLAME`, and `SMOKE`. Live BossBar + overhead `❤ cur/max` HP display.
- **Stats:** `950 HP` · `12 Armor` · `15 Attack Damage` · `9 Chain` · `5 Flurry` · `7 Ring` · `8.5 Lightning` · Red BossBar (`Phase I` / `Phase II`).
- **Signature Mechanics:**
  - **Chain Pull:** Pulls the farthest player within 18 blocks straight to Krampus with chain particles.
  - **Birch Rod Flurry:** Fast 3-hit melee combo stripping hunger & applying `Weakness I` (5s).
  - **Naughty List Mark:** Marks a random player for 5s with `Glowing` + red particles (`1.25x` damage taken from Krampus).
  - **Phase 2 (< 40% HP):** Frost-fire ring (`SNOWFLAKE` + `SOUL_FIRE_FLAME`), spawns **2 Coal Imp** vexes, and strikes arena lightning.
- **Drops:** **Krampus's Birch Rod** (`Slowness II` + ignite; handed off automatically to `WindRiseBossWeapons 2.2.0` when installed), **Lump of Cursed Coal** (`windrise:cursed_coal`, CMD `2004`, right-click Frost-Ember Nova), `20–35` Diamonds, `750` XP.

### 3. Custom Audio (Optional)
Pitched vanilla fallback sounds are enabled by default (`sounds.use-vanilla-fallback: true` in `plugins/WindRiseBosses/config.yml`).
To swap in custom `.ogg` audio files, see `WindRiseBosses_RP/README_SOUNDS.txt`, then re-run `tools/BuildBossPacks.java`.

---

## Commands & Test Checklist

### Direct Admin Commands (`wrboss.admin`)
```text
/wrboss spawn silbon
/wrboss spawn krampus
/wrboss give <player> silbon_sack
/wrboss give <player> krampus_rod
/wrboss give <player> cursed_coal
/wrboss mobilemode
/wrboss killall
/wrboss reload
```

### Hourly Boss Arena Hook (`WindRiseBossEvents 1.2.0`)
```text
/boss list                   # Confirm 'silbon' and 'krampus' appear
/boss spawn now silbon       # Instant Boss Arena test (+ DiscordSRV alert)
/boss spawn now krampus      # Instant Boss Arena test (+ DiscordSRV alert)
```
*(Killing El Silbón or Krampus also counts automatically toward **Most Boss Kills** on `/leaderboard` in `WindRiseGear 1.5.0`!)*
