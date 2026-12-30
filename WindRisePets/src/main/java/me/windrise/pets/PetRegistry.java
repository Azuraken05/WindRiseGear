package me.windrise.pets;

import org.bukkit.potion.PotionEffectType;

import java.util.*;

public final class PetRegistry {
    private final Map<String, PetDefinition> byId = new LinkedHashMap<>();
    private final Map<PetRarity, List<PetDefinition>> byRarity = new EnumMap<>(PetRarity.class);

    public PetRegistry() {
        for (PetRarity r : PetRarity.values()) byRarity.put(r, new ArrayList<>());
        registerAll();
    }

    private void add(String id, String name, String series, PetRarity rarity, boolean flying,
                     double bonusHp, String summary, PetDefinition.EffectBuff... buffs) {
        PetDefinition def = new PetDefinition(id, name, series, rarity, flying, bonusHp, List.of(buffs), summary);
        byId.put(id, def);
        byRarity.get(rarity).add(def);
    }

    private static PetDefinition.EffectBuff b(PotionEffectType type, int amp) {
        return new PetDefinition.EffectBuff(type, amp);
    }

    private void registerAll() {
        // ===== 23 MYTHIC PETS — ENDGAME BUFFS (Lv.1-5 scales +2 HP/Lv!) =====
        // 5 Chiikawa
        add("chiikawa", "Chiikawa", "Chiikawa", PetRarity.MYTHIC, false, 10.0,
                "Luck V • Regen II • Absorption II • +10 HP",
                b(PotionEffectType.LUCK, 4), b(PotionEffectType.REGENERATION, 1), b(PotionEffectType.ABSORPTION, 1));
        add("hachiware", "Hachiware", "Chiikawa", PetRarity.MYTHIC, false, 8.0,
                "Haste IV • Speed III • Luck IV • +8 HP",
                b(PotionEffectType.HASTE, 3), b(PotionEffectType.SPEED, 2), b(PotionEffectType.LUCK, 3));
        add("usagi", "Usagi", "Chiikawa", PetRarity.MYTHIC, false, 8.0,
                "Speed IV • Jump III • Haste III • +8 HP",
                b(PotionEffectType.SPEED, 3), b(PotionEffectType.JUMP_BOOST, 2), b(PotionEffectType.HASTE, 2));
        add("momonga", "Momonga", "Chiikawa", PetRarity.MYTHIC, true, 8.0,
                "Slow Fall • Speed III • Absorption III • Regen II • +8 HP",
                b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.SPEED, 2), b(PotionEffectType.ABSORPTION, 2), b(PotionEffectType.REGENERATION, 1));
        add("kurimanju", "Kurimanju", "Chiikawa", PetRarity.MYTHIC, false, 10.0,
                "Saturation • Resistance III • Fire Res • Regen II • +10 HP",
                b(PotionEffectType.SATURATION, 0), b(PotionEffectType.RESISTANCE, 2), b(PotionEffectType.FIRE_RESISTANCE, 0), b(PotionEffectType.REGENERATION, 1));

