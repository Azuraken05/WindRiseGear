package me.windrise.dungeons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class DungeonLootTable implements Listener {
    private record BookEntry(Enchantment ench, String name, int baseLevel, int highFloor, int highLevel) {}

    private static final List<BookEntry> STANDARD_BOOKS = List.of(
            new BookEntry(Enchantment.MENDING, "Mending", 1, 999, 1),
            new BookEntry(Enchantment.UNBREAKING, "Unbreaking", 3, 30, 4),
            new BookEntry(Enchantment.EFFICIENCY, "Efficiency", 5, 40, 6),
            new BookEntry(Enchantment.FORTUNE, "Fortune", 3, 50, 4),
            new BookEntry(Enchantment.LOOTING, "Looting", 3, 40, 4),
            new BookEntry(Enchantment.SHARPNESS, "Sharpness", 5, 999, 5),
            new BookEntry(Enchantment.POWER, "Power", 5, 999, 5),
            new BookEntry(Enchantment.PROTECTION, "Protection", 4, 999, 4),
            new BookEntry(Enchantment.FEATHER_FALLING, "Feather Falling", 4, 999, 4),
            new BookEntry(Enchantment.DEPTH_STRIDER, "Depth Strider", 3, 999, 3),
            new BookEntry(Enchantment.SOUL_SPEED, "Soul Speed", 3, 999, 3),
            new BookEntry(Enchantment.SWIFT_SNEAK, "Swift Sneak", 3, 999, 3),
            new BookEntry(Enchantment.SILK_TOUCH, "Silk Touch", 1, 999, 1),
            new BookEntry(Enchantment.RESPIRATION, "Respiration", 3, 999, 3),
            new BookEntry(Enchantment.AQUA_AFFINITY, "Aqua Affinity", 1, 999, 1),
            new BookEntry(Enchantment.THORNS, "Thorns", 3, 999, 3),
            new BookEntry(Enchantment.FIRE_PROTECTION, "Fire Protection", 4, 999, 4),
            new BookEntry(Enchantment.BLAST_PROTECTION, "Blast Protection", 4, 999, 4),
            new BookEntry(Enchantment.PROJECTILE_PROTECTION, "Projectile Protection", 4, 999, 4),
            new BookEntry(Enchantment.KNOCKBACK, "Knockback", 2, 999, 2),
            new BookEntry(Enchantment.FROST_WALKER, "Frost Walker", 2, 999, 2),
            new BookEntry(Enchantment.LUNGE, "Lunge", 3, 999, 3),
            new BookEntry(Enchantment.INFINITY, "Infinity", 1, 999, 1),
            new BookEntry(Enchantment.FLAME, "Flame", 1, 999, 1),
            new BookEntry(Enchantment.PUNCH, "Punch", 2, 999, 2)
    );

    private static final List<BookEntry> RARE_BOOKS = List.of(
            new BookEntry(Enchantment.SHARPNESS, "Sharpness", 6, 100, 7),
            new BookEntry(Enchantment.PROTECTION, "Protection", 5, 100, 6),
            new BookEntry(Enchantment.POWER, "Power", 6, 100, 7),
            new BookEntry(Enchantment.WIND_BURST, "Wind Burst", 2, 50, 3),
            new BookEntry(Enchantment.DENSITY, "Density", 5, 999, 5),
            new BookEntry(Enchantment.BREACH, "Breach", 4, 999, 4),
            new BookEntry(Enchantment.QUICK_CHARGE, "Quick Charge", 4, 999, 4),
            new BookEntry(Enchantment.SWEEPING_EDGE, "Sweeping Edge", 4, 999, 4),
            new BookEntry(Enchantment.FIRE_ASPECT, "Fire Aspect", 3, 999, 3),
            new BookEntry(Enchantment.SMITE, "Smite", 6, 999, 6),
            new BookEntry(Enchantment.EFFICIENCY, "Efficiency", 6, 999, 6),
            new BookEntry(Enchantment.FORTUNE, "Fortune", 4, 999, 4),
            new BookEntry(Enchantment.LOOTING, "Looting", 4, 999, 4),
            new BookEntry(Enchantment.MENDING, "Mending", 1, 999, 1),
            new BookEntry(Enchantment.FEATHER_FALLING, "Feather Falling", 5, 999, 5),
            new BookEntry(Enchantment.UNBREAKING, "Unbreaking", 4, 100, 5),
            new BookEntry(Enchantment.THORNS, "Thorns", 4, 999, 4),
            new BookEntry(Enchantment.RESPIRATION, "Respiration", 4, 999, 4),
            new BookEntry(Enchantment.RIPTIDE, "Riptide", 3, 999, 3),
            new BookEntry(Enchantment.CHANNELING, "Channeling", 1, 999, 1),
            new BookEntry(Enchantment.IMPALING, "Impaling", 5, 999, 5),
            new BookEntry(Enchantment.LOYALTY, "Loyalty", 3, 999, 3),
            new BookEntry(Enchantment.MULTISHOT, "Multishot", 1, 999, 1),
            new BookEntry(Enchantment.PIERCING, "Piercing", 4, 100, 5)
    );

    private static final NamespacedKey WINDRISE_ITEM_KEY = NamespacedKey.fromString("windrisegear:item");

    private final DungeonsPlugin plugin;
    private final NamespacedKey relicKey;
    private final NamespacedKey rarityKey;
    private final Map<UUID, Long> lastPassiveMs = new HashMap<>();
    private final Map<UUID, Long> lastThornsMs = new HashMap<>();
    private final Map<UUID, Integer> cleaveCounter = new HashMap<>();
    private final Set<UUID> activeBonusDamage = new HashSet<>();
    private BukkitTask armorTask;

    public DungeonLootTable(DungeonsPlugin plugin) {
        this.plugin = plugin;
        this.relicKey = new NamespacedKey(plugin, "dungeon_relic");
        this.rarityKey = new NamespacedKey(plugin, "dungeon_rarity");
    }

    public void startArmorPassivesTask() {
        shutdown();
        armorTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("loot.relic-effects-enabled", true)) return;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.isDead()) continue;

                String helmetRelic = getRelicId(p.getInventory().getHelmet());
                if ("abyssal_sight".equals(helmetRelic)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 260, 0, true, false, false));
                }

                String chestRelic = getRelicId(p.getInventory().getChestplate());
                if ("sovereign_resolve".equals(chestRelic)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 260, 0, true, false, false));
                    if (!p.hasPotionEffect(PotionEffectType.ABSORPTION)) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 260, 0, true, false, false));
                    }
                }

                String legsRelic = getRelicId(p.getInventory().getLeggings());
                if ("shadow_veil".equals(legsRelic)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 80, 0, true, false, false));
                } else if ("titan_grace".equals(legsRelic)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 80, 0, true, false, false));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 80, 0, true, false, false));
                }

                String bootsRelic = getRelicId(p.getInventory().getBoots());
                if ("windstep".equals(bootsRelic)) {
                    PotionEffect cur = p.getPotionEffect(PotionEffectType.SPEED);
                    if (cur == null || cur.getAmplifier() <= 0) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 0, true, false, false));
                    }
                }

                String handRelic = getRelicId(p.getInventory().getItemInMainHand());
                if ("haste_aura".equals(handRelic)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 80, 1, true, false, false));
                }
            }
        }, 40L, 40L);
    }

    public void shutdown() {
        if (armorTask != null) {
            armorTask.cancel();
            armorTask = null;
        }
        lastPassiveMs.clear();
        lastThornsMs.clear();
        cleaveCounter.clear();
        activeBonusDamage.clear();
    }

    // --- Rollers ---

    public List<ItemStack> rollRegularFloorChest(int floor) {
        List<ItemStack> out = new ArrayList<>();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int rolls = rng.nextInt(2, 4); // 2-3 items per regular chest

        for (int i = 0; i < rolls; i++) {
            double r = rng.nextDouble();
            if (r < 0.30) {
                out.add(createRandomTome(floor, floor >= 25 && rng.nextDouble() < 0.30));
            } else if (r < 0.44) {
                out.add(new ItemStack(Material.WIND_CHARGE, rng.nextInt(8, 17)));
            } else if (r < 0.56) {
                out.add(new ItemStack(Material.EXPERIENCE_BOTTLE, rng.nextInt(10, 25)));
            } else if (r < 0.67) {
                out.add(new ItemStack(Material.EMERALD, rng.nextInt(4, 13)));
            } else if (r < 0.77) {
                out.add(new ItemStack(Material.DIAMOND, rng.nextInt(1, 5)));
            } else if (r < 0.85) {
                out.add(new ItemStack(Material.GOLDEN_APPLE, rng.nextInt(1, 3)));
            } else if (r < 0.91) {
                out.add(new ItemStack(Material.ENDER_PEARL, rng.nextInt(4, 9)));
            } else if (r < 0.95) {
                out.add(new ItemStack(Material.BLAZE_ROD, rng.nextInt(4, 9)));
            } else if (floor >= 15 && r < 0.98) {
                out.add(new ItemStack(Material.NETHERITE_SCRAP, 1));
            } else if (floor >= 20) {
                out.add(new ItemStack(Material.TOTEM_OF_UNDYING, 1));
            } else {
                out.add(new ItemStack(Material.DIAMOND, rng.nextInt(2, 5)));
            }
        }

        if (floor >= 15 && rng.nextDouble() < 0.12) {
            out.add(createForgedDiamondGear(floor));
        }
        return out;
    }

    public List<ItemStack> rollMilestoneExtras(int floor) {
        List<ItemStack> out = new ArrayList<>();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double bookChance = plugin.getConfig().getDouble("loot.milestone-book-chance", 0.45);
        if (rng.nextDouble() < bookChance) {
            out.add(createRandomTome(floor, floor >= 20 && rng.nextDouble() < 0.40));
        }

        double xpChance = plugin.getConfig().getDouble("loot.milestone-xp-bottle-chance", 0.25);
        if (rng.nextDouble() < xpChance) {
            out.add(new ItemStack(Material.EXPERIENCE_BOTTLE, rng.nextInt(16, 33)));
        }

        if (floor >= 10 && rng.nextDouble() < 0.30) {
            out.add(new ItemStack(Material.WIND_CHARGE, rng.nextInt(12, 25)));
        }

        double templateChance = plugin.getConfig().getDouble("loot.milestone-template-chance", 0.15);
        if (floor >= 25 && rng.nextDouble() < templateChance) {
            out.add(new ItemStack(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 1));
        }

        if (floor >= 40 && rng.nextDouble() < 0.12) {
            out.add(new ItemStack(Material.NETHERITE_INGOT, 1));
        }
        return out;
    }

    public List<ItemStack> rollMiniBossExtras(int floor) {
        List<ItemStack> out = new ArrayList<>();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // Always 1 Rare Enchanted Book
        out.add(createRandomTome(floor, true));

        double relicChance = plugin.getConfig().getDouble("loot.miniboss-relic-chance", 0.50);
        if (rng.nextDouble() < relicChance) {
            out.add(createMiniBossRelic(floor));
        }

        if (rng.nextDouble() < 0.50) {
            out.add(new ItemStack(Material.WIND_CHARGE, rng.nextInt(16, 33)));
        }

        double heavyChance = plugin.getConfig().getDouble("loot.miniboss-heavy-core-chance", 0.10);
        if (floor >= 30 && rng.nextDouble() < heavyChance) {
            out.add(new ItemStack(Material.HEAVY_CORE, 1));
        }
        return out;
    }

    public List<ItemStack> rollOpBossExtras(int floor, int tier) {
        List<ItemStack> out = new ArrayList<>();
        out.add(createOpBossMythicRelic(floor, tier));
        out.add(createRandomTome(floor, true));
        out.add(createRandomTome(floor, true));
        out.add(new ItemStack(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE, 1));
        out.add(new ItemStack(Material.NETHERITE_INGOT, 1));
        if (tier >= 2) {
            out.add(new ItemStack(Material.HEAVY_CORE, 1));
        }
        return out;
    }

    // --- Enchanted Books & Dungeon-Forged Gear ---

    public ItemStack createRandomTome(int floor, boolean guaranteedRare) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        boolean useRare = guaranteedRare || (floor >= 20 && rng.nextDouble() < 0.45);
        List<BookEntry> pool = useRare ? RARE_BOOKS : STANDARD_BOOKS;
        BookEntry pick = pool.get(rng.nextInt(pool.size()));
        int level = floor >= pick.highFloor() ? pick.highLevel() : pick.baseLevel();

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        if (book.getItemMeta() instanceof EnchantmentStorageMeta meta) {
            meta.addStoredEnchant(pick.ench(), level, true);
            String color = useRare ? "&5" : "&d";
            meta.displayName(gui(color + "Ancient Tome: &f" + pick.name() + " " + toRoman(level)));
            meta.lore(List.of(
                    gui(useRare ? "&6Rare Dungeon Enchantment" : "&7Dungeon Enchantment"),
                    gui("&8Apply using an Anvil")
            ));
            if (useRare) {
                meta.getPersistentDataContainer().set(rarityKey, PersistentDataType.STRING, "RARE");
            }
            book.setItemMeta(meta);
        }
        return book;
    }

    private ItemStack createForgedDiamondGear(int floor) {
        int roll = ThreadLocalRandom.current().nextInt(5);
        int prot = floor >= 30 ? 4 : 3;
        int sharp = floor >= 30 ? 5 : 4;
        return switch (roll) {
            case 0 -> buildRelic(Material.DIAMOND_SWORD, "&bDungeon-Forged Blade", null, null, false,
                    Map.of(Enchantment.SHARPNESS, sharp, Enchantment.UNBREAKING, 3, Enchantment.LOOTING, 2),
                    List.of("&7Recovered from a Dungeon Treasure Chest"));
            case 1 -> buildRelic(Material.DIAMOND_PICKAXE, "&bDungeon-Forged Pickaxe", null, null, false,
                    Map.of(Enchantment.EFFICIENCY, 4, Enchantment.FORTUNE, 3, Enchantment.UNBREAKING, 3),
                    List.of("&7Recovered from a Dungeon Treasure Chest"));
            case 2 -> buildRelic(Material.DIAMOND_HELMET, "&bDungeon-Forged Helm", null, null, false,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.RESPIRATION, 3, Enchantment.UNBREAKING, 3),
                    List.of("&7Recovered from a Dungeon Treasure Chest"));
            case 3 -> buildRelic(Material.DIAMOND_CHESTPLATE, "&bDungeon-Forged Cuirass", null, null, false,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.UNBREAKING, 3),
                    List.of("&7Recovered from a Dungeon Treasure Chest"));
            default -> buildRelic(Material.DIAMOND_BOOTS, "&bDungeon-Forged Greaves", null, null, false,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.FEATHER_FALLING, 4, Enchantment.UNBREAKING, 3),
                    List.of("&7Recovered from a Dungeon Treasure Chest"));
        };
    }

    // --- 10 Mini-Boss Named Relics ---

    public ItemStack createMiniBossRelic(int floor) {
        int roll = ThreadLocalRandom.current().nextInt(10);
        boolean high = floor >= 30;
        if (roll == 9 && floor < 20) roll = 8;

        return switch (roll) {
            case 0 -> buildRelic(
                    high ? Material.NETHERITE_SWORD : Material.DIAMOND_SWORD,
                    "&b&lCryptfang Blade", "vampiric", "RARE", false,
                    Map.of(Enchantment.SHARPNESS, high ? 6 : 5, Enchantment.LOOTING, 3, Enchantment.UNBREAKING, 4, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "", "&cPassive: &fVampiric Strike", "&7Heals &c0.75 hearts &7on hit (2s CD)")
            );
            case 1 -> buildRelic(
                    Material.BOW,
                    "&3&lFrostbite Bow", "frostbite", "RARE", false,
                    Map.of(Enchantment.POWER, high ? 6 : 5, Enchantment.FLAME, 1, Enchantment.PUNCH, 2, Enchantment.INFINITY, 1, Enchantment.UNBREAKING, 4),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "", "&bPassive: &fFrostbite Arrows", "&7Applies Slowness II (3s) on hit")
            );
            case 2 -> buildRelic(
                    Material.MACE,
                    "&e&lStormbreaker Mace", "thunderclap", "RARE", false,
                    Map.of(Enchantment.DENSITY, high ? 5 : 4, Enchantment.BREACH, 3, Enchantment.WIND_BURST, high ? 2 : 1, Enchantment.UNBREAKING, 4, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "", "&ePassive: &fThunderclap", "&725% chance for lightning &c+4 dmg &7(3s CD)")
            );
            case 3 -> {
                Map<Enchantment, Integer> ench = new LinkedHashMap<>();
                ench.put(Enchantment.EFFICIENCY, 6);
                if (ThreadLocalRandom.current().nextBoolean()) {
                    ench.put(Enchantment.FORTUNE, 4);
                } else {
                    ench.put(Enchantment.SILK_TOUCH, 1);
                }
                ench.put(Enchantment.UNBREAKING, 4);
                ench.put(Enchantment.MENDING, 1);
                yield buildRelic(
                        Material.NETHERITE_PICKAXE,
                        "&a&lDelver's Relic Pickaxe", null, "RARE", false, ench,
                        List.of("&7Dungeon Relic &8(Mini-Boss)", "&8Forged deep inside the Abyss")
                );
            }
            case 4 -> buildRelic(
                    Material.CROSSBOW,
                    "&6&lTempest Crossbow", null, "RARE", false,
                    Map.of(Enchantment.QUICK_CHARGE, 4, Enchantment.MULTISHOT, 1, Enchantment.PIERCING, 4, Enchantment.UNBREAKING, 4, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "&8Rapid-fire relic crossbow")
            );
            case 5 -> buildRelic(
                    Material.TRIDENT,
                    "&9&lTidecaller Trident", null, "RARE", false,
                    Map.of(Enchantment.IMPALING, 5, Enchantment.LOYALTY, 3, Enchantment.CHANNELING, 1, Enchantment.UNBREAKING, 4, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "&8Blessed by the Abyssal Temple")
            );
            case 6 -> buildRelic(
                    Material.SHIELD,
                    "&e&lAegis of the Crypt", "thorns_ward", "RARE", false,
                    Map.of(Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "", "&ePassive: &fThorns Ward", "&7Reflects &c3 dmg &7to melee attackers (3s CD)")
            );
            case 7 -> buildRelic(
                    high ? Material.NETHERITE_LEGGINGS : Material.DIAMOND_LEGGINGS,
                    "&8&lShadowstep Leggings", "shadow_veil", "RARE", false,
                    Map.of(Enchantment.PROTECTION, high ? 5 : 4, Enchantment.SWIFT_SNEAK, 3, Enchantment.UNBREAKING, 4, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "", "&dPassive: &fShadow Veil", "&7Grants Jump Boost I while worn")
            );
            case 8 -> buildRelic(
                    high ? Material.NETHERITE_AXE : Material.DIAMOND_AXE,
                    "&6&lEmberforged Greataxe", "ember_burst", "RARE", false,
                    Map.of(Enchantment.SHARPNESS, high ? 6 : 5, Enchantment.FIRE_ASPECT, 2, Enchantment.EFFICIENCY, 5, Enchantment.UNBREAKING, 4, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "", "&6Passive: &fEmber Burst", "&7Ignites targets with flame burst (2.5s CD)")
            );
            default -> buildRelic(
                    Material.ELYTRA,
                    "&b&lGalewind Elytra", null, "RARE", false,
                    Map.of(Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&7Dungeon Relic &8(Mini-Boss)", "&8Reinforced wings from the deep floors")
            );
        };
    }

    // --- 10 OP Sovereign Mythic Relics (Floor 50, 100, 150+) ---

    public ItemStack createOpBossMythicRelic(int floor, int tier) {
        int roll = ThreadLocalRandom.current().nextInt(10);
        int sharp = Math.min(8, 6 + Math.max(0, tier - 1));
        int pow = Math.min(8, 6 + Math.max(0, tier - 1));
        int prot = Math.min(6, 4 + Math.max(0, tier - 1));

        return switch (roll) {
            case 0 -> buildRelic(
                    Material.NETHERITE_SWORD,
                    "&4&lSovereign's Soulreaver", "soul_drain", "MYTHIC", true,
                    Map.of(Enchantment.SHARPNESS, sharp, Enchantment.SWEEPING_EDGE, 4, Enchantment.LOOTING, 4, Enchantment.FIRE_ASPECT, 3, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&dPassive: &fSoul Drain", "&7Heals &c1.5 hearts &7+ Speed I on hit (2s CD)")
            );
            case 1 -> buildRelic(
                    Material.NETHERITE_AXE,
                    "&c&lAbyssal Cataclysm Axe", "shatter_cleave", "MYTHIC", true,
                    Map.of(Enchantment.SHARPNESS, sharp, Enchantment.EFFICIENCY, 6, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&cPassive: &fShatter Cleave", "&7Every 3rd hit triggers a 4-block AoE &c+6 dmg")
            );
            case 2 -> buildRelic(
                    Material.MACE,
                    "&e&lSovereign's Skybreaker", "tempest_slam", "MYTHIC", true,
                    Map.of(Enchantment.DENSITY, 5, Enchantment.BREACH, 4, Enchantment.WIND_BURST, 3, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&ePassive: &fTempest Slam", "&735% chance for lightning &c+7 dmg &7(2.5s CD)")
            );
            case 3 -> buildRelic(
                    Material.BOW,
                    "&5&lEclipse Longbow", "void_volley", "MYTHIC", true,
                    Map.of(Enchantment.POWER, pow, Enchantment.FLAME, 1, Enchantment.PUNCH, 2, Enchantment.INFINITY, 1, Enchantment.UNBREAKING, 5),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&dPassive: &fVoid Volley", "&7Arrows detonate for &c+5 AoE dmg &7(2s CD)")
            );
            case 4 -> buildRelic(
                    Material.NETHERITE_HELMET,
                    "&5&lCrown of the Abyss", "abyssal_sight", "MYTHIC", true,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.RESPIRATION, 4, Enchantment.AQUA_AFFINITY, 1, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&bPassive: &fAbyssal Sight", "&7Grants Night Vision while worn")
            );
            case 5 -> buildRelic(
                    Material.NETHERITE_BOOTS,
                    "&b&lSovereign's Stride", "windstep", "MYTHIC", true,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.FEATHER_FALLING, 5, Enchantment.DEPTH_STRIDER, 3, Enchantment.SOUL_SPEED, 3, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&aPassive: &fWindstep", "&7Grants Speed I while worn")
            );
            case 6 -> buildRelic(
                    Material.NETHERITE_CHESTPLATE,
                    "&4&lMantle of the Sovereign", "sovereign_resolve", "MYTHIC", true,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.THORNS, 4, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&6Passive: &fSovereign's Resolve", "&7Grants Fire Resistance + Absorption I")
            );
            case 7 -> buildRelic(
                    Material.NETHERITE_LEGGINGS,
                    "&6&lGreaves of the Titan", "titan_grace", "MYTHIC", true,
                    Map.of(Enchantment.PROTECTION, prot, Enchantment.SWIFT_SNEAK, 3, Enchantment.BLAST_PROTECTION, 5, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&ePassive: &fTitan's Grace", "&7Grants Haste I + Jump Boost I while worn")
            );
            case 8 -> buildRelic(
                    Material.CROSSBOW,
                    "&5&lPhantom Repeater", "phantom_bolts", "MYTHIC", true,
                    Map.of(Enchantment.QUICK_CHARGE, 5, Enchantment.MULTISHOT, 1, Enchantment.PIERCING, 5, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&5Passive: &fPhantom Bolts", "&7Applies Wither II (3s) + &c4 dmg &7(2s CD)")
            );
            default -> buildRelic(
                    Material.NETHERITE_PICKAXE,
                    "&b&lAbyssal Worldbreaker", "haste_aura", "MYTHIC", true,
                    Map.of(Enchantment.EFFICIENCY, 7, Enchantment.FORTUNE, 5, Enchantment.UNBREAKING, 5, Enchantment.MENDING, 1),
                    List.of("&5Mythic Dungeon Relic &8(Floor " + floor + ")", "", "&bPassive: &fWorldbreaker Aura", "&7Grants Haste II while held")
            );
        };
    }

    private ItemStack buildRelic(Material mat, String displayName, String relicId, String rarity, boolean unbreakable,
                                 Map<Enchantment, Integer> enchants, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(gui(displayName));
            List<Component> lore = new ArrayList<>(loreLines.size() + 1);
            for (String line : loreLines) lore.add(gui(line));
            if (unbreakable) {
                meta.setUnbreakable(true);
                meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
                lore.add(gui("&6Unbreakable"));
            }
            meta.lore(lore);
            for (Map.Entry<Enchantment, Integer> e : enchants.entrySet()) {
                meta.addEnchant(e.getKey(), e.getValue(), true);
            }
            if (relicId != null && !relicId.isEmpty()) {
                meta.getPersistentDataContainer().set(relicKey, PersistentDataType.STRING, relicId);
            }
            if (rarity != null && !rarity.isEmpty()) {
                meta.getPersistentDataContainer().set(rarityKey, PersistentDataType.STRING, rarity);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    // --- Combat Passive Handlers ---

    @EventHandler(ignoreCancelled = true)
    public void onBowShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        String relicId = getRelicId(event.getBow());
        if (relicId != null) {
            event.getProjectile().getPersistentDataContainer().set(relicKey, PersistentDataType.STRING, relicId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRelicAttack(EntityDamageByEntityEvent event) {
        if (!plugin.getConfig().getBoolean("loot.relic-effects-enabled", true)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;

        // Defensive relic passive: Aegis of the Crypt (thorns_ward)
        if (victim instanceof Player defender && event.getDamager() instanceof LivingEntity mob && !(mob instanceof Player)) {
            if ("thorns_ward".equals(getRelicId(defender.getInventory().getItemInOffHand()))
                    || "thorns_ward".equals(getRelicId(defender.getInventory().getItemInMainHand()))) {
                long now = System.currentTimeMillis();
                UUID du = defender.getUniqueId();
                if (now - lastThornsMs.getOrDefault(du, 0L) >= 3000L && activeBonusDamage.add(du)) {
                    lastThornsMs.put(du, now);
                    try {
                        mob.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, mob.getLocation().add(0, 1.0, 0), 10, 0.4, 0.5, 0.4, 0.08);
                        mob.damage(3.0, defender);
                    } finally {
                        activeBonusDamage.remove(du);
                    }
                }
            }
        }

        Player attacker = null;
        String relicId = null;

        if (event.getDamager() instanceof Player p) {
            attacker = p;
            relicId = getRelicId(p.getInventory().getItemInMainHand());
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
            relicId = proj.getPersistentDataContainer().get(relicKey, PersistentDataType.STRING);
            if (relicId == null) relicId = getRelicId(p.getInventory().getItemInMainHand());
        }

        if (attacker == null || relicId == null) return;
        if (!activeBonusDamage.add(attacker.getUniqueId())) return;

        try {
            handlePassive(attacker, victim, relicId);
        } finally {
            activeBonusDamage.remove(attacker.getUniqueId());
        }
    }

    private void handlePassive(Player attacker, LivingEntity victim, String relicId) {
        UUID u = attacker.getUniqueId();
        long now = System.currentTimeMillis();

        switch (relicId) {
            case "vampiric" -> {
                if (!ready(u, now, 2000L)) return;
                heal(attacker, 1.5);
                victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1.2, 0), 4, 0.25, 0.25, 0.25, 0.02);
            }
            case "soul_drain" -> {
                if (!ready(u, now, 2000L)) return;
                heal(attacker, 3.0);
                attacker.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, false, false));
                victim.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, victim.getLocation().add(0, 1.2, 0), 10, 0.4, 0.5, 0.4, 0.03);
            }
            case "frostbite" -> {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, false, true));
                victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 12, 0.4, 0.5, 0.4, 0.02);
            }
            case "ember_burst" -> {
                if (!ready(u, now, 2500L)) return;
                victim.setFireTicks(Math.max(victim.getFireTicks(), 100));
                victim.getWorld().spawnParticle(Particle.FLAME, victim.getLocation().add(0, 1.0, 0), 16, 0.5, 0.5, 0.5, 0.04);
                victim.damage(3.0, attacker);
            }
            case "phantom_bolts" -> {
                if (!ready(u, now, 2000L)) return;
                victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 1, false, true));
                victim.getWorld().spawnParticle(Particle.SMOKE, victim.getLocation().add(0, 1.0, 0), 14, 0.4, 0.5, 0.4, 0.03);
                victim.damage(4.0, attacker);
            }
            case "thunderclap" -> {
                if (ThreadLocalRandom.current().nextDouble() >= 0.25 || !ready(u, now, 3000L)) return;
                triggerLightningBonus(attacker, victim, 4.0);
            }
            case "tempest_slam" -> {
                if (ThreadLocalRandom.current().nextDouble() >= 0.35 || !ready(u, now, 2500L)) return;
                triggerLightningBonus(attacker, victim, 7.0);
            }
            case "shatter_cleave" -> {
                int count = cleaveCounter.getOrDefault(u, 0) + 1;
                if (count < 3) {
                    cleaveCounter.put(u, count);
                    return;
                }
                cleaveCounter.put(u, 0);
                Location c = victim.getLocation();
                c.getWorld().spawnParticle(Particle.SWEEP_ATTACK, c.add(0, 1.0, 0), 6, 1.2, 0.4, 1.2, 0.0);
                c.getWorld().spawnParticle(Particle.EXPLOSION, c, 1, 0.2, 0.2, 0.2, 0.0);
                c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.3f);
                damageNearbyHostiles(attacker, c, 4.0, 6.0);
            }
            case "void_volley" -> {
                if (!ready(u, now, 2000L)) return;
                Location c = victim.getLocation();
                c.getWorld().spawnParticle(Particle.WITCH, c.add(0, 1.0, 0), 18, 1.0, 0.6, 1.0, 0.05);
                c.getWorld().spawnParticle(Particle.PORTAL, c, 20, 1.0, 0.6, 1.0, 0.2);
                c.getWorld().playSound(c, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
                damageNearbyHostiles(attacker, c, 3.5, 5.0);
            }
            default -> {}
        }
    }

    private void triggerLightningBonus(Player attacker, LivingEntity victim, double extraDmg) {
        Location loc = victim.getLocation();
        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc.add(0, 1.0, 0), 14, 0.5, 0.6, 0.5, 0.1);
        victim.damage(extraDmg, attacker);
    }

    private void damageNearbyHostiles(Player attacker, Location center, double radius, double dmg) {
        double rSq = radius * radius;
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (!(e instanceof LivingEntity target) || target instanceof Player) continue;
            if (!isHostileMob(target)) continue;
            if (target.getLocation().distanceSquared(center) <= rSq) {
                target.damage(dmg, attacker);
            }
        }
    }

    private boolean isHostileMob(LivingEntity e) {
        return e instanceof Monster
                || e instanceof Slime
                || e instanceof Phantom
                || e instanceof Ghast
                || e instanceof Hoglin
                || e instanceof Shulker;
    }

    private boolean ready(UUID u, long now, long cdMs) {
        long prev = lastPassiveMs.getOrDefault(u, 0L);
        if (now - prev < cdMs) return false;
        lastPassiveMs.put(u, now);
        return true;
    }

    private void heal(Player p, double amount) {
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = max != null ? max.getValue() : 20.0;
        p.setHealth(Math.min(maxHp, p.getHealth() + amount));
    }

    private String getRelicId(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(relicKey, PersistentDataType.STRING);
    }

    public boolean isMythic(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return "MYTHIC".equals(item.getItemMeta().getPersistentDataContainer().get(rarityKey, PersistentDataType.STRING));
    }

    public boolean isBroadcastWorthy(ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        if (item.getType() == Material.HEAVY_CORE) return true;
        if (!item.hasItemMeta()) return false;
        var pdc = item.getItemMeta().getPersistentDataContainer();
        if (pdc.has(rarityKey, PersistentDataType.STRING)) return true;
        return WINDRISE_ITEM_KEY != null && "core".equals(pdc.get(WINDRISE_ITEM_KEY, PersistentDataType.STRING));
    }

    public String describeItem(ItemStack item) {
        if (item == null || item.getType().isAir()) return "";
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
            return (item.getAmount() > 1 ? item.getAmount() + "x " : "") + plain;
        }
        String pretty = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] parts = pretty.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (s.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(s.charAt(0))).append(s.substring(1));
        }
        return (item.getAmount() > 1 ? item.getAmount() + "x " : "") + sb;
    }

    private Component gui(String s) {
        return plugin.color(s).decoration(TextDecoration.ITALIC, false);
    }

    private static String toRoman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            default -> String.valueOf(n);
        };
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        lastPassiveMs.remove(u);
        lastThornsMs.remove(u);
        cleaveCounter.remove(u);
        activeBonusDamage.remove(u);
    }
}
