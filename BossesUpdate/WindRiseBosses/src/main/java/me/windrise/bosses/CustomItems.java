package me.windrise.bosses;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;

public final class CustomItems implements Listener {
    public static final List<String> GIVEABLE_IDS = List.of(
            "silbon_sack", "krampus_rod", "cursed_coal",
            "silbon_hat", "krampus_horns", "rusted_chains"
    );

    private final WindRiseBossesPlugin plugin;
    private final NamespacedKey itemKey;
    private final Map<UUID, Long> sackCooldownMs = new HashMap<>();
    private final Map<UUID, Long> coalCooldownMs = new HashMap<>();
    private final Set<UUID> activeBonusDamage = new HashSet<>();

    public CustomItems(WindRiseBossesPlugin plugin) {
        this.plugin = plugin;
        this.itemKey = new NamespacedKey(plugin, "wrboss_item");
    }

    public void shutdown() {
        sackCooldownMs.clear();
        coalCooldownMs.clear();
        activeBonusDamage.clear();
    }

    public ItemStack createItem(String rawId) {
        if (rawId == null) return null;
        return switch (rawId.toLowerCase(Locale.ROOT)) {
            case "silbon_hat" -> build(
                    Material.CARVED_PUMPKIN, "silbon_hat", "silbon_hat", 1001,
                    "&8&lEl Silbón's Wide Hat", false, Map.of(),
                    List.of("&7Tattered brim stained by fog and dread.", "&8Boss Trophy — El Silbón")
            );
            case "silbon_sack" -> build(
                    Material.IRON_HOE, "silbon_sack", "silbon_sack", 1002,
                    "&f&lSack of Whistling Bones", true,
                    Map.of(Enchantment.SHARPNESS, 5, Enchantment.KNOCKBACK, 2),
                    List.of(
                            "&7Hums softly when something watches you.",
                            "",
                            "&eRight-Click: &fBone Shockwave",
                            "&7Blasts nearby hostile mobs back with bones.",
                            "&8Cooldown: " + plugin.getConfig().getInt("silbon.drops.sack-cooldown", 6) + "s"
                    )
            );
            case "krampus_horns" -> build(
                    Material.CARVED_PUMPKIN, "krampus_horns", "krampus_horns", 2001,
                    "&4&lKrampus Horns", false, Map.of(),
                    List.of("&7Jagged obsidian horns smelling of ash & pine.", "&8Boss Trophy — Krampus")
            );
            case "krampus_rod" -> build(
                    Material.BLAZE_ROD, "krampus_rod", "krampus_rod", 2002,
                    "&c&lKrampus's Birch Rod", true,
                    Map.of(Enchantment.SHARPNESS, 5, Enchantment.FIRE_ASPECT, 2),
                    List.of(
                            "&7Bound with frost-bitten iron wire.",
                            "",
                            "&cOn-Hit: &fYule Lash",
                            "&7Applies &bSlowness II &7(3s) & ignites foes.",
                            "&8Boss Relic — Krampus"
                    )
            );
            case "rusted_chains" -> build(
                    Material.IRON_CHAIN, "rusted_chains", "rusted_chains", 2003,
                    "&7&lRusted Chains", false, Map.of(),
                    List.of("&7Heavy links dragged across frozen stone.", "&8Boss Trophy — Krampus")
            );
            case "cursed_coal" -> build(
                    Material.COAL, "cursed_coal", "cursed_coal", 2004,
                    "&4&lLump of Cursed Coal", false, Map.of(),
                    List.of(
                            "&7Warm to the touch, cold to the soul.",
                            "",
                            "&eRight-Click (Consumes 1): &fFrost-Ember Nova",
                            "&7Damages nearby hostile mobs & grants Speed I.",
                            "&8Cooldown: 8s"
                    )
            );
            default -> null;
        };
    }

    @SuppressWarnings("deprecation")
    private ItemStack build(Material mat, String id, String modelId, int cmd, String displayName,
                            boolean unbreakable, Map<Enchantment, Integer> enchants, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;

        meta.displayName(plugin.itemText(displayName));
        List<Component> lore = new ArrayList<>(loreLines.size() + 1);
        for (String line : loreLines) lore.add(plugin.itemText(line));
        if (unbreakable) {
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
            lore.add(plugin.itemText("&6Unbreakable"));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);

        // Modern Paper 26.3 item_model (matches Claude's windrise:* Java v9 + Geyser Bedrock v4 pack)
        meta.setItemModel(new NamespacedKey("windrise", modelId));
        // Legacy CustomModelData integer for standalone override compatibility
        meta.setCustomModelData(cmd);
        try {
            CustomModelDataComponent cmdComp = meta.getCustomModelDataComponent();
            cmdComp.setFloats(List.of((float) cmd));
            meta.setCustomModelDataComponent(cmdComp);
        } catch (Throwable ignored) {
        }

        for (Map.Entry<Enchantment, Integer> e : enchants.entrySet()) {
            meta.addEnchant(e.getKey(), e.getValue(), true);
        }
        stack.setItemMeta(meta);
        return stack;
    }

