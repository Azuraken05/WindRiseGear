package me.windrise.mage;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;

import java.util.List;

public enum MageClass {
    FIRE(
            "Pyromancer", "§c", Material.BLAZE_POWDER, Particle.FLAME, Sound.ITEM_FIRECHARGE_USE,
            "Scorching flames, meteors, and rebirth.",
            List.of(
                    new MageSpell("Fire Bolt", 1, 14, 1.8, SpellType.BOLT, 12, 22, "burn", "Hurl a blazing bolt that ignites foes."),
                    new MageSpell("Flame Ring", 5, 24, 5.0, SpellType.BURST, 16, 6, "burn", "Erupt in a ring of fire around you."),
                    new MageSpell("Inferno", 10, 34, 9.0, SpellType.DOMAIN, 9, 6, "burn", "Create a scorching zone pulsing with fire."),
                    new MageSpell("Meteor", 15, 42, 11.0, SpellType.METEOR, 30, 24, "burn_knock", "Drop a molten meteor on your target."),
                    new MageSpell("Phoenix Storm", 20, 52, 14.0, SpellType.BURST, 34, 9, "burn_heal", "Explode in phoenix fire and mend yourself."),
                    new MageSpell("Solar Lance", 26, 48, 9.5, SpellType.BEAM, 36, 28, "burn_pierce", "Fire a piercing beam of solar energy."),
                    new MageSpell("Magma Dash", 34, 38, 7.0, SpellType.DASH, 28, 12, "burn", "Surge forward leaving blazing magma behind."),
                    new MageSpell("Supernova", 42, 75, 20.0, SpellType.METEOR, 62, 26, "burn_knock", "Unleash a colossal star-fire impact.")
            ),
            List.of(
                    new MagePerk(1, "Ember Skin", "Permanent Fire Resistance."),
                    new MagePerk(15, "Cauterize", "+15% spell damage vs burning foes."),
                    new MagePerk(30, "Pyre Fuel", "-15% spell mana cost."),
                    new MagePerk(45, "Phoenix Rebirth", "Survive lethal hit at 50% HP + blast (5m CD).")
            )
    ),
    FROST(
            "Cryomancer", "§b", Material.BLUE_ICE, Particle.SNOWFLAKE, Sound.BLOCK_GLASS_BREAK,
            "Chilling slows, frost shields, and shatter bursts.",
            List.of(
                    new MageSpell("Ice Shard", 1, 14, 1.8, SpellType.BOLT, 11, 22, "slow", "Launch a piercing shard of ice."),
                    new MageSpell("Frost Nova", 5, 24, 5.5, SpellType.BURST, 15, 6.5, "freeze", "Blast nearby foes and chill them solid."),
                    new MageSpell("Blizzard", 10, 36, 10.0, SpellType.DOMAIN, 9, 7, "slow", "Summon a howling snowstorm domain."),
                    new MageSpell("Glacier Spike", 15, 40, 8.5, SpellType.BEAM, 28, 26, "freeze", "Skewer enemies along a frozen lance."),
                    new MageSpell("Absolute Zero", 20, 56, 15.0, SpellType.BURST, 36, 9, "freeze_weak", "Flash-freeze everything around you."),
                    new MageSpell("Rime Chain", 26, 46, 9.0, SpellType.CHAIN, 28, 20, "slow", "Bounce freezing shards across 5 foes."),
                    new MageSpell("Glacial Step", 34, 34, 6.5, SpellType.DASH, 24, 12, "freeze", "Glide forward chilling enemies passed."),
                    new MageSpell("Eternal Winter", 42, 74, 19.0, SpellType.DOMAIN, 16, 9, "freeze_weak", "Conjure a lethal blizzard domain.")
            ),
            List.of(
                    new MagePerk(1, "Frostborn", "Immune to freeze + Speed I on ice/snow."),
                    new MagePerk(15, "Brittle Chill", "Spells inflict Slowness II & Weakness I."),
                    new MagePerk(30, "Ice Barrier", "Periodic Absorption II shield."),
                    new MagePerk(45, "Shatterpoint", "+25% spell damage to slowed enemies.")
            )
    ),
    STORM(
            "Stormcaller", "§e", Material.LIGHTNING_ROD, Particle.ELECTRIC_SPARK, Sound.ENTITY_LIGHTNING_BOLT_THUNDER,
            "Rapid arcs, chain lightning, and sky wrath.",
            List.of(
                    new MageSpell("Spark", 1, 12, 1.5, SpellType.BOLT, 12, 24, "shock", "Fire a fast electric spark."),
                    new MageSpell("Thunder Strike", 5, 26, 5.5, SpellType.METEOR, 22, 24, "lightning", "Call down a bolt from the sky."),
                    new MageSpell("Tempest", 10, 34, 8.5, SpellType.BURST, 24, 7.5, "shock_knock", "Release a crackling shockwave."),
                    new MageSpell("Chain Surge", 15, 42, 9.0, SpellType.CHAIN, 26, 22, "lightning", "Arc lightning through up to 5 targets."),
                    new MageSpell("Sky Wrath", 20, 56, 14.0, SpellType.METEOR, 42, 26, "lightning", "Call a devastating storm pillar."),
                    new MageSpell("Volt Dash", 26, 36, 6.0, SpellType.DASH, 26, 14, "shock", "Zip forward as pure lightning."),
                    new MageSpell("Railgun Arc", 34, 52, 10.5, SpellType.BEAM, 44, 32, "lightning", "Discharge a long-range plasma beam."),
                    new MageSpell("Eye of the Maelstrom", 42, 76, 19.0, SpellType.DOMAIN, 18, 8.5, "lightning", "Storm zone that continuously strikes foes.")
            ),
            List.of(
                    new MagePerk(1, "Static Stride", "Permanent Speed I."),
                    new MagePerk(15, "Overcharge", "-15% spell cooldowns."),
                    new MagePerk(30, "Grounded", "Lightning immune + 20% less fall damage."),
                    new MagePerk(45, "Thunderlord", "25% chance on hit for bonus lightning arc.")
            )
    ),
    EARTH(
            "Geomancer", "§6", Material.POINTED_DRIPSTONE, Particle.CRIT, Sound.BLOCK_STONE_BREAK,
            "Unbreakable guard, quakes, and titan strength.",
            List.of(
                    new MageSpell("Rock Throw", 1, 14, 1.9, SpellType.BOLT, 13, 20, "knock", "Hurl a dense boulder shard."),
                    new MageSpell("Stone Skin", 5, 22, 10.0, SpellType.BUFF, 10, 4, "stone_buff", "Harden skin with Resistance & Absorption."),
                    new MageSpell("Quake", 10, 32, 8.0, SpellType.BURST, 24, 7.5, "knock_slow", "Crack the earth beneath nearby foes."),
                    new MageSpell("Boulder", 15, 42, 10.5, SpellType.METEOR, 34, 22, "knock", "Smash a massive boulder on target."),
                    new MageSpell("Titan Guard", 20, 48, 16.0, SpellType.BUFF, 18, 7, "titan_buff", "Empower caster & allies with bastion armor."),
                    new MageSpell("Tectonic Pull", 26, 44, 10.0, SpellType.PULL, 28, 18, "slow_knock", "Crush enemies inward with stone jaws."),
                    new MageSpell("Fissure Beam", 34, 50, 10.5, SpellType.BEAM, 42, 26, "knock", "Split the ground forward in a shock line."),
                    new MageSpell("Cataclysm", 42, 74, 20.0, SpellType.DOMAIN, 17, 9, "knock_slow", "Shatter the arena with repeated tremors.")
            ),
            List.of(
                    new MagePerk(1, "Ironhide", "Permanent Resistance I."),
                    new MagePerk(15, "Unshakeable", "40% reduced knockback taken."),
                    new MagePerk(30, "Earthen Vitality", "+4 max health (+2 hearts)."),
                    new MagePerk(45, "Colossus Core", "15% damage reduction + Thorns reflection.")
            )
    ),
    NATURE(
            "Druid", "§a", Material.FLOWERING_AZALEA, Particle.HAPPY_VILLAGER, Sound.BLOCK_GRASS_PLACE,
            "Restorative blooms, snares, and living venom.",
            List.of(
                    new MageSpell("Thorn", 1, 12, 1.6, SpellType.BOLT, 11, 22, "poison", "Shoot a barbed thorn that poisons."),
                    new MageSpell("Bloom", 5, 22, 6.0, SpellType.HEAL, 10, 7, "cleanse", "Heal yourself and nearby allies."),
                    new MageSpell("Great Bloom", 10, 36, 10.0, SpellType.HEAL, 18, 9, "cleanse_regen", "Bursting petal wave that restores health."),
                    new MageSpell("Toxic Garden", 15, 40, 11.0, SpellType.DOMAIN, 10, 7.5, "poison", "Grow a venomous thicket damaging foes."),
                    new MageSpell("Life Tree", 20, 52, 16.0, SpellType.DOMAIN, 12, 9, "ally_heal", "Sprout a sacred grove healing allies."),
                    new MageSpell("Briar Snare", 26, 40, 9.5, SpellType.PULL, 24, 18, "poison_slow", "Drag enemies together with thorny vines."),
                    new MageSpell("Spore Chain", 34, 46, 9.0, SpellType.CHAIN, 32, 22, "poison", "Spread toxic spores across 5 foes."),
                    new MageSpell("Worldtree Blessing", 42, 68, 20.0, SpellType.BUFF, 20, 10, "nature_buff", "Grant massive regen, strength, and vigor.")
            ),
            List.of(
                    new MagePerk(1, "Verdant Pulse", "Passive Regeneration I aura."),
                    new MagePerk(15, "Wild Growth", "+25% healing power on all Heal spells."),
                    new MagePerk(30, "Poison Immunity", "Auto-cleanses Poison & Wither."),
                    new MagePerk(45, "Avatar of Nature", "Spell hits heal you & allies for 1.5 HP.")
            )
    ),
    SHADOW(
            "Necromancer", "§8", Material.WITHER_ROSE, Particle.SMOKE, Sound.ENTITY_WITHER_SHOOT,
            "Soul siphon, wither curses, and grim executes.",
            List.of(
                    new MageSpell("Soul Bolt", 1, 13, 1.7, SpellType.BOLT, 12, 22, "wither", "Send a dark bolt that decays foes."),
                    new MageSpell("Curse", 5, 24, 6.0, SpellType.BURST, 17, 6.5, "wither_weak", "Weaken and wither enemies around you."),
                    new MageSpell("Soul Harvest", 10, 34, 9.0, SpellType.PULL, 22, 16, "lifesteal", "Pull foes in and drain their essence."),
                    new MageSpell("Reaper Touch", 15, 42, 9.0, SpellType.BEAM, 34, 24, "wither_heal", "Slash a spectral beam reaping health."),
                    new MageSpell("Death Field", 20, 56, 15.0, SpellType.DOMAIN, 14, 8, "wither", "Shroud an area in decaying shadow."),
                    new MageSpell("Phantom Blink", 26, 36, 6.5, SpellType.DASH, 28, 13, "wither", "Blink through shadows harming enemies."),
                    new MageSpell("Wither Chain", 34, 48, 9.5, SpellType.CHAIN, 36, 22, "wither", "Leap necrosis through up to 5 enemies."),
                    new MageSpell("Eclipse Requiem", 42, 76, 20.0, SpellType.METEOR, 64, 26, "wither_weak", "Crash a dead moon onto your foes.")
            ),
            List.of(
                    new MagePerk(1, "Nightstalker", "Permanent Night Vision."),
                    new MagePerk(15, "Soul Siphon", "12% spell lifesteal."),
                    new MagePerk(30, "Dusk Veil", "+15% spell damage in darkness/night."),
                    new MagePerk(45, "Grim Execution", "+30% spell damage vs targets under 35% HP.")
            )
    ),
    HOLY(
            "Paladin", "§f", Material.GOLDEN_APPLE, Particle.END_ROD, Sound.BLOCK_AMETHYST_BLOCK_CHIME,
            "Radiant smites, sacred wards, and divine grace.",
            List.of(
                    new MageSpell("Light Ray", 1, 13, 1.8, SpellType.BEAM, 12, 24, "smite", "Pierce foes with a ray of pure light."),
                    new MageSpell("Mend", 5, 22, 5.5, SpellType.HEAL, 11, 7, "cleanse", "Restore health and purify ailments."),
                    new MageSpell("Sanctuary", 10, 36, 11.0, SpellType.DOMAIN, 10, 8, "ally_heal", "Bless the ground with healing light."),
                    new MageSpell("Judgement", 15, 42, 10.0, SpellType.METEOR, 33, 24, "smite", "Drop a radiant hammer on your target."),
                    new MageSpell("Divine Grace", 20, 48, 16.0, SpellType.BUFF, 16, 9, "holy_buff", "Shield allies with grace and resistance."),
                    new MageSpell("Radiant Chain", 26, 46, 9.0, SpellType.CHAIN, 32, 22, "smite", "Arc blinding light between 5 enemies."),
                    new MageSpell("Seraphic Dash", 34, 38, 7.0, SpellType.DASH, 28, 13, "smite_heal", "Dash on wings of light harming foes."),
                    new MageSpell("Heaven's Wrath", 42, 76, 20.0, SpellType.METEOR, 62, 28, "smite_knock", "Bring down a heavenly pillar of justice.")
            ),
            List.of(
                    new MagePerk(1, "Blessed Aura", "Immune to Blindness/Darkness."),
                    new MagePerk(15, "Smite the Unholy", "+25% spell damage vs Undead & Bosses."),
                    new MagePerk(30, "Aegis of Light", "10% damage reduction + +4 ally heal radius."),
                    new MagePerk(45, "Divine Intervention", "Regen III + Absorption III under 30% HP (60s CD).")
            )
    ),
    ARCANE(
            "Archmage", "§d", Material.ENDER_EYE, Particle.ENCHANT, Sound.ENTITY_ENDERMAN_TELEPORT,
            "Pure mana mastery, blinks, and singularities.",
            List.of(
                    new MageSpell("Arcane Missile", 1, 12, 1.5, SpellType.BOLT, 12, 24, "arcane", "Launch a homing-fast arcane bolt."),
                    new MageSpell("Blink", 5, 18, 4.5, SpellType.DASH, 14, 12, "arcane", "Teleport forward in a burst of runes."),
                    new MageSpell("Arcane Blast", 10, 32, 7.5, SpellType.BURST, 26, 7.5, "arcane_knock", "Detonate unstable mana around you."),
                    new MageSpell("Void Lance", 15, 42, 8.5, SpellType.BEAM, 34, 28, "pierce", "Lance straight through enemy ranks."),
                    new MageSpell("Singularity", 20, 52, 13.0, SpellType.PULL, 36, 22, "slow", "Collapse space pulling all foes inward."),
                    new MageSpell("Runic Chain", 26, 44, 8.5, SpellType.CHAIN, 32, 24, "arcane", "Bounce arcane runes across 5 targets."),
                    new MageSpell("Astral Overdrive", 34, 46, 15.0, SpellType.BUFF, 16, 6, "arcane_buff", "Surge speed, strength, and mana flow."),
                    new MageSpell("Arcane Annihilation", 42, 78, 19.0, SpellType.DOMAIN, 20, 9, "pierce", "Erase foes inside a rune matrix.")
            ),
            List.of(
                    new MagePerk(1, "Mana Conduit", "-12% mana cost on all spells."),
                    new MagePerk(15, "Arcane Intellect", "+15% spell power across all spells."),
                    new MagePerk(30, "Spellweaver", "-15% spell cooldowns."),
                    new MagePerk(45, "Archmage Mastery", "20% chance to refund 50% mana on cast.")
            )
    ),
    BLOOD(
            "Hemomancer", "§4", Material.REDSTONE, Particle.DAMAGE_INDICATOR, Sound.ENTITY_PHANTOM_BITE,
            "Relentless lifesteal and low-HP frenzy.",
            List.of(
                    new MageSpell("Crimson Dart", 1, 12, 1.5, SpellType.BOLT, 13, 22, "lifesteal", "Fire a dart that sips enemy vitality."),
                    new MageSpell("Blood Boil", 5, 24, 5.5, SpellType.BURST, 18, 6.5, "lifesteal", "Detonate boiling blood around you."),
                    new MageSpell("Sanguine Pact", 10, 28, 12.0, SpellType.BUFF, 12, 4, "blood_buff", "Empower yourself with furious strength."),
                    new MageSpell("Vampiric Grasp", 15, 38, 9.0, SpellType.PULL, 28, 18, "lifesteal", "Rip foes inward while draining life."),
                    new MageSpell("Crimson Lance", 20, 44, 8.5, SpellType.BEAM, 36, 26, "lifesteal", "Impale enemies with a blood spear."),
                    new MageSpell("Hemorrhage Chain", 26, 48, 9.5, SpellType.CHAIN, 34, 22, "lifesteal", "Jump bleeding arcs across 5 targets."),
                    new MageSpell("Blood Rush", 34, 36, 6.5, SpellType.DASH, 30, 14, "lifesteal", "Tear through foes in a crimson blur."),
                    new MageSpell("Scarlet Moon", 42, 74, 20.0, SpellType.DOMAIN, 18, 9, "lifesteal", "Bath the arena in a draining blood moon.")
            ),
            List.of(
                    new MagePerk(1, "Bloodthirst", "10% spell lifesteal."),
                    new MagePerk(15, "Frenzy", "Up to +25% spell damage as HP drops."),
                    new MagePerk(30, "Vital Reservoir", "+4 max health (+2 hearts)."),
                    new MagePerk(45, "Crimson Lord", "20% lifesteal + Speed II/Str I on kills.")
            )
    ),
    CHRONO(
            "Chronomancer", "§3", Material.CLOCK, Particle.PORTAL, Sound.BLOCK_NOTE_BLOCK_CHIME,
            "Bend cooldowns, dodge blows, and stop time.",
            List.of(
                    new MageSpell("Time Bolt", 1, 13, 1.5, SpellType.BOLT, 11, 24, "slow", "Strike enemies with warped time."),
                    new MageSpell("Haste Field", 5, 22, 10.0, SpellType.BUFF, 12, 7, "chrono_buff", "Accelerate yourself and allies."),
                    new MageSpell("Temporal Shift", 10, 24, 5.5, SpellType.DASH, 18, 13, "slow", "Phase forward leaving afterimages."),
                    new MageSpell("Stasis Nova", 15, 38, 9.5, SpellType.BURST, 26, 8, "freeze_weak", "Lock nearby foes in sluggish stasis."),
                    new MageSpell("Chrono Beam", 20, 44, 8.5, SpellType.BEAM, 34, 28, "slow", "Age enemies rapidly with a time beam."),
                    new MageSpell("Time Loop", 26, 42, 12.0, SpellType.HEAL, 20, 6, "cleanse_regen", "Rewind your wounds back to safety."),
                    new MageSpell("Paradox Pull", 34, 48, 10.5, SpellType.PULL, 36, 20, "freeze_weak", "Fold time to yank foes to one point."),
                    new MageSpell("Time Stop Domain", 42, 78, 21.0, SpellType.DOMAIN, 17, 9.5, "freeze_weak", "Freeze enemies inside a golden clockwork.")
            ),
            List.of(
                    new MagePerk(1, "Quickened Step", "Permanent Haste I & Speed I."),
                    new MagePerk(15, "Chrono Acceleration", "-20% spell cooldowns."),
                    new MagePerk(30, "Temporal Dodge", "12% chance to negate incoming hits."),
                    new MagePerk(45, "Master of Time", "-15% mana cost + brief Speed II on cast.")
            )
    ),
    VOID(
            "Voidwalker", "§5", Material.CRYING_OBSIDIAN, Particle.REVERSE_PORTAL, Sound.ENTITY_ENDER_DRAGON_FLAP,
            "Armor-piercing rifts and crushing gravity.",
            List.of(
                    new MageSpell("Void Bolt", 1, 13, 1.6, SpellType.BOLT, 13, 24, "pierce", "Fire a bolt of pure nothingness."),
                    new MageSpell("Rift Step", 5, 20, 4.5, SpellType.DASH, 16, 13, "pierce", "Tear through space to blink forward."),
                    new MageSpell("Gravity Well", 10, 34, 9.0, SpellType.PULL, 24, 18, "slow", "Drag all nearby enemies into a rift."),
                    new MageSpell("Null Burst", 15, 40, 8.5, SpellType.BURST, 30, 8, "wither", "Implode space around you."),
                    new MageSpell("Entropy Beam", 20, 46, 9.0, SpellType.BEAM, 38, 28, "pierce", "Disintegrate targets along a dark ray."),
                    new MageSpell("Abyssal Chain", 26, 48, 9.5, SpellType.CHAIN, 36, 22, "pierce", "Jump void fractures through 5 foes."),
                    new MageSpell("Void Meteor", 34, 58, 12.5, SpellType.METEOR, 50, 26, "knock", "Crash condensed dark matter down."),
                    new MageSpell("Event Horizon", 42, 80, 20.0, SpellType.DOMAIN, 20, 9.5, "pull_tick", "Pull and shred foes inside a black hole.")
            ),
            List.of(
                    new MagePerk(1, "Weightless", "Zero fall damage."),
                    new MagePerk(15, "Rift Piercer", "+18% spell damage ignoring armor."),
                    new MagePerk(30, "Void Shield", "20% reduced projectile & magic damage."),
                    new MagePerk(45, "Abyssal Hunger", "Every 4th cast deals +45% burst damage.")
            )
    ),
    WIND(
            "Galeweaver", "§7", Material.FEATHER, Particle.CLOUD, Sound.ENTITY_PHANTOM_FLAP,
            "Weightless mobility, cyclones, and gale blades.",
            List.of(
                    new MageSpell("Gale Slash", 1, 11, 1.4, SpellType.BOLT, 11, 24, "knock", "Slice the air with a swift blade."),
                    new MageSpell("Updraft Dash", 5, 18, 4.0, SpellType.DASH, 16, 15, "launch", "Vault forward on roaring wind."),
                    new MageSpell("Cyclone Burst", 10, 30, 7.0, SpellType.BURST, 22, 8, "knock_launch", "Blast enemies skyward around you."),
                    new MageSpell("Vacuum Pull", 15, 36, 9.0, SpellType.PULL, 24, 20, "slow", "Draw distant enemies into a vortex."),
                    new MageSpell("Zephyr Blessing", 20, 34, 14.0, SpellType.BUFF, 14, 8, "wind_buff", "Grant blistering speed and leap."),
                    new MageSpell("Razor Wind", 26, 44, 8.0, SpellType.BEAM, 34, 30, "knock", "Carve through enemies with pressure."),
                    new MageSpell("Chain Squall", 34, 46, 8.5, SpellType.CHAIN, 34, 24, "launch", "Whip storm gusts across 5 targets."),
                    new MageSpell("Hurricane Vortex", 42, 72, 18.0, SpellType.DOMAIN, 17, 10, "pull_tick", "Trapping hurricane pulling & cutting foes.")
            ),
            List.of(
                    new MagePerk(1, "Featherlight", "No fall damage + Jump Boost I."),
                    new MagePerk(15, "Tailwind", "Permanent Speed II."),
                    new MagePerk(30, "Evasive Gale", "15% dodge chance vs melee hits."),
                    new MagePerk(45, "Eye of the Wind", "-20% cooldowns + spells launch & weaken.")
            )
    ),
    WATER(
            "Tidecaller", "§9", Material.HEART_OF_THE_SEA, Particle.SPLASH, Sound.ENTITY_PLAYER_SPLASH,
            "Crushing tides, soothing waves, and whirlpools.",
            List.of(
                    new MageSpell("Aqua Jet", 1, 12, 1.6, SpellType.BOLT, 12, 24, "slow", "Blast pressurized water at a foe."),
                    new MageSpell("Tidal Wave", 5, 24, 5.5, SpellType.BURST, 18, 7.5, "knock_slow", "Surge outward sweeping foes back."),
                    new MageSpell("Soothing Tide", 10, 26, 8.0, SpellType.HEAL, 14, 8, "cleanse", "Wash away wounds and debuffs."),
                    new MageSpell("Riptide Dash", 15, 28, 6.0, SpellType.DASH, 24, 15, "knock", "Propell forward like a trident surge."),
                    new MageSpell("Whirlpool", 20, 42, 10.5, SpellType.PULL, 30, 19, "slow", "Drag foes into a crushing maelstrom."),
                    new MageSpell("Hydro Cannon", 26, 48, 9.0, SpellType.BEAM, 38, 28, "knock", "Unleash a high-pressure sea beam."),
                    new MageSpell("Tsunami Drop", 34, 58, 13.0, SpellType.METEOR, 50, 24, "knock_slow", "Drop a towering wave on your target."),
                    new MageSpell("Abyssal Ocean", 42, 74, 19.0, SpellType.DOMAIN, 18, 9.5, "slow", "Flood the area with crushing pressure.")
            ),
            List.of(
                    new MagePerk(1, "Amphibious", "Water Breathing + Dolphin's Grace in water."),
                    new MagePerk(15, "Flowing Mana", "-15% spell mana cost."),
                    new MagePerk(30, "Tidal Mend", "Regen I in water/rain + +20% healing."),
                    new MagePerk(45, "Ocean's Wrath", "+25% spell damage in rain/water or vs Nether/burning.")
            )
    ),
    CELESTIAL(
            "Starweaver", "§b", Material.NETHER_STAR, Particle.END_ROD, Sound.BLOCK_BEACON_ACTIVATE,
            "Cosmic beams, starlight heals, and falling stars.",
            List.of(
                    new MageSpell("Starbolt", 1, 13, 1.5, SpellType.BOLT, 13, 26, "arcane", "Launch a gleaming shard of starlight."),
                    new MageSpell("Starlight Heal", 5, 24, 6.5, SpellType.HEAL, 12, 8, "cleanse_regen", "Bathe yourself & allies in starlight."),
                    new MageSpell("Astral Dash", 10, 26, 5.5, SpellType.DASH, 20, 14, "arcane", "Streak forward like a shooting star."),
                    new MageSpell("Constellation Chain", 15, 42, 8.5, SpellType.CHAIN, 30, 24, "smite", "Connect up to 5 foes in radiant stars."),
                    new MageSpell("Starfall", 20, 54, 12.5, SpellType.METEOR, 44, 28, "knock", "Call down a brilliant falling star."),
                    new MageSpell("Nebula Pull", 26, 46, 10.0, SpellType.PULL, 32, 20, "slow", "Bend gravity in a swirling nebula."),
                    new MageSpell("Quasar Beam", 34, 54, 10.0, SpellType.BEAM, 46, 32, "pierce", "Fire a blinding beam of cosmic fire."),
                    new MageSpell("Cosmic Eclipse", 42, 80, 20.0, SpellType.DOMAIN, 20, 10, "smite", "Rain astral energy across a wide zone.")
            ),
            List.of(
                    new MagePerk(1, "Starlight Grace", "Permanent Night Vision + Speed I."),
                    new MagePerk(15, "Cosmic Amplification", "+18% spell damage & +15% healing."),
                    new MagePerk(30, "Astral Barrier", "Periodic Absorption II + 10% dmg reduction."),
                    new MagePerk(45, "Ascendant Star", "15% chance on cast to drop a free Starbolt meteor.")
            )
    );

    public final String displayName;
    public final String color;
    public final Material icon;
    public final Particle particle;
    public final Sound sound;
    public final String tagline;
    public final List<MageSpell> spells;
    public final List<MagePerk> perks;

    MageClass(String displayName, String color, Material icon, Particle particle, Sound sound,
              String tagline, List<MageSpell> spells, List<MagePerk> perks) {
        this.displayName = displayName;
        this.color = color;
        this.icon = icon;
        this.particle = particle;
        this.sound = sound;
        this.tagline = tagline;
        this.spells = spells;
        this.perks = perks;
    }

    public static MageClass fromName(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            for (MageClass mc : values()) {
                if (mc.displayName.equalsIgnoreCase(raw.trim())) {
                    return mc;
                }
            }
            return null;
        }
    }
}