        // 7 Sanrio
        add("cinnamoroll", "Cinnamoroll", "Sanrio", PetRarity.MYTHIC, true, 10.0,
                "Slow Fall • Speed III • Regen III • Luck IV • +10 HP",
                b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.SPEED, 2), b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.LUCK, 3));
        add("hello_kitty", "Hello Kitty", "Sanrio", PetRarity.MYTHIC, false, 10.0,
                "Luck V • Regen III • Absorption II • +10 HP",
                b(PotionEffectType.LUCK, 4), b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.ABSORPTION, 1));
        add("my_melody", "My Melody", "Sanrio", PetRarity.MYTHIC, false, 10.0,
                "Regen III • Absorption III • Resistance II • +10 HP",
                b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.ABSORPTION, 2), b(PotionEffectType.RESISTANCE, 1));
        add("kuromi", "Kuromi", "Sanrio", PetRarity.MYTHIC, false, 8.0,
                "Strength III • Night Vision • Speed III • Resistance II • +8 HP",
                b(PotionEffectType.STRENGTH, 2), b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.SPEED, 2), b(PotionEffectType.RESISTANCE, 1));
        add("pompompurin", "Pompompurin", "Sanrio", PetRarity.MYTHIC, false, 12.0,
                "Resistance III • Saturation • Regen II • +12 HP",
                b(PotionEffectType.RESISTANCE, 2), b(PotionEffectType.SATURATION, 0), b(PotionEffectType.REGENERATION, 1));
        add("pochacco", "Pochacco", "Sanrio", PetRarity.MYTHIC, false, 8.0,
                "Speed IV • Haste IV • Jump II • +8 HP",
                b(PotionEffectType.SPEED, 3), b(PotionEffectType.HASTE, 3), b(PotionEffectType.JUMP_BOOST, 1));
        add("keroppi", "Keroppi", "Sanrio", PetRarity.MYTHIC, false, 8.0,
                "Dolphin's Grace II • Water Breath • Jump III • Regen II • +8 HP",
                b(PotionEffectType.DOLPHINS_GRACE, 1), b(PotionEffectType.WATER_BREATHING, 0), b(PotionEffectType.JUMP_BOOST, 2), b(PotionEffectType.REGENERATION, 1));

        // 1 Genshin
        add("paimon", "Paimon", "Genshin Impact", PetRarity.MYTHIC, true, 12.0,
                "Luck V • Saturation • Speed III • Night Vis • Regen II • Abs II • +12 HP",
                b(PotionEffectType.LUCK, 4), b(PotionEffectType.SATURATION, 0), b(PotionEffectType.SPEED, 2),
                b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.REGENERATION, 1), b(PotionEffectType.ABSORPTION, 1));

        // ===== 5 EPIC PETS (Original Models) =====
        add("plush_dragon", "Baby Azure Dragon", "WindRise Originals", PetRarity.EPIC, true, 4.0,
                "Strength I • Fire Res • +4 HP • Flying",
                b(PotionEffectType.STRENGTH, 0), b(PotionEffectType.FIRE_RESISTANCE, 0));
        add("plush_phoenix", "Ember Phoenix", "WindRise Originals", PetRarity.EPIC, true, 2.0,
                "Fire Res • Regen I • Absorption I • Flying",
                b(PotionEffectType.FIRE_RESISTANCE, 0), b(PotionEffectType.REGENERATION, 0), b(PotionEffectType.ABSORPTION, 0));
        add("plush_kitsune", "Nine-Tail Kitsune", "WindRise Originals", PetRarity.EPIC, false, 2.0,
                "Speed II • Strength I • Luck I",
                b(PotionEffectType.SPEED, 1), b(PotionEffectType.STRENGTH, 0), b(PotionEffectType.LUCK, 0));
        add("plush_star_spirit", "Celestial Wisp", "WindRise Originals", PetRarity.EPIC, true, 2.0,
                "Haste II • Night Vision • Absorption I • Flying",
                b(PotionEffectType.HASTE, 1), b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.ABSORPTION, 0));
        add("plush_unicorn", "Pastel Pegasus", "WindRise Originals", PetRarity.EPIC, true, 2.0,
                "Speed II • Jump II • Regen I • Flying",
                b(PotionEffectType.SPEED, 1), b(PotionEffectType.JUMP_BOOST, 1), b(PotionEffectType.REGENERATION, 0));

        // ===== 5 RARE PETS (Original Models) =====
        add("plush_red_panda", "Bamboo Red Panda", "WindRise Originals", PetRarity.RARE, false, 0.0,
                "Speed II • Haste I",
                b(PotionEffectType.SPEED, 1), b(PotionEffectType.HASTE, 0));
        add("plush_shiba", "Golden Shiba", "WindRise Originals", PetRarity.RARE, false, 0.0,
                "Strength I • Luck I",
                b(PotionEffectType.STRENGTH, 0), b(PotionEffectType.LUCK, 0));
        add("plush_capybara", "Yuzu Capybara", "WindRise Originals", PetRarity.RARE, false, 2.0,
                "Resistance I • Regen I • +2 HP",
                b(PotionEffectType.RESISTANCE, 0), b(PotionEffectType.REGENERATION, 0));
        add("plush_owl", "Starlight Owl", "WindRise Originals", PetRarity.RARE, true, 0.0,
                "Night Vision • Slow Fall • Speed I • Flying",
                b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.SPEED, 0));
        add("plush_bunny", "Moon Bunny", "WindRise Originals", PetRarity.RARE, false, 2.0,
                "Jump II • Speed I • +2 HP",
                b(PotionEffectType.JUMP_BOOST, 1), b(PotionEffectType.SPEED, 0));

        // ===== 6 UNCOMMON PETS (Original Models) =====
        add("plush_fox", "Sakura Fox", "WindRise Originals", PetRarity.UNCOMMON, false, 0.0,
                "Speed I • Night Vision",
                b(PotionEffectType.SPEED, 0), b(PotionEffectType.NIGHT_VISION, 0));
        add("plush_penguin", "Waddle Penguin", "WindRise Originals", PetRarity.UNCOMMON, false, 0.0,
                "Dolphin's Grace • Speed I",
                b(PotionEffectType.DOLPHINS_GRACE, 0), b(PotionEffectType.SPEED, 0));
        add("plush_axolotl", "Bubble Axolotl", "WindRise Originals", PetRarity.UNCOMMON, false, 0.0,
                "Water Breath • Regen I",
                b(PotionEffectType.WATER_BREATHING, 0), b(PotionEffectType.REGENERATION, 0));
        add("plush_ghost", "Lantern Ghost", "WindRise Originals", PetRarity.UNCOMMON, true, 2.0,
                "Night Vision • +2 HP • Flying",
                b(PotionEffectType.NIGHT_VISION, 0));
        add("plush_cat", "Calico Mochi Cat", "WindRise Originals", PetRarity.UNCOMMON, false, 0.0,
                "Speed I • Luck I",
                b(PotionEffectType.SPEED, 0), b(PotionEffectType.LUCK, 0));
        add("plush_corgi", "Toast Corgi", "WindRise Originals", PetRarity.UNCOMMON, false, 2.0,
                "Haste I • +2 HP",
                b(PotionEffectType.HASTE, 0));

        // ===== 6 COMMON PETS (Original Models) =====
        add("plush_slime", "Bouncy Slime", "WindRise Originals", PetRarity.COMMON, false, 0.0,
                "Jump Boost I",
                b(PotionEffectType.JUMP_BOOST, 0));
        add("plush_bee", "Honey Bee", "WindRise Originals", PetRarity.COMMON, true, 0.0,
                "Slow Falling • Flying",
                b(PotionEffectType.SLOW_FALLING, 0));
        add("plush_chick", "Fluffy Chick", "WindRise Originals", PetRarity.COMMON, false, 0.0,
                "Speed I",
                b(PotionEffectType.SPEED, 0));
        add("plush_mushroom", "Shroomling", "WindRise Originals", PetRarity.COMMON, false, 0.0,
                "Saturation",
                b(PotionEffectType.SATURATION, 0));
        add("plush_frog", "Moss Frog", "WindRise Originals", PetRarity.COMMON, false, 0.0,
                "Water Breathing",
                b(PotionEffectType.WATER_BREATHING, 0));
        add("plush_acorn", "Acorn Sprite", "WindRise Originals", PetRarity.COMMON, false, 0.0,
                "Haste I",
                b(PotionEffectType.HASTE, 0));

        // ===== STUDIO GHIBLI (4) =====
        add("totoro", "Totoro", "Studio Ghibli", PetRarity.MYTHIC, false, 12.0,
                "Resistance III • Regen III • Saturation • +12 HP",
                b(PotionEffectType.RESISTANCE, 2), b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.SATURATION, 0));
        add("calcifer", "Calcifer", "Studio Ghibli", PetRarity.MYTHIC, true, 10.0,
                "Fire Res • Strength III • Haste IV • Speed II • +10 HP",
                b(PotionEffectType.FIRE_RESISTANCE, 0), b(PotionEffectType.STRENGTH, 2), b(PotionEffectType.HASTE, 3), b(PotionEffectType.SPEED, 1));
        add("jiji", "Jiji", "Studio Ghibli", PetRarity.EPIC, false, 2.0,
                "Night Vision • Speed II • Luck I",
                b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.SPEED, 1), b(PotionEffectType.LUCK, 0));
        add("soot_sprite", "Soot Sprite", "Studio Ghibli", PetRarity.RARE, true, 0.0,
                "Haste II • Speed I • Night Vision • Flying",
                b(PotionEffectType.HASTE, 1), b(PotionEffectType.SPEED, 0), b(PotionEffectType.NIGHT_VISION, 0));

        // ===== JAPANESE POP CULTURE ICONS (2) =====
        add("doraemon", "Doraemon", "Doraemon", PetRarity.MYTHIC, false, 10.0,
                "Luck V • Haste IV • Speed III • Absorption II • +10 HP",
                b(PotionEffectType.LUCK, 4), b(PotionEffectType.HASTE, 3), b(PotionEffectType.SPEED, 2), b(PotionEffectType.ABSORPTION, 1));
        add("anpanman", "Anpanman", "Anpanman", PetRarity.MYTHIC, true, 10.0,
                "Strength III • Saturation • Slow Fall • Resistance II • +10 HP",
                b(PotionEffectType.STRENGTH, 2), b(PotionEffectType.SATURATION, 0), b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.RESISTANCE, 1));

        // ===== NINTENDO'S KIRBY (1) =====
        add("kirby", "Kirby", "Kirby", PetRarity.MYTHIC, true, 12.0,
                "Slow Fall • Jump III • Saturation • Regen III • Abs III • +12 HP",
                b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.JUMP_BOOST, 2),
                b(PotionEffectType.SATURATION, 0), b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.ABSORPTION, 2));

        // ===== CORE POKÉMON (13) =====
        add("pikachu", "Pikachu", "Pokemon", PetRarity.MYTHIC, false, 8.0,
                "Speed IV • Haste IV • Strength II • +8 HP",
                b(PotionEffectType.SPEED, 3), b(PotionEffectType.HASTE, 3), b(PotionEffectType.STRENGTH, 1));
        add("gengar", "Gengar", "Pokemon", PetRarity.MYTHIC, true, 10.0,
                "Strength III • Night Vision • Speed III • Absorption II • +10 HP",
                b(PotionEffectType.STRENGTH, 2), b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.SPEED, 2), b(PotionEffectType.ABSORPTION, 1));
        add("mew", "Mew", "Pokemon", PetRarity.MYTHIC, true, 12.0,
                "Luck V • Slow Fall • Speed III • Regen III • Absorption II • +12 HP",
                b(PotionEffectType.LUCK, 4), b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.SPEED, 2),
                b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.ABSORPTION, 1));
        add("eevee", "Eevee", "Pokemon", PetRarity.EPIC, false, 2.0,
                "Luck II • Speed II • +2 HP",
                b(PotionEffectType.LUCK, 1), b(PotionEffectType.SPEED, 1));
        add("snorlax", "Snorlax", "Pokemon", PetRarity.EPIC, false, 6.0,
                "Resistance II • Saturation • +6 HP",
                b(PotionEffectType.RESISTANCE, 1), b(PotionEffectType.SATURATION, 0));
        add("mimikyu", "Mimikyu", "Pokemon", PetRarity.EPIC, false, 4.0,
                "Night Vision • Absorption I • Luck II",
                b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.ABSORPTION, 0), b(PotionEffectType.LUCK, 1));
        add("charmander", "Charmander", "Pokemon", PetRarity.RARE, false, 0.0,
                "Fire Res • Strength I",
                b(PotionEffectType.FIRE_RESISTANCE, 0), b(PotionEffectType.STRENGTH, 0));
        add("bulbasaur", "Bulbasaur", "Pokemon", PetRarity.RARE, false, 2.0,
                "Regen I • Resistance I • +2 HP",
                b(PotionEffectType.REGENERATION, 0), b(PotionEffectType.RESISTANCE, 0));
        add("squirtle", "Squirtle", "Pokemon", PetRarity.RARE, false, 0.0,
                "Water Breath • Dolphin's Grace • Res I",
                b(PotionEffectType.WATER_BREATHING, 0), b(PotionEffectType.DOLPHINS_GRACE, 0), b(PotionEffectType.RESISTANCE, 0));
        add("jigglypuff", "Jigglypuff", "Pokemon", PetRarity.RARE, false, 0.0,
                "Regen II • Jump I",
                b(PotionEffectType.REGENERATION, 1), b(PotionEffectType.JUMP_BOOST, 0));
        add("piplup", "Piplup", "Pokemon", PetRarity.RARE, false, 0.0,
                "Dolphin's Grace • Speed II • Water Breath",
                b(PotionEffectType.DOLPHINS_GRACE, 0), b(PotionEffectType.SPEED, 1), b(PotionEffectType.WATER_BREATHING, 0));
        add("mudkip", "Mudkip", "Pokemon", PetRarity.RARE, false, 0.0,
                "Water Breath • Haste II • Regen I",
                b(PotionEffectType.WATER_BREATHING, 0), b(PotionEffectType.HASTE, 1), b(PotionEffectType.REGENERATION, 0));
        add("rowlet", "Rowlet", "Pokemon", PetRarity.RARE, true, 0.0,
                "Night Vision • Slow Fall • Speed I • Flying",
                b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.SLOW_FALLING, 0), b(PotionEffectType.SPEED, 0));

        // ===== ALL 8 EEVEE EVOLUTIONS (8) =====
        add("umbreon", "Umbreon", "Eeveelution", PetRarity.MYTHIC, false, 12.0,
                "Resistance III • Night Vision • Strength III • Regen II • +12 HP",
                b(PotionEffectType.RESISTANCE, 2), b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.STRENGTH, 2), b(PotionEffectType.REGENERATION, 1));
        add("sylveon", "Sylveon", "Eeveelution", PetRarity.MYTHIC, false, 10.0,
                "Regen III • Absorption III • Luck V • Speed II • +10 HP",
                b(PotionEffectType.REGENERATION, 2), b(PotionEffectType.ABSORPTION, 2), b(PotionEffectType.LUCK, 4), b(PotionEffectType.SPEED, 1));
        add("vaporeon", "Vaporeon", "Eeveelution", PetRarity.EPIC, false, 4.0,
                "Dolphin's Grace • Water Breath • Regen I • +4 HP",
                b(PotionEffectType.DOLPHINS_GRACE, 0), b(PotionEffectType.WATER_BREATHING, 0), b(PotionEffectType.REGENERATION, 0));
        add("jolteon", "Jolteon", "Eeveelution", PetRarity.EPIC, false, 2.0,
                "Speed III • Haste II • +2 HP",
                b(PotionEffectType.SPEED, 2), b(PotionEffectType.HASTE, 1));
        add("flareon", "Flareon", "Eeveelution", PetRarity.EPIC, false, 4.0,
                "Fire Res • Strength II • +4 HP",
                b(PotionEffectType.FIRE_RESISTANCE, 0), b(PotionEffectType.STRENGTH, 1));
        add("espeon", "Espeon", "Eeveelution", PetRarity.EPIC, false, 2.0,
                "Night Vision • Speed II • Luck II • +2 HP",
                b(PotionEffectType.NIGHT_VISION, 0), b(PotionEffectType.SPEED, 1), b(PotionEffectType.LUCK, 1));
        add("leafeon", "Leafeon", "Eeveelution", PetRarity.EPIC, false, 2.0,
                "Regen II • Haste I • Saturation • +2 HP",
                b(PotionEffectType.REGENERATION, 1), b(PotionEffectType.HASTE, 0), b(PotionEffectType.SATURATION, 0));
        add("glaceon", "Glaceon", "Eeveelution", PetRarity.EPIC, false, 4.0,
                "Resistance II • Speed II • +4 HP",
                b(PotionEffectType.RESISTANCE, 1), b(PotionEffectType.SPEED, 1));
    }

    public Collection<PetDefinition> all() {
        return Collections.unmodifiableCollection(byId.values());
    }

    public PetDefinition get(String id) {
        if (id == null) return null;
        return byId.get(id.toLowerCase(Locale.ROOT));
    }

    public List<PetDefinition> byRarity(PetRarity rarity) {
        return Collections.unmodifiableList(byRarity.getOrDefault(rarity, List.of()));
    }
}
