package me.windrise.gear;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public final class HubNpcManager implements Listener {
    public enum NpcType {
        ARMOR("armor", "&b&lArmor Smith", Villager.Profession.ARMORER),
        MAGE("mage", "&d&lMage Master", Villager.Profession.LIBRARIAN),
        JOBS("jobs", "&a&lJobs Broker", Villager.Profession.TOOLSMITH),
        WAVE("wave", "&6&lWave Commander", Villager.Profession.WEAPONSMITH),
        RANKINGS("rankings", "&e&lHall of Fame", Villager.Profession.CARTOGRAPHER),
        SHOP("shop", "&a&lServer Shop", Villager.Profession.FARMER),
        DAILY("daily", "&6&lDaily Rewards", Villager.Profession.CLERIC),
        RTP("rtp", "&2&lWilderness Explorer", Villager.Profession.MASON),
        DUNGEON("dungeon", "&5&lDungeon Master", Villager.Profession.CLERIC),
        BOSS("boss", "&4&lBoss Arena", Villager.Profession.BUTCHER),
        GUIDE("guide", "&e&lServer Guide", Villager.Profession.NITWIT);

        private final String id;
        private final String displayName;
        private final Villager.Profession profession;

        NpcType(String id, String displayName, Villager.Profession profession) {
            this.id = id;
            this.displayName = displayName;
            this.profession = profession;
        }

        public String getId() {
            return id;
        }

        public String getDisplayName() {
            return displayName;
        }

        public Villager.Profession getProfession() {
            return profession;
        }

        public static NpcType fromId(String raw) {
            if (raw == null) return null;
            for (NpcType t : values()) {
                if (t.id.equalsIgnoreCase(raw)) return t;
            }
            return null;
        }
    }

    private final GearPlugin plugin;
    private final NamespacedKey npcKey;
    private final Map<UUID, Long> lastInteractMs = new HashMap<>();

    public HubNpcManager(GearPlugin plugin) {
        this.plugin = plugin;
        this.npcKey = new NamespacedKey(plugin, "hub_npc");
    }

    public boolean isHubNpc(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(npcKey, PersistentDataType.STRING);
    }

    public String npcTypeId(Entity entity) {
        if (entity == null) return null;
        return entity.getPersistentDataContainer().get(npcKey, PersistentDataType.STRING);
    }

    public void handleNpcCommand(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(plugin.color("&eUsage: /central npc <spawn <type> | remove [type] | list>"));
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "spawn" -> {
                if (args.length < 3) {
                    player.sendMessage(plugin.color("&eTypes: &f" + allTypeIds()));
                    return;
                }
                NpcType type = NpcType.fromId(args[2]);
                if (type == null) {
                    player.sendMessage(plugin.color("&cUnknown NPC type. Valid types: &f" + allTypeIds()));
                    return;
                }
                spawnNpc(player.getLocation(), type);
                player.sendMessage(plugin.color("&aSpawned Hub NPC " + type.getDisplayName() + " &a(&f" + type.getId() + "&a)."));
            }
            case "remove" -> {
                String filter = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : null;
                Entity nearest = null;
                double bestDistSq = 25.0; // 5 blocks
                for (Entity ent : player.getNearbyEntities(5.0, 5.0, 5.0)) {
                    String id = npcTypeId(ent);
                    if (id == null) continue;
                    if (filter != null && !id.equalsIgnoreCase(filter)) continue;
                    double dSq = ent.getLocation().distanceSquared(player.getLocation());
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        nearest = ent;
                    }
                }
                if (nearest == null) {
                    player.sendMessage(plugin.color("&cNo matching Hub NPC found within 5 blocks."));
                    return;
                }
                String removedId = npcTypeId(nearest);
                nearest.remove();
                player.sendMessage(plugin.color("&aRemoved Hub NPC &f" + removedId + "&a."));
            }
            case "list" -> {
                List<String> lines = new ArrayList<>();
                for (Entity ent : player.getWorld().getEntities()) {
                    String id = npcTypeId(ent);
                    if (id == null) continue;
                    Location l = ent.getLocation();
                    lines.add("&a- &f" + id + " &7at (" + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ() + ")");
                }
                if (lines.isEmpty()) {
                    player.sendMessage(plugin.color("&eNo Hub NPCs found in this world."));
                    return;
                }
                player.sendMessage(plugin.color("&bHub NPCs (&f" + lines.size() + "&b):"));
                for (String line : lines) {
                    player.sendMessage(plugin.color(line));
                }
            }
            default -> player.sendMessage(plugin.color("&eUsage: /central npc <spawn <type> | remove [type] | list>"));
        }
    }

    public List<String> tabComplete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (String sub : List.of("spawn", "remove", "list")) {
                if (sub.startsWith(prefix)) out.add(sub);
            }
        } else if (args.length == 3 && (args[1].equalsIgnoreCase("spawn") || args[1].equalsIgnoreCase("remove"))) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            for (NpcType t : NpcType.values()) {
                if (t.getId().startsWith(prefix)) out.add(t.getId());
            }
        }
        return out;
    }

    private void spawnNpc(Location loc, NpcType type) {
        Villager v = loc.getWorld().spawn(loc, Villager.class, villager -> {
            villager.setProfession(type.getProfession());
            villager.setVillagerLevel(5);
            villager.setRecipes(List.of());
            villager.setAI(false);
            villager.setInvulnerable(true);
            villager.setSilent(true);
            villager.setCollidable(false);
            villager.setRemoveWhenFarAway(false);
            villager.setPersistent(true);
            villager.customName(plugin.color(type.getDisplayName()));
            villager.setCustomNameVisible(true);
            villager.getPersistentDataContainer().set(npcKey, PersistentDataType.STRING, type.getId());
        });
        v.teleport(loc);
    }

    private static String allTypeIds() {
        List<String> ids = new ArrayList<>(NpcType.values().length);
        for (NpcType t : NpcType.values()) ids.add(t.getId());
        return String.join(", ", ids);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent event) {
        String id = npcTypeId(event.getRightClicked());
        if (id == null) return;

        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        long prev = lastInteractMs.getOrDefault(player.getUniqueId(), 0L);
        if (now - prev < 250L) return;
        lastInteractMs.put(player.getUniqueId(), now);

        NpcType type = NpcType.fromId(id);
        if (type == null) return;

        switch (type) {
            case ARMOR -> plugin.getArmorShop().open(player);
            case MAGE -> plugin.getCentralMenu().runMenuCommand(player,
                    plugin.getConfig().getString("central.menu.classes-command", "class"));
            case JOBS -> plugin.getCentralMenu().runMenuCommand(player,
                    plugin.getConfig().getString("central.menu.jobs-command", "jobs browse"));
            case WAVE -> {
                if (plugin.getWaveManager().isEventRunning()) {
                    plugin.getCentralMenu().runMenuCommand(player, "wave join");
                } else {
                    String idleCmd = plugin.getConfig().getString("central.npcs.wave-idle-command", "warp monsterwave");
                    if (idleCmd != null && !idleCmd.trim().isEmpty()) {
                        plugin.getCentralMenu().runMenuCommand(player, idleCmd);
                    } else {
                        player.sendMessage(plugin.color("&eNo wave event is currently active."));
                    }
                }
            }
            case RANKINGS -> plugin.getRankingsManager().openOverview(player);
            case SHOP -> plugin.getCentralMenu().runMenuCommand(player,
                    plugin.getConfig().getString("central.menu.shop-command", "shop"));
            case DAILY -> plugin.getDailyRewardManager().open(player);
            case RTP -> plugin.getCentralMenu().runMenuCommand(player,
                    plugin.getConfig().getString("central.menu.rtp-command", "rtp"));
            case DUNGEON -> plugin.getCentralMenu().runMenuCommand(player,
                    plugin.getConfig().getString("central.menu.dungeon-command", "dungeon"));
            case BOSS -> plugin.getCentralMenu().runMenuCommand(player,
                    plugin.getConfig().getString("central.npcs.boss-command", "boss join"));
            case GUIDE -> plugin.getCentralMenu().openGuide(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (isHubNpc(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onTransform(EntityTransformEvent event) {
        if (isHubNpc(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (isHubNpc(event.getTarget())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastInteractMs.remove(event.getPlayer().getUniqueId());
    }
}
