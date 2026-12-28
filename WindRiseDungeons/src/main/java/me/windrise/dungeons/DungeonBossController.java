package me.windrise.dungeons;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class DungeonBossController {
    private static final double VANILLA_MAX_HP = 1024.0;
    private static final EnumSet<EntityType> FORBIDDEN = EnumSet.of(EntityType.CREEPER, EntityType.GHAST, EntityType.RAVAGER);

    public static final class OpBossState {
        public final UUID entityId;
        public final String title;
        public final double effectiveMaxHp;
        public final double damageMitigation; // multiplies incoming damage when effectiveMaxHp > 1024
        public final BossBar bar;
        public int phase = 1;
        public int tickCounter = 0;
        public int shieldTicks = 0;

        OpBossState(UUID entityId, String title, double effectiveMaxHp, double damageMitigation, BossBar bar) {
            this.entityId = entityId;
            this.title = title;
            this.effectiveMaxHp = effectiveMaxHp;
            this.damageMitigation = damageMitigation;
            this.bar = bar;
        }
    }

    private final DungeonsPlugin plugin;
    private final NamespacedKey mobKey;
    private final NamespacedKey runKey;
    private final NamespacedKey bossKey;
    private final NamespacedKey miniBossKey;

    public DungeonBossController(DungeonsPlugin plugin) {
        this.plugin = plugin;
        this.mobKey = new NamespacedKey(plugin, "dungeon_mob");
        this.runKey = new NamespacedKey(plugin, "dungeon_run_id");
        this.bossKey = new NamespacedKey(plugin, "dungeon_op_boss");
        this.miniBossKey = new NamespacedKey(plugin, "dungeon_miniboss");
    }

    public boolean isDungeonMob(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(mobKey, PersistentDataType.BYTE);
    }

    public String getRunId(Entity entity) {
        return entity == null ? null : entity.getPersistentDataContainer().get(runKey, PersistentDataType.STRING);
    }

    public boolean isOpBoss(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE);
    }

    public boolean isMiniBoss(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(miniBossKey, PersistentDataType.BYTE);
    }

    public LivingEntity spawnRegularMob(Location loc, String runId, int floor, int partySize) {
        List<EntityType> pool = mobPoolForFloor(floor);
        EntityType type = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        if (FORBIDDEN.contains(type)) type = EntityType.ZOMBIE;

        Entity ent = loc.getWorld().spawnEntity(loc, type);
        if (!(ent instanceof LivingEntity mob)) {
            ent.remove();
            return null;
        }

        tagBase(mob, runId);
        double hpMult = 1.0
                + plugin.getConfig().getDouble("scaling.hp-per-floor", 0.05) * Math.max(0, floor - 1)
                + plugin.getConfig().getDouble("scaling.hp-per-extra-player", 0.18) * Math.max(0, partySize - 1);
        hpMult = Math.min(5.0, hpMult);

        double dmgMult = 1.0
                + plugin.getConfig().getDouble("scaling.dmg-per-floor", 0.02) * Math.max(0, floor - 1)
                + 0.05 * Math.max(0, partySize - 1);
        dmgMult = Math.min(plugin.getConfig().getDouble("scaling.dmg-max-mult", 2.5), dmgMult);

        scaleAttributes(mob, hpMult, dmgMult, true);
        applyArmorAndBuffs(mob, floor);
        zeroDrops(mob);
        return mob;
    }

    public OpBossState spawnMiniBoss(Location loc, String runId, int floor, int partySize, DungeonTheme theme) {
        Entity spawned = loc.getWorld().spawnEntity(loc, EntityType.WITHER_SKELETON);
        if (!(spawned instanceof LivingEntity boss)) {
            spawned.remove();
            return null;
        }
        tagBase(boss, runId);
        boss.getPersistentDataContainer().set(miniBossKey, PersistentDataType.BYTE, (byte) 1);

        String title = "&6&lFloor " + floor + " Guardian";
        boss.customName(plugin.color(title));
        boss.setCustomNameVisible(true);

        double effectiveHp = Math.min(VANILLA_MAX_HP, 110.0 + floor * 8.0 + (partySize - 1) * 30.0);
        setMaxHealth(boss, effectiveHp);
        setAttackDamage(boss, Math.min(13.0, 5.0 + floor * 0.10));
        setAttribute(boss, Attribute.KNOCKBACK_RESISTANCE, 0.5);
        setAttribute(boss, Attribute.SCALE, 1.2);
        equipBossArmor(boss, floor >= 30, Math.max(1, floor / 25));
        zeroDrops(boss);

        BossBar bar = BossBar.bossBar(
                plugin.color(title + " &7| &e" + formatHp(effectiveHp) + "/" + formatHp(effectiveHp) + " HP"),
                1.0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_6
        );
        return new OpBossState(boss.getUniqueId(), title, effectiveHp, 1.0, bar);
    }

    public OpBossState spawnOpBoss(Location loc, String runId, int floor, int partySize, DungeonTheme theme) {
        Entity spawned = loc.getWorld().spawnEntity(loc, EntityType.ZOMBIE);
        if (!(spawned instanceof Zombie boss)) {
            spawned.remove();
            return null;
        }
        boss.setBaby(false);
        tagBase(boss, runId);
        boss.getPersistentDataContainer().set(bossKey, PersistentDataType.BYTE, (byte) 1);

        int opEvery = Math.max(1, plugin.getConfig().getInt("scaling.op-boss-every", 50));
        int tier = Math.max(1, floor / opEvery);
        String rawTitle = "&4&l" + theme.getSovereignTitle() + " &c(Floor " + floor + ")";
        boss.customName(plugin.color(rawTitle));
        boss.setCustomNameVisible(true);

        double baseEff = plugin.getConfig().getDouble("scaling.op-boss-base-effective-hp", 500.0);
        double per50 = plugin.getConfig().getDouble("scaling.op-boss-hp-per-50-floors", 450.0);
        double effectiveHp = (baseEff + (tier - 1) * per50) * (1.0 + 0.22 * Math.max(0, partySize - 1));

        double realHp = Math.min(VANILLA_MAX_HP, effectiveHp);
        double mitigation = effectiveHp > VANILLA_MAX_HP ? (VANILLA_MAX_HP / effectiveHp) : 1.0;
        setMaxHealth(boss, realHp);
        setAttackDamage(boss, Math.min(18.0, 6.0 + tier * 2.2));
        setAttribute(boss, Attribute.KNOCKBACK_RESISTANCE, 0.85);
        setAttribute(boss, Attribute.SCALE, Math.min(1.75, 1.35 + (tier - 1) * 0.10));
        equipBossArmor(boss, true, tier);
        boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 3600, Math.min(2, tier / 2), false, false));
        boss.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 3600, 0, false, false));
        zeroDrops(boss);

        BossBar bar = BossBar.bossBar(
                plugin.color(rawTitle + " &7| &c" + formatHp(effectiveHp) + "/" + formatHp(effectiveHp) + " HP"),
                1.0f, BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_12
        );
        return new OpBossState(boss.getUniqueId(), rawTitle, effectiveHp, mitigation, bar);
    }

    public void tickOpBoss(OpBossState state, ChamberGenerator.ChamberGeometry geom,
                           List<Player> players, String runId, Set<UUID> runMobs, int floor, int partySize) {
        Entity ent = Bukkit.getEntity(state.entityId);
        if (!(ent instanceof LivingEntity boss) || !boss.isValid() || boss.isDead()) {
            return;
        }
        AttributeInstance maxAttr = boss.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxAttr != null ? maxAttr.getValue() : 1.0;
        double pct = Math.max(0.0, Math.min(1.0, boss.getHealth() / Math.max(1.0, maxHp)));
        long effCur = Math.max(0L, Math.round(pct * state.effectiveMaxHp));
        state.bar.progress((float) pct);

        // Ensure boss actively hunts players across the large chamber
        Player nearest = findNearestPlayer(boss, players);
        if (boss instanceof Mob mob && nearest != null && (mob.getTarget() == null || !mob.getTarget().isValid())) {
            mob.setTarget(nearest);
        }

        if (isMiniBoss(boss)) {
            state.bar.name(plugin.color(state.title + " &7| &e" + formatHp(effCur) + "/" + formatHp(state.effectiveMaxHp) + " HP"));
            state.tickCounter++;
            if (state.tickCounter % 16 == 0 && !players.isEmpty()) {
                shockwave(boss, players, geom.theme().getParticle(), 6.5, Math.min(10.0, 3.0 + floor * 0.05));
            }
            return;
        }

        // OP Sovereign 3-Phase Logic
        state.tickCounter++;
        if (state.shieldTicks > 0) {
            state.shieldTicks--;
            boss.getWorld().spawnParticle(Particle.END_ROD, boss.getLocation().add(0, 1.5, 0), 10, 0.8, 1.0, 0.8, 0.02);
        }

        // Dynamic live effective HP + phase + shield indicator
        String phaseTag = state.shieldTicks > 0
                ? " &5[P" + state.phase + " SHIELD]"
                : (state.phase == 3 ? " &4[ENRAGED]" : (state.phase == 2 ? " &d[P2]" : ""));
        state.bar.name(plugin.color(state.title + " &7| &c" + formatHp(effCur) + "/" + formatHp(state.effectiveMaxHp) + " HP" + phaseTag));

        // Phase 2 at 60% HP: Royal Guard summons + Arcane Shield
        if (state.phase == 1 && pct <= 0.60) {
            state.phase = 2;
            state.shieldTicks = 10; // 5 seconds (ticked every 10 ticks)
            for (Player p : players) {
                p.sendMessage(plugin.color("&5&l[BOSS PHASE 2] &d" + state.title + " &dsummons Royal Guards and raises an Arcane Shield!"));
                p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.9f, 0.8f);
            }
            for (int i = 0; i < Math.min(3, 1 + partySize); i++) {
                Location s = geom.mobSpawns().get(i % geom.mobSpawns().size());
                LivingEntity guard = spawnRegularMob(s, runId, floor, partySize);
                if (guard != null) runMobs.add(guard.getUniqueId());
            }
        }

        // Phase 3 at 25% HP: Enrage + Cataclysm
        if (state.phase == 2 && pct <= 0.25) {
            state.phase = 3;
            boss.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 20 * 300, 0, false, false));
            boss.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 300, 1, false, false));
            for (Player p : players) {
                p.sendMessage(plugin.color("&4&l[BOSS ENRAGED] &c" + state.title + " &centered FINAL PHASE!"));
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.6f);
            }
        }

        // Shadow Lunge toward distant players across the 61x61 cathedral (every 6s)
        if (state.tickCounter % 12 == 0 && nearest != null && boss.getLocation().distanceSquared(nearest.getLocation()) > 100.0) {
            Vector leap = nearest.getLocation().toVector().subtract(boss.getLocation().toVector()).normalize().multiply(1.35);
            leap.setY(0.45);
            boss.getWorld().spawnParticle(Particle.REVERSE_PORTAL, boss.getLocation().add(0, 1.0, 0), 25, 0.6, 0.8, 0.6, 0.1);
            boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.9f, 0.7f);
            boss.setVelocity(leap);
        }

        // Phase attacks (every 10 ticks = 0.5s)
        int slamEvery = state.phase == 3 ? 12 : 16;
        if (state.tickCounter % slamEvery == 0 && !players.isEmpty()) {
            double dmg = Math.min(14.0, 4.5 + (floor / 50.0) * 2.2);
            shockwave(boss, players, geom.theme().getParticle(), 9.0, dmg);
        }
        int boltEvery = state.phase == 3 ? 16 : 24;
        if (state.tickCounter % boltEvery == 0 && !players.isEmpty()) {
            Player target = players.get(ThreadLocalRandom.current().nextInt(players.size()));
            Location strike = target.getLocation();
            strike.getWorld().strikeLightningEffect(strike);
            target.playSound(strike, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f, 1.1f);
            target.damage(Math.min(11.0, 3.5 + (floor / 50.0) * 1.6), boss);
        }
    }

    private Player findNearestPlayer(LivingEntity boss, List<Player> players) {
        Player best = null;
        double bestSq = Double.MAX_VALUE;
        Location bLoc = boss.getLocation();
        for (Player p : players) {
            if (!p.isOnline() || p.isDead() || !p.getWorld().equals(bLoc.getWorld())) continue;
            double dSq = p.getLocation().distanceSquared(bLoc);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private void shockwave(LivingEntity boss, List<Player> players, Particle particle, double radius, double dmg) {
        Location center = boss.getLocation();
        World w = center.getWorld();
        for (int i = 0; i < 28; i++) {
            double angle = (Math.PI * 2.0 * i) / 28.0;
            double px = center.getX() + Math.cos(angle) * radius * 0.65;
            double pz = center.getZ() + Math.sin(angle) * radius * 0.65;
            w.spawnParticle(particle, px, center.getY() + 0.5, pz, 2, 0.1, 0.1, 0.1, 0.02);
        }
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.1f);
        double rSq = radius * radius;
        for (Player p : players) {
            if (p.getWorld().equals(w) && p.getLocation().distanceSquared(center) <= rSq) {
                Vector push = p.getLocation().toVector().subtract(center.toVector()).setY(0.45);
                if (push.lengthSquared() > 0.01) push.normalize().multiply(0.85);
                p.setVelocity(push);
                p.damage(dmg, boss);
            }
        }
    }

    public ItemStack createCompatibleBossCore(int amount) {
        ItemStack core = new ItemStack(Material.NETHER_STAR, Math.max(1, amount));
        var meta = core.getItemMeta();
        if (meta != null) {
            meta.displayName(plugin.color("&bBoss Core").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            NamespacedKey windriseKey = NamespacedKey.fromString("windrisegear:item");
            if (windriseKey != null) {
                meta.getPersistentDataContainer().set(windriseKey, PersistentDataType.STRING, "core");
            }
            core.setItemMeta(meta);
        }
        return core;
    }

    public String formatHp(double value) {
        return String.format(Locale.US, "%,d", Math.round(value));
    }

    private void tagBase(LivingEntity mob, String runId) {
        mob.getPersistentDataContainer().set(mobKey, PersistentDataType.BYTE, (byte) 1);
        mob.getPersistentDataContainer().set(runKey, PersistentDataType.STRING, runId);
        mob.setRemoveWhenFarAway(false);
        setAttribute(mob, Attribute.FOLLOW_RANGE, 80.0);
        if (mob instanceof Zombie z) z.setShouldBurnInDay(false);
        else if (mob instanceof AbstractSkeleton s) s.setShouldBurnInDay(false);
        else if (mob instanceof PiglinAbstract p) p.setImmuneToZombification(true);
    }

    private List<EntityType> mobPoolForFloor(int floor) {
        if (floor <= 5) return List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER);
        if (floor <= 15) return List.of(EntityType.HUSK, EntityType.STRAY, EntityType.CAVE_SPIDER, EntityType.ZOMBIE);
        if (floor <= 30) return List.of(EntityType.WITHER_SKELETON, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.PIGLIN_BRUTE);
        return List.of(EntityType.WITHER_SKELETON, EntityType.VINDICATOR, EntityType.PIGLIN_BRUTE, EntityType.BLAZE, EntityType.EVOKER);
    }

    private void scaleAttributes(LivingEntity mob, double hpMult, double dmgMult, boolean capHp) {
        AttributeInstance maxHp = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null) {
            double v = maxHp.getBaseValue() * hpMult;
            if (capHp) v = Math.min(VANILLA_MAX_HP, v);
            maxHp.setBaseValue(Math.max(1.0, v));
            mob.setHealth(maxHp.getBaseValue());
        }
        scaleDamage(mob, dmgMult);
    }

    private void setMaxHealth(LivingEntity mob, double hp) {
        AttributeInstance attr = mob.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) {
            double clamped = Math.max(1.0, Math.min(VANILLA_MAX_HP, hp));
            attr.setBaseValue(clamped);
            mob.setHealth(clamped);
        }
    }

    private void setAttackDamage(LivingEntity mob, double dmg) {
        setAttribute(mob, Attribute.ATTACK_DAMAGE, Math.max(1.0, dmg));
    }

    private void setAttribute(LivingEntity mob, Attribute attr, double value) {
        AttributeInstance inst = mob.getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(value);
        }
    }

    private void scaleDamage(LivingEntity mob, double dmgMult) {
        AttributeInstance atk = mob.getAttribute(Attribute.ATTACK_DAMAGE);
        if (atk != null) {
            atk.setBaseValue(Math.max(1.0, atk.getBaseValue() * dmgMult));
        }
    }

    private void applyArmorAndBuffs(LivingEntity mob, int floor) {
        if (floor >= 20) {
            mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 600, floor >= 50 ? 1 : 0, false, false));
        }
        if (floor >= 45) {
            mob.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 20 * 600, floor >= 90 ? 1 : 0, false, false));
        }
        EntityEquipment eq = mob.getEquipment();
        if (eq == null) return;
        if (!(mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof PiglinAbstract || mob instanceof Vindicator)) return;

        if (floor >= 60) {
            eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
            eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
            eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
        } else if (floor >= 30) {
            eq.setHelmet(new ItemStack(Material.DIAMOND_HELMET));
            eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
            eq.setBoots(new ItemStack(Material.DIAMOND_BOOTS));
        } else if (floor >= 12) {
            eq.setHelmet(new ItemStack(Material.IRON_HELMET));
            eq.setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.IRON_LEGGINGS));
            eq.setBoots(new ItemStack(Material.IRON_BOOTS));
        }
    }

    private void equipBossArmor(LivingEntity boss, boolean netherite, int tier) {
        EntityEquipment eq = boss.getEquipment();
        if (eq == null) return;
        int protLvl = Math.min(4, 2 + Math.max(0, tier));
        int sharpLvl = Math.min(5, 2 + Math.max(0, tier));
        if (netherite) {
            eq.setHelmet(enchanted(Material.NETHERITE_HELMET, Enchantment.PROTECTION, protLvl));
            eq.setChestplate(enchanted(Material.NETHERITE_CHESTPLATE, Enchantment.PROTECTION, protLvl));
            eq.setLeggings(enchanted(Material.NETHERITE_LEGGINGS, Enchantment.PROTECTION, protLvl));
            eq.setBoots(enchanted(Material.NETHERITE_BOOTS, Enchantment.PROTECTION, protLvl));
            eq.setItemInMainHand(enchanted(Material.NETHERITE_AXE, Enchantment.SHARPNESS, sharpLvl));
        } else {
            eq.setHelmet(enchanted(Material.DIAMOND_HELMET, Enchantment.PROTECTION, protLvl));
            eq.setChestplate(enchanted(Material.DIAMOND_CHESTPLATE, Enchantment.PROTECTION, protLvl));
            eq.setLeggings(enchanted(Material.DIAMOND_LEGGINGS, Enchantment.PROTECTION, protLvl));
            eq.setBoots(enchanted(Material.DIAMOND_BOOTS, Enchantment.PROTECTION, protLvl));
            eq.setItemInMainHand(enchanted(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, sharpLvl));
        }
    }

    private ItemStack enchanted(Material mat, Enchantment ench, int level) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.addEnchant(ench, level, true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void zeroDrops(LivingEntity mob) {
        EntityEquipment eq = mob.getEquipment();
        if (eq == null) return;
        eq.setHelmetDropChance(0f);
        eq.setChestplateDropChance(0f);
        eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f);
        eq.setItemInMainHandDropChance(0f);
        eq.setItemInOffHandDropChance(0f);
    }
}
