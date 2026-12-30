package me.windrise.bosses;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class KrampusBoss implements BossManager.BossInstance {
    private static final Particle.DustOptions RED_MARK_DUST = new Particle.DustOptions(Color.fromRGB(220, 25, 25), 1.4f);

    private final WindRiseBossesPlugin plugin;
    private final BossManager manager;
    private final PiglinBrute body;
    private final BossBar bossBar;
    private final Set<UUID> minions = new HashSet<>();

    private final double maxHp;
    private final String displayName;
    private boolean phase2 = false;
    private UUID lastHitter;
    private UUID markedPlayerId;
    private long markExpiresMs = 0L;
    private long nextChainMs = 0L;
    private long nextFlurryMs = 0L;
    private long nextMarkMs = 0L;
    private long nextRingMs = 0L;
    private long nextBoltMs = 0L;
    private long nextCoalRainMs = 0L;
    private long nextVortexMs = 0L;

    public KrampusBoss(WindRiseBossesPlugin plugin, BossManager manager, CustomItems items, Location loc) {
        this.plugin = plugin;
        this.manager = manager;
        this.displayName = plugin.getConfig().getString("krampus.name", "Krampus");
        this.maxHp = Math.max(20.0, Math.min(2048.0, plugin.getConfig().getDouble("krampus.hp", 1400.0)));
        double armor = plugin.getConfig().getDouble("krampus.armor", 7.0);
        double dmg = plugin.getConfig().getDouble("krampus.attack-damage", 12.0);
        double scale = plugin.getConfig().getDouble("krampus.scale", 1.35);

        this.body = loc.getWorld().spawn(loc, PiglinBrute.class, mob -> {
            mob.setImmuneToZombification(true);
            mob.setRemoveWhenFarAway(false);
            mob.customName(plugin.color("&4&l" + displayName));
            mob.setCustomNameVisible(true);
            setAttr(mob, Attribute.MAX_HEALTH, maxHp);
            mob.setHealth(maxHp);
            setAttr(mob, Attribute.ARMOR, armor);
            setAttr(mob, Attribute.ATTACK_DAMAGE, dmg);
            setAttr(mob, Attribute.SCALE, scale);
            setAttr(mob, Attribute.FOLLOW_RANGE, 64.0);
            setAttr(mob, Attribute.KNOCKBACK_RESISTANCE, 0.85);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 3600, 0, false, false));

            EntityEquipment eq = mob.getEquipment();
            if (eq != null) {
                eq.setHelmet(items.createItem("krampus_horns"));
                eq.setItemInMainHand(items.createItem("krampus_rod"));
                eq.setItemInOffHand(items.createItem("rusted_chains"));
                eq.setHelmetDropChance(0f);
                eq.setItemInMainHandDropChance(0f);
                eq.setItemInOffHandDropChance(0f);
            }
            mob.getPersistentDataContainer().set(manager.bossKey(), PersistentDataType.STRING, "krampus");
        });

        this.bossBar = BossBar.bossBar(
                plugin.color("&4&l" + displayName + " &7— Phase I &c(" + Math.round(maxHp) + "/" + Math.round(maxHp) + " HP)"),
                1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_12
        );

        String spawnMsg = plugin.getConfig().getString("krampus.messages.spawn",
                "&4&l[Krampus] &cRusted chains rattle in the freezing dark...");
        broadcastNearby(loc, 70.0, spawnMsg);
        loc.getWorld().playSound(loc, "windrise:boss.krampus.roar", SoundCategory.HOSTILE, 1.2f, 0.9f);
        if (plugin.getConfig().getBoolean("sounds.use-vanilla-fallback", true)) {
            loc.getWorld().playSound(loc, Sound.ENTITY_RAVAGER_ROAR, 1.0f, 0.65f);
        }
    }

    @Override public String getId() { return "krampus"; }
    @Override public String getDisplayName() { return displayName; }
    @Override public LivingEntity getBody() { return body; }
    @Override public BossBar getBossBar() { return bossBar; }
    @Override public Set<UUID> getMinions() { return minions; }
    @Override public UUID getLastHitter() { return lastHitter; }
    @Override public void setLastHitter(UUID uuid) { this.lastHitter = uuid; }

    @Override
    public double modifyOutgoingDamage(Player target, double baseDamage) {
        if (target != null && markedPlayerId != null && target.getUniqueId().equals(markedPlayerId)
                && System.currentTimeMillis() < markExpiresMs) {
            return baseDamage * plugin.getConfig().getDouble("krampus.mark-damage-mult", 1.25);
        }
        return baseDamage;
    }

    @Override
    public void refreshHealthBar() {
        if (!body.isValid() || body.isDead()) return;
        double cur = Math.max(0.0, body.getHealth());
        double pct = Math.max(0.0, Math.min(1.0, cur / Math.max(1.0, maxHp)));
        bossBar.progress((float) pct);
        bossBar.color(phase2 ? BossBar.Color.YELLOW : BossBar.Color.RED);
        String phaseText = phase2 ? "&6[PHASE II]" : "&7Phase I";
        long curR = Math.round(cur);
        long maxR = Math.round(maxHp);
        bossBar.name(plugin.color("&4&l" + displayName + " &7— " + phaseText + " &c❤ " + curR + "/" + maxR + " HP"));
        body.customName(plugin.color("&4&l" + displayName + " &c❤ " + curR + "/" + maxR));

        Location bLoc = body.getLocation();
        List<Player> viewers = barViewers(bLoc.getWorld(), bLoc, 80.0);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (viewers.contains(p)) p.showBossBar(bossBar);
            else p.hideBossBar(bossBar);
        }
    }

    @Override
    public void tick(long nowMs) {
        if (!body.isValid() || body.isDead()) return;

        double pct = Math.max(0.0, Math.min(1.0, body.getHealth() / Math.max(1.0, maxHp)));
        refreshHealthBar();

        // Snow + Flame + Smoke aura
        Location bLoc = body.getLocation();
        World w = bLoc.getWorld();
        w.spawnParticle(Particle.SNOWFLAKE, bLoc.clone().add(0, 1.2, 0), 6, 0.6, 0.9, 0.6, 0.02);
        w.spawnParticle(Particle.FLAME, bLoc.clone().add(0, 1.0, 0), 4, 0.5, 0.7, 0.5, 0.01);
        w.spawnParticle(Particle.SMOKE, bLoc.clone().add(0, 1.4, 0), 4, 0.5, 0.7, 0.5, 0.01);

        List<Player> nearby = nearbyPlayers(w, bLoc, 50.0);

        // Red particle aura around Naughty List Marked player
        if (markedPlayerId != null && nowMs < markExpiresMs) {
            Player marked = Bukkit.getPlayer(markedPlayerId);
            if (marked != null && marked.isOnline() && marked.getWorld().equals(w)) {
                w.spawnParticle(Particle.DUST, marked.getLocation().add(0, 2.2, 0), 6, 0.35, 0.25, 0.35, 0.0, RED_MARK_DUST);
            }
        } else {
            markedPlayerId = null;
        }

        // Phase 2 transition (< 40% HP)
        double p2Thresh = plugin.getConfig().getDouble("krampus.phase2-threshold", 0.40);
        if (!phase2 && pct <= p2Thresh) {
            phase2 = true;
            body.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 600, 1, false, false));
            spawnCoalImps(w, bLoc);
            broadcastNearby(bLoc, 60.0, plugin.getConfig().getString("krampus.messages.phase2",
                    "&4&l[Krampus] &cFrost and hellfire erupt around the Yule Punisher!"));
            w.playSound(bLoc, Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.6f);
        }

        if (nearby.isEmpty()) return;

        Player target = nearest(bLoc, nearby);
        if (target != null && (body.getTarget() == null || !body.getTarget().isValid())) {
            body.setTarget(target);
        }

        // Chain Pull: farthest player within 18 blocks (> 5 blocks away)
        if (nowMs >= nextChainMs) {
            double range = plugin.getConfig().getDouble("krampus.chain-range", 18.0);
            Player farthest = null;
            double bestSq = 25.0; // > 5 blocks
            double maxSq = range * range;
            for (Player p : nearby) {
                double dSq = p.getLocation().distanceSquared(bLoc);
                if (dSq > bestSq && dSq <= maxSq) {
                    bestSq = dSq;
                    farthest = p;
                }
            }
            if (farthest != null) {
                nextChainMs = nowMs + Math.max(4L, plugin.getConfig().getLong("krampus.chain-cooldown", 13L)) * 1000L;
                performChainPull(w, bLoc, farthest);
            }
        }

        // Birch Rod Flurry: fast 3-hit melee combo
        if (target != null && nowMs >= nextFlurryMs && target.getLocation().distanceSquared(bLoc) <= 20.25) {
            nextFlurryMs = nowMs + Math.max(4L, plugin.getConfig().getLong("krampus.flurry-cooldown", 11L)) * 1000L;
            performBirchFlurry(target);
        }

        // Naughty List Mark
        if (nowMs >= nextMarkMs) {
            nextMarkMs = nowMs + Math.max(6L, plugin.getConfig().getLong("krampus.mark-cooldown", 16L)) * 1000L;
            Player victim = nearby.get(ThreadLocalRandom.current().nextInt(nearby.size()));
            int durSec = Math.max(2, plugin.getConfig().getInt("krampus.mark-duration", 5));
            markedPlayerId = victim.getUniqueId();
            markExpiresMs = nowMs + durSec * 1000L;
            victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, durSec * 20, 0, false, true));
            String msg = plugin.getConfig().getString("krampus.messages.mark",
                    "&4&l[NAUGHTY LIST] &c{player} &7has been marked! Krampus deals &c1.25x &7damage!");
            broadcastNearby(bLoc, 55.0, msg.replace("{player}", victim.getName()));
            victim.playSound(victim.getLocation(), Sound.BLOCK_BELL_USE, 1.0f, 0.55f);
        }

        // Phase 2 Frost-Fire Ring & Arena Lightning
        if (phase2) {
            if (nowMs >= nextRingMs) {
                nextRingMs = nowMs + 3500L;
                performFrostFireRing(w, bLoc, nearby);
            }
            if (nowMs >= nextBoltMs) {
                nextBoltMs = nowMs + 7000L;
                Player strikeTarget = nearby.get(ThreadLocalRandom.current().nextInt(nearby.size()));
                Location sLoc = strikeTarget.getLocation();
                w.strikeLightningEffect(sLoc);
                strikeTarget.damage(plugin.getConfig().getDouble("krampus.lightning-damage", 10.0), body);
            }
            // NEW Phase 2 Skill: Blizzard Vortex (pulls players in + chilling slam!)
            if (nowMs >= nextVortexMs) {
                nextVortexMs = nowMs + 11000L;
                broadcastNearby(bLoc, 50.0, "&4&l[Krampus] &bBlizzard Vortex!");
                w.spawnParticle(Particle.SNOWFLAKE, bLoc.clone().add(0, 1.0, 0), 50, 4.0, 1.5, 4.0, 0.12);
                w.playSound(bLoc, Sound.ENTITY_WITHER_SHOOT, 1.0f, 0.6f);
                for (Player p : nearby) {
                    if (p.getLocation().distanceSquared(bLoc) <= 225.0) {
                        Vector pull = bLoc.toVector().subtract(p.getLocation().toVector());
                        if (pull.lengthSquared() > 0.5) p.setVelocity(pull.normalize().multiply(0.95).setY(0.35));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2, false, true));
                        p.damage(plugin.getConfig().getDouble("krampus.ring-damage", 8.5), body);
                    }
                }
            }
        }

        // NEW Skill: Coal Meteor Rain (telegraphed blazing coal impacts!)
        if (nowMs >= nextCoalRainMs) {
            nextCoalRainMs = nowMs + (phase2 ? 9000L : 13000L);
            broadcastNearby(bLoc, 50.0, "&4&l[Krampus] &6Coal Meteor Rain!");
            for (Player p : nearby) {
                Location dst = p.getLocation().clone();
                w.spawnParticle(Particle.FLAME, dst.clone().add(0, 0.3, 0), 20, 1.2, 0.1, 1.2, 0.02);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    w.spawnParticle(Particle.EXPLOSION, dst.clone().add(0, 0.5, 0), 3, 0.6, 0.3, 0.6, 0.0);
                    w.spawnParticle(Particle.LAVA, dst.clone().add(0, 0.6, 0), 18, 1.0, 0.5, 1.0, 0.08);
                    w.playSound(dst, Sound.ENTITY_GENERIC_EXPLODE, 0.85f, 0.85f);
                    double cDmg = plugin.getConfig().getDouble("krampus.chain-damage", 10.0);
                    for (Player hit : nearbyPlayers(w, dst, 3.8)) {
                        hit.setFireTicks(Math.max(hit.getFireTicks(), 60));
                        hit.damage(cDmg, body);
                    }
                }, 18L);
            }
        }
    }

    private void performChainPull(World w, Location bLoc, Player target) {
        Location from = bLoc.clone().add(0, 1.4, 0);
        Location to = target.getLocation().add(0, 1.0, 0);
        Vector line = to.toVector().subtract(from.toVector());
        double dist = line.length();
        Vector step = line.clone().normalize().multiply(0.5);
        Location cursor = from.clone();
        for (double d = 0; d < dist; d += 0.5) {
            w.spawnParticle(Particle.CRIT, cursor, 1, 0.05, 0.05, 0.05, 0.0);
            w.spawnParticle(Particle.SMOKE, cursor, 1, 0.03, 0.03, 0.03, 0.0);
            cursor.add(step);
        }

        Vector pull = bLoc.toVector().subtract(target.getLocation().toVector()).normalize().multiply(1.45);
        pull.setY(0.55);
        target.setVelocity(pull);
        target.damage(plugin.getConfig().getDouble("krampus.chain-damage", 6.5), body);

        target.playSound(target.getLocation(), "windrise:boss.krampus.chains", SoundCategory.HOSTILE, 1.1f, 1.0f);
        if (plugin.getConfig().getBoolean("sounds.use-vanilla-fallback", true)) {
            w.playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.7f, 1.4f);
        }
    }

    private void performBirchFlurry(Player target) {
        double hitDmg = plugin.getConfig().getDouble("krampus.flurry-hit-damage", 3.5);
        for (int hit = 0; hit < 3; hit++) {
            long delay = hit * 6L;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!body.isValid() || body.isDead() || !target.isOnline() || target.isDead()) return;
                if (!target.getWorld().equals(body.getWorld()) || target.getLocation().distanceSquared(body.getLocation()) > 36.0) return;

                target.setFoodLevel(Math.max(0, target.getFoodLevel() - 2)); // 10% hunger strip
                target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 0, false, true));
                target.damage(hitDmg, body);
                body.getWorld().spawnParticle(Particle.SNOWFLAKE, target.getLocation().add(0, 1.0, 0), 8, 0.3, 0.4, 0.3, 0.02);
                body.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.9f, 1.3f);
            }, delay);
        }
    }

    private void performFrostFireRing(World w, Location center, List<Player> players) {
        double dmg = plugin.getConfig().getDouble("krampus.ring-damage", 4.0);
        for (int i = 0; i < 32; i++) {
            double angle = (Math.PI * 2.0 * i) / 32.0;
            double px = center.getX() + Math.cos(angle) * 5.0;
            double pz = center.getZ() + Math.sin(angle) * 5.0;
            Particle p = (i % 2 == 0) ? Particle.SNOWFLAKE : Particle.SOUL_FIRE_FLAME;
            w.spawnParticle(p, px, center.getY() + 0.6, pz, 2, 0.1, 0.15, 0.1, 0.02);
        }
        double rSq = 5.8 * 5.8;
        for (Player p : players) {
            if (p.getLocation().distanceSquared(center) <= rSq) {
                p.damage(dmg, body);
            }
        }
    }

    private void spawnCoalImps(World w, Location center) {
        for (int i = 0; i < 2; i++) {
            Location spawn = center.clone().add((i == 0 ? -2.5 : 2.5), 1.5, 0);
            Vex v = w.spawn(spawn, Vex.class, vex -> {
                vex.setRemoveWhenFarAway(false);
                vex.customName(plugin.color("&cCoal Imp"));
                vex.setCustomNameVisible(true);
                EntityEquipment eq = vex.getEquipment();
                if (eq != null) eq.setItemInMainHandDropChance(0f);
                vex.getPersistentDataContainer().set(manager.minionKey(), PersistentDataType.STRING, body.getUniqueId().toString());
            });
            minions.add(v.getUniqueId());
        }
    }

    @Override
    public void onDeath(Location loc, String killerName) {
        World w = loc.getWorld();
        CustomItems items = plugin.getCustomItems();
        w.dropItemNaturally(loc, items.createItem("krampus_rod"));
        w.dropItemNaturally(loc, items.createItem("cursed_coal"));

        int minD = plugin.getConfig().getInt("krampus.drops.diamonds-min", 20);
        int maxD = Math.max(minD, plugin.getConfig().getInt("krampus.drops.diamonds-max", 35));
        int amount = ThreadLocalRandom.current().nextInt(minD, maxD + 1);
        w.dropItemNaturally(loc, new ItemStack(Material.DIAMOND, amount));

        int xp = plugin.getConfig().getInt("krampus.drops.xp", 750);
        if (xp > 0) {
            ExperienceOrb orb = w.spawn(loc, ExperienceOrb.class);
            orb.setExperience(xp);
        }

        String msg = plugin.getConfig().getString("krampus.messages.death",
                "&a&l[Krampus] &fThe Yule Punisher was vanquished by &e{killer}&f!");
        Bukkit.broadcast(plugin.color(msg.replace("{killer}", killerName == null ? "the heroes" : killerName)));
    }

    private List<Player> barViewers(World w, Location center, double radius) {
        double rSq = radius * radius;
        List<Player> list = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (p.isOnline() && p.getLocation().distanceSquared(center) <= rSq) {
                list.add(p);
            }
        }
        return list;
    }

    private List<Player> nearbyPlayers(World w, Location center, double radius) {
        double rSq = radius * radius;
        List<Player> list = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (p.isOnline() && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR
                    && p.getGameMode() != GameMode.CREATIVE
                    && p.getLocation().distanceSquared(center) <= rSq) {
                list.add(p);
            }
        }
        return list;
    }

    private Player nearest(Location center, List<Player> players) {
        Player best = null;
        double bestSq = Double.MAX_VALUE;
        for (Player p : players) {
            double d = p.getLocation().distanceSquared(center);
            if (d < bestSq) {
                bestSq = d;
                best = p;
            }
        }
        return best;
    }

    private void broadcastNearby(Location center, double radius, String rawMsg) {
        double rSq = radius * radius;
        for (Player p : center.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(center) <= rSq) {
                p.sendMessage(plugin.color(rawMsg));
            }
        }
    }

    private static void setAttr(LivingEntity mob, Attribute attr, double value) {
        AttributeInstance inst = mob.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }
}