    public String getItemId(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player p = event.getPlayer();
        ItemStack held = p.getInventory().getItemInMainHand();
        String id = getItemId(held);
        if (id == null) return;

        long now = System.currentTimeMillis();
        if ("silbon_sack".equals(id)) {
            if (Bukkit.getPluginManager().isPluginEnabled("BossWeapons")) return;
            event.setCancelled(true);
            long cdMs = Math.max(1L, plugin.getConfig().getLong("silbon.drops.sack-cooldown", 6L)) * 1000L;
            long prev = sackCooldownMs.getOrDefault(p.getUniqueId(), 0L);
            if (now - prev < cdMs) {
                long left = (cdMs - (now - prev) + 999L) / 1000L;
                p.sendMessage(plugin.color("&7Bone Shockwave recharging (&f" + left + "s&7)..."));
                return;
            }
            sackCooldownMs.put(p.getUniqueId(), now);
            double dmg = plugin.getConfig().getDouble("silbon.drops.sack-damage", 8.0);
            launchBoneShockwave(p, dmg);
        } else if ("cursed_coal".equals(id)) {
            event.setCancelled(true);
            long prev = coalCooldownMs.getOrDefault(p.getUniqueId(), 0L);
            if (now - prev < 8000L) {
                long left = (8000L - (now - prev) + 999L) / 1000L;
                p.sendMessage(plugin.color("&7Frost-Ember Nova recharging (&f" + left + "s&7)..."));
                return;
            }
            coalCooldownMs.put(p.getUniqueId(), now);
            held.setAmount(held.getAmount() - 1);
            triggerFrostEmberNova(p);
        }
    }

    private void launchBoneShockwave(Player player, double damage) {
        Location center = player.getLocation();
        World w = center.getWorld();
        w.playSound(center, Sound.ENTITY_SKELETON_HURT, 1.0f, 0.6f);
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);

        var boneData = Material.BONE_BLOCK.createBlockData();
        for (int i = 0; i < 28; i++) {
            double angle = (Math.PI * 2.0 * i) / 28.0;
            double px = center.getX() + Math.cos(angle) * 4.0;
            double pz = center.getZ() + Math.sin(angle) * 4.0;
            w.spawnParticle(Particle.BLOCK, px, center.getY() + 0.6, pz, 4, 0.2, 0.2, 0.2, 0.08, boneData);
        }
        w.spawnParticle(Particle.SOUL, center.clone().add(0, 1.0, 0), 18, 2.0, 0.4, 2.0, 0.04);

        if (!activeBonusDamage.add(player.getUniqueId())) return;
        try {
            double rSq = 5.5 * 5.5;
            for (Entity e : w.getNearbyEntities(center, 5.5, 4.0, 5.5)) {
                if (!(e instanceof LivingEntity target) || target instanceof Player || !isHostile(target)) continue;
                if (target.getLocation().distanceSquared(center) <= rSq) {
                    Vector push = target.getLocation().toVector().subtract(center.toVector()).setY(0.45);
                    if (push.lengthSquared() > 0.01) push.normalize().multiply(0.95);
                    target.setVelocity(push);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, false, true));
                    target.damage(damage, player);
                }
            }
        } finally {
            activeBonusDamage.remove(player.getUniqueId());
        }
    }

    private void triggerFrostEmberNova(Player player) {
        Location center = player.getLocation();
        World w = center.getWorld();
        w.playSound(center, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 0.7f);
        w.playSound(center, Sound.ENTITY_BLAZE_SHOOT, 0.9f, 0.9f);
        w.spawnParticle(Particle.SNOWFLAKE, center.clone().add(0, 1.0, 0), 40, 2.4, 0.6, 2.4, 0.05);
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, center.clone().add(0, 1.0, 0), 30, 2.2, 0.5, 2.2, 0.04);
        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 0, false, false));

        if (!activeBonusDamage.add(player.getUniqueId())) return;
        try {
            double rSq = 4.5 * 4.5;
            for (Entity e : w.getNearbyEntities(center, 4.5, 3.5, 4.5)) {
                if (!(e instanceof LivingEntity target) || target instanceof Player || !isHostile(target)) continue;
                if (target.getLocation().distanceSquared(center) <= rSq) {
                    target.setFireTicks(Math.max(target.getFireTicks(), 80));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1, false, true));
                    target.damage(7.0, player);
                }
            }
        } finally {
            activeBonusDamage.remove(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRodHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (Bukkit.getPluginManager().isPluginEnabled("BossWeapons")) return;
        if (!"krampus_rod".equals(getItemId(attacker.getInventory().getItemInMainHand()))) return;

        victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, false, true));
        victim.setFireTicks(Math.max(victim.getFireTicks(), 80));
        Location loc = victim.getLocation().add(0, 1.0, 0);
        loc.getWorld().spawnParticle(Particle.SNOWFLAKE, loc, 10, 0.35, 0.4, 0.35, 0.03);
        loc.getWorld().spawnParticle(Particle.FLAME, loc, 8, 0.35, 0.4, 0.35, 0.03);
    }

    private static boolean isHostile(LivingEntity e) {
        return e instanceof Monster
                || e instanceof Slime
                || e instanceof Phantom
                || e instanceof Ghast
                || e instanceof Hoglin
                || e instanceof Shulker;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        sackCooldownMs.remove(u);
        coalCooldownMs.remove(u);
        activeBonusDamage.remove(u);
    }
}
