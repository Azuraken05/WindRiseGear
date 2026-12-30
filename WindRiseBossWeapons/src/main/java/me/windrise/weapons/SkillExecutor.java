package me.windrise.weapons;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;

public final class SkillExecutor implements Listener {
    private final BossWeaponsPlugin plugin;
    private final ProtectionBridge protection;
    private final PassiveEngine passives;
    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Set<UUID> activeSkillDamage = new HashSet<>();
    private final Set<UUID> frozenMobs = new HashSet<>();

    public SkillExecutor(BossWeaponsPlugin plugin, ProtectionBridge protection, PassiveEngine passives) {
        this.plugin = plugin;
        this.protection = protection;
        this.passives = passives;
    }

    public boolean isInSkillDamage(UUID u) {
        return activeSkillDamage.contains(u);
    }

    private void dealSkillDamage(Player p, LivingEntity target, double dmg) {
        if (target == null || !target.isValid() || target.isDead() || dmg <= 0.0) return;
        if (!protection.canTarget(p, target)) return;
        double finalDmg = protection.isBossEntity(target) ? dmg * 1.25 : dmg;
        UUID u = p.getUniqueId();
        activeSkillDamage.add(u);
        try {
            target.setNoDamageTicks(0);
            target.damage(finalDmg, p);
        } finally {
            activeSkillDamage.remove(u);
        }
    }

    public long getRemainingSec(UUID u, String key) {
        long end = cooldowns.getOrDefault(u, Map.of()).getOrDefault(key, 0L);
        long left = end - System.currentTimeMillis();
        return left <= 0 ? 0L : (left + 999L) / 1000L;
    }

    public void reduceCooldowns(UUID u, long ms) {
        Map<String, Long> map = cooldowns.get(u);
        if (map == null) return;
        for (var e : new ArrayList<>(map.entrySet())) {
            map.put(e.getKey(), Math.max(0L, e.getValue() - ms));
        }
    }

    public boolean castPrimary(Player p, BossWeaponProfile prof) {
        String key = prof.bossId() + ":use";
        boolean adminSpam = plugin.getConfig().getBoolean("settings.admin-spam-skills", true)
                && (p.isOp() || p.hasPermission("bossweapons.admin"));
        long left = getRemainingSec(p.getUniqueId(), key);
        if (!adminSpam && left > 0) {
            p.sendActionBar(plugin.color("&e[Use] &f" + prof.useName() + " &7(" + left + "s)"));
            return false;
        }
        if (!adminSpam) {
            double cdMult = plugin.getConfig().getDouble("settings.cooldown-mult", 1.0);
            setCd(p.getUniqueId(), key, Math.round(prof.useCooldownSec() * 1000.0 * cdMult));
        }
        p.sendActionBar(plugin.color("&b✦ " + prof.useName() + "!"));
        double s = plugin.getConfig().getDouble("settings.damage-scale", 1.0);
        executePrimary(p, prof, s);
        return true;
    }

    public boolean castUltimate(Player p, BossWeaponProfile prof) {
        String key = prof.bossId() + ":ult";
        boolean adminSpam = plugin.getConfig().getBoolean("settings.admin-spam-skills", true)
                && (p.isOp() || p.hasPermission("bossweapons.admin"));
        long left = getRemainingSec(p.getUniqueId(), key);
        if (!adminSpam && left > 0) {
            p.sendActionBar(plugin.color("&d[Ult] &f" + prof.ultName() + " &7(" + left + "s)"));
            return false;
        }
        if (!adminSpam) {
            double cdMult = plugin.getConfig().getDouble("settings.cooldown-mult", 1.0);
            setCd(p.getUniqueId(), key, Math.round(prof.ultCooldownSec() * 1000.0 * cdMult));
        }
        p.sendActionBar(plugin.color("&d&l★ " + prof.ultName() + "!"));
        double s = plugin.getConfig().getDouble("settings.damage-scale", 1.0);
        executeUltimate(p, prof, s);
        return true;
    }

