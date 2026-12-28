package me.windrise.bosses;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class BossManager implements Listener {
    public interface BossInstance {
        String getId();
        String getDisplayName();
        LivingEntity getBody();
        BossBar getBossBar();
        Set<UUID> getMinions();
        UUID getLastHitter();
        void setLastHitter(UUID uuid);
        double modifyOutgoingDamage(Player target, double baseDamage);
        void refreshHealthBar();
        void tick(long nowMs);
        void onDeath(Location loc, String killerName);
    }

    private final WindRiseBossesPlugin plugin;
    private final CustomItems items;
    private final NamespacedKey bossKey;
    private final NamespacedKey minionKey;
    private final Map<UUID, BossInstance> activeBosses = new HashMap<>();
    private BukkitTask tickTask;

    public BossManager(WindRiseBossesPlugin plugin, CustomItems items) {
        this.plugin = plugin;
        this.items = items;
        this.bossKey = new NamespacedKey(plugin, "wrboss_id");
        this.minionKey = new NamespacedKey(plugin, "wrboss_minion_owner");
    }

    public NamespacedKey bossKey() {
        return bossKey;
    }

    public NamespacedKey minionKey() {
        return minionKey;
    }

    public void startTickTask() {
        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (BossInstance inst : new ArrayList<>(activeBosses.values())) {
                LivingEntity body = inst.getBody();
                if (body == null || !body.isValid() || body.isDead()) {
                    cleanupInstance(inst, true);
                    continue;
                }
                inst.tick(now);
            }
        }, 5L, 5L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        killAll();
    }

    // --- Public API (also used by WindRiseBossEvents reflection hook) ---

    public LivingEntity spawnBoss(String rawId, Location loc) {
        if (rawId == null || loc == null || loc.getWorld() == null) return null;
        String id = rawId.toLowerCase(Locale.ROOT);
        BossInstance inst = switch (id) {
            case "silbon" -> new ElSilbonBoss(plugin, this, items, loc);
            case "krampus" -> new KrampusBoss(plugin, this, items, loc);
            default -> null;
        };
        if (inst == null) return null;
        activeBosses.put(inst.getBody().getUniqueId(), inst);
        inst.refreshHealthBar();
        inst.tick(System.currentTimeMillis());
        return inst.getBody();
    }

    public void stopBoss(UUID entityId) {
        BossInstance inst = activeBosses.get(entityId);
        if (inst != null) {
            cleanupInstance(inst, true);
        }
    }

    public boolean isBossOrMinion(Entity entity) {
        if (entity == null) return false;
        var pdc = entity.getPersistentDataContainer();
        return pdc.has(bossKey, PersistentDataType.STRING) || pdc.has(minionKey, PersistentDataType.STRING);
    }

    public String getLastHitterName(UUID entityId) {
        BossInstance inst = activeBosses.get(entityId);
        if (inst == null || inst.getLastHitter() == null) return null;
        OfflinePlayer op = Bukkit.getOfflinePlayer(inst.getLastHitter());
        return op.getName();
    }

    public int killAll() {
        int count = activeBosses.size();
        for (BossInstance inst : new ArrayList<>(activeBosses.values())) {
            cleanupInstance(inst, true);
        }
        return count;
    }

    private void cleanupInstance(BossInstance inst, boolean removeBody) {
        activeBosses.remove(inst.getBody().getUniqueId());
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideBossBar(inst.getBossBar());
        }
        for (UUID mId : new ArrayList<>(inst.getMinions())) {
            Entity m = Bukkit.getEntity(mId);
            if (m != null) m.remove();
        }
        inst.getMinions().clear();
        if (removeBody && inst.getBody() != null && inst.getBody().isValid()) {
            inst.getBody().remove();
        }
    }

    // --- Listeners & Anti-Cheese ---

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageCheese(EntityDamageEvent event) {
        if (!isBossOrMinion(event.getEntity())) return;
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.SUFFOCATION
                || cause == EntityDamageEvent.DamageCause.FALL
                || cause == EntityDamageEvent.DamageCause.DROWNING
                || cause == EntityDamageEvent.DamageCause.CRAMMING) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleTrap(VehicleEnterEvent event) {
        if (isBossOrMinion(event.getEntered())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageByEntity(EntityDamageByEntityEvent event) {
        // Track last hitter on bosses
        BossInstance victimBoss = activeBosses.get(event.getEntity().getUniqueId());
        if (victimBoss != null) {
            Player hitter = null;
            if (event.getDamager() instanceof Player p) hitter = p;
            else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) hitter = p;
            if (hitter != null) victimBoss.setLastHitter(hitter.getUniqueId());
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (victimBoss.getBody().isValid() && !victimBoss.getBody().isDead()) {
                    victimBoss.refreshHealthBar();
                }
            }, 1L);
        }

        // Apply boss outgoing damage modifiers (e.g. Krampus 1.5x Naughty List Mark)
        if (event.getEntity() instanceof Player target) {
            BossInstance attackerBoss = activeBosses.get(event.getDamager().getUniqueId());
            if (attackerBoss != null) {
                event.setDamage(attackerBoss.modifyOutgoingDamage(target, event.getDamage()));
            }
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.getPersistentDataContainer().has(minionKey, PersistentDataType.STRING)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            return;
        }
        BossInstance inst = activeBosses.get(dead.getUniqueId());
        if (inst == null) return;

        event.getDrops().clear();
        event.setDroppedExp(0);

        String killerName = dead.getKiller() != null
                ? dead.getKiller().getName()
                : getLastHitterName(dead.getUniqueId());
        inst.onDeath(dead.getLocation(), killerName);
        cleanupInstance(inst, false);
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent event) {
        for (Entity e : event.getEntities()) {
            BossInstance inst = activeBosses.get(e.getUniqueId());
            if (inst != null) {
                cleanupInstance(inst, true);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        for (BossInstance inst : activeBosses.values()) {
            p.hideBossBar(inst.getBossBar());
        }
    }
}
