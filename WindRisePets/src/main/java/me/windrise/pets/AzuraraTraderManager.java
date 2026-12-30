package me.windrise.pets;

import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

public final class AzuraraTraderManager implements Listener {
    private final WindRisePetsPlugin plugin;
    private final NamespacedKey traderKey;
    private WanderingTrader activeTrader;

    public AzuraraTraderManager(WindRisePetsPlugin plugin) {
        this.plugin = plugin;
        this.traderKey = new NamespacedKey(plugin, "azurara_trader");
    }

    public Location getTraderLocation() {
        String wName = plugin.getConfig().getString("trader.world", "world");
        World w = Bukkit.getWorld(wName);
        if (w == null && !Bukkit.getWorlds().isEmpty()) w = Bukkit.getWorlds().get(0);
        if (w == null) return null;
        if (plugin.getConfig().getBoolean("trader.auto-spawn-at-world-spawn", true)
                && !plugin.getConfig().isSet("trader.custom-set")) {
            return w.getSpawnLocation().clone().add(0.5, 0, 0.5);
        }
        double x = plugin.getConfig().getDouble("trader.x", 0.5);
        double y = plugin.getConfig().getDouble("trader.y", 100.0);
        double z = plugin.getConfig().getDouble("trader.z", 0.5);
        float yaw = (float) plugin.getConfig().getDouble("trader.yaw", 0.0);
        return new Location(w, x, y, z, yaw, 0f);
    }

    public void setTraderLocation(Location loc) {
        plugin.getConfig().set("trader.world", loc.getWorld().getName());
        plugin.getConfig().set("trader.x", loc.getX());
        plugin.getConfig().set("trader.y", loc.getY());
        plugin.getConfig().set("trader.z", loc.getZ());
        plugin.getConfig().set("trader.yaw", loc.getYaw());
        plugin.getConfig().set("trader.custom-set", true);
        plugin.saveConfig();
        spawnOrRespawn();
    }

    public void spawnOrRespawn() {
        Location loc = getTraderLocation();
        if (loc == null || loc.getWorld() == null) return;
        removeExisting();

        this.activeTrader = loc.getWorld().spawn(loc, WanderingTrader.class, wt -> {
            wt.customName(plugin.color(plugin.getConfig().getString("trader.name", "&d&l✦ Azurara &7(Pet Merchant)")));
            wt.setCustomNameVisible(true);
            wt.setAI(false);
            wt.setGravity(false);
            wt.setSilent(true);
            wt.setInvulnerable(true);
            wt.setRemoveWhenFarAway(false);
            wt.setDespawnDelay(Integer.MAX_VALUE);
            wt.setPersistent(true);
            wt.getPersistentDataContainer().set(traderKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    public void startGuardTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (activeTrader != null && activeTrader.isValid() && !activeTrader.isDead()) {
                activeTrader.setDespawnDelay(Integer.MAX_VALUE);
                Location loc = getTraderLocation();
                if (loc != null && activeTrader.getWorld().equals(loc.getWorld())) {
                    if (activeTrader.getLocation().distanceSquared(loc) > 1.5) activeTrader.teleport(loc);
                }
                activeTrader.getWorld().spawnParticle(Particle.END_ROD, activeTrader.getLocation().add(0, 2.2, 0), 1, 0.3, 0.1, 0.3, 0.01);
            } else {
                // Only respawn when chunk is loaded so we don't force-load chunks unnecessarily
                Location loc = getTraderLocation();
                if (loc != null && loc.getWorld() != null && loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                    spawnOrRespawn();
                }
            }
        }, 100L, 100L);
    }

    private void removeExisting() {
        if (activeTrader != null && activeTrader.isValid()) activeTrader.remove();
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntitiesByClass(WanderingTrader.class)) {
                if (isAzurara(e)) e.remove();
            }
        }
    }

    public boolean isAzurara(Entity e) {
        return e != null && e.getPersistentDataContainer().has(traderKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!isAzurara(event.getRightClicked())) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        p.playSound(p.getLocation(), Sound.ENTITY_WANDERING_TRADER_YES, 0.9f, 1.15f);
        plugin.gui().openAzuraraGacha(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (isAzurara(event.getEntity())) event.setCancelled(true);
    }
}
