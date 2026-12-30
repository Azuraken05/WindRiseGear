package me.windrise.weapons;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class PassiveEngine implements Listener {
    private final BossWeaponsPlugin plugin;
    private final WeaponRegistry registry;
    private final ProtectionBridge protection;
    private SkillExecutor skills;

    private final Map<UUID, Integer> hitCounter = new HashMap<>();
    private final Map<UUID, Integer> resolveStacks = new HashMap<>();
    private final Map<UUID, Integer> coreflameStacks = new HashMap<>();
    private final Map<UUID, Integer> cycleIndex = new HashMap<>();
    private final Map<UUID, Integer> adaptCount = new HashMap<>();
    private final Map<UUID, Long> adaptResetMs = new HashMap<>();
    private final Map<UUID, String> adaptSource = new HashMap<>();
    private final Map<UUID, Long> lastInvisFlicker = new HashMap<>();
    private final Map<UUID, Long> damageCancelUntil = new HashMap<>(); // GER Return to Zero
    private final Map<UUID, Long> reflectNextHitUntil = new HashMap<>(); // Madara Uchiha Reflection
    private final Map<UUID, Long> deflectProjUntil = new HashMap<>(); // D4C Love Train
    private final Map<UUID, Long> nextHitBoostUntil = new HashMap<>(); // Meta Recursive Step 1.5x
    private final Map<UUID, Long> stormyEyeUntil = new HashMap<>(); // Raiden Eye of Stormy Judgment
    private final Map<UUID, Long> delusionUntil = new HashMap<>(); // Childe Delusion mode
    private final Map<UUID, Set<UUID>> riptideMarks = new HashMap<>();
    private final Map<UUID, Set<UUID>> bombMarks = new HashMap<>();
    private final Set<UUID> activeProc = new HashSet<>();

    public PassiveEngine(BossWeaponsPlugin plugin, WeaponRegistry registry, ProtectionBridge protection) {
        this.plugin = plugin;
        this.registry = registry;
        this.protection = protection;
    }

    public void setSkills(SkillExecutor skills) {
        this.skills = skills;
    }

    public void startAuraTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.isDead() || !p.isOnline()) continue;
                if (delusionUntil.getOrDefault(p.getUniqueId(), 0L) > now) {
                    p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1.0, 0), 4, 0.35, 0.55, 0.35, 0.02);
                    p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 0.9, 0), 2, 0.3, 0.45, 0.3, 0.01);
                }
                BossWeaponProfile prof = registry.match(p.getInventory().getItemInMainHand());
                if (prof == null) continue;
                applyHeldAura(p, prof, now);
            }
        }, 20L, 20L);
    }

    public void grantDamageCancel(UUID u, long durationMs) { damageCancelUntil.put(u, System.currentTimeMillis() + durationMs); }
    public void grantReflectNext(UUID u, long durationMs) { reflectNextHitUntil.put(u, System.currentTimeMillis() + durationMs); }
    public void grantProjDeflect(UUID u, long durationMs) { deflectProjUntil.put(u, System.currentTimeMillis() + durationMs); }
    public void grantNextHitBoost(UUID u, long durationMs) { nextHitBoostUntil.put(u, System.currentTimeMillis() + durationMs); }
    public void grantStormyEye(UUID u, long durationMs) { stormyEyeUntil.put(u, System.currentTimeMillis() + durationMs); }
    public void grantDelusion(UUID u, long durationMs) { delusionUntil.put(u, System.currentTimeMillis() + durationMs); }
    public Set<UUID> getBombMarks(UUID u) { return bombMarks.getOrDefault(u, Set.of()); }
    public void clearBombMarks(UUID u) { bombMarks.remove(u); }

    public int consumeResolve(UUID u) {
        Integer v = resolveStacks.remove(u);
        return v != null ? v : 0;
    }

    private void applyHeldAura(Player p, BossWeaponProfile prof, long now) {
        switch (prof.bossId()) {
            case "dvalin" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45, 0, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 45, 0, true, false));
            }
            case "apep" -> {
                if (p.getLocation().getBlock().getLightFromSky() >= 12 && (now / 1000L) % 4 == 0) {
                    heal(p, 1.0);
                }
            }
            case "jogo" -> p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 45, 0, true, false));
            case "mih" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45, 1, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 45, 0, true, false));
            }
            case "wally" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45, 1, true, false));
                if (p.isSprinting()) {
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 0.5, 0), 3, 0.25, 0.2, 0.25, 0.0,
                            new Particle.DustOptions(Color.fromRGB(255, 165, 30), 1.0f));
                }
            }
            case "luffy" -> p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 45, 0, true, false));
            case "kestrel" -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45, 0, true, false));
            case "malgrath" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45, 0, true, false));
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 45, 0, true, false));
            }
            case "poseidon" -> {
                if (p.isInWaterOrRainOrBubbleColumn()) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 45, 1, true, false));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 45, 0, true, false));
                }
            }
            default -> {}
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOutgoingDamage(EntityDamageByEntityEvent event) {
        Player attacker = null;
        if (event.getDamager() instanceof Player p) attacker = p;
        else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || !(event.getEntity() instanceof LivingEntity victim)) return;
        if (skills != null && skills.isInSkillDamage(attacker.getUniqueId())) return;
        if (!activeProc.add(attacker.getUniqueId())) return;

        try {
            if (!protection.canTarget(attacker, victim)) return;
            BossWeaponProfile prof = registry.match(attacker.getInventory().getItemInMainHand());
            if (prof == null) return;

            UUID u = attacker.getUniqueId();
            long now = System.currentTimeMillis();
            double dmg = event.getDamage();
            int hits = hitCounter.merge(u, 1, Integer::sum);
            boolean isCrit = attacker.getFallDistance() > 0.0 && !attacker.isOnGround();

            // Meta Recursive Step 1.5x next-hit bonus
            if (nextHitBoostUntil.getOrDefault(u, 0L) > now) {
                nextHitBoostUntil.remove(u);
                dmg *= 1.5;
                victim.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, victim.getLocation().add(0, 1, 0), 10, 0.3, 0.4, 0.3, 0.05);
            }
            // Raiden Eye of Stormy Judgment coordinated slash
            if (stormyEyeUntil.getOrDefault(u, 0L) > now) {
                dmg += 15.0;
                victim.getWorld().spawnParticle(Particle.WITCH, victim.getLocation().add(0, 1, 0), 6, 0.3, 0.4, 0.3, 0.04);
            }
            // Childe Delusion bonus
            if (delusionUntil.getOrDefault(u, 0L) > now) {
                dmg += 15.0;
                victim.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, victim.getLocation().add(0, 1, 0), 6, 0.3, 0.3, 0.3, 0.04);
            }

            switch (prof.bossId()) {
                case "silbon" -> {
                    if (isBehind(attacker, victim) || victim.getLocation().getBlock().getLightLevel() <= 7) {
                        dmg *= 1.25;
                        victim.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 40, 0, false, true));
                    }
                }
                case "krampus" -> {
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0, false, true));
                    if (victim instanceof Player tp) tp.setFoodLevel(Math.max(0, tp.getFoodLevel() - 1));
                }
                case "mahoraga" -> {
                    if (victim instanceof Zombie || victim instanceof AbstractSkeleton || victim instanceof Wither) {
                        dmg += 15.0;
                    }
                }
                case "meta" -> {
                    if (isCrit && skills != null && ThreadLocalRandom.current().nextInt(100) < 50) {
                        skills.reduceCooldowns(u, 1000L);
                        for (LivingEntity other : protection.findHostileTargets(attacker, victim.getLocation(), 5.0, 2)) {
                            if (!other.equals(victim)) {
                                other.setNoDamageTicks(0);
                                other.damage(18.0, attacker);
                                other.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, other.getLocation().add(0, 1, 0), 6, 0.2, 0.3, 0.2, 0.03);
                                break;
                            }
                        }
                    }
                }
                case "dottore", "eroded" -> {
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0, false, true));
                    if (prof.bossId().equals("eroded")) victim.setFireTicks(Math.max(victim.getFireTicks(), 60));
                }
                case "shouki" -> {
                    if (hits % 3 == 0) {
                        for (LivingEntity other : protection.findHostileTargets(attacker, victim.getLocation(), 5.0, 3)) {
                            other.setNoDamageTicks(0);
                            other.damage(16.0, attacker);
                            other.getWorld().spawnParticle(Particle.WITCH, other.getLocation().add(0, 1, 0), 6, 0.2, 0.4, 0.2, 0.04);
                        }
                    }
                }
                case "childe" -> riptideMarks.computeIfAbsent(u, k -> new HashSet<>()).add(victim.getUniqueId());
                case "signora" -> victim.setFireTicks(Math.max(victim.getFireTicks(), 100));
                case "knave" -> {
                    double hpPct = attacker.getHealth() / maxHp(attacker);
                    if (hpPct < 0.50) dmg *= 1.30;
                    heal(attacker, 2.0);
                }
                case "raiden" -> resolveStacks.merge(u, 1, (a, b) -> Math.min(10, a + b));
                case "ronova" -> victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, false, true));
                case "boreas", "seren" -> victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, false, true));
                case "narwhal" -> dmg += 12.0;
                case "phainon" -> {
                    int s = coreflameStacks.merge(u, 1, (a, b) -> Math.min(6, a + b));
                    dmg += s * 3.0;
                    victim.setFireTicks(Math.max(victim.getFireTicks(), 40));
                }
                case "aha" -> {
                    if (isCrit) {
                        int r = ThreadLocalRandom.current().nextInt(3);
                        if (r == 0) attacker.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, false, false));
                        else if (r == 1) attacker.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 1, false, false));
                        else heal(attacker, 2.0);
                    }
                }
                case "aventurine" -> {
                    if (hits % 4 == 0) {
                        attacker.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 120, 0, false, false));
                    }
                }
                case "hoolay" -> {
                    heal(attacker, 2.0);
                    attacker.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, Math.min(2, hits / 3), false, false));
                }
                case "argenti" -> {
                    if (isCrit) dmg *= 1.25;
                    victim.getWorld().spawnParticle(Particle.CHERRY_LEAVES, victim.getLocation().add(0, 1.2, 0), 5, 0.3, 0.3, 0.3, 0.03);
                }
                case "kingpompom" -> {
                    victim.setVelocity(victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).normalize().multiply(1.1).setY(0.35));
                    victim.getWorld().playSound(victim.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.5f, 1.5f);
                }
                case "yabuli" -> {
                    if (victim.getHealth() / maxHp(victim) > 0.70) dmg *= 1.25;
                }
                case "sukuna" -> applyBleed(attacker, victim, 7.5, 3);
                case "hakari" -> {
                    if (isCrit) {
                        heal(attacker, 3.0);
                        attacker.setFoodLevel(Math.min(20, attacker.getFoodLevel() + 2));
                    }
                }
                case "theworld" -> {
                    if (isBehind(attacker, victim)) dmg *= 1.30;
                }
                case "killerqueen" -> bombMarks.computeIfAbsent(u, k -> new HashSet<>()).add(victim.getUniqueId());
                case "luffy" -> victim.setVelocity(victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).normalize().multiply(1.1).setY(0.42));
                case "lucifero" -> {
                    if (!victim.isOnGround()) victim.setVelocity(victim.getVelocity().setY(-1.2));
                }
                case "zeus" -> {
                    if (ThreadLocalRandom.current().nextInt(100) < 25) {
                        victim.getWorld().strikeLightningEffect(victim.getLocation());
                        dmg += 20.0;
                    }
                }
                case "hades" -> {
                    victim.setFireTicks(Math.max(victim.getFireTicks(), 80));
                    heal(attacker, 1.8);
                }
                case "apollo" -> {
                    if (victim.getLocation().getBlock().getLightFromSky() >= 12) {
                        victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, false, true));
                    }
                }
                case "eskarion" -> {
                    for (LivingEntity other : protection.findHostileTargets(attacker, victim.getLocation(), 3.8, 4)) {
                        if (!other.equals(victim)) {
                            other.setNoDamageTicks(0);
                            other.damage(dmg * 0.60, attacker);
                        }
                    }
                }
                case "veyra" -> heal(attacker, 2.5);
                case "paragon" -> {
                    int idx = cycleIndex.merge(u, 1, (a, b) -> (a + b) % 4);
                    if (idx == 0) victim.setFireTicks(Math.max(victim.getFireTicks(), 60));
                    else if (idx == 1) victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1, false, true));
                    else if (idx == 2) victim.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, victim.getLocation().add(0, 1, 0), 6, 0.2, 0.3, 0.2, 0.04);
                    else dmg += 14.0;
                }
                default -> {}
            }

            event.setDamage(dmg * plugin.getConfig().getDouble("settings.damage-scale", 1.0));
        } finally {
            activeProc.remove(attacker.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIncomingDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        BossWeaponProfile prof = registry.match(p.getInventory().getItemInMainHand());
        if (prof == null) return;

        UUID u = p.getUniqueId();
        long now = System.currentTimeMillis();

        // GER Return to Zero active immunity
        if (damageCancelUntil.getOrDefault(u, 0L) > now) {
            event.setCancelled(true);
            p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 5, 0.3, 0.4, 0.3, 0.02);
            return;
        }

        // Fall damage reduction
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL && (prof.bossId().equals("kestrel") || prof.bossId().equals("dvalin"))) {
            event.setDamage(event.getDamage() * 0.35);
            return;
        }

        // Mahoraga adaptation passive (up to 40%)
        if (prof.bossId().equals("mahoraga")) {
            String src = event.getCause().name();
            if (now > adaptResetMs.getOrDefault(u, 0L) || !src.equals(adaptSource.get(u))) {
                adaptSource.put(u, src);
                adaptCount.put(u, 1);
            } else {
                adaptCount.merge(u, 1, (a, b) -> Math.min(8, a + b));
            }
            adaptResetMs.put(u, now + 10_000L);
            double red = Math.min(0.40, adaptCount.getOrDefault(u, 1) * 0.05);
            event.setDamage(event.getDamage() * (1.0 - red));
        }

        // Dodge / Evasion
        if (event instanceof EntityDamageByEntityEvent ede) {
            if (prof.bossId().equals("d4c") && ThreadLocalRandom.current().nextInt(100) < 10) {
                event.setCancelled(true);
                p.sendActionBar(plugin.color("&bDimension Slip!"));
                return;
            }
            if (prof.bossId().equals("gokuui") && ThreadLocalRandom.current().nextInt(100) < 15) {
                event.setCancelled(true);
                p.sendActionBar(plugin.color("&fUltra Instinct Evade!"));
                return;
            }
            if ((prof.bossId().equals("gojo") || deflectProjUntil.getOrDefault(u, 0L) > now) && ede.getDamager() instanceof Projectile) {
                if (ThreadLocalRandom.current().nextInt(100) < (deflectProjUntil.getOrDefault(u, 0L) > now ? 85 : 25)) {
                    event.setCancelled(true);
                    return;
                }
            }
            if (prof.bossId().equals("madara") && ede.getDamager() instanceof Projectile) {
                event.setDamage(event.getDamage() * 0.70);
            }
            if (prof.bossId().equals("athena") && ede.getDamager() instanceof LivingEntity atk && isInFront(p, atk)) {
                event.setDamage(event.getDamage() * 0.80);
            }
            // Madara Uchiha Reflection active
            if (reflectNextHitUntil.getOrDefault(u, 0L) > now && ede.getDamager() instanceof LivingEntity atk && protection.canTarget(p, atk)) {
                reflectNextHitUntil.remove(u);
                event.setDamage(event.getDamage() * 0.35);
                atk.damage(Math.min(35.0, event.getDamage() * 2.0), p);
                p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation().add(0, 1, 0), 2, 0.3, 0.3, 0.3, 0.0);
                p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.8f);
            }
            // GER passive melee reflection & WoY Calamity counter
            if (ede.getDamager() instanceof LivingEntity atk && protection.canTarget(p, atk)) {
                if (prof.bossId().equals("gerequiem") && activeProc.add(u)) {
                    try { atk.damage(Math.min(16.0, event.getDamage() * 0.35), p); } finally { activeProc.remove(u); }
                } else if (prof.bossId().equals("woy") && activeProc.add(u)) {
                    try {
                        atk.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, false, true));
                        atk.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0, false, true));
                        atk.damage(7.0, p);
                    } finally { activeProc.remove(u); }
                }
            }
        }

        // Aizen Kyoka Mirage brief invis flicker on low HP
        if (prof.bossId().equals("aizen") && (p.getHealth() - event.getFinalDamage()) < maxHp(p) * 0.35
                && now - lastInvisFlicker.getOrDefault(u, 0L) > 15_000L) {
            lastInvisFlicker.put(u, now);
            p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 40, 0, false, false));
            p.sendActionBar(plugin.color("&bKyoka Mirage!"));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        Player killer = dead.getKiller();
        if (killer == null) return;
        Set<UUID> marks = riptideMarks.get(killer.getUniqueId());
        if (marks != null && marks.remove(dead.getUniqueId())) {
            dead.getWorld().spawnParticle(Particle.SPLASH, dead.getLocation().add(0, 1, 0), 20, 0.8, 0.6, 0.8, 0.1);
            dead.getWorld().playSound(dead.getLocation(), Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 0.7f, 1.3f);
            for (LivingEntity e : protection.findHostileTargets(killer, dead.getLocation(), 5.0, 6)) {
                e.setNoDamageTicks(0);
                e.damage(26.0, killer);
            }
        }
    }

    private void applyBleed(Player attacker, LivingEntity target, double dmg, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!target.isValid() || target.isDead() || !protection.canTarget(attacker, target)) return;
                target.getWorld().spawnParticle(Particle.DUST, target.getLocation().add(0, 1.0, 0), 4, 0.25, 0.3, 0.25, 0.0,
                        new Particle.DustOptions(Color.fromRGB(200, 20, 30), 1.0f));
                target.setNoDamageTicks(0);
                target.damage(dmg, attacker);
            }, i * 15L);
        }
    }

    private boolean isBehind(Player attacker, LivingEntity victim) {
        Vector toAtk = attacker.getLocation().toVector().subtract(victim.getLocation().toVector()).setY(0);
        Vector vLook = victim.getLocation().getDirection().setY(0);
        if (toAtk.lengthSquared() < 0.01 || vLook.lengthSquared() < 0.01) return false;
        return toAtk.normalize().dot(vLook.normalize()) < -0.35;
    }

    private boolean isInFront(Player defender, LivingEntity atk) {
        Vector toAtk = atk.getLocation().toVector().subtract(defender.getLocation().toVector()).setY(0);
        Vector look = defender.getLocation().getDirection().setY(0);
        if (toAtk.lengthSquared() < 0.01 || look.lengthSquared() < 0.01) return false;
        return toAtk.normalize().dot(look.normalize()) > 0.35;
    }

    private static void heal(Player p, double amount) {
        double max = maxHp(p);
        p.setHealth(Math.min(max, p.getHealth() + amount));
    }

    private static double maxHp(LivingEntity e) {
        var a = e.getAttribute(Attribute.MAX_HEALTH);
        return a != null ? a.getValue() : 20.0;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID u = event.getPlayer().getUniqueId();
        hitCounter.remove(u);
        resolveStacks.remove(u);
        coreflameStacks.remove(u);
        cycleIndex.remove(u);
        adaptCount.remove(u);
        adaptResetMs.remove(u);
        adaptSource.remove(u);
        lastInvisFlicker.remove(u);
        damageCancelUntil.remove(u);
        reflectNextHitUntil.remove(u);
        deflectProjUntil.remove(u);
        nextHitBoostUntil.remove(u);
        stormyEyeUntil.remove(u);
        delusionUntil.remove(u);
        riptideMarks.remove(u);
        bombMarks.remove(u);
        activeProc.remove(u);
    }
}
