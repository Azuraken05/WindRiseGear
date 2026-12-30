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

public final class ElSilbonBoss implements BossManager.BossInstance {
    private final WindRiseBossesPlugin plugin;
    private final BossManager manager;
    private final WitherSkeleton body;
    private final BossBar bossBar;
    private final Set<UUID> minions = new HashSet<>();
    private final Map<UUID, Long> lookAwayStartMs = new HashMap<>();

    private final double maxHp;
    private final String displayName;
    private boolean phase2 = false;
    private UUID lastHitter;
    private long nextWhistleMs = 0L;
    private long nextSlamMs = 0L;
    private long nextTeleportMs = 0L;
    private long nextBarrageMs = 0L;

    public ElSilbonBoss(WindRiseBossesPlugin plugin, BossManager manager, CustomItems items, Location loc) {
        this.plugin = plugin;
        this.manager = manager;
        this.displayName = plugin.getConfig().getString("silbon.name", "El Silbón");
        this.maxHp = Math.max(20.0, Math.min(2048.0, plugin.getConfig().getDouble("silbon.hp", 1300.0)));
        double armor = plugin.getConfig().getDouble("silbon.armor", 5.0);
        double dmg = plugin.getConfig().getDouble("silbon.attack-damage", 9.5);
        double scale = plugin.getConfig().getDouble("silbon.scale", 1.35);

        this.body = loc.getWorld().spawn(loc, WitherSkeleton.class, mob -> {
            mob.setShouldBurnInDay(false);
            mob.setRemoveWhenFarAway(false);
            mob.customName(plugin.color("&8&l" + displayName));
            mob.setCustomNameVisible(true);
            setAttr(mob, Attribute.MAX_HEALTH, maxHp);
            mob.setHealth(maxHp);
            setAttr(mob, Attribute.ARMOR, armor);
            setAttr(mob, Attribute.ATTACK_DAMAGE, dmg);
            setAttr(mob, Attribute.SCALE, scale);
            setAttr(mob, Attribute.FOLLOW_RANGE, 64.0);
            setAttr(mob, Attribute.KNOCKBACK_RESISTANCE, 0.70);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 3600, 0, false, false));

            EntityEquipment eq = mob.getEquipment();
            if (eq != null) {
                eq.setHelmet(items.createItem("silbon_hat"));
                eq.setChestplate(outfitPiece(Material.LEATHER_CHESTPLATE, org.bukkit.inventory.EquipmentSlot.CHEST));
                eq.setLeggings(outfitPiece(Material.LEATHER_LEGGINGS, org.bukkit.inventory.EquipmentSlot.LEGS));
                eq.setBoots(outfitPiece(Material.LEATHER_BOOTS, org.bukkit.inventory.EquipmentSlot.FEET));
                eq.setItemInMainHand(items.createItem("silbon_sack"));
                eq.setHelmetDropChance(0f);
                eq.setChestplateDropChance(0f);
                eq.setLeggingsDropChance(0f);
                eq.setBootsDropChance(0f);
                eq.setItemInMainHandDropChance(0f);
            }
            mob.getPersistentDataContainer().set(manager.bossKey(), PersistentDataType.STRING, "silbon");
        });

        this.bossBar = BossBar.bossBar(
                plugin.color("&f&l" + displayName + " &7— Phase I &f(" + Math.round(maxHp) + "/" + Math.round(maxHp) + " HP)"),
                1.0f, BossBar.Color.WHITE, BossBar.Overlay.NOTCHED_10
        );

        String spawnMsg = plugin.getConfig().getString("silbon.messages.spawn",
                "&8&l[El Silbón] &7A chilling whistle echoes across the plains...");
        broadcastNearby(loc, 70.0, spawnMsg);
    }

    @Override public String getId() { return "silbon"; }
    @Override public String getDisplayName() { return displayName; }
    @Override public LivingEntity getBody() { return body; }
    @Override public BossBar getBossBar() { return bossBar; }
    @Override public Set<UUID> getMinions() { return minions; }
    @Override public UUID getLastHitter() { return lastHitter; }
    @Override public void setLastHitter(UUID uuid) { this.lastHitter = uuid; }
    @Override public double modifyOutgoingDamage(Player target, double baseDamage) { return baseDamage; }

    @Override
    public void refreshHealthBar() {
        if (!body.isValid() || body.isDead()) return;
        double cur = Math.max(0.0, body.getHealth());
        double pct = Math.max(0.0, Math.min(1.0, cur / Math.max(1.0, maxHp)));
        bossBar.progress((float) pct);
        bossBar.color(phase2 ? BossBar.Color.PURPLE : BossBar.Color.WHITE);
        String phaseText = phase2 ? "&dPhase II" : "&7Phase I";
        long curR = Math.round(cur);
        long maxR = Math.round(maxHp);
        bossBar.name(plugin.color("&f&l" + displayName + " &7— " + phaseText + " &c❤ " + curR + "/" + maxR + " HP"));
        body.customName(plugin.color("&8&l" + displayName + " &c❤ " + curR + "/" + maxR));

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

        // Faint white/gray ash & soul trail
        Location bLoc = body.getLocation();
        World w = bLoc.getWorld();
        w.spawnParticle(Particle.ASH, bLoc.clone().add(0, 1.3, 0), 8, 0.5, 0.9, 0.5, 0.01);
        w.spawnParticle(Particle.SOUL, bLoc.clone().add(0, 1.0, 0), 3, 0.4, 0.6, 0.4, 0.01);

        List<Player> nearby = nearbyPlayers(w, bLoc, 50.0);

        // Phase 2 transition (< 50% HP)
        double p2Thresh = plugin.getConfig().getDouble("silbon.phase2-threshold", 0.50);
        if (!phase2 && pct <= p2Thresh) {
            phase2 = true;
            body.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 600, 1, false, false));
            spawnRestlessBones(w, bLoc);
            broadcastNearby(bLoc, 60.0, plugin.getConfig().getString("silbon.messages.phase2",
                    "&8&l[El Silbón] &f*SHRIEK* &7The Restless Bones awaken from the sack!"));
            w.playSound(bLoc, Sound.ENTITY_WITHER_SPAWN, 0.8f, 1.5f);
        }

        if (nearby.isEmpty()) return;

        // Keep boss actively hunting nearest player
        Player target = nearest(bLoc, nearby);
        if (target != null && (body.getTarget() == null || !body.getTarget().isValid())) {
            body.setTarget(target);
        }

        // Signature Inverted Sound Cue: QUIET when close, LOUD when far!
        if (nowMs >= nextWhistleMs) {
            int cdSec = phase2
                    ? plugin.getConfig().getInt("silbon.whistle-cooldown-p2", 4)
                    : plugin.getConfig().getInt("silbon.whistle-cooldown-p1", 7);
            nextWhistleMs = nowMs + Math.max(2, cdSec) * 1000L;
            playInvertedWhistle(bLoc, nearby);
        }

        // Stalk & Ambush: teleport behind target if they look away too long
        if (target != null && nowMs >= nextTeleportMs) {
            Vector toBoss = bLoc.toVector().subtract(target.getEyeLocation().toVector());
            if (toBoss.lengthSquared() > 16.0) { // > 4 blocks away
                toBoss.normalize();
                Vector look = target.getEyeLocation().getDirection().normalize();
                double dot = look.dot(toBoss);
                if (dot < 0.25) {
                    long start = lookAwayStartMs.computeIfAbsent(target.getUniqueId(), k -> nowMs);
                    long neededMs = Math.max(2L, plugin.getConfig().getLong("silbon.stalk-look-away-seconds", 6L)) * 1000L;
                    if (nowMs - start >= neededMs) {
                        lookAwayStartMs.remove(target.getUniqueId());
                        nextTeleportMs = nowMs + 12000L;
                        teleportBehind(target);
                    }
                } else {
                    lookAwayStartMs.remove(target.getUniqueId());
                }
            }
        }

        // Bone Sack Slam AoE
        if (nowMs >= nextSlamMs) {
            double slamDistSq = 6.5 * 6.5;
            boolean hasClose = false;
            for (Player p : nearby) {
                if (p.getLocation().distanceSquared(bLoc) <= slamDistSq) {
                    hasClose = true;
                    break;
                }
            }
            if (hasClose) {
                long cdMs = Math.max(3L, plugin.getConfig().getLong("silbon.slam-cooldown", 12L)) * 1000L;
                nextSlamMs = nowMs + cdMs;
                performBoneSackSlam(w, bLoc, nearby);
            }
        }

        // NEW Skill: Marrow Barrage (3-bolt bone shard fan!)
        if (target != null && nowMs >= nextBarrageMs && target.getLocation().distanceSquared(bLoc) <= 484.0) {
            nextBarrageMs = nowMs + (phase2 ? 7500L : 11000L);
            performMarrowBarrage(w, bLoc, target);
        }
    }

    private void performMarrowBarrage(World w, Location bLoc, Player target) {
        double dmg = plugin.getConfig().getDouble("silbon.sack-damage", 11.5);
        Location start = bLoc.clone().add(0, 1.5, 0);
        Vector baseDir = target.getLocation().add(0, 1.0, 0).toVector().subtract(start.toVector()).normalize();
        broadcastNearby(bLoc, 45.0, "&8&l[El Silbón] &7Marrow Barrage!");
        w.playSound(start, Sound.ENTITY_SKELETON_SHOOT, 1.0f, 0.65f);
        for (double deg : new double[]{-18, 0, 18}) {
            double rad = Math.toRadians(deg);
            double cos = Math.cos(rad), sin = Math.sin(rad);
            Vector dir = new Vector(baseDir.getX() * cos - baseDir.getZ() * sin, baseDir.getY(),
                    baseDir.getX() * sin + baseDir.getZ() * cos).normalize();
            Location cur = start.clone();
            for (int step = 0; step < 18; step++) {
                cur.add(dir.clone().multiply(0.9));
                w.spawnParticle(Particle.ASH, cur, 2, 0.08, 0.08, 0.08, 0.01);
                w.spawnParticle(Particle.SOUL, cur, 1, 0.05, 0.05, 0.05, 0.0);
                for (Player p : nearbyPlayers(w, cur, 1.8)) {
                    p.damage(dmg, body);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1, false, true));
                    break;
                }
            }
        }
    }

    private void playInvertedWhistle(Location bLoc, List<Player> players) {
        double maxDist = Math.max(10.0, plugin.getConfig().getDouble("silbon.whistle-max-distance", 40.0));
        double minVol = plugin.getConfig().getDouble("silbon.whistle-min-volume", 0.10);
        double maxVol = plugin.getConfig().getDouble("silbon.whistle-max-volume", 1.45);
        boolean fallback = plugin.getConfig().getBoolean("sounds.use-vanilla-fallback", true);

        for (Player p : players) {
            double dist = p.getLocation().distance(bLoc);
            double ratio = Math.max(0.0, Math.min(1.0, dist / maxDist));
            // Inverted: soft/quiet when close (ratio -> 0), loud when far (ratio -> 1)
            float vol = (float) (minVol + ratio * (maxVol - minVol));
            p.playSound(p.getLocation(), "windrise:boss.silbon.whistle", SoundCategory.HOSTILE, vol, 1.0f);
            if (fallback) {
                p.playSound(p.getLocation(), Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, SoundCategory.HOSTILE, vol * 0.85f, 1.85f);
            }
        }
    }

    private void teleportBehind(Player target) {
        Location eye = target.getLocation();
        Vector back = eye.getDirection().setY(0);
        if (back.lengthSquared() < 0.01) return;
        back.normalize().multiply(-2.5);
        Location dest = eye.clone().add(back);
        dest.setY(eye.getY());
        if (!dest.getBlock().isPassable() || !dest.clone().add(0, 1, 0).getBlock().isPassable()) {
            return;
        }
        Location old = body.getLocation();
        old.getWorld().spawnParticle(Particle.SOUL, old.clone().add(0, 1.0, 0), 20, 0.5, 0.8, 0.5, 0.05);
        body.teleport(dest);
        dest.getWorld().spawnParticle(Particle.ASH, dest.clone().add(0, 1.0, 0), 25, 0.5, 0.9, 0.5, 0.04);
        dest.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 0.6f);
        target.playSound(target.getLocation(), "windrise:boss.silbon.ambient", SoundCategory.HOSTILE, 0.4f, 0.9f);
    }

    private void performBoneSackSlam(World w, Location center, List<Player> players) {
        double dmg = plugin.getConfig().getDouble("silbon.slam-damage", 6.5);
        var boneData = Material.BONE_BLOCK.createBlockData();
        for (int i = 0; i < 28; i++) {
            double angle = (Math.PI * 2.0 * i) / 28.0;
            double px = center.getX() + Math.cos(angle) * 4.5;
            double pz = center.getZ() + Math.sin(angle) * 4.5;
            w.spawnParticle(Particle.BLOCK, px, center.getY() + 0.5, pz, 4, 0.25, 0.25, 0.25, 0.08, boneData);
        }
        w.playSound(center, Sound.ENTITY_SKELETON_DEATH, 1.0f, 0.55f);
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.65f, 1.2f);
        double rSq = 6.5 * 6.5;
        for (Player p : players) {
            if (p.getLocation().distanceSquared(center) <= rSq) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1, false, true));
                p.damage(dmg, body);
            }
        }
    }

    private void spawnRestlessBones(World w, Location center) {
        for (int i = 0; i < 2; i++) {
            double angle = (Math.PI * 2.0 * i) / 2.0;
            Location spawn = center.clone().add(Math.cos(angle) * 3.0, 0.2, Math.sin(angle) * 3.0);
            Skeleton s = w.spawn(spawn, Skeleton.class, sk -> {
                sk.setShouldBurnInDay(false);
                sk.setRemoveWhenFarAway(false);
                sk.customName(plugin.color("&7Restless Bones"));
                sk.setCustomNameVisible(true);
                sk.setInvisible(false);
                sk.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 300, 0, false, false));
                EntityEquipment eq = sk.getEquipment();
                if (eq != null) {
                    eq.setHelmet(new ItemStack(Material.CHAINMAIL_HELMET));
                    eq.setHelmetDropChance(0f);
                    eq.setItemInMainHandDropChance(0f);
                }
                sk.getPersistentDataContainer().set(manager.minionKey(), PersistentDataType.STRING, body.getUniqueId().toString());
            });
            minions.add(s.getUniqueId());
        }
    }

    @Override
    public void onDeath(Location loc, String killerName) {
        World w = loc.getWorld();
        CustomItems items = plugin.getCustomItems();
        w.dropItemNaturally(loc, items.createItem("silbon_sack"));

        int minD = plugin.getConfig().getInt("silbon.drops.diamonds-min", 15);
        int maxD = Math.max(minD, plugin.getConfig().getInt("silbon.drops.diamonds-max", 25));
        int amount = ThreadLocalRandom.current().nextInt(minD, maxD + 1);
        w.dropItemNaturally(loc, new ItemStack(Material.DIAMOND, amount));

        int xp = plugin.getConfig().getInt("silbon.drops.xp", 500);
        if (xp > 0) {
            ExperienceOrb orb = w.spawn(loc, ExperienceOrb.class);
            orb.setExperience(xp);
        }

        String msg = plugin.getConfig().getString("silbon.messages.death",
                "&a&l[El Silbón] &fThe Whistler has been silenced by &e{killer}&f!");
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

    private static ItemStack outfitPiece(Material mat, org.bukkit.inventory.EquipmentSlot slot) {
        ItemStack stack = new ItemStack(mat);
        var meta = stack.getItemMeta();
        if (meta != null) {
            try {
                var eq = meta.getEquippable();
                eq.setSlot(slot);
                eq.setModel(new NamespacedKey("windrise", "silbon"));
                meta.setEquippable(eq);
            } catch (Throwable ignored) {
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static void setAttr(LivingEntity mob, Attribute attr, double value) {
        AttributeInstance inst = mob.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }
}
