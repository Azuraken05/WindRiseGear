package me.windrise.weapons;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class BossSkillEnhancer implements Listener {
    private final BossWeaponsPlugin plugin;
    private final BossVisualHelper visuals;
    private final Map<UUID, Long> nextSkillMs = new HashMap<>();
    private final Set<UUID> buffedBosses = new HashSet<>();
    private final Set<UUID> cappedTankBosses = new HashSet<>();

    public BossSkillEnhancer(BossWeaponsPlugin plugin, BossVisualHelper visuals) {
        this.plugin = plugin;
        this.visuals = visuals;
    }

    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("boss-skills.enabled", true)) return;
            long now = System.currentTimeMillis();
            Set<UUID> seen = new HashSet<>();

            for (World w : Bukkit.getWorlds()) {
                if (w.getPlayers().isEmpty()) continue;
                for (LivingEntity mob : w.getLivingEntities()) {
                    if (mob instanceof Player || mob instanceof ArmorStand || mob.isDead()) continue;
                    String bossId = visuals.identifyBossId(mob);
                    if (bossId == null) continue;
                    UUID u = mob.getUniqueId();
                    seen.add(u);

                    // Ensure Pillager/Illager visuals are attached even if spawned before plugin reload
                    visuals.applyVisual(mob);

                    // Buff HP gently (skip silbon/krampus — handled in their own config)
                    if (!bossId.equals("silbon") && !bossId.equals("krampus") && buffedBosses.add(u)) {
                        applyHpBuff(mob);
                    }

                    // Find nearby survival/adventure players
                    List<Player> nearby = nearbyTargets(mob, 28.0);
                    if (nearby.isEmpty()) continue;

                    long ready = nextSkillMs.getOrDefault(u, 0L);
                    if (ready == 0L) {
                        nextSkillMs.put(u, now + 5000L);
                        continue;
                    }
                    if (now < ready) continue;

                    AttributeInstance maxA = mob.getAttribute(Attribute.MAX_HEALTH);
                    double maxHp = maxA != null ? maxA.getValue() : 1024.0;
                    boolean enraged = mob.getHealth() / Math.max(1.0, maxHp) < 0.50;
                    long cd = enraged ? ThreadLocalRandom.current().nextLong(7000L, 9500L)
                            : ThreadLocalRandom.current().nextLong(9500L, 12000L);
                    nextSkillMs.put(u, now + cd);

                    castUniqueBossSkill(mob, bossId, nearby, enraged);
                }
            }
            nextSkillMs.keySet().retainAll(seen);
            buffedBosses.retainAll(seen);
            cappedTankBosses.retainAll(seen);
        }, 40L, 40L);
    }

    private void applyHpBuff(LivingEntity mob) {
        AttributeInstance maxA = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxA == null) return;
        double curMax = maxA.getBaseValue();
        if (curMax < 100.0) return; // ignore tiny minions
        double target = 1350.0;
        if (curMax < target) {
            try {
                maxA.setBaseValue(target);
                double actual = maxA.getValue();
                if (actual >= 1200.0) {
                    mob.setHealth(Math.min(actual, mob.getHealth() + (actual - curMax)));
                } else {
                    // Server caps MAX_HEALTH at 1024 -> apply clean 20% toughness reduction instead
                    cappedTankBosses.add(mob.getUniqueId());
                }
            } catch (Throwable ignored) {
                cappedTankBosses.add(mob.getUniqueId());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossDamage(EntityDamageEvent event) {
        if (cappedTankBosses.contains(event.getEntity().getUniqueId())) {
            event.setDamage(event.getDamage() * 0.80);
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent event) {
        UUID u = event.getEntity().getUniqueId();
        nextSkillMs.remove(u);
        buffedBosses.remove(u);
        cappedTankBosses.remove(u);
    }

    private void castUniqueBossSkill(LivingEntity mob, String bossId, List<Player> targets, boolean enraged) {
        Player primary = targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
        double scale = enraged ? 1.25 : 1.0;
        int roll = ThreadLocalRandom.current().nextInt(3);

        switch (bossId) {
            case "malgrath" -> {
                if (roll == 0) meteorStrike(mob, primary, "Thanos", "&dPower Stone Meteor!", Particle.WITCH, 13.0 * scale);
                else if (roll == 1) gravityPull(mob, targets, "Thanos", "&5Reality Gravity Pull!", Particle.PORTAL, 10.0 * scale);
                else shockRing(mob, targets, "Thanos", "&6Titan's Snap Wave!", Particle.ASH, 12.0 * scale, PotionEffectType.WITHER);
            }
            case "gojo" -> {
                if (roll == 0) gravityPull(mob, targets, "Gojo", "&bLapse Blue Vortex!", Particle.SOUL_FIRE_FLAME, 10.0 * scale);
                else if (roll == 1) shockRing(mob, targets, "Gojo", "&cReversal Red Blast!", Particle.FLAME, 13.0 * scale, PotionEffectType.SLOWNESS);
                else beamAttack(mob, primary, "Gojo", "&dHollow Purple Beam!", Particle.WITCH, 15.0 * scale);
            }
            case "sukuna" -> {
                if (roll == 0) slashBarrage(mob, targets, "Sukuna", "&cDismantle Volley!", Particle.SWEEP_ATTACK, 6.5 * scale);
                else if (roll == 1) meteorStrike(mob, primary, "Sukuna", "&6Fuga: Flame Arrow!", Particle.LAVA, 14.0 * scale);
                else shockRing(mob, targets, "Sukuna", "&4Malevolent Cut Ring!", Particle.CRIMSON_SPORE, 11.0 * scale, PotionEffectType.WITHER);
            }
            case "childe" -> {
                if (roll == 0) meteorStrike(mob, primary, "Childe", "&bRiptide Whale Crash!", Particle.SPLASH, 13.0 * scale);
                else if (roll == 1) dashBlitz(mob, primary, "Childe", "&5Foul Legacy Blitz!", Particle.ELECTRIC_SPARK, 11.0 * scale);
                else lightningStorm(mob, targets, "Childe", "&dDelusion Arc!", 10.0 * scale);
            }
            case "raiden" -> {
                if (roll == 0) beamAttack(mob, primary, "Raiden Shogun", "&dMusou no Hitotachi!", Particle.WITCH, 15.0 * scale);
                else lightningStorm(mob, targets, "Raiden Shogun", "&5Baleful Lightning!", 11.0 * scale);
            }
            case "gokuui" -> {
                if (roll == 0) beamAttack(mob, primary, "Goku UI", "&bSilver Kamehameha!", Particle.END_ROD, 14.0 * scale);
                else if (roll == 1) dashBlitz(mob, primary, "Goku UI", "&fAutonomous Blitz!", Particle.CLOUD, 11.0 * scale);
                else shockRing(mob, targets, "Goku UI", "&bKi Shockwave!", Particle.END_ROD, 12.0 * scale, PotionEffectType.SLOWNESS);
            }
            case "aizen" -> {
                if (roll == 0) {
                    shout(mob, targets, "Aizen", "&bKyoka Suigetsu: Mirage!");
                    for (Player p : targets) p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, false, true));
                    dashBlitz(mob, primary, "Aizen", null, Particle.CLOUD, 10.5 * scale);
                } else {
                    meteorStrike(mob, primary, "Aizen", "&5Hado #90: Kurohitsugi!", Particle.WITCH, 14.0 * scale);
                }
            }
            case "madara" -> {
                if (roll == 0) meteorStrike(mob, primary, "Madara", "&6Tengai Shinsei!", Particle.FLAME, 15.0 * scale);
                else if (roll == 1) shockRing(mob, targets, "Madara", "&cMajestic Destroyer Flame!", Particle.LAVA, 12.0 * scale, null);
                else slashBarrage(mob, targets, "Madara", "&5Susanoo Cleave!", Particle.WITCH, 6.5 * scale);
            }
            case "wally" -> {
                if (roll == 0) dashBlitz(mob, primary, "Wally West", "&eSpeed Force Rush!", Particle.ELECTRIC_SPARK, 11.5 * scale);
                else lightningStorm(mob, targets, "Wally West", "&6Lightning Throw!", 10.0 * scale);
            }
            case "lucifero" -> {
                if (roll == 0) {
                    shout(mob, targets, "Lucifero", "&4Presence of the Demon King!");
                    for (Player p : targets) {
                        p.setVelocity(new Vector(0, -1.2, 0));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 3, false, true));
                        p.damage(9.0 * scale, mob);
                    }
                    mob.getWorld().spawnParticle(Particle.SMOKE, mob.getLocation().add(0, 1, 0), 40, 4, 1, 4, 0.05);
                } else {
                    shockRing(mob, targets, "Lucifero", "&4Abyssal Eruption!", Particle.CRIMSON_SPORE, 12.5 * scale, PotionEffectType.WEAKNESS);
                }
            }
            case "theworld" -> {
                shout(mob, targets, "The World", "&eZA WARUDO!");
                for (Player p : targets) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 50, 4, false, true));
                slashBarrage(mob, targets, "The World", null, Particle.CRIT, 6.0 * scale);
            }
            case "zeus", "shouki", "mih" -> {
                if (roll == 0) lightningStorm(mob, targets, mobName(mob), "&bThunder Judgment!", 11.0 * scale);
                else dashBlitz(mob, primary, mobName(mob), "&eSkyward Dash!", Particle.ELECTRIC_SPARK, 10.5 * scale);
            }
            case "boreas", "signora", "krampus" -> {
                if (roll == 0) shockRing(mob, targets, mobName(mob), "&bGlacial Nova!", Particle.SNOWFLAKE, 11.0 * scale, PotionEffectType.SLOWNESS);
                else meteorStrike(mob, primary, mobName(mob), "&cFrost-Flame Impact!", Particle.SOUL_FIRE_FLAME, 12.0 * scale);
            }
            case "jogo", "eroded", "phainon", "apollo" -> {
                if (roll == 0) meteorStrike(mob, primary, mobName(mob), "&6Solar Meteor!", Particle.FLAME, 13.0 * scale);
                else shockRing(mob, targets, mobName(mob), "&cMagma Burst!", Particle.LAVA, 11.5 * scale, null);
            }
            case "dottore", "apep", "veyra", "gerequiem" -> {
                if (roll == 0) shockRing(mob, targets, mobName(mob), "&aVenomous Bloom!", Particle.HAPPY_VILLAGER, 10.0 * scale, PotionEffectType.POISON);
                else slashBarrage(mob, targets, mobName(mob), "&dToxic Flurry!", Particle.CHERRY_LEAVES, 6.0 * scale);
            }
            case "seren", "eskarion", "narwhal", "poseidon", "meta" -> {
                if (roll == 0) gravityPull(mob, targets, mobName(mob), "&5Gravity Surge!", Particle.PORTAL, 10.0 * scale);
                else beamAttack(mob, primary, mobName(mob), "&bAstral Beam!", Particle.END_ROD, 12.5 * scale);
            }
            case "silbon" -> {
                if (roll == 0) slashBarrage(mob, targets, "El Silbón", "&7Marrow Barrage!", Particle.SOUL, 5.5 * scale);
                else dashBlitz(mob, primary, "El Silbón", "&8Phantom Step!", Particle.ASH, 9.5 * scale);
            }
            default -> {
                if (roll == 0) shockRing(mob, targets, mobName(mob), "&6Boss Shockwave!", Particle.CRIT, 10.5 * scale, PotionEffectType.WEAKNESS);
                else if (roll == 1) meteorStrike(mob, primary, mobName(mob), "&cOverhead Crash!", Particle.EXPLOSION, 11.5 * scale);
                else dashBlitz(mob, primary, mobName(mob), "&eRelentless Lunge!", Particle.CLOUD, 10.0 * scale);
            }
        }
    }

    private void meteorStrike(LivingEntity mob, Player target, String name, String shout, Particle pt, double dmg) {
        Location dst = target.getLocation().clone();
        World w = dst.getWorld();
        if (shout != null) shout(mob, List.of(target), name, shout);
        w.spawnParticle(pt, dst.clone().add(0, 0.3, 0), 25, 1.8, 0.1, 1.8, 0.02);
        w.playSound(dst, Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 0.7f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            w.spawnParticle(Particle.EXPLOSION, dst.clone().add(0, 0.6, 0), 4, 1.0, 0.5, 1.0, 0.0);
            w.spawnParticle(pt, dst.clone().add(0, 0.8, 0), 40, 2.2, 1.0, 2.2, 0.1);
            w.playSound(dst, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.85f);
            for (Player p : w.getPlayers()) {
                if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) {
                    if (p.getLocation().distanceSquared(dst) <= 20.25) p.damage(dmg, mob);
                }
            }
        }, 20L);
    }

    private void gravityPull(LivingEntity mob, List<Player> targets, String name, String shout, Particle pt, double dmg) {
        if (shout != null) shout(mob, targets, name, shout);
        Location c = mob.getLocation().add(0, 1.0, 0);
        mob.getWorld().spawnParticle(pt, c, 40, 2.5, 1.0, 2.5, 0.15);
        mob.getWorld().playSound(c, Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 0.6f);
        for (Player p : targets) {
            Vector pull = c.toVector().subtract(p.getLocation().toVector());
            if (pull.lengthSquared() > 0.5) p.setVelocity(pull.normalize().multiply(1.05).setY(0.35));
            p.damage(dmg, mob);
        }
    }

    private void shockRing(LivingEntity mob, List<Player> targets, String name, String shout, Particle pt, double dmg, PotionEffectType eff) {
        if (shout != null) shout(mob, targets, name, shout);
        Location c = mob.getLocation();
        World w = c.getWorld();
        for (int i = 0; i < 32; i++) {
            double ang = (Math.PI * 2.0 * i) / 32.0;
            w.spawnParticle(pt, c.getX() + Math.cos(ang) * 6.0, c.getY() + 0.6, c.getZ() + Math.sin(ang) * 6.0, 2, 0.2, 0.2, 0.2, 0.03);
        }
        w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.1f);
        for (Player p : targets) {
            if (p.getLocation().distanceSquared(c) <= 81.0) {
                if (eff != null) p.addPotionEffect(new PotionEffect(eff, 60, 0, false, true));
                p.damage(dmg, mob);
            }
        }
    }

    private void beamAttack(LivingEntity mob, Player target, String name, String shout, Particle pt, double dmg) {
        if (shout != null) shout(mob, List.of(target), name, shout);
        Location from = mob.getEyeLocation();
        Location to = target.getEyeLocation();
        Vector dir = to.toVector().subtract(from.toVector()).normalize();
        World w = from.getWorld();
        w.playSound(from, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 1.2f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!mob.isValid() || mob.isDead()) return;
            for (double d = 1.0; d <= 18.0; d += 0.9) {
                Location cur = from.clone().add(dir.clone().multiply(d));
                w.spawnParticle(pt, cur, 4, 0.15, 0.15, 0.15, 0.02);
            }
            if (target.isOnline() && target.getWorld().equals(w) && target.getLocation().distanceSquared(from) <= 360.0) {
                target.damage(dmg, mob);
            }
        }, 12L);
    }

    private void lightningStorm(LivingEntity mob, List<Player> targets, String name, String shout, double dmg) {
        if (shout != null) shout(mob, targets, name, shout);
        for (Player p : targets) {
            Location loc = p.getLocation().clone();
            loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc.clone().add(0, 0.5, 0), 18, 0.8, 0.4, 0.8, 0.05);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                loc.getWorld().strikeLightningEffect(loc);
                if (p.isOnline() && p.getWorld().equals(loc.getWorld()) && p.getLocation().distanceSquared(loc) <= 12.25) {
                    p.damage(dmg, mob);
                }
            }, 14L);
        }
    }

    private void slashBarrage(LivingEntity mob, List<Player> targets, String name, String shout, Particle pt, double hitDmg) {
        if (shout != null) shout(mob, targets, name, shout);
        for (int i = 0; i < 3; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!mob.isValid() || mob.isDead()) return;
                for (Player p : targets) {
                    if (p.isOnline() && p.getWorld().equals(mob.getWorld()) && p.getLocation().distanceSquared(mob.getLocation()) <= 144.0) {
                        p.getWorld().spawnParticle(pt, p.getLocation().add(0, 1.0, 0), 6, 0.3, 0.3, 0.3, 0.02);
                        p.damage(hitDmg, mob);
                    }
                }
            }, i * 7L);
        }
    }

    private void dashBlitz(LivingEntity mob, Player target, String name, String shout, Particle pt, double dmg) {
        if (shout != null) shout(mob, List.of(target), name, shout);
        Location dest = target.getLocation().clone().add(target.getLocation().getDirection().setY(0).normalize().multiply(-2.0));
        if (dest.getBlock().isPassable() && dest.clone().add(0, 1, 0).getBlock().isPassable()) {
            mob.getWorld().spawnParticle(pt, mob.getLocation().add(0, 1, 0), 20, 0.5, 0.7, 0.5, 0.08);
            mob.teleport(dest);
            mob.getWorld().spawnParticle(pt, dest.clone().add(0, 1, 0), 20, 0.5, 0.7, 0.5, 0.08);
            mob.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 1.2f);
            target.damage(dmg, mob);
        }
    }

    private List<Player> nearbyTargets(LivingEntity mob, double radius) {
        double rSq = radius * radius;
        List<Player> out = new ArrayList<>();
        for (Player p : mob.getWorld().getPlayers()) {
            if (p.isOnline() && !p.isDead()
                    && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
                    && p.getLocation().distanceSquared(mob.getLocation()) <= rSq) {
                out.add(p);
            }
        }
        return out;
    }

    private String mobName(LivingEntity mob) {
        if (mob.customName() != null) {
            return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(mob.customName());
        }
        return "Boss";
    }

    private void shout(LivingEntity mob, List<Player> players, String name, String msg) {
        String formatted = "&8[&c" + name + "&8] " + msg;
        for (Player p : mob.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(mob.getLocation()) <= 1600.0) {
                p.sendMessage(plugin.color(formatted));
            }
        }
    }
}
