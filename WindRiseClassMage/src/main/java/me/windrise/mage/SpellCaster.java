package me.windrise.mage;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class SpellCaster {

    private final ClassMagePlugin plugin;
    private final Map<UUID, Map<Integer, Long>> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> castXpCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> castCounters = new ConcurrentHashMap<>();

    public SpellCaster(ClassMagePlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isValidTarget(Player caster, Entity e) {
        if (!(e instanceof LivingEntity le)) return false;
        if (le.isDead() || e.equals(caster)) return false;
        if (e instanceof ArmorStand || e instanceof Villager) return false;
        if (e instanceof Tameable t && t.isTamed()) return false;
        if (e instanceof Player) {
            return plugin.getConfig().getBoolean("allow-pvp-spells", false);
        }
        return e instanceof Enemy || plugin.perks().isBossEntity(le);
    }

    public double remainingCooldown(UUID id, int spellIndex) {
        Map<Integer, Long> map = cooldowns.get(id);
        if (map == null) return 0.0;
        long ready = map.getOrDefault(spellIndex, 0L);
        long diff = ready - System.currentTimeMillis();
        return diff > 0 ? diff / 1000.0 : 0.0;
    }

    public double effectiveManaCost(MageClass mc, int lvl, MageSpell spell) {
        double globalMult = plugin.getConfig().getDouble("mana-cost-multiplier", 0.50);
        return Math.max(1.0, Math.round(spell.manaCost() * globalMult * plugin.perks().manaCostMultiplier(mc, lvl) * 10.0) / 10.0);
    }

    public double effectiveCooldown(MageClass mc, int lvl, MageSpell spell) {
        return Math.max(0.5, spell.cooldownSeconds() * plugin.perks().cooldownMultiplier(mc, lvl));
    }

    public void castActiveSpell(Player player) {
        UUID id = player.getUniqueId();
        MageClass mc = plugin.data().getClass(id);
        if (mc == null) {
            player.sendMessage("§cPick a Mage class first with §e/mage§c!");
            return;
        }
        int lvl = plugin.data().getLevel(id);
        MageSpell spell = plugin.data().getActiveSpell(id);
        if (spell == null) return;

        if (spell.type().isOffensive() && plugin.mana().isInSafeZone(player.getLocation())) {
            player.sendMessage("§cYou cannot cast offensive spells inside a Safe Zone.");
            return;
        }

        boolean adminSpam = plugin.getConfig().getBoolean("admin-spam-skills", true)
                && (player.isOp() || player.hasPermission("classmage.admin"));

        int idx = plugin.data().getSpellIndex(id);
        double cdLeft = remainingCooldown(id, idx);
        if (!adminSpam && cdLeft > 0) {
            player.sendActionBar(net.kyori.adventure.text.Component.text(
                    "§c" + spell.name() + " on cooldown (" + String.format("%.1f", cdLeft) + "s)"));
            return;
        }

        double cost = effectiveManaCost(mc, lvl, spell);
        if (!adminSpam && !plugin.mana().consumeMana(player, cost)) {
            player.sendActionBar(net.kyori.adventure.text.Component.text(
                    "§cNot enough mana! Need §b" + (int) Math.ceil(cost) + "§c mana."));
            return;
        }

        // Arcane Lv45: 20% refund 50% mana
        if (!adminSpam && plugin.perks().enabled() && mc == MageClass.ARCANE && lvl >= 45
                && ThreadLocalRandom.current().nextDouble() < 0.20) {
            plugin.mana().addMana(player, cost * 0.50);
            player.sendActionBar(net.kyori.adventure.text.Component.text("§d✦ Archmage Mastery: 50% mana refunded!"));
        }

        // Chrono Lv45: brief Speed II on cast
        if (plugin.perks().enabled() && mc == MageClass.CHRONO && lvl >= 45) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, true, false, true));
        }

        // Void Lv45: every 4th cast deals +45% burst damage
        int castCount = castCounters.merge(id, 1, Integer::sum);
        boolean voidEmpowered = plugin.perks().enabled() && mc == MageClass.VOID && lvl >= 45 && (castCount % 4 == 0);
        if (voidEmpowered) {
            player.sendActionBar(net.kyori.adventure.text.Component.text("§5✦ ABYSSAL HUNGER! +45% Void Damage!"));
        }

        if (!adminSpam) {
            double cdMs = effectiveCooldown(mc, lvl, spell) * 1000.0;
            cooldowns.computeIfAbsent(id, k -> new ConcurrentHashMap<>()).put(idx, System.currentTimeMillis() + (long) cdMs);
        }

        double basePower = spell.power()
                * (1.0 + lvl * 0.025)
                * plugin.getConfig().getDouble("damage-multiplier", 1.0)
                * (voidEmpowered ? 1.45 : 1.0);

        player.playSound(player.getLocation(), mc.sound, 0.9f, 1.1f);
        executeSpell(player, mc, lvl, spell, basePower);

        // Celestial Lv45: 15% free Starbolt meteor on offensive cast
        if (plugin.perks().enabled() && mc == MageClass.CELESTIAL && lvl >= 45 && spell.type().isOffensive()
                && ThreadLocalRandom.current().nextDouble() < 0.15) {
            Location target = aimLocation(player, 24);
            dropMeteor(player, mc, lvl, target, basePower * 0.65, "smite", 4.0);
        }

        // Cast XP
        long now = System.currentTimeMillis();
        long xpCd = plugin.getConfig().getInt("xp.spell-cast-cooldown-seconds", 4) * 1000L;
        if (now - castXpCooldown.getOrDefault(id, 0L) >= xpCd) {
            castXpCooldown.put(id, now);
            plugin.data().addXp(player, plugin.getConfig().getInt("xp.spell-cast", 6));
        }
    }

    private void executeSpell(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        switch (spell.type()) {
            case BOLT -> castBolt(p, mc, lvl, spell, power);
            case BURST -> castBurst(p, mc, lvl, spell, power);
            case HEAL -> castHeal(p, mc, lvl, spell, power);
            case BUFF -> castBuff(p, mc, lvl, spell);
            case DASH -> castDash(p, mc, lvl, spell, power);
            case BEAM -> castBeam(p, mc, lvl, spell, power);
            case PULL -> castPull(p, mc, lvl, spell, power);
            case METEOR -> dropMeteor(p, mc, lvl, aimLocation(p, spell.range()), power, spell.effectTag(), 5.5);
            case CHAIN -> castChain(p, mc, lvl, spell, power);
            case DOMAIN -> castDomain(p, mc, lvl, spell, power);
        }
    }

    private Location aimLocation(Player p, double range) {
        RayTraceResult hit = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getEyeLocation().getDirection(), range, FluidCollisionMode.NEVER, true);
        if (hit != null && hit.getHitPosition() != null) {
            return hit.getHitPosition().toLocation(p.getWorld());
        }
        return p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(range * 0.75));
    }

    private void damageTarget(Player caster, MageClass mc, int lvl, LivingEntity target, double rawPower, String tag) {
        if (!isValidTarget(caster, target)) return;
        double mult = plugin.perks().damageMultiplier(caster, mc, lvl, target);
        double finalDmg = Math.max(1.0, rawPower * mult);
        target.setNoDamageTicks(0);
        target.damage(finalDmg, caster);
        applyTagEffects(caster, target, tag, finalDmg);
        plugin.perks().applyOnHitPerks(caster, mc, lvl, target, finalDmg);
    }

    private void applyTagEffects(Player caster, LivingEntity target, String tag, double dealt) {
        if (tag == null || tag.isEmpty()) return;
        if (tag.contains("burn")) target.setFireTicks(Math.max(target.getFireTicks(), 80));
        if (tag.contains("slow")) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 70, 1));
        if (tag.contains("freeze")) target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 90, 3));
        if (tag.contains("weak")) target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 90, 1));
        if (tag.contains("poison")) target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1));
        if (tag.contains("wither")) target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
        if (tag.contains("lightning")) target.getWorld().strikeLightningEffect(target.getLocation());
        if (tag.contains("knock")) {
            Vector dir = target.getLocation().toVector().subtract(caster.getLocation().toVector()).normalize();
            dir.setY(0.35);
            target.setVelocity(target.getVelocity().add(dir.multiply(0.9)));
        }
        if (tag.contains("launch")) {
            target.setVelocity(target.getVelocity().add(new Vector(0, 0.72, 0)));
        }
        if (tag.contains("lifesteal") || tag.contains("heal")) {
            plugin.perks().healPlayer(caster, Math.max(1.0, dealt * 0.12));
        }
    }

    private void castBolt(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        World w = p.getWorld();
        Location loc = p.getEyeLocation();
        Vector step = loc.getDirection().normalize().multiply(0.85);
        int maxSteps = (int) Math.ceil(spell.range() / 0.85);
        for (int i = 0; i < maxSteps; i++) {
            loc.add(step);
            w.spawnParticle(mc.particle, loc, 3, 0.08, 0.08, 0.08, 0.01);
            if (!loc.getBlock().isPassable()) {
                w.spawnParticle(mc.particle, loc, 18, 0.35, 0.35, 0.35, 0.06);
                break;
            }
            boolean hitAny = false;
            for (Entity e : w.getNearbyEntities(loc, 1.3, 1.3, 1.3)) {
                if (isValidTarget(p, e) && e instanceof LivingEntity le) {
                    damageTarget(p, mc, lvl, le, power, spell.effectTag());
                    w.spawnParticle(mc.particle, le.getLocation().add(0, 1, 0), 22, 0.4, 0.5, 0.4, 0.08);
                    hitAny = true;
                    break;
                }
            }
            if (hitAny) break;
        }
    }

    private void castBeam(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        World w = p.getWorld();
        Location loc = p.getEyeLocation();
        Vector step = loc.getDirection().normalize().multiply(0.75);
        int maxSteps = (int) Math.ceil(spell.range() / 0.75);
        Set<UUID> hit = new HashSet<>();
        for (int i = 0; i < maxSteps; i++) {
            loc.add(step);
            w.spawnParticle(mc.particle, loc, 4, 0.06, 0.06, 0.06, 0.0);
            if (!loc.getBlock().isPassable()) break;
            for (Entity e : w.getNearbyEntities(loc, 1.4, 1.5, 1.4)) {
                if (isValidTarget(p, e) && e instanceof LivingEntity le && hit.add(le.getUniqueId())) {
                    damageTarget(p, mc, lvl, le, power, spell.effectTag());
                    w.spawnParticle(mc.particle, le.getLocation().add(0, 1, 0), 18, 0.3, 0.5, 0.3, 0.08);
                }
            }
        }
    }

    private void castBurst(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        Location center = p.getLocation().add(0, 1, 0);
        World w = p.getWorld();
        double r = spell.range();
        for (int a = 0; a < 36; a++) {
            double ang = (2 * Math.PI * a) / 36.0;
            Location ring = center.clone().add(Math.cos(ang) * r, 0.2, Math.sin(ang) * r);
            w.spawnParticle(mc.particle, ring, 3, 0.2, 0.3, 0.2, 0.04);
        }
        w.spawnParticle(mc.particle, center, 45, r * 0.4, 0.6, r * 0.4, 0.12);
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.75f, 1.3f);
        for (Entity e : w.getNearbyEntities(center, r, 4.5, r)) {
            if (isValidTarget(p, e) && e instanceof LivingEntity le) {
                damageTarget(p, mc, lvl, le, power, spell.effectTag());
            }
        }
        if (spell.effectTag().contains("heal")) {
            plugin.perks().healPlayer(p, 6.0 * plugin.perks().healMultiplier(mc, lvl));
        }
    }

    private void castHeal(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        double amount = spell.power() * (1.0 + lvl * 0.02) * plugin.perks().healMultiplier(mc, lvl);
        double radius = spell.range() + plugin.perks().healRadiusBonus(mc, lvl);
        plugin.perks().healPlayer(p, amount);
        cleanseAndRegen(p, spell.effectTag());
        p.getWorld().spawnParticle(mc.particle, p.getLocation().add(0, 1, 0), 30, 0.8, 0.7, 0.8, 0.06);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.25f);
        for (Entity e : p.getNearbyEntities(radius, 5, radius)) {
            if (e instanceof Player ally && !ally.equals(p)) {
                plugin.perks().healPlayer(ally, amount * 0.85);
                cleanseAndRegen(ally, spell.effectTag());
                ally.getWorld().spawnParticle(mc.particle, ally.getLocation().add(0, 1, 0), 20, 0.6, 0.6, 0.6, 0.05);
            }
        }
    }

    private void cleanseAndRegen(Player p, String tag) {
        if (tag.contains("cleanse")) {
            p.removePotionEffect(PotionEffectType.POISON);
            p.removePotionEffect(PotionEffectType.WITHER);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            p.removePotionEffect(PotionEffectType.WEAKNESS);
            p.removePotionEffect(PotionEffectType.BLINDNESS);
            p.setFireTicks(0);
        }
        if (tag.contains("regen")) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 160, 1));
        }
    }

    private void castBuff(Player p, MageClass mc, int lvl, MageSpell spell) {
        String tag = spell.effectTag();
        List<Player> targets = new ArrayList<>();
        targets.add(p);
        double radius = spell.range() + plugin.perks().healRadiusBonus(mc, lvl);
        if (radius > 4) {
            for (Entity e : p.getNearbyEntities(radius, 5, radius)) {
                if (e instanceof Player ally && !ally.equals(p)) targets.add(ally);
            }
        }
        for (Player t : targets) {
            switch (tag) {
                case "stone_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 240, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 240, 1));
                }
                case "titan_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 320, 2));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 320, 3));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 240, 0));
                }
                case "holy_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 260, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 220, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 260, 2));
                }
                case "nature_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 300, 2));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 260, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 300, 2));
                }
                case "arcane_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 260, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 240, 1));
                    plugin.mana().addMana(t, 45);
                }
                case "blood_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 220, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 220, 1));
                }
                case "chrono_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 260, 1));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 260, 2));
                }
                case "wind_buff" -> {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 260, 2));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 260, 1));
                }
                default -> t.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 200, 0));
            }
            t.getWorld().spawnParticle(mc.particle, t.getLocation().add(0, 1, 0), 22, 0.5, 0.7, 0.5, 0.06);
        }
    }

    private void castDash(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        Location start = p.getLocation();
        Vector dir = p.getEyeLocation().getDirection().normalize();
        double dist = Math.min(spell.range(), 14.0);
        Location dest = start.clone();
        Set<UUID> hit = new HashSet<>();
        for (double d = 0.8; d <= dist; d += 0.8) {
            Location next = start.clone().add(dir.clone().multiply(d));
            if (!next.getBlock().isPassable() || !next.clone().add(0, 1, 0).getBlock().isPassable()) break;
            dest = next;
            p.getWorld().spawnParticle(mc.particle, next.clone().add(0, 0.9, 0), 6, 0.25, 0.35, 0.25, 0.03);
            for (Entity e : p.getWorld().getNearbyEntities(next, 2.2, 2.0, 2.2)) {
                if (isValidTarget(p, e) && e instanceof LivingEntity le && hit.add(le.getUniqueId())) {
                    damageTarget(p, mc, lvl, le, power, spell.effectTag());
                }
            }
        }
        dest.setYaw(start.getYaw());
        dest.setPitch(start.getPitch());
        p.teleport(dest);
        p.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.85f, 1.3f);
    }

    private void castPull(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        Location center = aimLocation(p, spell.range());
        World w = p.getWorld();
        double radius = 9.0;
        w.spawnParticle(mc.particle, center.clone().add(0, 1, 0), 60, 2.5, 1.0, 2.5, 0.12);
        w.playSound(center, Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 0.6f);
        for (Entity e : w.getNearbyEntities(center, radius, 6.0, radius)) {
            if (isValidTarget(p, e) && e instanceof LivingEntity le) {
                Vector pull = center.toVector().subtract(le.getLocation().toVector());
                if (pull.lengthSquared() > 0.2) {
                    pull.normalize().multiply(1.35).setY(0.35);
                    le.setVelocity(pull);
                }
                damageTarget(p, mc, lvl, le, power, spell.effectTag());
            }
        }
    }

    private void dropMeteor(Player p, MageClass mc, int lvl, Location target, double power, String tag, double radius) {
        World w = target.getWorld();
        if (w == null) return;
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (ticks < 10) {
                    Location sky = target.clone().add(0, 12 - ticks * 1.2, 0);
                    w.spawnParticle(mc.particle, sky, 16, 0.6, 0.6, 0.6, 0.06);
                    ticks += 2;
                    return;
                }
                w.spawnParticle(mc.particle, target.clone().add(0, 0.5, 0), 80, radius * 0.45, 0.8, radius * 0.45, 0.18);
                w.playSound(target, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.85f);
                for (Entity e : w.getNearbyEntities(target, radius, 5.0, radius)) {
                    if (isValidTarget(p, e) && e instanceof LivingEntity le) {
                        damageTarget(p, mc, lvl, le, power, tag);
                    }
                }
                cancel();
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void castChain(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        World w = p.getWorld();
        RayTraceResult hit = w.rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), spell.range(), 1.5,
                e -> isValidTarget(p, e));
        LivingEntity current = (hit != null && hit.getHitEntity() instanceof LivingEntity le) ? le : null;
        if (current == null) {
            for (Entity e : p.getNearbyEntities(spell.range() * 0.6, 5, spell.range() * 0.6)) {
                if (isValidTarget(p, e) && e instanceof LivingEntity le) {
                    current = le;
                    break;
                }
            }
        }
        if (current == null) return;

        Set<UUID> visited = new HashSet<>();
        Location prevLoc = p.getEyeLocation();
        double dmg = power;
        for (int jump = 0; jump < 5 && current != null; jump++) {
            visited.add(current.getUniqueId());
            drawLine(prevLoc, current.getLocation().add(0, 1, 0), mc.particle);
            damageTarget(p, mc, lvl, current, dmg, spell.effectTag());
            prevLoc = current.getLocation().add(0, 1, 0);
            dmg *= 0.88;

            LivingEntity next = null;
            double bestDist = 100.0;
            for (Entity e : w.getNearbyEntities(prevLoc, 10, 6, 10)) {
                if (!visited.contains(e.getUniqueId()) && isValidTarget(p, e) && e instanceof LivingEntity le) {
                    double d = le.getLocation().distanceSquared(prevLoc);
                    if (d < bestDist) {
                        bestDist = d;
                        next = le;
                    }
                }
            }
            current = next;
        }
    }

    private void drawLine(Location a, Location b, Particle particle) {
        Vector diff = b.toVector().subtract(a.toVector());
        double len = diff.length();
        if (len < 0.2) return;
        Vector step = diff.normalize().multiply(0.5);
        Location cur = a.clone();
        for (double d = 0; d <= len; d += 0.5) {
            a.getWorld().spawnParticle(particle, cur, 2, 0.05, 0.05, 0.05, 0.0);
            cur.add(step);
        }
    }

    private void castDomain(Player p, MageClass mc, int lvl, MageSpell spell, double power) {
        Location center = p.getLocation().clone();
        World w = center.getWorld();
        if (w == null) return;
        double radius = spell.range();
        boolean allyHeal = spell.effectTag().contains("ally_heal");
        boolean pullTick = spell.effectTag().contains("pull_tick");

        new BukkitRunnable() {
            int pulses = 0;

            @Override
            public void run() {
                if (pulses >= 6 || !p.isOnline()) {
                    cancel();
                    return;
                }
                pulses++;
                for (int a = 0; a < 28; a++) {
                    double ang = (2 * Math.PI * a) / 28.0;
                    Location ring = center.clone().add(Math.cos(ang) * radius, 0.35, Math.sin(ang) * radius);
                    w.spawnParticle(mc.particle, ring, 2, 0.15, 0.2, 0.15, 0.02);
                }
                if (allyHeal) {
                    double healAmt = power * plugin.perks().healMultiplier(mc, lvl);
                    for (Entity e : w.getNearbyEntities(center, radius + plugin.perks().healRadiusBonus(mc, lvl), 5, radius + plugin.perks().healRadiusBonus(mc, lvl))) {
                        if (e instanceof Player ally) {
                            plugin.perks().healPlayer(ally, healAmt * 0.5);
                            ally.getWorld().spawnParticle(mc.particle, ally.getLocation().add(0, 1, 0), 8, 0.3, 0.4, 0.3, 0.03);
                        }
                    }
                } else {
                    for (Entity e : w.getNearbyEntities(center, radius, 5, radius)) {
                        if (isValidTarget(p, e) && e instanceof LivingEntity le) {
                            if (pullTick) {
                                Vector pull = center.toVector().subtract(le.getLocation().toVector());
                                if (pull.lengthSquared() > 0.3) {
                                    le.setVelocity(pull.normalize().multiply(0.55).setY(0.15));
                                }
                            }
                            damageTarget(p, mc, lvl, le, power, spell.effectTag());
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    public void cleanup(UUID id) {
        cooldowns.remove(id);
        castXpCooldown.remove(id);
        castCounters.remove(id);
    }
}