    private void executePrimary(Player p, BossWeaponProfile prof, double s) {
        Location loc = p.getLocation();
        World w = loc.getWorld();
        int maxT = plugin.getConfig().getInt("settings.max-targets", 15);
        switch (prof.bossId()) {
            case "silbon" -> cone(p, 7.0, 36.0 * s, Particle.SOUL, Sound.ENTITY_SKELETON_HURT, new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
            case "krampus" -> chainPull(p, 16.0, 36.0 * s, Particle.SMOKE, Sound.BLOCK_ANVIL_LAND);
            case "mahoraga" -> {
                heal(p, 10.0);
                p.removePotionEffect(PotionEffectType.POISON); p.removePotionEffect(PotionEffectType.WITHER);
                p.removePotionEffect(PotionEffectType.SLOWNESS); p.removePotionEffect(PotionEffectType.WEAKNESS);
                ring(p, 5.5, 33.0 * s, Particle.END_ROD, Sound.BLOCK_BELL_USE, 0.7);
            }
            case "meta" -> {
                safeBlink(p, 7.0, Particle.ELECTRIC_SPARK);
                passives.grantNextHitBoost(p.getUniqueId(), 5000L);
            }
            case "dottore" -> {
                ring(p, 5.5, 33.0 * s, Particle.WITCH, Sound.ENTITY_SPLASH_POTION_THROW, 0.3);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 5.5, maxT)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 80, 0));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 80, 0));
                }
            }
            case "shouki" -> {
                for (int i = 0; i < 3; i++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        List<LivingEntity> list = protection.findHostileTargets(p, p.getLocation(), 10.0, 3);
                        for (LivingEntity e : list) {
                            e.getWorld().strikeLightningEffect(e.getLocation());
                            dealSkillDamage(p, e, 19.0 * s);
                        }
                    }, i * 5L);
                }
            }
            case "childe" -> dashSlash(p, 7.0, 39.0 * s, Particle.SPLASH, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED);
            case "signora" -> cone(p, 8.0, 39.0 * s, Particle.FLAME, Sound.ENTITY_BLAZE_SHOOT, null, true);
            case "knave" -> dashSlash(p, 8.0, 44.0 * s, Particle.CRIMSON_SPORE, Sound.ENTITY_PLAYER_ATTACK_SWEEP);
            case "raiden" -> {
                passives.grantStormyEye(p.getUniqueId(), 6000L);
                w.playSound(loc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.4f);
                ring(p, 4.5, 30.0 * s, Particle.WITCH, null, 0.2);
            }
            case "ronova" -> beam(p, 12.0, 41.0 * s, Particle.CRIMSON_SPORE, Sound.ENTITY_GUARDIAN_ATTACK);
            case "dvalin" -> pullRing(p, 8.0, 33.0 * s, Particle.CLOUD, Sound.ENTITY_ENDER_DRAGON_FLAP);
            case "boreas" -> beam(p, 10.0, 39.0 * s, Particle.SNOWFLAKE, Sound.BLOCK_GLASS_BREAK);
            case "azhdaha" -> beam(p, 10.0, 43.0 * s, Particle.CRIT, Sound.ENTITY_GENERIC_EXPLODE);
            case "apep" -> {
                ring(p, 6.0, 33.0 * s, Particle.HAPPY_VILLAGER, Sound.BLOCK_GRASS_BREAK, 0.0);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 6.0, maxT)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 3));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
                }
            }
            case "narwhal" -> meteor(p, forwardTarget(p, 8.0), 41.0 * s, Particle.PORTAL, Sound.ENTITY_GENERIC_EXPLODE);
            case "eroded" -> beam(p, 10.0, 41.0 * s, Particle.LAVA, Sound.ENTITY_BLAZE_SHOOT);
            case "phainon" -> dashSlash(p, 8.0, 43.0 * s, Particle.FLAME, Sound.ENTITY_PLAYER_ATTACK_SWEEP);
            case "aha" -> {
                ring(p, 6.0, 36.0 * s, Particle.FIREWORK, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.6);
                w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.5, 0), 16, 2.0, 0.8, 2.0, 0.1);
            }
            case "aventurine" -> cone(p, 9.0, 36.0 * s, Particle.HAPPY_VILLAGER, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, null);
            case "hoolay" -> dashSlash(p, 7.5, 43.0 * s, Particle.DAMAGE_INDICATOR, Sound.ENTITY_WOLF_GROWL);
            case "argenti" -> beam(p, 11.0, 43.0 * s, Particle.CHERRY_LEAVES, Sound.ENTITY_PLAYER_ATTACK_CRIT);
            case "kingpompom" -> ring(p, 6.5, 43.0 * s, Particle.EXPLOSION, Sound.BLOCK_ANVIL_LAND, 0.9);
            case "yabuli" -> cone(p, 8.0, 41.0 * s, Particle.CRIMSON_SPORE, Sound.ENTITY_WITHER_SHOOT, new PotionEffect(PotionEffectType.WITHER, 60, 0));
            case "sukuna" -> cone(p, 9.0, 44.0 * s, Particle.SWEEP_ATTACK, Sound.ENTITY_PLAYER_ATTACK_SWEEP, null);
            case "gojo" -> {
                pullRing(p, 8.0, 19.0 * s, Particle.SOUL_FIRE_FLAME, Sound.ENTITY_ENDERMAN_TELEPORT);
                Bukkit.getScheduler().runTaskLater(plugin, () -> ring(p, 7.0, 36.0 * s, Particle.CRIT, Sound.ENTITY_GENERIC_EXPLODE, 1.1), 10L);
            }
            case "jogo" -> meteor(p, forwardTarget(p, 8.0), 43.0 * s, Particle.LAVA, Sound.ENTITY_GENERIC_EXPLODE);
            case "hakari" -> ring(p, 5.5, 37.0 * s, Particle.HAPPY_VILLAGER, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5);
            case "mih" -> dashSlash(p, 10.0, 41.0 * s, Particle.ELECTRIC_SPARK, Sound.ENTITY_ENDERMAN_TELEPORT);
            case "gerequiem" -> {
                heal(p, 6.0);
                ring(p, 5.0, 36.0 * s, Particle.HAPPY_VILLAGER, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.5);
            }
            case "theworld" -> cone(p, 10.0, 39.0 * s, Particle.CRIT, Sound.ENTITY_ARROW_SHOOT, null);
            case "killerqueen" -> {
                Set<UUID> marks = passives.getBombMarks(p.getUniqueId());
                int hit = 0;
                for (UUID mid : new ArrayList<>(marks)) {
                    Entity e = Bukkit.getEntity(mid);
                    if (e instanceof LivingEntity le && protection.canTarget(p, le)) {
                        le.getWorld().spawnParticle(Particle.EXPLOSION, le.getLocation().add(0, 1, 0), 3, 0.3, 0.3, 0.3, 0.0);
                        le.getWorld().playSound(le.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.1f);
                        dealSkillDamage(p, le, 50.0 * s);
                        hit++;
                    }
                }
                passives.clearBombMarks(p.getUniqueId());
                if (hit == 0) ring(p, 5.0, 33.0 * s, Particle.FLAME, Sound.ENTITY_GENERIC_EXPLODE, 0.6);
            }
            case "d4c" -> safeBlink(p, 8.0, Particle.PORTAL);
            case "woy" -> beam(p, 11.0, 37.0 * s, Particle.SMOKE, Sound.ENTITY_LIGHTNING_BOLT_THUNDER);
            case "luffy" -> cone(p, 7.5, 44.0 * s, Particle.FLAME, Sound.ENTITY_GENERIC_EXPLODE, null, true);
            case "madara" -> {
                passives.grantReflectNext(p.getUniqueId(), 5000L);
                w.playSound(loc, Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.9f);
                w.spawnParticle(Particle.CRIMSON_SPORE, loc.clone().add(0, 1.2, 0), 14, 0.5, 0.6, 0.5, 0.03);
            }
            case "seren" -> ring(p, 7.5, 37.0 * s, Particle.CLOUD, Sound.ENTITY_GENERIC_EXPLODE, 1.35);
            case "aizen" -> {
                List<LivingEntity> t = protection.findHostileTargets(p, loc, 12.0, 1);
                if (!t.isEmpty()) {
                    LivingEntity target = t.get(0);
                    Vector back = target.getLocation().getDirection().setY(0).normalize().multiply(-2.0);
                    Location dest = target.getLocation().add(back);
                    if (dest.getBlock().isPassable()) p.teleport(dest);
                    w.spawnParticle(Particle.CLOUD, loc.clone().add(0, 1, 0), 18, 0.5, 0.7, 0.5, 0.04);
                    dealSkillDamage(p, target, 39.0 * s);
                } else {
                    safeBlink(p, 7.0, Particle.CLOUD);
                }
            }
            case "gokuui" -> {
                for (int i = 0; i < 3; i++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> cone(p, 7.0, 18.0 * s, Particle.END_ROD, Sound.ENTITY_PLAYER_ATTACK_SWEEP, null), i * 4L);
                }
            }
            case "lucifero" -> ring(p, 6.5, 41.0 * s, Particle.SMOKE, Sound.ENTITY_WITHER_BREAK_BLOCK, 0.0, new PotionEffect(PotionEffectType.SLOWNESS, 40, 4));
            case "vaelor" -> beam(p, 11.0, 39.0 * s, Particle.HAPPY_VILLAGER, Sound.ENTITY_BLAZE_SHOOT);
            case "malgrath" -> dashSlash(p, 8.0, 44.0 * s, Particle.WITCH, Sound.ENTITY_GENERIC_EXPLODE);
            case "kestrel" -> dashSlash(p, 8.5, 41.0 * s, Particle.CLOUD, Sound.ENTITY_PLAYER_ATTACK_SWEEP);
            case "korrath" -> dashSlash(p, 9.0, 47.0 * s, Particle.CRIT, Sound.ENTITY_GENERIC_EXPLODE);
            case "wally" -> {
                // Multi-target zig-zag Speed Blitz
                List<LivingEntity> targets = protection.findHostileTargets(p, loc, 14.0, 5);
                if (targets.isEmpty()) {
                    dashSlash(p, 12.0, 41.0 * s, Particle.ELECTRIC_SPARK, Sound.ENTITY_LIGHTNING_BOLT_THUNDER);
                } else {
                    for (int i = 0; i < targets.size(); i++) {
                        LivingEntity t = targets.get(i);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (!p.isOnline() || !t.isValid() || t.isDead()) return;
                            w.spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.08);
                            w.strikeLightningEffect(t.getLocation());
                            dealSkillDamage(p, t, 36.0 * s);
                        }, i * 3L);
                    }
                    safeBlink(p, 10.0, Particle.ELECTRIC_SPARK);
                }
            }
            case "zeus" -> beam(p, 12.0, 41.0 * s, Particle.ELECTRIC_SPARK, Sound.ENTITY_LIGHTNING_BOLT_THUNDER);
            case "poseidon" -> cone(p, 8.5, 39.0 * s, Particle.SPLASH, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, null);
            case "hades" -> dashSlash(p, 8.0, 39.0 * s, Particle.SOUL_FIRE_FLAME, Sound.ENTITY_WITHER_SHOOT);
            case "athena" -> dashSlash(p, 7.5, 39.0 * s, Particle.END_ROD, Sound.ENTITY_PLAYER_ATTACK_CRIT);
            case "apollo" -> beam(p, 14.0, 39.0 * s, Particle.FLAME, Sound.ENTITY_BLAZE_SHOOT);
            case "eskarion" -> pullRing(p, 8.5, 36.0 * s, Particle.PORTAL, Sound.ENTITY_ENDERMAN_TELEPORT);
            case "veyra" -> {
                ring(p, 6.0, 34.0 * s, Particle.CHERRY_LEAVES, Sound.ENTITY_WITHER_SHOOT, 0.2);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 6.0, maxT)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 80, 1));
                }
            }
            case "paragon" -> beam(p, 13.0, 43.0 * s, Particle.END_ROD, Sound.BLOCK_BEACON_ACTIVATE);
            default -> ring(p, 5.5, 36.0 * s, Particle.CRIT, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.5);
        }
    }

    private void executeUltimate(Player p, BossWeaponProfile prof, double s) {
        Location loc = p.getLocation();
        World w = loc.getWorld();
        int maxT = plugin.getConfig().getInt("settings.max-targets", 15);
        switch (prof.bossId()) {
            case "silbon" -> {
                p.playSound(loc, "windrise:boss.silbon.whistle", SoundCategory.HOSTILE, 0.9f, 1.0f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 50, 0, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, false, false));
                ring(p, 8.0, 41.0 * s, Particle.SOUL, null, 0.4, new PotionEffect(PotionEffectType.GLOWING, 100, 0));
            }
            case "krampus" -> {
                ring(p, 7.0, 47.0 * s, Particle.SNOWFLAKE, Sound.ENTITY_WITHER_SPAWN, 0.6, new PotionEffect(PotionEffectType.SLOWNESS, 80, 1));
                ring(p, 7.0, 25.0 * s, Particle.SOUL_FIRE_FLAME, null, 0.2);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 7.0, 2)) {
                    e.setFireTicks(Math.max(e.getFireTicks(), 80));
                    e.getWorld().strikeLightningEffect(e.getLocation());
                }
            }
            case "mahoraga" -> beam(p, 12.0, 77.0 * s, Particle.END_ROD, Sound.ENTITY_WITHER_SPAWN);
            case "meta" -> periodicField(p, loc, 6.0, 8, 10L, 14.0 * s, Particle.ELECTRIC_SPARK, new PotionEffect(PotionEffectType.SLOWNESS, 30, 1));
            case "dottore" -> periodicField(p, loc, 6.5, 6, 20L, 18.0 * s, Particle.WITCH, new PotionEffect(PotionEffectType.WITHER, 40, 0));
            case "shouki" -> periodicField(p, p.getLocation(), 7.0, 5, 20L, 22.0 * s, Particle.ELECTRIC_SPARK, null);
            case "childe" -> {
                // Full 3-minute Foul Legacy transformation (180,000 ms = 3600 ticks)
                passives.grantDelusion(p.getUniqueId(), 180_000L);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 3600, 1, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 3600, 1, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 3600, 0, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 3600, 0, false, false));
                ring(p, 8.5, 56.0 * s, Particle.WITCH, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 8.5, 5)) {
                    e.getWorld().strikeLightningEffect(e.getLocation());
                }
                p.sendMessage(plugin.color("&5&l✦ FOUL LEGACY ACTIVE &7(&e3m 00s&7) — Hydro-Electro strikes empowered!"));
            }
            case "signora" -> {
                ring(p, 7.5, 44.0 * s, Particle.SNOWFLAKE, Sound.ENTITY_GENERIC_EXPLODE, 0.5, new PotionEffect(PotionEffectType.SLOWNESS, 80, 2));
                ring(p, 7.5, 30.0 * s, Particle.FLAME, null, 0.2);
            }
            case "knave" -> {
                ring(p, 7.5, 62.0 * s, Particle.CRIMSON_SPORE, Sound.ENTITY_WITHER_SHOOT, 0.5);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 7.5, maxT)) {
                    if (e.getHealth() / maxHp(e) < 0.5) dealSkillDamage(p, e, 25.0 * s);
                }
            }
            case "raiden" -> {
                double bonus = passives.consumeResolve(p.getUniqueId()) * 4.5;
                beam(p, 14.0, (52.0 + bonus) * s, Particle.WITCH, Sound.ENTITY_LIGHTNING_BOLT_THUNDER);
            }
            case "ronova" -> periodicField(p, loc, 8.0, 5, 20L, 21.0 * s, Particle.CRIMSON_SPORE, new PotionEffect(PotionEffectType.GLOWING, 60, 0));
            case "dvalin" -> periodicField(p, loc, 7.0, 5, 15L, 18.0 * s, Particle.CLOUD, null);
            case "boreas" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 0, false, false));
                ring(p, 7.5, 58.0 * s, Particle.SNOWFLAKE, Sound.ENTITY_WOLF_GROWL, 0.3, new PotionEffect(PotionEffectType.SLOWNESS, 80, 4));
            }
            case "azhdaha" -> {
                for (int i = 0; i < 3; i++) {
                    Particle pt = i == 0 ? Particle.FLAME : (i == 1 ? Particle.SNOWFLAKE : Particle.ELECTRIC_SPARK);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> ring(p, 7.5, 30.0 * s, pt, Sound.ENTITY_GENERIC_EXPLODE, 0.6), i * 10L);
                }
            }
            case "apep" -> {
                ring(p, 7.5, 47.0 * s, Particle.HAPPY_VILLAGER, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.2);
                for (Player ally : protection.findNearbyAllies(p, loc, 7.5)) {
                    heal(ally, 12.0);
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 1));
                }
            }
            case "narwhal" -> {
                pullRing(p, 9.0, 19.0 * s, Particle.PORTAL, Sound.ENTITY_ENDERMAN_TELEPORT);
                Bukkit.getScheduler().runTaskLater(plugin, () -> ring(p, 7.5, 63.0 * s, Particle.END_ROD, Sound.ENTITY_GENERIC_EXPLODE, 0.8), 16L);
            }
            case "eroded" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 1, false, false));
                ring(p, 7.5, 61.0 * s, Particle.LAVA, Sound.ENTITY_GENERIC_EXPLODE, 0.7);
            }
            case "phainon" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, 1, false, false));
                meteor(p, loc.clone().add(p.getLocation().getDirection().setY(0).normalize().multiply(4)), 72.0 * s, Particle.FLAME, Sound.ENTITY_GENERIC_EXPLODE);
            }
            case "aha" -> ring(p, 8.0, 61.0 * s, Particle.FIREWORK, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.3);
            case "aventurine" -> {
                int roll = new Random().nextInt(6) + 1;
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, roll >= 4 ? 2 : 0, false, false));
                ring(p, 7.5, (roll >= 4 ? 48.0 : 28.0) * s, Particle.HAPPY_VILLAGER, Sound.ENTITY_PLAYER_LEVELUP, 0.6);
                p.sendActionBar(plugin.color("&a🎲 Rolled a &e" + roll + "&a!"));
            }
            case "hoolay" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 1, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1, false, false));
                ring(p, 6.5, 52.0 * s, Particle.CRIMSON_SPORE, Sound.ENTITY_WOLF_GROWL, 0.5);
            }
            case "argenti" -> ring(p, 8.0, 63.0 * s, Particle.CHERRY_LEAVES, Sound.ENTITY_PLAYER_LEVELUP, 0.7);
            case "kingpompom" -> beam(p, 13.0, 66.0 * s, Particle.CLOUD, Sound.ENTITY_GENERIC_EXPLODE);
            case "yabuli" -> ring(p, 8.0, 66.0 * s, Particle.CRIMSON_SPORE, Sound.ENTITY_WITHER_SPAWN, 0.6, new PotionEffect(PotionEffectType.WITHER, 80, 1));
            case "sukuna" -> {
                // Malevolent Shrine: 6s 10-block crisscross slashing dome
                Location shrine = loc.clone();
                w.playSound(shrine, Sound.ENTITY_WITHER_SPAWN, 0.9f, 1.4f);
                for (int i = 0; i < 10; i++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!p.isOnline()) return;
                        for (int k = 0; k < 20; k++) {
                            double ang = Math.random() * Math.PI * 2.0;
                            double r = Math.random() * 10.0;
                            Location cut = shrine.clone().add(Math.cos(ang) * r, 0.8 + Math.random() * 2.8, Math.sin(ang) * r);
                            w.spawnParticle(Particle.SWEEP_ATTACK, cut, 1, 0, 0, 0, 0);
                            w.spawnParticle(Particle.DUST, cut, 2, 0.2, 0.2, 0.2, 0, new Particle.DustOptions(Color.fromRGB(220, 20, 35), 1.1f));
                        }
                        w.playSound(shrine, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.7f, 1.4f);
                        for (LivingEntity e : protection.findHostileTargets(p, shrine, 10.0, maxT)) {
                            dealSkillDamage(p, e, 18.0 * s);
                        }
                    }, i * 12L);
                }
            }
            case "gojo" -> {
                // Hollow Purple: traveling giant void sphere obliterating everything in path
                Location start = p.getEyeLocation();
                Vector dir = start.getDirection().normalize();
                w.playSound(start, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 0.8f);
                Set<UUID> hitOnce = new HashSet<>();
                for (int step = 1; step <= 22; step++) {
                    final double dist = step;
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        Location center = start.clone().add(dir.clone().multiply(dist));
                        w.spawnParticle(Particle.DUST, center, 24, 1.3, 1.3, 1.3, 0.0, new Particle.DustOptions(Color.fromRGB(165, 65, 255), 2.2f));
                        w.spawnParticle(Particle.WITCH, center, 10, 1.0, 1.0, 1.0, 0.05);
                        for (LivingEntity e : protection.findHostileTargets(p, center, 3.6, maxT)) {
                            Vector pull = center.toVector().subtract(e.getLocation().toVector());
                            if (pull.lengthSquared() > 0.2) e.setVelocity(pull.normalize().multiply(0.75));
                            if (hitOnce.add(e.getUniqueId()) || dist % 4 == 0) {
                                dealSkillDamage(p, e, (hitOnce.contains(e.getUniqueId()) ? 48.0 : 22.0) * s);
                            }
                        }
                    }, step);
                }
            }
            case "jogo" -> periodicField(p, loc, 7.0, 4, 15L, 23.0 * s, Particle.LAVA, null);
            case "hakari" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 2, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 0, false, false));
                ring(p, 7.0, 39.0 * s, Particle.HAPPY_VILLAGER, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6);
            }
            case "mih" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 2, false, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 160, 2, false, false));
                ring(p, 9.0, 44.0 * s, Particle.ELECTRIC_SPARK, Sound.ENTITY_ENDERMAN_TELEPORT, 0.4, new PotionEffect(PotionEffectType.SLOWNESS, 80, 2));
            }
            case "gerequiem" -> {
                passives.grantDamageCancel(p.getUniqueId(), 3000L);
                ring(p, 7.5, 47.0 * s, Particle.HAPPY_VILLAGER, Sound.BLOCK_BEACON_POWER_SELECT, 1.2);
            }
            case "theworld" -> {
                // True 4-second Time Stop: freezes non-boss hostile mob AI & releases damage after!
                w.playSound(loc, Sound.BLOCK_BELL_USE, 1.0f, 0.45f);
                w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.5, 0), 36, 4.5, 1.5, 4.5, 0.05);
                p.sendMessage(plugin.color("&e&l✦ ZA WARUDO! &7Time has stopped for &f4 seconds&7..."));
                List<LivingEntity> caught = protection.findHostileTargets(p, loc, 12.0, 24);
                List<Mob> aiFrozen = new ArrayList<>();
                for (LivingEntity e : caught) {
                    if (e instanceof Mob m && !protection.isBossEntity(e) && m.hasAI()) {
                        m.setAI(false);
                        frozenMobs.add(m.getUniqueId());
                        aiFrozen.add(m);
                    } else {
                        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 10));
                        e.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 80, 5));
                    }
                    e.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, false, false));
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    for (Mob m : aiFrozen) {
                        if (m.isValid()) m.setAI(true);
                        frozenMobs.remove(m.getUniqueId());
                    }
                    if (!p.isOnline()) return;
                    w.playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.3f);
                    for (LivingEntity e : caught) {
                        if (e.isValid() && !e.isDead()) {
                            dealSkillDamage(p, e, 54.0 * s);
                        }
                    }
                }, 80L);
            }
            case "killerqueen" -> {
                // Homing Sheer Heart Attack fiery orb chasing nearest target for up to 3s
                List<LivingEntity> t = protection.findHostileTargets(p, loc, 16.0, 1);
                if (t.isEmpty()) {
                    meteor(p, forwardTarget(p, 8.0), 66.0 * s, Particle.FLAME, Sound.ENTITY_GENERIC_EXPLODE);
                } else {
                    LivingEntity target = t.get(0);
                    Location[] orbLoc = {p.getEyeLocation().clone()};
                    w.playSound(loc, Sound.ENTITY_BLAZE_SHOOT, 0.9f, 1.2f);
                    for (int step = 1; step <= 20; step++) {
                        final int st = step;
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (!target.isValid() || target.isDead()) return;
                            Vector to = target.getLocation().add(0, 1, 0).toVector().subtract(orbLoc[0].toVector());
                            if (to.length() <= 1.6 || st == 20) {
                                w.spawnParticle(Particle.EXPLOSION, target.getLocation().add(0, 1, 0), 5, 0.8, 0.6, 0.8, 0.0);
                                w.playSound(target.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.9f);
                                for (LivingEntity e : protection.findHostileTargets(p, target.getLocation(), 4.5, 10)) {
                                    dealSkillDamage(p, e, 68.0 * s);
                                }
                            } else {
                                orbLoc[0].add(to.normalize().multiply(1.1));
                                w.spawnParticle(Particle.FLAME, orbLoc[0], 8, 0.2, 0.2, 0.2, 0.02);
                                w.spawnParticle(Particle.SMOKE, orbLoc[0], 4, 0.15, 0.15, 0.15, 0.01);
                            }
                        }, step * 3L);
                    }
                }
            }
            case "d4c" -> {
                passives.grantProjDeflect(p.getUniqueId(), 4000L);
                w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.2, 0), 22, 1.2, 1.0, 1.2, 0.04);
                ring(p, 7.0, 44.0 * s, Particle.PORTAL, Sound.BLOCK_BEACON_ACTIVATE, 0.5);
            }
            case "woy" -> ring(p, 8.5, 61.0 * s, Particle.SMOKE, Sound.ENTITY_WITHER_SPAWN, 0.4, new PotionEffect(PotionEffectType.SLOWNESS, 80, 2));
            case "luffy" -> {
                ring(p, 8.5, 66.0 * s, Particle.CLOUD, Sound.ENTITY_GENERIC_EXPLODE, 0.8);
                for (LivingEntity e : protection.findHostileTargets(p, loc, 8.5, maxT)) {
                    e.setVelocity(e.getVelocity().setY(0.85));
                }
            }
            case "madara" -> {
                // Tengai Shinsei: Double Meteor from the heavens!
                Location dst = forwardTarget(p, 9.0);
                meteor(p, dst, 65.0 * s, Particle.FLAME, Sound.ENTITY_GENERIC_EXPLODE);
                Bukkit.getScheduler().runTaskLater(plugin, () ->
                        meteor(p, dst.clone().add(1.5, 0, -1.5), 75.0 * s, Particle.LAVA, Sound.ENTITY_GENERIC_EXPLODE), 16L);
            }
            case "seren" -> {
                // Chibaku Tensei: Lift enemies into a floating gravity core then slam!
                Location core = forwardTarget(p, 7.0).add(0, 4.5, 0);
                List<LivingEntity> grabbed = protection.findHostileTargets(p, loc, 11.0, maxT);
                w.playSound(core, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.55f);
                for (int i = 0; i < 6; i++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        w.spawnParticle(Particle.PORTAL, core, 26, 1.4, 1.4, 1.4, 0.2);
                        for (LivingEntity e : grabbed) {
                            if (!e.isValid() || e.isDead()) continue;
                            Vector to = core.toVector().subtract(e.getLocation().toVector());
                            if (to.lengthSquared() > 0.2) e.setVelocity(to.normalize().multiply(0.85));
                        }
                    }, i * 4L);
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    w.spawnParticle(Particle.EXPLOSION, core, 6, 1.6, 1.6, 1.6, 0.0);
                    w.playSound(core, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.7f);
                    for (LivingEntity e : grabbed) {
                        if (!e.isValid() || e.isDead()) continue;
                        e.setVelocity(new Vector(0, -1.4, 0));
                        dealSkillDamage(p, e, 68.0 * s);
                    }
                }, 26L);
            }
            case "aizen" -> {
                // Hado #90 Kurohitsugi: 3D dark-purple coffin cage around target area
                Location box = forwardTarget(p, 6.0);
                w.playSound(box, Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.65f);
                Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(90, 20, 150), 1.6f);
                for (int pulse = 0; pulse < 4; pulse++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!p.isOnline()) return;
                        double h = 3.5;
                        for (double x = -3.0; x <= 3.0; x += 1.5) {
                            for (double y = 0; y <= 4.0; y += 2.0) {
                                w.spawnParticle(Particle.DUST, box.clone().add(x, y, -3.0), 1, 0, 0, 0, 0, dust);
                                w.spawnParticle(Particle.DUST, box.clone().add(x, y, 3.0), 1, 0, 0, 0, 0, dust);
                                w.spawnParticle(Particle.DUST, box.clone().add(-3.0, y, x), 1, 0, 0, 0, 0, dust);
                                w.spawnParticle(Particle.DUST, box.clone().add(3.0, y, x), 1, 0, 0, 0, 0, dust);
                            }
                        }
                        for (LivingEntity e : protection.findHostileTargets(p, box, 5.0, maxT)) {
                            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 35, 3));
                            dealSkillDamage(p, e, 24.0 * s);
                        }
                    }, pulse * 10L);
                }
            }
            case "gokuui" -> {
                // Continuous 4-pulse silver-blue Kamehameha beam
                w.playSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 1.25f);
                for (int i = 0; i < 4; i++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!p.isOnline()) return;
                        beam(p, 18.0, 28.0 * s, Particle.END_ROD, Sound.ENTITY_BLAZE_SHOOT);
                    }, i * 5L);
                }
            }
            case "lucifero" -> periodicField(p, loc, 7.5, 4, 15L, 25.0 * s, Particle.SMOKE, new PotionEffect(PotionEffectType.SLOWNESS, 40, 4));
            case "vaelor" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 1, false, false));
                ring(p, 7.5, 61.0 * s, Particle.HAPPY_VILLAGER, Sound.ENTITY_GENERIC_EXPLODE, 0.6);
            }
            case "malgrath" -> {
                // Accurate Thanos Snap: dusts HALF of all non-boss hostile mobs within 26 blocks!
                w.playSound(loc, Sound.ENTITY_WITHER_SPAWN, 1.0f, 1.5f);
                w.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.8f);
                w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.5, 0), 45, 4.0, 1.5, 4.0, 0.18);
                w.spawnParticle(Particle.ASH, loc.clone().add(0, 1.5, 0), 60, 6.0, 2.0, 6.0, 0.08);
                List<LivingEntity> all = protection.findHostileTargets(p, loc, 26.0, 120);
                List<LivingEntity> normalMobs = new ArrayList<>();
                List<LivingEntity> bosses = new ArrayList<>();
                for (LivingEntity e : all) {
                    if (protection.isBossEntity(e)) bosses.add(e);
                    else normalMobs.add(e);
                }
                Collections.shuffle(normalMobs);
                int toDust = normalMobs.isEmpty() ? 0 : Math.max(1, normalMobs.size() / 2);
                for (int i = 0; i < toDust; i++) {
                    LivingEntity mob = normalMobs.get(i);
                    Location ml = mob.getLocation().add(0, 1.0, 0);
                    w.spawnParticle(Particle.ASH, ml, 30, 0.45, 0.7, 0.45, 0.06);
                    w.spawnParticle(Particle.SMOKE, ml, 14, 0.35, 0.6, 0.35, 0.03);
                    dealSkillDamage(p, mob, Math.max(mob.getHealth() + 100.0, 9999.0));
                    if (mob.isValid() && !mob.isDead()) {
                        mob.setHealth(0.0);
                    }
                }
                for (LivingEntity boss : bosses) {
                    double bDmg = Math.max(90.0, Math.min(220.0, boss.getHealth() * 0.30));
                    w.spawnParticle(Particle.ASH, boss.getLocation().add(0, 1.4, 0), 45, 0.9, 1.2, 0.9, 0.08);
                    dealSkillDamage(p, boss, bDmg * s);
                }
                String msg = "&6&l✦ *SNAP* &d— Dusted &e" + toDust + "/" + normalMobs.size() + " &dmobs in 26m"
                        + (bosses.isEmpty() ? "!" : " &7(+30% HP blast to " + bosses.size() + " boss(es)!)");
                p.sendMessage(plugin.color(msg));
            }
            case "kestrel" -> ring(p, 8.0, 63.0 * s, Particle.CLOUD, Sound.ENTITY_GENERIC_EXPLODE, 1.2);
            case "korrath" -> cone(p, 9.5, 80.0 * s, Particle.CRIT, Sound.ENTITY_GENERIC_EXPLODE, null);
            case "wally" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 4, false, false));
                beam(p, 20.0, 76.0 * s, Particle.ELECTRIC_SPARK, Sound.ENTITY_LIGHTNING_BOLT_THUNDER);
            }
            case "zeus" -> {
                Location target = forwardTarget(p, 8.0);
                for (int i = 0; i < 6; i++) {
                    double ang = (Math.PI * 2.0 * i) / 6.0;
                    Location strike = target.clone().add(Math.cos(ang) * 3.5, 0, Math.sin(ang) * 3.5);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        w.strikeLightningEffect(strike);
                        for (LivingEntity e : protection.findHostileTargets(p, strike, 3.5, 4)) dealSkillDamage(p, e, 25.0 * s);
                    }, i * 4L);
                }
            }
            case "poseidon" -> {
                pullRing(p, 8.5, 22.0 * s, Particle.SPLASH, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED);
                Bukkit.getScheduler().runTaskLater(plugin, () -> ring(p, 6.5, 58.0 * s, Particle.BUBBLE_POP, Sound.ENTITY_GENERIC_EXPLODE, 0.5), 14L);
            }
            case "hades" -> ring(p, 7.5, 63.0 * s, Particle.SOUL_FIRE_FLAME, Sound.ENTITY_WITHER_SPAWN, 0.5);
            case "athena" -> {
                for (Player ally : protection.findNearbyAllies(p, loc, 8.0)) {
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, 1));
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 1));
                }
                ring(p, 7.5, 44.0 * s, Particle.END_ROD, Sound.BLOCK_BELL_USE, 0.5);
            }
            case "apollo" -> {
                ring(p, 7.5, 52.0 * s, Particle.FLAME, Sound.ENTITY_BLAZE_SHOOT, 0.2, null, true);
                for (Player ally : protection.findNearbyAllies(p, loc, 7.5)) heal(ally, 10.0);
            }
            case "eskarion" -> {
                Vector jump = loc.getDirection().setY(0).normalize().multiply(0.9).setY(0.55);
                p.setVelocity(jump);
                Bukkit.getScheduler().runTaskLater(plugin, () -> ring(p, 8.0, 72.0 * s, Particle.PORTAL, Sound.ENTITY_GENERIC_EXPLODE, 0.8), 14L);
            }
            case "veyra" -> {
                for (int i = 0; i < 4; i++) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        cone(p, 7.0, 22.0 * s, Particle.CHERRY_LEAVES, Sound.ENTITY_PLAYER_ATTACK_SWEEP, null);
                        heal(p, 2.5);
                    }, i * 5L);
                }
            }
            case "paragon" -> {
                heal(p, 14.0);
                passives.grantDamageCancel(p.getUniqueId(), 1500L);
                ring(p, 8.0, 69.0 * s, Particle.END_ROD, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8);
            }
            default -> ring(p, 7.0, 61.0 * s, Particle.EXPLOSION, Sound.ENTITY_GENERIC_EXPLODE, 0.8);
        }
    }

    // ==================== REUSABLE LAG-SAFE SKILL PRIMITIVES ====================
    private void cone(Player p, double range, double dmg, Particle pt, Sound snd, PotionEffect eff) {
        cone(p, range, dmg, pt, snd, eff, false);
    }

    private void cone(Player p, double range, double dmg, Particle pt, Sound snd, PotionEffect eff, boolean ignite) {
        Location eye = p.getEyeLocation();
        World w = eye.getWorld();
        Vector dir = eye.getDirection().normalize();
        if (snd != null) w.playSound(eye, snd, 0.8f, 1.1f);
        for (int d = 2; d <= range; d += 2) {
            Location ptLoc = eye.clone().add(dir.clone().multiply(d));
            w.spawnParticle(pt, ptLoc, 6, 0.5 + d * 0.15, 0.35, 0.5 + d * 0.15, 0.03);
        }
        int maxT = plugin.getConfig().getInt("settings.max-targets", 15);
        for (LivingEntity e : protection.findHostileTargets(p, eye.clone().add(dir.clone().multiply(range * 0.5)), range * 0.65, maxT)) {
            Vector to = e.getLocation().toVector().subtract(p.getLocation().toVector()).normalize();
            if (to.dot(dir) > 0.2) {
                dealSkillDamage(p, e, dmg);
                if (eff != null) e.addPotionEffect(eff);
                if (ignite) e.setFireTicks(Math.max(e.getFireTicks(), 80));
            }
        }
    }

    private void beam(Player p, double length, double dmg, Particle pt, Sound snd) {
        Location eye = p.getEyeLocation();
        World w = eye.getWorld();
        Vector dir = eye.getDirection().normalize();
        if (snd != null) w.playSound(eye, snd, 0.8f, 1.1f);
        Set<UUID> hit = new HashSet<>();
        for (double d = 1.5; d <= length; d += 1.0) {
            Location cur = eye.clone().add(dir.clone().multiply(d));
            w.spawnParticle(pt, cur, 3, 0.15, 0.15, 0.15, 0.02);
            for (LivingEntity e : protection.findHostileTargets(p, cur, 1.8, 6)) {
                if (hit.add(e.getUniqueId())) dealSkillDamage(p, e, dmg);
            }
        }
    }

    private void ring(Player p, double radius, double dmg, Particle pt, Sound snd, double kb) {
        ring(p, radius, dmg, pt, snd, kb, null, false);
    }

    private void ring(Player p, double radius, double dmg, Particle pt, Sound snd, double kb, PotionEffect eff) {
        ring(p, radius, dmg, pt, snd, kb, eff, false);
    }

    private void ring(Player p, double radius, double dmg, Particle pt, Sound snd, double kb, PotionEffect eff, boolean ignite) {
        Location c = p.getLocation();
        World w = c.getWorld();
        if (snd != null) w.playSound(c, snd, 0.85f, 1.0f);
        for (int i = 0; i < 24; i++) {
            double ang = (Math.PI * 2.0 * i) / 24.0;
            w.spawnParticle(pt, c.getX() + Math.cos(ang) * radius * 0.75, c.getY() + 0.6, c.getZ() + Math.sin(ang) * radius * 0.75, 1, 0.1, 0.1, 0.1, 0.02);
        }
        int maxT = plugin.getConfig().getInt("settings.max-targets", 15);
        for (LivingEntity e : protection.findHostileTargets(p, c, radius, maxT)) {
            if (dmg > 0) dealSkillDamage(p, e, dmg);
            if (eff != null) e.addPotionEffect(eff);
            if (ignite) e.setFireTicks(Math.max(e.getFireTicks(), 80));
            if (kb > 0) {
                Vector push = e.getLocation().toVector().subtract(c.toVector()).setY(0.35);
                if (push.lengthSquared() > 0.01) e.setVelocity(push.normalize().multiply(kb));
            }
        }
    }

    private void pullRing(Player p, double radius, double dmg, Particle pt, Sound snd) {
        Location c = p.getLocation();
        if (snd != null) c.getWorld().playSound(c, snd, 0.85f, 0.9f);
        int maxT = plugin.getConfig().getInt("settings.max-targets", 15);
        for (LivingEntity e : protection.findHostileTargets(p, c, radius, maxT)) {
            Vector pull = c.toVector().subtract(e.getLocation().toVector()).setY(0.3);
            if (pull.lengthSquared() > 0.01) e.setVelocity(pull.normalize().multiply(1.1));
            c.getWorld().spawnParticle(pt, e.getLocation().add(0, 1, 0), 5, 0.3, 0.3, 0.3, 0.02);
            if (dmg > 0) dealSkillDamage(p, e, dmg);
        }
    }

    private void chainPull(Player p, double range, double dmg, Particle pt, Sound snd) {
        List<LivingEntity> list = protection.findHostileTargets(p, p.getLocation(), range, 1);
        if (list.isEmpty()) return;
        LivingEntity target = list.get(0);
        Location from = p.getLocation().add(0, 1.2, 0);
        Location to = target.getLocation().add(0, 1.0, 0);
        Vector step = to.toVector().subtract(from.toVector());
        double dist = step.length();
        step.normalize().multiply(0.8);
        Location cur = from.clone();
        for (double d = 0; d < dist; d += 0.8) {
            cur.getWorld().spawnParticle(pt, cur, 1, 0.05, 0.05, 0.05, 0.0);
            cur.add(step);
        }
        target.setVelocity(from.toVector().subtract(to.toVector()).normalize().multiply(1.35).setY(0.45));
        dealSkillDamage(p, target, dmg);
        if (snd != null) target.getWorld().playSound(to, snd, 0.7f, 1.4f);
    }

    private void dashSlash(Player p, double dist, double dmg, Particle pt, Sound snd) {
        Vector dir = p.getLocation().getDirection().setY(0).normalize();
        p.setVelocity(dir.clone().multiply(1.25).setY(0.25));
        p.getWorld().playSound(p.getLocation(), snd, 0.85f, 1.1f);
        cone(p, dist, dmg, pt, null, null);
    }

    private void safeBlink(Player p, double dist, Particle pt) {
        Location start = p.getLocation();
        Vector dir = start.getDirection().setY(0).normalize();
        Location dest = start.clone();
        for (int i = 1; i <= dist; i++) {
            Location step = start.clone().add(dir.clone().multiply(i));
            if (step.getBlock().isPassable() && step.clone().add(0, 1, 0).getBlock().isPassable()) {
                dest = step;
            } else {
                break;
            }
        }
        start.getWorld().spawnParticle(pt, start.clone().add(0, 1, 0), 14, 0.4, 0.6, 0.4, 0.04);
        p.teleport(dest);
        dest.getWorld().spawnParticle(pt, dest.clone().add(0, 1, 0), 14, 0.4, 0.6, 0.4, 0.04);
        dest.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.2f);
    }

    private void meteor(Player p, Location target, double dmg, Particle pt, Sound snd) {
        World w = target.getWorld();
        for (int i = 0; i < 6; i++) {
            double y = target.getY() + 12 - i * 2;
            w.spawnParticle(pt, target.getX(), y, target.getZ(), 6, 0.4, 0.4, 0.4, 0.05);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            w.playSound(target, snd, 0.9f, 0.8f);
            w.spawnParticle(Particle.EXPLOSION, target.clone().add(0, 0.6, 0), 3, 0.6, 0.4, 0.6, 0.0);
            for (LivingEntity e : protection.findHostileTargets(p, target, 5.5, plugin.getConfig().getInt("settings.max-targets", 15))) {
                dealSkillDamage(p, e, dmg);
            }
        }, 8L);
    }

    private void periodicField(Player p, Location center, double radius, int pulses, long periodTicks, double dmg, Particle pt, PotionEffect eff) {
        for (int i = 0; i < pulses; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline() || p.isDead()) return;
                ring(p, radius, dmg, pt, null, 0.0, eff);
            }, i * periodTicks);
        }
    }

    private Location forwardTarget(Player p, double dist) {
        return p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(dist));
    }

    private static void heal(Player p, double amount) {
        var a = p.getAttribute(Attribute.MAX_HEALTH);
        double max = a != null ? a.getValue() : 20.0;
        p.setHealth(Math.min(max, p.getHealth() + amount));
    }

    private static double maxHp(LivingEntity e) {
        var a = e.getAttribute(Attribute.MAX_HEALTH);
        return a != null ? a.getValue() : 20.0;
    }

    private void setCd(UUID u, String key, long ms) {
        cooldowns.computeIfAbsent(u, k -> new HashMap<>()).put(key, System.currentTimeMillis() + ms);
    }

    public void restoreFrozenMobs() {
        for (UUID id : new ArrayList<>(frozenMobs)) {
            Entity e = Bukkit.getEntity(id);
            if (e instanceof Mob m && m.isValid()) {
                m.setAI(true);
            }
        }
        frozenMobs.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        cooldowns.remove(u);
        activeSkillDamage.remove(u);
    }
}
