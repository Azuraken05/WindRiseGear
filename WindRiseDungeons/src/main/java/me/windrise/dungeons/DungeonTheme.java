package me.windrise.dungeons;

import org.bukkit.Material;
import org.bukkit.Particle;

import java.util.Random;

public enum DungeonTheme {
    STONE_CRYPT(
            "Shadow Crypt",
            "Crypt Sovereign",
            Material.STONE_BRICKS,
            Material.CRACKED_STONE_BRICKS,
            Material.DEEPSLATE_BRICKS,
            Material.POLISHED_DEEPSLATE,
            Material.MOSSY_STONE_BRICKS,
            Material.LANTERN,
            Material.SOUL_CAMPFIRE,
            Material.IRON_BARS,
            Material.IRON_CHAIN,
            Particle.SOUL_FIRE_FLAME
    ),
    CRIMSON_MAGMA(
            "Ember Sanctum",
            "Infernal Sovereign",
            Material.NETHER_BRICKS,
            Material.BLACKSTONE,
            Material.POLISHED_BLACKSTONE_BRICKS,
            Material.CRACKED_NETHER_BRICKS,
            Material.RED_NETHER_BRICKS,
            Material.SHROOMLIGHT,
            Material.MAGMA_BLOCK,
            Material.NETHER_BRICK_FENCE,
            Material.IRON_CHAIN,
            Particle.FLAME
    ),
    FROZEN_GLACIER(
            "Frost Citadel",
            "Glacial Sovereign",
            Material.PACKED_ICE,
            Material.SNOW_BLOCK,
            Material.DEEPSLATE_TILES,
            Material.BLUE_ICE,
            Material.CALCITE,
            Material.SEA_LANTERN,
            Material.PRISMARINE_BRICKS,
            Material.IRON_BARS,
            Material.IRON_CHAIN,
            Particle.SNOWFLAKE
    ),
    ANCIENT_RUINS(
            "Verdant Ruins",
            "Elder Sovereign",
            Material.MOSSY_COBBLESTONE,
            Material.MOSS_BLOCK,
            Material.DEEPSLATE_BRICKS,
            Material.OAK_PLANKS,
            Material.CHISELED_STONE_BRICKS,
            Material.GLOWSTONE,
            Material.DARK_PRISMARINE,
            Material.OAK_FENCE,
            Material.IRON_CHAIN,
            Particle.ENCHANT
    ),
    DESERT_TOMB(
            "Gilded Tomb",
            "Pharaoh Sovereign",
            Material.SANDSTONE,
            Material.SMOOTH_SANDSTONE,
            Material.CUT_SANDSTONE,
            Material.TERRACOTTA,
            Material.GOLD_BLOCK,
            Material.LANTERN,
            Material.CHISELED_SANDSTONE,
            Material.IRON_BARS,
            Material.IRON_CHAIN,
            Particle.CRIT
    ),
    VOID_ABYSS(
            "Abyssal Rift",
            "Void Sovereign",
            Material.END_STONE_BRICKS,
            Material.OBSIDIAN,
            Material.PURPUR_BLOCK,
            Material.PURPUR_PILLAR,
            Material.CRYING_OBSIDIAN,
            Material.END_ROD,
            Material.AMETHYST_BLOCK,
            Material.IRON_BARS,
            Material.IRON_CHAIN,
            Particle.DRAGON_BREATH
    ),
    DEEP_DARK(
            "Sculk Catacombs",
            "Warden Sovereign",
            Material.DEEPSLATE_TILES,
            Material.SCULK,
            Material.COBBLED_DEEPSLATE,
            Material.REINFORCED_DEEPSLATE,
            Material.POLISHED_DEEPSLATE,
            Material.SEA_LANTERN,
            Material.SCULK_CATALYST,
            Material.IRON_BARS,
            Material.IRON_CHAIN,
            Particle.SCULK_SOUL
    ),
    BLOOD_BASTION(
            "Crimson Citadel",
            "Blood Sovereign",
            Material.BLACKSTONE,
            Material.CRIMSON_NYLIUM,
            Material.POLISHED_BLACKSTONE_BRICKS,
            Material.BASALT,
            Material.RED_NETHER_BRICKS,
            Material.SHROOMLIGHT,
            Material.NETHER_WART_BLOCK,
            Material.NETHER_BRICK_FENCE,
            Material.IRON_CHAIN,
            Particle.CRIMSON_SPORE
    ),
    SUNKEN_TEMPLE(
            "Abyssal Temple",
            "Leviathan Sovereign",
            Material.PRISMARINE_BRICKS,
            Material.DARK_PRISMARINE,
            Material.PRISMARINE,
            Material.WAXED_OXIDIZED_COPPER,
            Material.WAXED_OXIDIZED_CUT_COPPER,
            Material.SEA_LANTERN,
            Material.WARPED_WART_BLOCK,
            Material.WAXED_OXIDIZED_COPPER_GRATE,
            Material.WAXED_OXIDIZED_COPPER_CHAIN,
            Particle.NAUTILUS
    ),
    AMETHYST_SANCTUM(
            "Crystal Cavern",
            "Arcane Sovereign",
            Material.CALCITE,
            Material.AMETHYST_BLOCK,
            Material.SMOOTH_BASALT,
            Material.TUFF_BRICKS,
            Material.AMETHYST_BLOCK,
            Material.PEARLESCENT_FROGLIGHT,
            Material.PURPLE_STAINED_GLASS,
            Material.IRON_BARS,
            Material.IRON_CHAIN,
            Particle.WITCH
    ),
    WARPED_MIRE(
            "Plague Mire",
            "Blight Sovereign",
            Material.MUD_BRICKS,
            Material.WARPED_NYLIUM,
            Material.DEEPSLATE_BRICKS,
            Material.WARPED_STEM,
            Material.WARPED_PLANKS,
            Material.VERDANT_FROGLIGHT,
            Material.WARPED_WART_BLOCK,
            Material.WARPED_FENCE,
            Material.IRON_CHAIN,
            Particle.WARPED_SPORE
    ),
    TRIAL_CHAMBER(
            "Copper Vault",
            "Forge Sovereign",
            Material.TUFF_BRICKS,
            Material.POLISHED_TUFF,
            Material.CHISELED_TUFF_BRICKS,
            Material.WAXED_COPPER_BLOCK,
            Material.WAXED_CHISELED_COPPER,
            Material.OCHRE_FROGLIGHT,
            Material.WAXED_OXIDIZED_CUT_COPPER,
            Material.WAXED_COPPER_GRATE,
            Material.WAXED_COPPER_CHAIN,
            Particle.ELECTRIC_SPARK
    );

