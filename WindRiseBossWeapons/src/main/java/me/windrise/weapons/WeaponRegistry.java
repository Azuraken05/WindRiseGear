package me.windrise.weapons;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public final class WeaponRegistry {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final Map<String, BossWeaponProfile> byBoss = new LinkedHashMap<>();
    private final Map<String, BossWeaponProfile> bySlug = new HashMap<>();
    private final NamespacedKey bossKey;
    private final NamespacedKey oldBossWeaponKey;
    private final NamespacedKey wrBossItemKey;

    public WeaponRegistry(BossWeaponsPlugin plugin) {
        this.bossKey = new NamespacedKey(plugin, "boss_id");
        this.oldBossWeaponKey = NamespacedKey.fromString("bossweapons:weapon");
        this.wrBossItemKey = NamespacedKey.fromString("windrisebosses:wrboss_item");
        registerAll();
    }

    public Collection<BossWeaponProfile> all() {
        return Collections.unmodifiableCollection(byBoss.values());
    }

    public BossWeaponProfile getByBoss(String id) {
        if (id == null) return null;
        return byBoss.get(id.toLowerCase(Locale.ROOT));
    }

    public BossWeaponProfile match(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR || isArmor(stack.getType())) return null;
        if (!stack.hasItemMeta()) return null;
        ItemMeta meta = stack.getItemMeta();
        var pdc = meta.getPersistentDataContainer();

        // 1. Direct v2 boss_id PDC
        String bId = pdc.get(bossKey, PersistentDataType.STRING);
        if (bId != null) {
            BossWeaponProfile p = byBoss.get(bId.toLowerCase(Locale.ROOT));
            if (p != null) return p;
        }

        // 2. WindRiseBosses PDC (silbon_sack, krampus_rod)
        if (wrBossItemKey != null) {
            String wrId = pdc.get(wrBossItemKey, PersistentDataType.STRING);
            if (wrId != null) {
                BossWeaponProfile p = bySlug.get(normalize(wrId));
                if (p != null) return p;
            }
        }

        // 3. Legacy BossWeapons 1.0 PDC
        if (oldBossWeaponKey != null) {
            String oldId = pdc.get(oldBossWeaponKey, PersistentDataType.STRING);
            if (oldId != null) {
                BossWeaponProfile p = bySlug.get(normalize(oldId));
                if (p != null) return p;
            }
        }

        // 4. Modern Paper 26.3 item_model (windrise:<slug>)
        try {
            NamespacedKey model = meta.getItemModel();
            if (model != null && "windrise".equals(model.getNamespace())) {
                BossWeaponProfile p = bySlug.get(normalize(model.getKey()));
                if (p != null) return p;
            }
        } catch (Throwable ignored) {
        }

        // 5. Fallback: plain display name (matches existing already-dropped items!)
        if (meta.hasDisplayName() && meta.displayName() != null) {
            String norm = normalize(PLAIN.serialize(meta.displayName()));
            BossWeaponProfile p = bySlug.get(norm);
            if (p != null) return p;
            // Strip trailing _unbreakable
            if (norm.endsWith("_unbreakable")) {
                p = bySlug.get(norm.substring(0, norm.length() - "_unbreakable".length()));
                if (p != null) return p;
            }
        }
        return null;
    }

    public static boolean isArmor(Material m) {
        String n = m.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS")
                || n.endsWith("_BOOTS") || m == Material.ELYTRA || m == Material.CARVED_PUMPKIN;
    }

    public static String normalize(String raw) {
        if (raw == null) return "";
        String s = raw.toLowerCase(Locale.ROOT)
                .replace("(unbreakable)", "")
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        return s;
    }

    private void reg(String bossId, String bossName, String canonicalName, Material mat, String defaultSlug,
                     double dmg, double spd, double bonusHp, double bonusArmor, double moveBonus,
                     String passiveName, String passiveDesc,
                     String useName, String useDesc, int useCd,
                     String ultName, String ultDesc, int ultCd,
                     String accentHex, String secHex, String... aliases) {
        Set<String> slugs = new LinkedHashSet<>();
        slugs.add(normalize(defaultSlug));
        slugs.add(normalize(canonicalName));
        for (String a : aliases) slugs.add(normalize(a));
        BossWeaponProfile prof = new BossWeaponProfile(
                bossId, bossName, canonicalName, mat, defaultSlug,
                dmg, spd, bonusHp, bonusArmor, moveBonus,
                passiveName, passiveDesc, useName, useDesc, useCd, ultName, ultDesc, ultCd,
                accentHex, secHex, Collections.unmodifiableSet(slugs)
        );
        byBoss.put(bossId, prof);
        for (String sl : slugs) bySlug.put(sl, prof);
    }

    private void registerAll() {
        // 0. Folklore & Seasonal (2)
        reg("silbon", "El Silbón", "Sack of Whistling Bones", Material.IRON_HOE, "silbon_sack",
                19.5, -2.1, 4.0, 0.0, 0.015,
                "Silent Stalker", "+25% behind/dark dmg & Darkness",
                "Bone Shockwave", "Bone shard cone & Slowness II", 5,
                "Whistle of Doom", "Inverted whistle, Invis + mark", 16,
                "#7BF0DC", "#D8E4E8", "silbon_sack", "sack_of_whistling_bones");

        reg("krampus", "Krampus", "Krampus's Birch Rod", Material.BLAZE_ROD, "krampus_rod",
                25.0, -2.3, 8.0, 2.0, 0.0,
                "Naughty List", "Weakness I & hunger strip",
                "Chain Pull", "Yanks target up to 16 blocks", 6,
                "Frost-Fire Judgment", "Ice & soul-fire ring + strikes", 18,
                "#FF594D", "#78ECFF", "krampus_rod", "krampuss_birch_rod", "krampus_s_birch_rod");

        // 1. Standalone (2)
        reg("mahoraga", "Mahoraga", "Mahoraga's Divine Wheel", Material.NETHERITE_SWORD, "mahoraga_s_divine_wheel_unbreakable",
                26.0, -2.3, 10.0, 4.0, 0.0,
                "Adaptation", "Reduces repeat dmg up to 40%",
                "Wheel Turn", "Cleanse, heal 5 hearts & pulse", 8,
                "Divine General's Slash", "12-block golden crescent wave", 18,
                "#FFD966", "#F0F4FF", "mahoraga_s_divine_wheel", "mahoragas_divine_wheel", "wheel_cutter", "divine_generals_axe", "divine_general_s_axe", "eight_handled_trident");

        reg("meta", "M.E.T.A.", "Transcendent Blade", Material.NETHERITE_SWORD, "transcendent_blade_unbreakable",
                23.0, -2.1, 4.0, 2.0, 0.015,
                "Compute", "Crits cut CD by 1s & chain zap",
                "Recursive Step", "Phase-blink; next hit 1.5x dmg", 5,
                "Transcendent Matrix", "6-block rune field for 4s", 20,
                "#00F5FF", "#FF2EF5", "transcendent_blade", "algorithm_blade", "authority_pickaxe", "spatial_rift_bow");

        // 2. Genshin Impact (13)
        reg("dottore", "Il Dottore", "Heretic's Last Experiment", Material.NETHERITE_SWORD, "heretic_s_last_experiment_unbreakable",
                21.5, -2.2, 4.0, 2.0, 0.0,
                "Corrosion", "Applies brief Wither on hit",
                "Alchemical Mist", "Poison + Weakness cloud", 7,
                "Phantom Segment", "Mirroring phantom strikes (6s)", 20,
                "#4CE8F5", "#D94E67", "heretics_last_experiment", "heretic_s_last_experiment", "moonfall_scalpel", "false_moon_staff");

        reg("shouki", "Shouki no Kami", "Terminal Blade", Material.NETHERITE_SWORD, "terminal_blade",
                22.0, -2.1, 6.0, 2.0, 0.01,
                "Electro Conduit", "Chain zap every 3rd strike",
                "Hands of Nirvana", "3 converging violet bolts", 6,
                "Electro Halo", "Zaps foes within 7 blocks (5s)", 20,
                "#A870FF", "#5EE7FF", "setsuna_bow", "prodigals_pickaxe", "prodigal_s_pickaxe");

        reg("childe", "Childe", "Delusion Unleashed", Material.NETHERITE_SWORD, "delusion_unleashed_unbreakable",
                22.5, -2.0, 4.0, 1.0, 0.018,
                "Riptide", "Kills trigger Hydro splash",
                "Foul Dash", "Hydro arc dash-slash", 5,
                "Delusion Mode", "Violet lightning + Str/Spd (8s)", 18,
                "#24B8FF", "#B054FF", "delusion_unleashed", "riptide_glaive", "foul_legacy_bow", "tidal_blade");

        reg("signora", "La Signora", "Ember Frost Blade", Material.NETHERITE_SWORD, "ember_frost_blade",
                22.0, -2.2, 4.0, 1.0, 0.0,
                "Crimson Flame", "Ignites foes with ember burn",
                "Ember Wave", "Sweeping molten fire arc", 5,
                "Frost-Flame Nova", "Freeze + Burn eruption", 18,
                "#FF5938", "#A8EBFF", "hellfire_butterfly_rod", "cullblade");

        reg("knave", "Arlecchino", "Crimson Moon's Semblance", Material.NETHERITE_SWORD, "crimson_moon_s_semblance",
                24.5, -2.1, 4.0, 1.0, 0.015,
                "Bond of Life", "Lifesteal & low-HP bonus dmg",
                "Crimson Execute", "High-speed scythe dash", 5,
                "Blood Moon Slash", "Wide spinning execute wave", 18,
                "#FF243B", "#F2EEF0", "crimson_moon_s_semblance", "scythe_of_the_hearth", "knaves_final_verdict", "the_knave_s_final_verdict", "ashen_lance");

        reg("raiden", "Raiden Shogun", "Musou Isshin", Material.NETHERITE_SWORD, "musou_isshin_unbreakable",
                25.0, -2.0, 4.0, 2.0, 0.015,
                "Resolve", "Hits charge bonus Ult dmg",
                "Stormy Eye", "Coordinated Electro slash (6s)", 8,
                "Musou no Hitotachi", "Massive violet slash line", 18,
                "#C259FF", "#FFE07D", "musou_isshin", "musou_no_hitotachi", "engulfing_lightning", "duel_before_the_throne");

        reg("ronova", "Ronova", "Death's Final Judgment", Material.NETHERITE_SWORD, "death_s_final_judgment_unbreakable",
                24.0, -2.2, 6.0, 2.0, 0.0,
                "Watching Eye", "Marks Glowing & cuts healing",
                "Crimson Gaze", "Piercing eye beam", 6,
                "Threefold Arbiter", "3 laser orbs zap foes (5s)", 20,
                "#FF263B", "#F2ECEE", "deaths_final_judgment", "death_s_final_judgment", "crimson_rule_blade", "soulreaper_blade", "rod_of_the_penitent", "scepter_of_the_dead", "sovereign_s_scepter");

        reg("dvalin", "Stormterror Dvalin", "Calamity of the Stormterror", Material.NETHERITE_SWORD, "calamity_of_the_stormterror_unbreakable",
                21.5, -2.1, 4.0, 1.0, 0.025,
                "Skyward Gale", "+10% speed & feather-fall",
                "Anemo Draw", "Wind blade pulls mobs inward", 5,
                "Storm Vortex", "Lifting tornado around you", 18,
                "#5CF5E3", "#B885FF", "calamity_of_the_stormterror", "stormterrors_fang", "stormterror_s_fang", "gale_bow", "windrunner_bow");

        reg("boreas", "Lupus Boreas", "Howl of the Dominator", Material.NETHERITE_AXE, "howl_of_the_dominator_unbreakable",
                25.5, -2.6, 8.0, 4.0, 0.0,
                "Glacial Bite", "Attacks chill & slow targets",
                "Ice Spikes", "3 advancing glacial spikes", 6,
                "Frostbite Howl", "Resistance I & brief freeze", 19,
                "#6EEBFF", "#FFFFFF", "howl_of_the_dominator", "wolf_fang_axe", "frostbite_glaive");

        reg("azhdaha", "Azhdaha", "Azhdaha's Primordial Fang", Material.NETHERITE_SWORD, "azhdaha_s_primordial_fang_unbreakable",
                26.5, -2.6, 10.0, 5.0, 0.0,
                "Vishap Fortitude", "Heavy base dmg & KB resist",
                "Geo Fissure", "Line of amber shockwaves", 6,
                "Elemental Stomp", "Fire/Ice/Electro bursts", 20,
                "#FFC857", "#B59364", "azhdahas_primordial_fang", "azhdaha_s_primordial_fang", "vishap_fang", "vishap_claw", "earthshaker", "rock_bow");

        reg("apep", "Apep's Oasis", "Heart of the Last Oasis", Material.NETHERITE_PICKAXE, "heart_of_the_last_oasis_unbreakable",
                19.5, -2.2, 8.0, 2.0, 0.0,
                "Oasis Pulse", "Regen 0.5❤/4s in light/grass",
                "Dendro Roots", "Slowness IV + DOT entangle", 7,
                "Blooming Oasis", "Heals allies & hurts foes", 20,
                "#70FF59", "#FFE073", "heart_of_the_last_oasis", "oasis_wardens_spear", "oasis_warden_s_spear", "dendro_thorn_bow", "life_giver_sword");

        reg("narwhal", "All-Devouring Narwhal", "Tusk of the All-Devouring", Material.TRIDENT, "tusk_of_the_all_devouring_unbreakable",
                24.0, -2.2, 6.0, 2.0, 0.01,
                "Cosmic Pierce", "Bonus armor-piercing damage",
                "Starfall Shard", "Drops cosmic meteor shard", 6,
                "Starry Rift", "Gravity pull then star blast", 20,
                "#66F0FF", "#F580E9", "tusk_of_the_all_devouring", "abyssal_blade", "maelstrom_trident", "starfall_bow");

        reg("eroded", "Lord of Eroded Primal Fire", "Primal Fire Dominion", Material.NETHERITE_SWORD, "primal_fire_dominion_unbreakable",
                25.5, -2.4, 8.0, 4.0, 0.0,
                "Abyssal Erosion", "Burn + Wither on hit",
                "Magma Fissure", "Sweeping lava crack line", 6,
                "Primal Burst", "Violet-fire wave + Strength II", 20,
                "#FF9D2E", "#9E2BFF", "primal_fire_dominion", "eroded_greatsword", "primal_fire_bow", "volcano_cleaver");

        // 3. Honkai: Star Rail (7)
        reg("phainon", "Phainon", "Dawn of the Destroyer", Material.NETHERITE_SWORD, "dawn_of_the_destroyer_unbreakable",
                24.5, -2.3, 6.0, 2.0, 0.0,
                "Coreflame Stacks", "Stacks fire/true bonus dmg",
                "Solar Dash", "Radiant golden dash-cleave", 5,
                "Coreflame Ascent", "Solar pillar + gold hearts", 18,
                "#FFD747", "#79AAF5", "dawn_of_the_destroyer", "coreflame_greatsword", "starforged_greatsword", "ashen_lance");

        reg("aha", "Aha, the Elation", "Punchline", Material.NETHERITE_SWORD, "punchline_unbreakable",
                21.5, -2.0, 4.0, 1.0, 0.02,
                "Elation Spark", "Random Speed/Haste/Heal crit",
                "Confetti Bombs", "Bouncing neon explosions", 5,
                "Laughing Finale", "Chaotic firework knockback", 16,
                "#DF78FF", "#38F5E5", "punchline", "jesters_scepter", "jester_s_scepter", "confetti_bow");

        reg("aventurine", "Aventurine", "Blind Bet Shield", Material.NETHERITE_SWORD, "blind_bet_shield_unbreakable",
                20.0, -2.1, 6.0, 3.0, 0.01,
                "All or Nothing", "Every 4th hit grants shield",
                "Chip Fan", "5 emerald casino chips", 5,
                "All-In", "High roll: huge shield + burst", 20,
                "#38F7B4", "#FFE078", "blind_bet_shield", "gamblers_dagger", "gambler_s_dagger", "jackpot_coin_bow");

        reg("hoolay", "Hoolay", "Decimator", Material.NETHERITE_AXE, "decimator_unbreakable",
                25.5, -2.2, 6.0, 2.0, 0.015,
                "Borisin Hunger", "Lifesteal + stacking haste",
                "Feral Lunge", "Savage leap-slash forward", 5,
                "Moon Rage", "Str II, Spd II & bleed (8s)", 19,
                "#FF4545", "#F09E9E", "decimator", "warheads_greataxe", "warhead_s_greataxe", "warlords_greataxe", "warlord_s_greataxe", "horde_spear");

        reg("argenti", "Argenti", "Blooming Justice", Material.NETHERITE_SWORD, "blooming_justice_unbreakable",
                23.5, -2.1, 4.0, 2.0, 0.01,
                "Rose Devotion", "Rising crit bonus stacks",
                "Silver Thrust", "Long piercing lance dash", 5,
                "Merit of Beauty", "Sweeping rose petal storm", 18,
                "#FF5C75", "#FFE6EE", "blooming_justice", "silver_rose_rapier", "petal_bow");

        reg("kingpompom", "King Pom-Pom", "Crown of the Pom-Pom King", Material.NETHERITE_AXE, "crown_of_the_pom_pom_king_unbreakable",
                25.5, -2.6, 8.0, 4.0, 0.0,
                "Heavy Gauge", "High knockback + clang",
                "Rocket Slam", "Ground-slam shockwave", 6,
                "Express Departure", "Golden steam line wave", 18,
                "#FFD86B", "#FF4757", "crown_of_the_pom_pom_king", "alloy_hammer", "flag_of_the_nation");

        reg("yabuli", "Yabuli", "Heart of the Fallen God", Material.NETHERITE_SWORD, "heart_of_the_fallen_god_unbreakable",
                24.0, -2.2, 6.0, 2.0, 0.0,
                "Ichor Bane", "Bonus dmg vs high-HP foes",
                "Bleeding Crescent", "Crimson slash arc", 6,
                "Halo Detonation", "Wither + heavy AoE burst", 20,
                "#E64552", "#FFC266", "heart_of_the_fallen_god", "fallen_spear", "godblood_cleaver");

        // 4. Jujutsu Kaisen (4)
        reg("sukuna", "Ryomen Sukuna", "Ryomen's Dismantle", Material.NETHERITE_SWORD, "ryomen_s_dismantle_unbreakable",
                25.0, -2.0, 4.0, 1.0, 0.015,
                "Cleave", "Bleed ticks on every hit",
                "Dismantle", "Rapid forward crimson slashes", 5,
                "Malevolent Shrine", "5s slashing dome AoE", 20,
                "#FF2942", "#FFD46E", "ryomens_dismantle", "ryomen_s_dismantle", "malevolent_cleaver", "fuga_bow");

        reg("gojo", "Satoru Gojo", "Hollow Purple", Material.NETHERITE_SWORD, "hollow_purple_unbreakable",
                24.5, -2.0, 6.0, 3.0, 0.015,
                "Infinity", "Deflects projectiles & KB",
                "Blue & Red", "Pulls foes in then blasts out", 6,
                "Hollow Purple", "Slow obliterating void sphere", 20,
                "#C78FFF", "#4CE8FF", "hollow_purple", "six_eyes_blade", "infinity_bow");

        reg("jogo", "Jogo", "Coffin of the Iron Mountain", Material.NETHERITE_AXE, "coffin_of_the_iron_mountain_unbreakable",
                25.5, -2.5, 8.0, 3.0, 0.0,
                "Volcanic Body", "Fire immunity while held",
                "Lava Boulder", "Bouncing molten projectile", 6,
                "Iron Mountain", "Ring of magma geysers", 20,
                "#FFA52E", "#FFD23B", "coffin_of_the_iron_mountain", "volcano_cleaver", "ember_insect_bow");

        reg("hakari", "Kinji Hakari", "Idle Death Gamble", Material.NETHERITE_SWORD, "idle_death_gamble_unbreakable",
                22.0, -2.0, 6.0, 1.0, 0.015,
                "Lucky Fever", "Crits restore HP & hunger",
                "Pachinko Burst", "Neon-green slash burst", 5,
                "Idle Death Gamble", "Regen III, Spd II & Str I (8s)", 20,
                "#42FF7B", "#D6C4F5", "idle_death_gamble", "rough_energy_gauntlet", "jackpot_coin_bow");

        // 5. JoJo's Bizarre Adventure (6)
        reg("mih", "Made in Heaven", "Universe Reset", Material.NETHERITE_SWORD, "universe_reset_unbreakable",
                22.0, -1.85, 4.0, 1.0, 0.04,
                "Acceleration", "+20% move & attack speed",
                "Speed Dash", "Multi-hit blinding dash", 5,
                "Time Acceleration", "Spd/Haste III & slows foes (8s)", 20,
                "#66F0FF", "#FFE27D", "universe_reset", "puccis_knife", "pucci_s_knife", "accelerated_bow");

        reg("gerequiem", "Gold Experience Requiem", "Return to Zero", Material.NETHERITE_SWORD, "return_to_zero_unbreakable",
                22.0, -2.1, 6.0, 3.0, 0.0,
                "Life Reflection", "Reflects melee damage back",
                "Emerald Strike", "Restorative emerald blow", 6,
                "Return to Zero", "Blocks dmg (3s) + blasts back", 22,
                "#FFE06E", "#2CB566", "return_to_zero", "life_giver_sword", "requiem_arrow");

        reg("theworld", "The World", "ZA WARUDO", Material.NETHERITE_SWORD, "za_warudo_unbreakable",
                25.5, -2.1, 6.0, 3.0, 0.01,
                "Ambush Stop", "Bonus backstab damage",
                "Knife Volley", "Throws 5 golden knives", 5,
                "ZA WARUDO", "Freezes nearby mobs (3s)", 22,
                "#FFE359", "#38FFE4", "za_warudo", "dios_knife", "dio_s_knife", "road_roller_axe");

        reg("killerqueen", "Killer Queen", "Bites the Dust", Material.NETHERITE_SWORD, "bites_the_dust_unbreakable",
                22.0, -2.1, 4.0, 1.0, 0.01,
                "First Bomb", "Plants invisible bomb mark",
                "Detonate", "Safely explodes marked foes", 5,
                "Sheer Heart Attack", "Homing fiery spark chase", 18,
                "#FFC2E0", "#FF8833", "bites_the_dust", "kiras_coin_blade", "kira_s_coin_blade", "sheer_heart_bow");

        reg("d4c", "D4C", "Love Train", Material.NETHERITE_SWORD, "love_train_unbreakable",
                21.5, -2.1, 6.0, 2.0, 0.01,
                "Dimension Slip", "10% incoming damage dodge",
                "Flag Blink", "Safe dimensional blink", 6,
                "Love Train", "Deflects projectiles (4s)", 20,
                "#6CB5E6", "#E678AE", "love_train", "dimensional_blade", "flag_of_the_nation");

        reg("woy", "Wonder of You", "Wonder of You", Material.NETHERITE_SWORD, "wonder_of_you_unbreakable",
                21.5, -2.2, 6.0, 3.0, 0.0,
                "Calamity", "Attackers take slow/dmg",
                "Static Bolt", "Dark calamity lightning", 6,
                "Flow of Calamity", "Shockwave hits chasing mobs", 20,
                "#BA9E8E", "#F0F4FF", "wonder_of_you", "calamity_cane", "rock_bow");

        // 6. Other Anime (6)
        reg("luffy", "Monkey D. Luffy", "Nika's Liberation", Material.NETHERITE_SWORD, "nika_s_liberation_unbreakable",
                24.5, -2.1, 6.0, 2.0, 0.02,
                "Rubber Bounce", "Jump boost & high KB",
                "Red Roc", "Blazing fiery punch cone", 5,
                "Dawn Slam", "Cloud shockwave launches foes", 18,
                "#FF755E", "#FFF2E6", "nikas_liberation", "nika_s_liberation", "pirate_kings_cutlass", "pirate_king_s_cutlass", "gum_gum_bow", "conqueror_s_spear");

        reg("madara", "Madara Uchiha", "Perfect Susanoo Blade", Material.NETHERITE_SWORD, "perfect_susanoo_blade_unbreakable",
                24.5, -2.2, 6.0, 3.0, 0.0,
                "Susanoo Guard", "Reduces projectile damage",
                "Uchiha Reflection", "Reflects hit as shockwave", 7,
                "Tengai Shinsei", "Calls down dramatic meteor", 22,
                "#E04A54", "#C25EFF", "perfect_susanoo_blade", "gunbai_of_the_uchiha", "susanoo_bow");

        reg("seren", "Pain", "Six Paths Staff", Material.TRIDENT, "six_paths_staff_unbreakable",
                23.5, -2.2, 4.0, 2.0, 0.0,
                "Chakra Rod", "Disrupts sprint & slows foes",
                "Shinra Tensei", "Radial Almighty Push wave", 6,
                "Bansho Ten'in", "Pulls all foes into slam", 19,
                "#FF6675", "#B547FF", "six_paths_staff", "gravity_spear", "rod_of_the_penitent");

        reg("aizen", "Aizen", "Sovereign of Illusion", Material.NETHERITE_SWORD, "sovereign_of_illusion_unbreakable",
                24.0, -2.0, 6.0, 2.0, 0.015,
                "Kyoka Mirage", "Brief invisibility on low HP",
                "Illusion Step", "Blink behind target + mist", 6,
                "Kurohitsugi", "Dark purple crushing box", 20,
                "#62D9C9", "#54B8FF", "sovereign_of_illusion", "shattering_mirage_blade", "veilcutter_dagger", "perfection", "perfection_unbreakable");

        reg("gokuui", "Goku Ultra Instinct", "Mastered Instinct", Material.NETHERITE_SWORD, "mastered_instinct_unbreakable",
                25.0, -1.9, 6.0, 2.0, 0.025,
                "Ultra Instinct", "15% melee evade aura",
                "Silver Ki Flurry", "Rapid silver ki slash hits", 5,
                "Autonomous Burst", "Piercing silver-blue beam", 18,
                "#80E8FF", "#FFFFFF", "mastered_instinct", "silent_fist_blade", "aura_staff");

        reg("lucifero", "Lucifero", "Sovereign of the Abyss", Material.NETHERITE_SWORD, "sovereign_of_the_abyss_unbreakable",
                26.5, -2.4, 10.0, 4.0, 0.0,
                "Gravity Crush", "Pulls airborne targets down",
                "Gravity Slam", "Slowness V crush (2s)", 6,
                "Demon King Dome", "Black-red gravity pin dome", 20,
                "#FF1F38", "#634F70", "sovereign_of_the_abyss", "abyssal_greatblade", "hellfire_scythe", "dark_moon_greatblade", "worldbreaker", "decimator");

        // 7. Comics & Superheroes (5)
        reg("vaelor", "Doctor Doom", "Crown of Iron and Sorcery", Material.NETHERITE_SWORD, "crown_of_iron_and_sorcery_unbreakable",
                23.5, -2.2, 4.0, 5.0, 0.0,
                "Latverian Plate", "Bonus armor while held",
                "Emerald Bolts", "Twin arcane energy bolts", 5,
                "Doom Rune Blast", "Green blast + Resistance II", 19,
                "#4CFF7A", "#D4DEE8", "crown_of_iron_and_sorcery", "sovereigns_scepter", "sovereign_s_scepter", "arcane_sentry_bow");

        reg("malgrath", "Thanos", "Sixfold Gauntlet", Material.NETHERITE_PICKAXE, "sixfold_gauntlet_unbreakable",
                26.0, -2.3, 10.0, 4.0, 0.015,
                "Infinity Balance", "Speed, Strength & Armor buff",
                "Power Surge", "Violet-blue explosive dash", 6,
                "The Snap", "Heavy % current-HP blast", 24,
                "#FF47F0", "#FFD959", "sixfold_gauntlet", "cullblade", "titans_hunting_bow", "titan_s_hunting_bow");

        reg("kestrel", "Invincible", "Momentum of the Unbroken", Material.NETHERITE_SWORD, "momentum_of_the_unbroken_unbreakable",
                23.5, -2.0, 6.0, 2.0, 0.03,
                "Flight Grace", "Fast sprint & low fall dmg",
                "Aerial Dive", "High-speed dive slam", 6,
                "Sonic Boom", "Radial shockwave punch", 18,
                "#FFE866", "#2D93EB", "momentum_of_the_unbroken", "skyfist_blade", "windrunner_bow");

        reg("korrath", "Thragg", "Worldbreaker", Material.NETHERITE_AXE, "worldbreaker_unbreakable",
                27.0, -2.4, 8.0, 4.0, 0.01,
                "Grand Regent", "Brutal high melee damage",
                "Supersonic Rush", "Straight-line rush slash", 5,
                "Imperial Cleave", "Ground-shattering cleave", 18,
                "#F04D58", "#FFFFFF", "worldbreaker", "conquerors_spear", "conqueror_s_spear", "warlords_greataxe");

        reg("wally", "Wally West", "Speed of Light", Material.NETHERITE_SWORD, "speed_of_light_unbreakable",
                22.5, -1.85, 4.0, 1.0, 0.05,
                "Speed Force", "+25% speed + orange trail",
                "Lightning Dash", "Zips through up to 5 foes", 5,
                "Speed Force Bolt", "Long-range golden lightning", 16,
                "#FFE359", "#F24E54", "speed_of_light", "lightning_saber", "blur_daggers");

        // 8. Greek Mythology (5)
        reg("zeus", "Zeus", "Master Bolt of Olympus", Material.TRIDENT, "master_bolt_of_olympus_unbreakable",
                24.5, -2.1, 4.0, 2.0, 0.015,
                "Sky Father", "20% lightning strike on hit",
                "Lightning Javelin", "Chained lightning lance", 5,
                "Olympian Storm", "6 lightning strikes around", 20,
                "#4CE8FF", "#FFE36E", "master_bolt_of_olympus", "zeuss_thunderbolt", "zeus_s_thunderbolt", "storm_bow_of_olympus");

        reg("poseidon", "Poseidon", "Trident of Poseidon", Material.TRIDENT, "trident_of_poseidon",
                23.5, -2.2, 6.0, 2.0, 0.015,
                "Tide Lord", "Speed & Str in rain/water",
                "Tidal Wave", "Turquoise knockback wave", 6,
                "Whirlpool", "Swirling vortex pulls mobs", 19,
                "#38FFDA", "#F0CE82", "earthshaker", "tidal_blade", "maelstrom_trident");

        reg("hades", "Hades", "Bident of Hades", Material.TRIDENT, "bident_of_hades",
                23.5, -2.2, 6.0, 2.0, 0.0,
                "Soul Fire", "Blue burn + minor lifesteal",
                "Spectral Dash", "Pass-through soul dash", 5,
                "Underworld Spikes", "Ghostly blue radial spikes", 19,
                "#38ECFF", "#636A9E", "scepter_of_the_dead", "soulreaper_blade");

        reg("athena", "Athena", "Wisdom's Edge", Material.NETHERITE_SWORD, "wisdom_s_edge_unbreakable",
                21.5, -2.2, 6.0, 5.0, 0.0,
                "Aegis Front", "-20% frontal damage taken",
                "Owl Lunge", "Golden spear thrust", 5,
                "Aegis Guard", "Absorption & Res II to allies", 20,
                "#E8C57B", "#80C8FF", "wisdoms_edge", "wisdom_s_edge", "spear_of_athena", "owl_eye_bow");

        reg("apollo", "Apollo", "Solar Longbow", Material.BOW, "solar_longbow_unbreakable",
                20.5, -2.1, 4.0, 1.0, 0.015,
                "Sun's Radiance", "Daylight reveal & brief blind",
                "Sunbeam Shot", "Blazing piercing light beam", 5,
                "Solar Hymn", "Heals allies & scorches foes", 20,
                "#FFD454", "#FF9942", "solar_longbow", "bow_of_apollo", "sunblade_of_apollo");

        // 9. Gaming Legends (3)
        reg("eskarion", "Radahn", "Dark Moon Greatblade", Material.NETHERITE_SWORD, "dark_moon_greatblade_unbreakable",
                26.5, -2.5, 10.0, 4.0, 0.0,
                "Twin Greatswords", "Massive sweeping cleave",
                "Starscourge Pull", "Violet gravity pull ring", 6,
                "Promised Consort", "Leap + gold-violet crash", 20,
                "#B054FF", "#EDD09E", "dark_moon_greatblade", "starforged_greatsword", "starfall_bow");

        reg("veyra", "Malenia", "Waltz of the Wilting Bloom", Material.NETHERITE_SWORD, "waltz_of_the_wilting_bloom_unbreakable",
                24.0, -1.95, 4.0, 1.0, 0.02,
                "Great Rune", "Restores small HP on hit",
                "Scarlet Blossom", "Rot DOT petal burst", 6,
                "Waterfowl Dance", "Rapid crimson-gold flurry", 20,
                "#FF8AA6", "#E0BB70", "waltz_of_the_wilting_bloom", "wilting_bloom_katana", "rotbloom_bow");

        reg("paragon", "Absolute Virtue", "Perfection", Material.NETHERITE_SWORD, "perfection_unbreakable",
                24.5, -2.1, 6.0, 3.0, 0.015,
                "Elemental Cycle", "Cycles Fire/Ice/Bolt/Light",
                "Prism Beam", "Piercing white light beam", 6,
                "Benediction", "Huge heal + rainbow wave", 22,
                "#80ECFF", "#F5DF87", "perfection", "flawless_blade", "eagle_eye_bow");
    }
}
