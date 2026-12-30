package me.windrise.mage;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.Drowned;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Stray;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkeleton;
import org.bukkit.entity.Zoglin;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class MagePerkEngine implements Listener {

    private final ClassMagePlugin plugin;
    private final NamespacedKey healthModifierKey;
    private final Map<UUID, Long> phoenixCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> divineCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastAbsorptionTick = new ConcurrentHashMap<>();

    public MagePerkEngine(ClassMagePlugin plugin) {
        this.plugin = plugin;
        this.healthModifierKey = new NamespacedKey(plugin, "mage_health_bonus");
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("perks-enabled", true);
    }

    public void tickPassives() {
        if (!enabled()) return;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            MageClass mc = plugin.data().getClass(p.getUniqueId());
            int lvl = plugin.data().getLevel(p.getUniqueId());
            updateMaxHealthBonus(p, mc, lvl);
            if (mc == null) continue;

            switch (mc) {
                case FIRE -> addSilent(p, PotionEffectType.FIRE_RESISTANCE, 80, 0);
                case FROST -> {
                    p.setFreezeTicks(0);
                    Material under = p.getLocation().clone().add(0, -1, 0).getBlock().getType();
                    if (under == Material.ICE || under == Material.PACKED_ICE || under == Material.BLUE_ICE
                            || under == Material.SNOW_BLOCK || under == Material.SNOW) {
                        addSilent(p, PotionEffectType.SPEED, 60, 0);
                    }
                    if (lvl >= 30) periodicAbsorption(p, now, 18000L, 1);
                }
                case STORM -> addSilent(p, PotionEffectType.SPEED, 80, 0);
                case EARTH -> addSilent(p, PotionEffectType.RESISTANCE, 80, 0);
                case NATURE -> {
                    addSilent(p, PotionEffectType.REGENERATION, 80, 0);
                    if (lvl >= 30) {
                        p.removePotionEffect(PotionEffectType.POISON);
                        p.removePotionEffect(PotionEffectType.WITHER);
                    }
                }
                case SHADOW -> addSilent(p, PotionEffectType.NIGHT_VISION, 260, 0);
                case HOLY -> {
                    p.removePotionEffect(PotionEffectType.BLINDNESS);
                    p.removePotionEffect(PotionEffectType.DARKNESS);
                }
                case CHRONO -> {
                    addSilent(p, PotionEffectType.HASTE, 80, 0);
                    addSilent(p, PotionEffectType.SPEED, 80, 0);
                }
                case WIND -> {
                    addSilent(p, PotionEffectType.JUMP_BOOST, 80, 0);
                    if (lvl >= 15) addSilent(p, PotionEffectType.SPEED, 80, 1);
                }
                case WATER -> {
                    addSilent(p, PotionEffectType.WATER_BREATHING, 80, 0);
                    if (p.isInWater()) {
                        addSilent(p, PotionEffectType.DOLPHINS_GRACE, 80, 0);
                    }
                    if (lvl >= 30 && (p.isInWater() || p.getWorld().hasStorm())) {
                        addSilent(p, PotionEffectType.REGENERATION, 80, 0);
                    }
                }
                case CELESTIAL -> {
                    addSilent(p, PotionEffectType.NIGHT_VISION, 260, 0);
                    addSilent(p, PotionEffectType.SPEED, 80, 0);
                    if (lvl >= 30) periodicAbsorption(p, now, 20000L, 1);
                }
                default -> {
                }
            }
        }
    }

    private void periodicAbsorption(Player p, long now, long intervalMs, int amplifier) {
        long last = lastAbsorptionTick.getOrDefault(p.getUniqueId(), 0L);
        if (now - last >= intervalMs) {
            lastAbsorptionTick.put(p.getUniqueId(), now);
            addSilent(p, PotionEffectType.ABSORPTION, 240, amplifier);
        }
    }

    private void addSilent(Player p, PotionEffectType type, int ticks, int amp) {
        p.addPotionEffect(new PotionEffect(type, ticks, amp, true, false, true));
    }

    public void updateMaxHealthBonus(Player p, MageClass mc, int lvl) {
        AttributeInstance inst = p.getAttribute(Attribute.MAX_HEALTH);
        if (inst == null) return;
        for (AttributeModifier mod : inst.getModifiers()) {
            if (mod.getKey().equals(healthModifierKey)) {
                inst.removeModifier(mod);
                break;
            }
        }
        if (!enabled() || mc == null) return;
        boolean bonus = (mc == MageClass.EARTH || mc == MageClass.BLOOD) && lvl >= 30;
        if (bonus) {
            AttributeModifier mod = new AttributeModifier(healthModifierKey, 4.0, AttributeModifier.Operation.ADD_NUMBER);
            inst.addModifier(mod);
        }
    }

    public void clearHealthBonus(Player p) {
        AttributeInstance inst = p.getAttribute(Attribute.MAX_HEALTH);
        if (inst == null) return;
        for (AttributeModifier mod : inst.getModifiers()) {
            if (mod.getKey().equals(healthModifierKey)) {
                inst.removeModifier(mod);
                break;
            }
        }
    }

    public double manaCostMultiplier(MageClass mc, int lvl) {
        if (!enabled() || mc == null) return 1.0;
        return switch (mc) {
            case ARCANE -> 0.88;
            case FIRE -> lvl >= 30 ? 0.85 : 1.0;
            case WATER -> lvl >= 15 ? 0.85 : 1.0;
            case CHRONO -> lvl >= 45 ? 0.85 : 1.0;
            default -> 1.0;
        };
    }

    public double cooldownMultiplier(MageClass mc, int lvl) {
        if (!enabled() || mc == null) return 1.0;
        return switch (mc) {
            case STORM -> lvl >= 15 ? 0.85 : 1.0;
            case ARCANE -> lvl >= 30 ? 0.85 : 1.0;
            case CHRONO -> lvl >= 15 ? 0.80 : 1.0;
            case WIND -> lvl >= 45 ? 0.80 : 1.0;
            default -> 1.0;
        };
    }

    public double healMultiplier(MageClass mc, int lvl) {
        if (!enabled() || mc == null) return 1.0;
        return switch (mc) {
            case NATURE -> lvl >= 15 ? 1.25 : 1.0;
            case WATER -> lvl >= 30 ? 1.20 : 1.0;
            case CELESTIAL -> lvl >= 15 ? 1.15 : 1.0;
            default -> 1.0;
        };
    }

    public double healRadiusBonus(MageClass mc, int lvl) {
        if (!enabled() || mc == null) return 0.0;
        return (mc == MageClass.HOLY && lvl >= 30) ? 4.0 : 0.0;
    }

    public double lifestealFraction(MageClass mc, int lvl) {
        if (!enabled() || mc == null) return 0.0;
        return switch (mc) {
            case BLOOD -> lvl >= 45 ? 0.20 : 0.10;
            case SHADOW -> lvl >= 15 ? 0.12 : 0.0;
            default -> 0.0;
        };
    }

    public double damageMultiplier(Player caster, MageClass mc, int lvl, LivingEntity target) {
        if (!enabled() || mc == null) return 1.0;
        double mult = 1.0;
        switch (mc) {
            case FIRE -> {
                if (lvl >= 15 && target.getFireTicks() > 0) mult *= 1.15;
            }
            case FROST -> {
                if (lvl >= 45 && target.hasPotionEffect(PotionEffectType.SLOWNESS)) mult *= 1.25;
            }
            case SHADOW -> {
                if (lvl >= 30) {
                    long time = caster.getWorld().getTime();
                    Block b = caster.getLocation().getBlock();
                    if ((time >= 13000 && time <= 23000) || b.getLightLevel() <= 7) {
                        mult *= 1.15;
                    }
                }
                if (lvl >= 45 && isLowHealth(target, 0.35)) mult *= 1.30;
            }
            case HOLY -> {
                if (lvl >= 15 && (isUndead(target) || isBossEntity(target))) mult *= 1.25;
            }
            case ARCANE -> {
                if (lvl >= 15) mult *= 1.15;
            }
            case BLOOD -> {
                if (lvl >= 15) {
                    AttributeInstance maxAttr = caster.getAttribute(Attribute.MAX_HEALTH);
                    double max = maxAttr != null ? maxAttr.getValue() : 20.0;
                    double missingFrac = Math.max(0.0, Math.min(1.0, (max - caster.getHealth()) / max));
                    mult *= (1.0 + missingFrac * 0.25);
                }
            }
            case VOID -> {
                if (lvl >= 15) mult *= 1.18;
            }
            case WATER -> {
                if (lvl >= 45 && (caster.isInWater() || caster.getWorld().hasStorm()
                        || target.getFireTicks() > 0 || caster.getWorld().getEnvironment() == org.bukkit.World.Environment.NETHER)) {
                    mult *= 1.25;
                }
            }
            case CELESTIAL -> {
                if (lvl >= 15) mult *= 1.18;
            }
            default -> {
            }
        }
        return mult;
    }

    public boolean isLowHealth(LivingEntity entity, double frac) {
        AttributeInstance attr = entity.getAttribute(Attribute.MAX_HEALTH);
        double max = attr != null ? attr.getValue() : 20.0;
        return entity.getHealth() / Math.max(1.0, max) <= frac;
    }

    public boolean isUndead(Entity e) {
        return e instanceof Zombie || e instanceof Skeleton || e instanceof Wither
                || e instanceof WitherSkeleton || e instanceof Stray || e instanceof Husk
                || e instanceof Drowned || e instanceof Phantom || e instanceof Zoglin;
    }

    public boolean isBossEntity(LivingEntity e) {
        AttributeInstance attr = e.getAttribute(Attribute.MAX_HEALTH);
        return (attr != null && attr.getValue() >= 100.0) || e.customName() != null;
    }

    public void applyOnHitPerks(Player caster, MageClass mc, int lvl, LivingEntity target, double dealtDamage) {
        if (!enabled() || mc == null) return;

        // Lifesteal
        double ls = lifestealFraction(mc, lvl);
        if (ls > 0) {
            healPlayer(caster, Math.max(0.5, dealtDamage * ls));
        }

        switch (mc) {
            case FROST -> {
                if (lvl >= 15) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0));
                }
            }
            case STORM -> {
                if (lvl >= 45 && ThreadLocalRandom.current().nextDouble() < 0.25) {
                    target.getWorld().strikeLightningEffect(target.getLocation());
                    target.setNoDamageTicks(0);
                    target.damage(dealtDamage * 0.35, caster);
                }
            }
            case NATURE -> {
                if (lvl >= 45) {
                    healPlayer(caster, 1.5);
                    for (Entity e : caster.getNearbyEntities(8, 5, 8)) {
                        if (e instanceof Player ally && !ally.equals(caster)) {
                            healPlayer(ally, 1.5);
                        }
                    }
                }
            }
            case WIND -> {
                if (lvl >= 45) {
                    target.setVelocity(target.getVelocity().add(new Vector(0, 0.38, 0)));
                    target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0));
                }
            }
            default -> {
            }
        }
    }

    public void healPlayer(Player p, double amount) {
        if (amount <= 0 || p.isDead()) return;
        AttributeInstance maxAttr = p.getAttribute(Attribute.MAX_HEALTH);
        double max = maxAttr != null ? maxAttr.getValue() : 20.0;
        p.setHealth(Math.min(max, p.getHealth() + amount));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageEvent event) {
        if (!enabled() || !(event.getEntity() instanceof Player p)) return;
        MageClass mc = plugin.data().getClass(p.getUniqueId());
        if (mc == null) return;
        int lvl = plugin.data().getLevel(p.getUniqueId());
        EntityDamageEvent.DamageCause cause = event.getCause();

        if (cause == EntityDamageEvent.DamageCause.FALL) {
            if (mc == MageClass.VOID || mc == MageClass.WIND) {
                event.setCancelled(true);
                return;
            }
            if (mc == MageClass.STORM && lvl >= 30) {
                event.setDamage(event.getDamage() * 0.80);
            }
        }

        if (cause == EntityDamageEvent.DamageCause.LIGHTNING && mc == MageClass.STORM && lvl >= 30) {
            event.setCancelled(true);
            return;
        }

        if (mc == MageClass.VOID && lvl >= 30 && (cause == EntityDamageEvent.DamageCause.PROJECTILE
                || cause == EntityDamageEvent.DamageCause.MAGIC || cause == EntityDamageEvent.DamageCause.DRAGON_BREATH)) {
            event.setDamage(event.getDamage() * 0.80);
        }

        if (mc == MageClass.EARTH && lvl >= 45) {
            event.setDamage(event.getDamage() * 0.85);
        } else if ((mc == MageClass.HOLY || mc == MageClass.CELESTIAL) && lvl >= 30) {
            event.setDamage(event.getDamage() * 0.90);
        }

        // Dodges
        if (mc == MageClass.CHRONO && lvl >= 30 && ThreadLocalRandom.current().nextDouble() < 0.12) {
            event.setCancelled(true);
            p.getWorld().spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 16, 0.3, 0.5, 0.3, 0.1);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.8f);
            return;
        }

        // Divine Intervention (Holy Lv 45)
        if (mc == MageClass.HOLY && lvl >= 45) {
            AttributeInstance maxAttr = p.getAttribute(Attribute.MAX_HEALTH);
            double max = maxAttr != null ? maxAttr.getValue() : 20.0;
            if ((p.getHealth() - event.getFinalDamage()) / max <= 0.30) {
                long now = System.currentTimeMillis();
                if (now - divineCooldown.getOrDefault(p.getUniqueId(), 0L) >= 60_000L) {
                    divineCooldown.put(p.getUniqueId(), now);
                    addSilent(p, PotionEffectType.REGENERATION, 120, 2);
                    addSilent(p, PotionEffectType.ABSORPTION, 200, 2);
                    p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 25, 0.6, 0.8, 0.6, 0.08);
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.4f);
                    p.sendMessage("§e✦ Divine Intervention §fshielded you!");
                }
            }
        }

        // Phoenix Rebirth (Fire Lv 45)
        if (mc == MageClass.FIRE && lvl >= 45 && event.getFinalDamage() >= p.getHealth()) {
            long now = System.currentTimeMillis();
            if (now - phoenixCooldown.getOrDefault(p.getUniqueId(), 0L) >= 300_000L) {
                phoenixCooldown.put(p.getUniqueId(), now);
                event.setCancelled(true);
                AttributeInstance maxAttr = p.getAttribute(Attribute.MAX_HEALTH);
                double max = maxAttr != null ? maxAttr.getValue() : 20.0;
                p.setHealth(Math.max(2.0, max * 0.50));
                p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0, 1, 0), 50, 1.2, 0.8, 1.2, 0.15);
                p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.9f, 1.2f);
                p.sendMessage("§c§l✦ PHOENIX REBIRTH! §eYou rose from the ashes!");
                for (Entity e : p.getNearbyEntities(6, 4, 6)) {
                    if (plugin.caster().isValidTarget(p, e) && e instanceof LivingEntity le) {
                        le.setFireTicks(100);
                        le.setNoDamageTicks(0);
                        le.damage(18.0, p);
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerHitByEntity(EntityDamageByEntityEvent event) {
        if (!enabled() || !(event.getEntity() instanceof Player p)) return;
        MageClass mc = plugin.data().getClass(p.getUniqueId());
        if (mc == null) return;
        int lvl = plugin.data().getLevel(p.getUniqueId());

        if (mc == MageClass.WIND && lvl >= 30 && ThreadLocalRandom.current().nextDouble() < 0.15) {
            event.setCancelled(true);
            p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 14, 0.4, 0.4, 0.4, 0.08);
            p.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.7f, 1.6f);
            return;
        }

        if (mc == MageClass.EARTH && lvl >= 15) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                Vector v = p.getVelocity();
                p.setVelocity(new Vector(v.getX() * 0.6, v.getY() * 0.8, v.getZ() * 0.6));
            });
        }

        if (mc == MageClass.EARTH && lvl >= 45 && event.getDamager() instanceof LivingEntity attacker && !attacker.equals(p)) {
            if (plugin.caster().isValidTarget(p, attacker)) {
                attacker.damage(Math.max(2.0, event.getDamage() * 0.25), p);
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (killer == null) return;
        MageClass mc = plugin.data().getClass(killer.getUniqueId());
        if (mc == null) return;

        int xp = isBossEntity(entity)
                ? plugin.getConfig().getInt("xp.boss-kill", 400)
                : plugin.getConfig().getInt("xp.mob-kill", 25);
        plugin.data().addXp(killer, xp);

        if (enabled() && mc == MageClass.BLOOD && plugin.data().getLevel(killer.getUniqueId()) >= 45) {
            addSilent(killer, PotionEffectType.SPEED, 100, 1);
            addSilent(killer, PotionEffectType.STRENGTH, 100, 0);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () ->
                updateMaxHealthBonus(p, plugin.data().getClass(p.getUniqueId()), plugin.data().getLevel(p.getUniqueId())), 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        clearHealthBonus(event.getPlayer());
        plugin.mana().cleanup(id);
        plugin.caster().cleanup(id);
    }
}