    private final String displayName;
    private final String sovereignTitle;
    private final Material floor;
    private final Material floorAlt;
    private final Material wall;
    private final Material pillar;
    private final Material trim;
    private final Material light;
    private final Material accent;
    private final Material bars;
    private final Material chain;
    private final Particle particle;

    DungeonTheme(String displayName, String sovereignTitle, Material floor, Material floorAlt,
                 Material wall, Material pillar, Material trim, Material light, Material accent,
                 Material bars, Material chain, Particle particle) {
        this.displayName = displayName;
        this.sovereignTitle = sovereignTitle;
        this.floor = floor;
        this.floorAlt = floorAlt;
        this.wall = wall;
        this.pillar = pillar;
        this.trim = trim;
        this.light = light;
        this.accent = accent;
        this.bars = bars;
        this.chain = chain;
        this.particle = particle;
    }

    public String getDisplayName() { return displayName; }
    public String getSovereignTitle() { return sovereignTitle; }
    public Material getFloor() { return floor; }
    public Material getFloorAlt() { return floorAlt; }
    public Material getWall() { return wall; }
    public Material getPillar() { return pillar; }
    public Material getTrim() { return trim; }
    public Material getLight() { return light; }
    public Material getAccent() { return accent; }
    public Material getBars() { return bars; }
    public Material getChain() { return chain; }
    public Particle getParticle() { return particle; }

    public static DungeonTheme forFloor(int floor, Random rng, DungeonTheme previous) {
        DungeonTheme[] vals = values();
        if (floor % 50 == 0) {
            return vals[((floor / 50) - 1) % vals.length];
        }
        if (vals.length <= 1 || previous == null) {
            return vals[rng.nextInt(vals.length)];
        }
        DungeonTheme picked;
        do {
            picked = vals[rng.nextInt(vals.length)];
        } while (picked == previous);
        return picked;
    }
}
