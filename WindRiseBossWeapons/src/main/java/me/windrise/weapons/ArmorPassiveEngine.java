package me.windrise.weapons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class ArmorPassiveEngine implements Listener {
    private static final int UPGRADE_VERSION = 5;
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final BossWeaponsPlugin plugin;
    private final WeaponRegistry registry;
    private final NamespacedKey armorBossKey;
    private final NamespacedKey armorVerKey;
    private final NamespacedKey hpModKey;
    private final NamespacedKey armModKey;
    private final NamespacedKey toughModKey;
    private final NamespacedKey kbModKey;

    private final Map<String, String> nameToBoss = new HashMap<>();
    private final Map<UUID, Integer> adaptHits = new HashMap<>();
    private final Map<UUID, String> adaptCause = new HashMap<>();
    private final Map<UUID, Long> adaptResetMs = new HashMap<>();
    private final Map<UUID, Long> lastLowHpProc = new HashMap<>();
    private final Set<UUID> wallySpeedUsers = new HashSet<>();

    public ArmorPassiveEngine(BossWeaponsPlugin plugin, WeaponRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
        this.armorBossKey = new NamespacedKey(plugin, "boss_armor_id");
        this.armorVerKey = new NamespacedKey(plugin, "armor_upgraded_v");
        this.hpModKey = new NamespacedKey(plugin, "armor_mythic_hp");
        this.armModKey = new NamespacedKey(plugin, "armor_mythic_arm");
        this.toughModKey = new NamespacedKey(plugin, "armor_mythic_tough");
        this.kbModKey = new NamespacedKey(plugin, "armor_mythic_kb");
        indexArmorNames();
    }

    private void indexArmorNames() {
        // Keyword map for existing already-dropped unbreakable armor pieces whose equippable key might differ
        Map<String, String> kw = new LinkedHashMap<>();
        kw.put("virtuous doctor", "dottore"); kw.put("doctor's", "dottore"); kw.put("experimenter's", "dottore");
        kw.put("akasha", "shouki"); kw.put("nirvana", "shouki"); kw.put("prodigal", "shouki"); kw.put("setsuna", "shouki");
        kw.put("foul legacy", "childe"); kw.put("delusion", "childe"); kw.put("riptide", "childe");
        kw.put("crimson witch", "signora"); kw.put("ember", "signora");
        kw.put("knave", "knave"); kw.put("hearth", "knave"); kw.put("crimson moon", "knave");
        kw.put("narukami", "raiden"); kw.put("electro archon", "raiden"); kw.put("musou", "raiden"); kw.put("shogun", "raiden");
        kw.put("ronova", "ronova"); kw.put("arbiter", "ronova"); kw.put("death's", "ronova");
        kw.put("stormterror", "dvalin"); kw.put("dvalin", "dvalin");
        kw.put("boreas", "boreas"); kw.put("wolf", "boreas");
        kw.put("azhdaha", "azhdaha"); kw.put("vishap", "azhdaha");
        kw.put("apep", "apep"); kw.put("oasis", "apep");
        kw.put("narwhal", "narwhal"); kw.put("all-devouring", "narwhal");
        kw.put("eroded", "eroded"); kw.put("primal fire", "eroded");
        kw.put("sukuna", "sukuna"); kw.put("king of curses", "sukuna"); kw.put("malevolent", "sukuna");
        kw.put("luffy", "luffy"); kw.put("nika", "luffy"); kw.put("pirate king", "luffy");
        kw.put("gojo", "gojo"); kw.put("six eyes", "gojo"); kw.put("infinity", "gojo"); kw.put("honored one", "gojo");
        kw.put("jogo", "jogo"); kw.put("volcano", "jogo"); kw.put("iron mountain", "jogo");
        kw.put("hakari", "hakari"); kw.put("jackpot", "hakari"); kw.put("gambler", "hakari");
        kw.put("madara", "madara"); kw.put("uchiha", "madara"); kw.put("susanoo", "madara");
        kw.put("made in heaven", "mih"); kw.put("accelerat", "mih");
        kw.put("requiem", "gerequiem"); kw.put("gold experience", "gerequiem");
        kw.put("the world", "theworld"); kw.put("za warudo", "theworld"); kw.put("dio", "theworld");
        kw.put("killer queen", "killerqueen"); kw.put("bites the dust", "killerqueen");
        kw.put("d4c", "d4c"); kw.put("love train", "d4c"); kw.put("dimensional", "d4c");
        kw.put("wonder of you", "woy"); kw.put("calamity", "woy");
        kw.put("doctor doom", "vaelor"); kw.put("latveria", "vaelor"); kw.put("doom", "vaelor");
        kw.put("invincible", "kestrel"); kw.put("viltrum", "kestrel"); kw.put("unbroken", "kestrel");
        kw.put("thragg", "korrath"); kw.put("grand regent", "korrath"); kw.put("worldbreaker", "korrath");
        kw.put("thanos", "malgrath"); kw.put("titan", "malgrath"); kw.put("sixfold", "malgrath");
        kw.put("pain", "seren"); kw.put("akatsuki", "seren"); kw.put("six paths", "seren");
        kw.put("absolute virtue", "paragon"); kw.put("perfection", "paragon"); kw.put("paragon", "paragon");
        kw.put("radahn", "eskarion"); kw.put("starscourge", "eskarion"); kw.put("dark moon", "eskarion");
        kw.put("malenia", "veyra"); kw.put("rot", "veyra"); kw.put("wilting bloom", "veyra");
        kw.put("zeus", "zeus"); kw.put("olymp", "zeus");
        kw.put("poseidon", "poseidon"); kw.put("tidal", "poseidon");
        kw.put("hades", "hades"); kw.put("underworld", "hades");
        kw.put("athena", "athena"); kw.put("aegis", "athena");
        kw.put("apollo", "apollo"); kw.put("solar", "apollo");
        kw.put("phainon", "phainon"); kw.put("coreflame", "phainon");
        kw.put("mirage veil", "aizen"); kw.put("hollow dawn", "aizen"); kw.put("aizen", "aizen");
        kw.put("abyss crown", "lucifero"); kw.put("fallen sovereign", "lucifero"); kw.put("lucifero", "lucifero");
        kw.put("streak cowl", "wally"); kw.put("speedforce", "wally"); kw.put("lightning runners", "wally"); kw.put("wally", "wally");
        kw.put("silver aura", "gokuui"); kw.put("instinct gi", "gokuui"); kw.put("instinct boots", "gokuui"); kw.put("goku", "gokuui");
        kw.put("aha", "aha"); kw.put("jester", "aha"); kw.put("elation", "aha");
        kw.put("aventurine", "aventurine"); kw.put("stratagem", "aventurine");
        kw.put("hoolay", "hoolay"); kw.put("borisin", "hoolay");
        kw.put("argenti", "argenti"); kw.put("beauty", "argenti");
        kw.put("pom-pom", "kingpompom"); kw.put("express", "kingpompom");
        kw.put("yabuli", "yabuli"); kw.put("ichor", "yabuli");
        kw.put("wheel helm", "mahoraga"); kw.put("adapted plate", "mahoraga"); kw.put("adaptive greaves", "mahoraga"); kw.put("eight-handled", "mahoraga");
        kw.put("matrix visor", "meta"); kw.put("gnosis plate", "meta"); kw.put("algorithm greaves", "meta"); kw.put("spatial treads", "meta");
        kw.put("silbon", "silbon"); kw.put("silbón", "silbon");
        kw.put("krampus", "krampus");
        nameToBoss.putAll(kw);
    }

    public BossWeaponProfile matchUnbreakableArmor(ItemStack stack) {
        if (stack == null || !WeaponRegistry.isArmor(stack.getType()) || !stack.hasItemMeta()) return null;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.isUnbreakable()) return null;

        // 1. Direct PDC tag
        String id = meta.getPersistentDataContainer().get(armorBossKey, PersistentDataType.STRING);
        if (id != null) {
            BossWeaponProfile p = registry.getByBoss(id);
            if (p != null) return p;
        }

        // 2. EquippableComponent model (windrise:<bossId>)
        try {
            if (meta.hasEquippable()) {
                EquippableComponent eq = meta.getEquippable();
                NamespacedKey m = eq.getModel();
                if (m != null && "windrise".equals(m.getNamespace())) {
                    String k = m.getKey().toLowerCase(Locale.ROOT);
                    BossWeaponProfile p = registry.getByBoss(k);
                    if (p != null) return p;
                }
            }
        } catch (Throwable ignored) {
        }

        // 3. Fallback: Display name keywords
        if (meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PLAIN.serialize(meta.displayName()).toLowerCase(Locale.ROOT);
            for (var e : nameToBoss.entrySet()) {
                if (plain.contains(e.getKey())) {
                    return registry.getByBoss(e.getValue());
                }
            }
        }
        return null;
    }

    public boolean isUpgraded(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        Integer v = stack.getItemMeta().getPersistentDataContainer().get(armorVerKey, PersistentDataType.INTEGER);
        return v != null && v >= UPGRADE_VERSION;
    }

    public boolean upgradeArmorInPlace(ItemStack stack, BossWeaponProfile prof) {
        if (stack == null || prof == null || !WeaponRegistry.isArmor(stack.getType())) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.isUnbreakable()) return false;

        EquipmentSlotGroup slot = slotGroupOf(stack.getType());
        if (slot == null) return false;

        // Preserve display name, equippable model, item_model, CustomModelData & enchants!
        meta.getPersistentDataContainer().set(armorBossKey, PersistentDataType.STRING, prof.bossId());
        meta.getPersistentDataContainer().set(armorVerKey, PersistentDataType.INTEGER, UPGRADE_VERSION);

        removeOurModifiers(meta);
        meta.addAttributeModifier(Attribute.MAX_HEALTH,
                new AttributeModifier(hpModKey, 2.5, AttributeModifier.Operation.ADD_NUMBER, slot));
        meta.addAttributeModifier(Attribute.ARMOR,
                new AttributeModifier(armModKey, 2.0, AttributeModifier.Operation.ADD_NUMBER, slot));
        meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS,
                new AttributeModifier(toughModKey, 1.0, AttributeModifier.Operation.ADD_NUMBER, slot));
        meta.addAttributeModifier(Attribute.KNOCKBACK_RESISTANCE,
                new AttributeModifier(kbModKey, 0.05, AttributeModifier.Operation.ADD_NUMBER, slot));

        String[] pInfo = armorPassiveInfo(prof.bossId());
        List<Component> lore = new ArrayList<>();
        lore.add(clean("&6&l✦ MYTHIC UNBREAKABLE ARMOR &8(" + prof.bossDisplayName() + ")"));
        lore.add(clean("&a+2.5 HP &8| &9+2 ARM &8| &b+1 Toughness &8| &7+5% KB Res"));
        lore.add(Component.empty());
        lore.add(clean("&e[Passive] &f" + pInfo[0] + " &7— " + pInfo[1]));
        lore.add(clean("&d[4-Piece Set] &7Enhanced passive bonus unlocked!"));
        lore.add(clean("&6Unbreakable &8• Passive-Only Armor"));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        stack.setItemMeta(meta);
        return true;
    }

    public List<ItemStack> createFreshArmorSet(BossWeaponProfile prof) {
        List<ItemStack> pieces = new ArrayList<>();
        Material[] mats = {
                Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE,
                Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS
        };
        String[] titles = {"Helm", "Plate", "Greaves", "Boots"};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

        for (int i = 0; i < 4; i++) {
            ItemStack item = new ItemStack(mats[i]);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(clean("&6&l" + prof.bossDisplayName() + " " + titles[i] + " (Unbreakable)"));
                meta.setUnbreakable(true);
                meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
                meta.addEnchant(Enchantment.PROTECTION, 10, true);
                meta.addEnchant(Enchantment.UNBREAKING, 10, true);
                meta.addEnchant(Enchantment.MENDING, 1, true);
                if (i == 0) {
                    meta.addEnchant(Enchantment.RESPIRATION, 5, true);
                    meta.addEnchant(Enchantment.AQUA_AFFINITY, 1, true);
                } else if (i == 1) {
                    meta.addEnchant(Enchantment.THORNS, 5, true);
                } else if (i == 2) {
                    meta.addEnchant(Enchantment.SWIFT_SNEAK, 3, true);
                } else {
                    meta.addEnchant(Enchantment.FEATHER_FALLING, 6, true);
                    meta.addEnchant(Enchantment.DEPTH_STRIDER, 3, true);
                    meta.addEnchant(Enchantment.SOUL_SPEED, 3, true);
                }
                try {
                    EquippableComponent eq = meta.getEquippable();
                    eq.setSlot(slots[i]);
                    eq.setModel(new NamespacedKey("windrise", prof.bossId()));
                    meta.setEquippable(eq);
                } catch (Throwable ignored) {
                }
                item.setItemMeta(meta);
            }
            upgradeArmorInPlace(item, prof);
            pieces.add(item);
        }
        return pieces;
    }

    public void startPassiveAuraTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("armor-passives.enabled", true)) return;
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.isOnline() || p.isDead()) continue;
                Map<String, Integer> counts = wornCounts(p);
                int wallyPieces = counts.getOrDefault("wally", 0);
                if (wallyPieces >= 4) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 14, true, false, true));
                    wallySpeedUsers.add(p.getUniqueId());
                } else if (wallySpeedUsers.remove(p.getUniqueId())) {
                    PotionEffect cur = p.getPotionEffect(PotionEffectType.SPEED);
                    if (cur != null && cur.getAmplifier() == 14 && cur.isInfinite()) {
                        p.removePotionEffect(PotionEffectType.SPEED);
                    }
                }
                for (var e : counts.entrySet()) {
                    applyAuraPassive(p, e.getKey(), e.getValue());
                }
            }
        }, 20L, 20L);
    }

    private void applyAuraPassive(Player p, String bossId, int pieces) {
        boolean full = pieces >= 4;
        switch (bossId) {
            case "wally" -> {
                if (!full) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, true, false));
            }
            case "mih", "kestrel" -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, full ? 1 : 0, true, false));
            case "luffy" -> p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 60, full ? 1 : 0, true, false));
            case "dvalin" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 60, 0, true, false));
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false));
            }
            case "jogo", "eroded", "signora", "krampus" -> p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 60, 0, true, false));
            case "apep", "hakari", "veyra", "gerequiem" -> {
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 0, true, false));
            }
            case "poseidon", "childe", "narwhal" -> {
                if (p.isInWaterOrRainOrBubbleColumn()) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 60, 0, true, false));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 60, 0, true, false));
                    if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, 0, true, false));
                }
            }
            case "korrath", "malgrath", "phainon", "hoolay", "eskarion", "lucifero" -> {
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, 0, true, false));
            }
            case "azhdaha", "athena", "vaelor", "boreas", "kingpompom", "paragon" -> {
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 0, true, false));
            }
            case "silbon", "ronova", "hades", "aizen", "apollo" -> {
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 240, 0, true, false));
            }
            case "shouki", "raiden", "zeus" -> {
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 0, true, false));
            }
            default -> {
                if (full) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 0, true, false));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIncomingDamage(EntityDamageEvent event) {
        if (!plugin.getConfig().getBoolean("armor-passives.enabled", true)) return;
        if (!(event.getEntity() instanceof Player p)) return;
        Map<String, Integer> counts = wornCounts(p);
        if (counts.isEmpty()) return;

        double dmg = event.getDamage();
        long now = System.currentTimeMillis();

        // Mahoraga Unbreakable Armor: Adaptation passive (up to 25% dmg reduction!)
        int maho = counts.getOrDefault("mahoraga", 0);
        if (maho > 0) {
            String src = event.getCause().name();
            if (now > adaptResetMs.getOrDefault(p.getUniqueId(), 0L) || !src.equals(adaptCause.get(p.getUniqueId()))) {
                adaptCause.put(p.getUniqueId(), src);
                adaptHits.put(p.getUniqueId(), 1);
            } else {
                adaptHits.merge(p.getUniqueId(), 1, (a, b) -> Math.min(8, a + b));
            }
            adaptResetMs.put(p.getUniqueId(), now + 10_000L);
            double red = Math.min(maho >= 4 ? 0.25 : 0.12, adaptHits.getOrDefault(p.getUniqueId(), 1) * 0.03);
            dmg *= (1.0 - red);
        }

        // Fall immunity/reduction for aerial bosses
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL
                && (counts.containsKey("kestrel") || counts.containsKey("dvalin") || counts.containsKey("luffy"))) {
            dmg *= 0.25;
        }

        // Projectile reduction for Gojo / Madara / D4C / Athena
        if (event instanceof EntityDamageByEntityEvent ede && ede.getDamager() instanceof Projectile) {
            if (counts.containsKey("gojo") || counts.containsKey("d4c")) {
                if (ThreadLocalRandom.current().nextInt(100) < 15) {
                    event.setCancelled(true);
                    return;
                }
            } else if (counts.containsKey("madara") || counts.containsKey("athena")) {
                dmg *= 0.80;
            }
        }

        // Evasion passive for Goku UI / Aizen / Wally West
        if ((counts.containsKey("gokuui") || counts.containsKey("aizen")) && ThreadLocalRandom.current().nextInt(100) < 10) {
            event.setCancelled(true);
            return;
        }

        // Thorns / Counter damage for Sukuna / GER / WoY / Krampus / Dottore
        if (event instanceof EntityDamageByEntityEvent ede && ede.getDamager() instanceof LivingEntity atk && !(atk instanceof Player)) {
            if (counts.containsKey("gerequiem") || counts.containsKey("woy")) {
                atk.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
            } else if (counts.containsKey("dottore") || counts.containsKey("veyra")) {
                atk.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
            } else if (counts.containsKey("krampus") || counts.containsKey("boreas")) {
                atk.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0));
            } else if (counts.containsKey("jogo") || counts.containsKey("signora") || counts.containsKey("eroded")) {
                atk.setFireTicks(Math.max(atk.getFireTicks(), 60));
            }
        }

        // Low-HP emergency passive (Aventurine / Hakari / Knave / Paragon)
        var maxA = p.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxA != null ? maxA.getValue() : 20.0;
        if ((p.getHealth() - dmg) < maxHp * 0.30 && (now - lastLowHpProc.getOrDefault(p.getUniqueId(), 0L)) > 25_000L) {
            if (counts.getOrDefault("aventurine", 0) >= 4 || counts.getOrDefault("hakari", 0) >= 4
                    || counts.getOrDefault("knave", 0) >= 4 || counts.getOrDefault("paragon", 0) >= 4) {
                lastLowHpProc.put(p.getUniqueId(), now);
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 120, 1, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 1, false, false));
            }
        }

        event.setDamage(dmg);
    }

    private Map<String, Integer> wornCounts(Player p) {
        Map<String, Integer> counts = new HashMap<>();
        ItemStack[] armor = p.getInventory().getArmorContents();
        for (ItemStack s : armor) {
            BossWeaponProfile prof = matchUnbreakableArmor(s);
            if (prof != null) {
                counts.merge(prof.bossId(), 1, Integer::sum);
            }
        }
        return counts;
    }

    private static String[] armorPassiveInfo(String bossId) {
        return switch (bossId) {
            case "mahoraga" -> new String[]{"Adaptive Shell", "Reduces repeat dmg up to 25%"};
            case "gojo", "d4c" -> new String[]{"Dimensional Barrier", "15% projectile dodge"};
            case "madara", "athena" -> new String[]{"Aegis Plating", "-20% projectile dmg taken"};
            case "gokuui", "aizen" -> new String[]{"Instinct Veil", "10% incoming hit evade"};
            case "wally" -> new String[]{"Speed Force ∞", "4-Piece: Infinite Speed XV (15)!"};
            case "mih", "kestrel" -> new String[]{"Velocity Aura", "Passive Speed & feather-fall"};
            case "dvalin" -> new String[]{"Skyward Grace", "Slow Falling & Speed (4pc)"};
            case "luffy" -> new String[]{"Rubber Resilience", "Jump Boost & -75% fall dmg"};
            case "jogo", "eroded", "signora", "krampus" -> new String[]{"Ember Ward", "Fire Immunity & burn thorns"};
            case "poseidon", "childe", "narwhal" -> new String[]{"Tideborn", "Water Breathing & Grace"};
            case "apep", "hakari", "veyra", "gerequiem" -> new String[]{"Vital Bloom", "Passive Regen (4pc)"};
            case "korrath", "malgrath", "phainon", "hoolay", "eskarion", "lucifero" -> new String[]{"Titan Might", "Passive Strength (4pc)"};
            case "azhdaha", "vaelor", "boreas", "kingpompom", "paragon" -> new String[]{"Iron Bastion", "Passive Resistance (4pc)"};
            case "silbon", "ronova", "hades", "apollo" -> new String[]{"Twilight Sight", "Night Vision (4pc)"};
            case "shouki", "raiden", "zeus" -> new String[]{"Storm Tempo", "Passive Haste (4pc)"};
            default -> new String[]{"Mythic Guard", "Bonus HP, Armor & Toughness"};
        };
    }

    private static EquipmentSlotGroup slotGroupOf(Material m) {
        String n = m.name();
        if (n.endsWith("_HELMET")) return EquipmentSlotGroup.HEAD;
        if (n.endsWith("_CHESTPLATE")) return EquipmentSlotGroup.CHEST;
        if (n.endsWith("_LEGGINGS")) return EquipmentSlotGroup.LEGS;
        if (n.endsWith("_BOOTS")) return EquipmentSlotGroup.FEET;
        return null;
    }

    private void removeOurModifiers(ItemMeta meta) {
        var existing = meta.getAttributeModifiers();
        if (existing == null || existing.isEmpty()) return;
        Set<NamespacedKey> ours = Set.of(hpModKey, armModKey, toughModKey, kbModKey);
        List<Map.Entry<Attribute, AttributeModifier>> toRemove = new ArrayList<>();
        for (var e : existing.entries()) {
            if (ours.contains(e.getValue().getKey())) toRemove.add(e);
        }
        for (var e : toRemove) meta.removeAttributeModifier(e.getKey(), e.getValue());
    }

    private Component clean(String s) {
        return plugin.color(s).decoration(TextDecoration.ITALIC, false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        adaptHits.remove(u);
        adaptCause.remove(u);
        adaptResetMs.remove(u);
        lastLowHpProc.remove(u);
        if (wallySpeedUsers.remove(u)) {
            PotionEffect cur = event.getPlayer().getPotionEffect(PotionEffectType.SPEED);
            if (cur != null && cur.getAmplifier() == 14 && cur.isInfinite()) {
                event.getPlayer().removePotionEffect(PotionEffectType.SPEED);
            }
        }
    }
}
