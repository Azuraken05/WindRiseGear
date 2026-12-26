package me.windrise.gear;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.lang.reflect.Method;
import java.util.*;
import java.util.logging.Level;
import java.util.regex.Pattern;

public final class RankingsManager implements CommandExecutor, TabCompleter, Listener {
    public enum BoardType {
        RICHEST("Richest Players", Material.GOLD_INGOT, "richest"),
        BOSS_KILLS("Most Boss Kills", Material.NETHER_STAR, "boss_kills"),
        WAVES_CLEARED("Most Waves Cleared", Material.IRON_SWORD, "waves_cleared"),
        DUNGEON_FLOOR("Deepest Dungeon", Material.ENDER_EYE, "dungeon_floor"),
        CLASS_LEVEL("Highest Class Level", Material.ENCHANTED_BOOK, "class-level"),
        JOB_LEVEL("Highest Job Level", Material.IRON_PICKAXE, "job-level");

        private final String displayName;
        private final Material icon;
        private final String cacheKey;

        BoardType(String displayName, Material icon, String cacheKey) {
            this.displayName = displayName;
            this.icon = icon;
            this.cacheKey = cacheKey;
        }

        public String getDisplayName() {
            return displayName;
        }

        public Material getIcon() {
            return icon;
        }

        public String getCacheKey() {
            return cacheKey;
        }
    }

    public record RankEntry(UUID uuid, String name, double value) {}

    private static final String ACTION_OVERVIEW = "rank_overview";
    private static final String ACTION_BOARD_PREFIX = "rank_board_";
    private static final String ACTION_BACK_HUB = "open_hub";
    private static final int PLAYERS_PER_TICK = 25;
    private static final Pattern LEGACY_CODES = Pattern.compile("(?i)[&§][0-9A-FK-ORX]");
    private static final NamespacedKey DUNGEON_MOB_KEY = NamespacedKey.fromString("windrisedungeons:dungeon_mob");
    private static final NamespacedKey DUNGEON_OP_BOSS_KEY = NamespacedKey.fromString("windrisedungeons:dungeon_op_boss");

    private final GearPlugin plugin;
    private final DataStore dataStore;
    private final ItemFactory items;

    private final Map<UUID, UUID> lastBossAttacker = new HashMap<>();
    private volatile Map<BoardType, List<RankEntry>> cachedBoards = defaultEmptyCache();
    private BukkitTask scheduleTask;
    private BukkitTask activeRefreshTask;

    private boolean papiChecked = false;
    private Method papiSetPlayer;
    private Method papiSetOffline;

    public RankingsManager(GearPlugin plugin, DataStore dataStore, ItemFactory items) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.items = items;
    }

    private static Map<BoardType, List<RankEntry>> defaultEmptyCache() {
        EnumMap<BoardType, List<RankEntry>> map = new EnumMap<>(BoardType.class);
        for (BoardType t : BoardType.values()) {
            map.put(t, List.of());
        }
        return map;
    }

    public void startRefreshTask() {
        stopTasks();
        long intervalMinutes = Math.max(1L, plugin.getConfig().getLong("rankings.refresh-interval-minutes", 5L));
        long intervalTicks = intervalMinutes * 60L * 20L;
        scheduleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::beginRefresh, 40L, intervalTicks);
    }

    public void shutdown() {
        stopTasks();
        lastBossAttacker.clear();
    }

    private void stopTasks() {
        if (scheduleTask != null) {
            scheduleTask.cancel();
            scheduleTask = null;
        }
        if (activeRefreshTask != null) {
            activeRefreshTask.cancel();
            activeRefreshTask = null;
        }
    }

    private void ensurePapiLoaded() {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            papiSetPlayer = null;
            papiSetOffline = null;
            papiChecked = false;
            return;
        }
        if (papiChecked && papiSetPlayer != null && papiSetOffline != null) return;
        papiChecked = true;
        try {
            Class<?> api = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            papiSetPlayer = api.getMethod("setPlaceholders", Player.class, String.class);
            papiSetOffline = api.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
        } catch (Throwable t) {
            papiSetPlayer = null;
            papiSetOffline = null;
            plugin.getLogger().log(Level.WARNING, "PlaceholderAPI detected but reflection hook failed", t);
        }
    }

    private String getPlaceholder(BoardType type) {
        return switch (type) {
            case CLASS_LEVEL -> plugin.getConfig().getString("rankings.placeholders.class-level", "").trim();
            case JOB_LEVEL -> plugin.getConfig().getString("rankings.placeholders.job-level", "").trim();
            default -> "";
        };
    }

    private File dungeonDataFile() {
        return new File(plugin.getDataFolder().getParentFile(), "WindRiseDungeons/data.yml");
    }

    public List<BoardType> getActiveBoards() {
        List<BoardType> active = new ArrayList<>(6);
        active.add(BoardType.RICHEST);
        active.add(BoardType.BOSS_KILLS);
        active.add(BoardType.WAVES_CLEARED);
        if (Bukkit.getPluginManager().isPluginEnabled("WindRiseDungeons") || dungeonDataFile().exists()) {
            active.add(BoardType.DUNGEON_FLOOR);
        }
        if (!getPlaceholder(BoardType.CLASS_LEVEL).isEmpty()) active.add(BoardType.CLASS_LEVEL);
        if (!getPlaceholder(BoardType.JOB_LEVEL).isEmpty()) active.add(BoardType.JOB_LEVEL);
        return active;
    }

    public void beginRefresh() {
        if (activeRefreshTask != null) return;
        ensurePapiLoaded();

        Economy econ = plugin.getEconomy();
        String classPh = getPlaceholder(BoardType.CLASS_LEVEL);
        String jobPh = getPlaceholder(BoardType.JOB_LEVEL);
        boolean doClass = !classPh.isEmpty();
        boolean doJob = !jobPh.isEmpty();

        Map<UUID, OfflinePlayer> playerMap = new LinkedHashMap<>();
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op != null && op.getUniqueId() != null) {
                playerMap.put(op.getUniqueId(), op);
            }
        }
        Map<UUID, Integer> bossSnapshot = dataStore.getBossKillsSnapshot();
        for (UUID uuid : bossSnapshot.keySet()) {
            playerMap.computeIfAbsent(uuid, Bukkit::getOfflinePlayer);
        }
        Map<UUID, Integer> waveSnapshot = dataStore.getBestWavesSnapshot();
        for (UUID uuid : waveSnapshot.keySet()) {
            playerMap.computeIfAbsent(uuid, Bukkit::getOfflinePlayer);
        }

        Map<UUID, Integer> dungeonFloorSnapshot = new HashMap<>();
        Map<UUID, String> dungeonNames = new HashMap<>();
        File dFile = dungeonDataFile();
        if (dFile.isFile()) {
            try {
                YamlConfiguration dYaml = YamlConfiguration.loadConfiguration(dFile);
                ConfigurationSection bestSec = dYaml.getConfigurationSection("best-floor");
                if (bestSec != null) {
                    for (String key : bestSec.getKeys(false)) {
                        try {
                            UUID uuid = UUID.fromString(key);
                            int floor = bestSec.getInt(key, 0);
                            if (floor > 0) {
                                dungeonFloorSnapshot.put(uuid, floor);
                                playerMap.computeIfAbsent(uuid, Bukkit::getOfflinePlayer);
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                ConfigurationSection nameSec = dYaml.getConfigurationSection("player-names");
                if (nameSec != null) {
                    for (String key : nameSec.getKeys(false)) {
                        try {
                            UUID uuid = UUID.fromString(key);
                            String n = nameSec.getString(key);
                            if (n != null && !n.isBlank()) {
                                dungeonNames.put(uuid, n);
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Failed to read WindRiseDungeons/data.yml for rankings", t);
            }
        }

        List<OfflinePlayer> list = new ArrayList<>(playerMap.values());
        List<RankEntry> richest = new ArrayList<>(list.size());
        List<RankEntry> bossKills = new ArrayList<>(bossSnapshot.size());
        List<RankEntry> wavesCleared = new ArrayList<>(waveSnapshot.size());
        List<RankEntry> dungeonFloors = new ArrayList<>(dungeonFloorSnapshot.size());
        List<RankEntry> classLevels = new ArrayList<>();
        List<RankEntry> jobLevels = new ArrayList<>();
        boolean[] cacheDirty = {false};
        int[] index = {0};

        activeRefreshTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int end = Math.min(index[0] + PLAYERS_PER_TICK, list.size());
            for (int i = index[0]; i < end; i++) {
                OfflinePlayer op = list.get(i);
                UUID uuid = op.getUniqueId();
                String name = resolveName(op, uuid, dungeonNames);

                if (econ != null) {
                    try {
                        double bal = econ.getBalance(op);
                        if (Double.isFinite(bal) && bal > 0.0) {
                            richest.add(new RankEntry(uuid, name, bal));
                        }
                    } catch (Throwable ignored) {
                    }
                }

                int kills = bossSnapshot.getOrDefault(uuid, 0);
                if (kills > 0) {
                    bossKills.add(new RankEntry(uuid, name, kills));
                }

                int bestWave = waveSnapshot.getOrDefault(uuid, 0);
                if (bestWave > 0) {
                    wavesCleared.add(new RankEntry(uuid, name, bestWave));
                }

                int bestFloor = dungeonFloorSnapshot.getOrDefault(uuid, 0);
                if (bestFloor > 0) {
                    dungeonFloors.add(new RankEntry(uuid, name, bestFloor));
                }

                if (doClass) {
                    Double val = resolvePlaceholderNumber(op, classPh, BoardType.CLASS_LEVEL.getCacheKey(), cacheDirty);
                    if (val != null && val > 0.0) {
                        classLevels.add(new RankEntry(uuid, name, val));
                    }
                }

                if (doJob) {
                    Double val = resolvePlaceholderNumber(op, jobPh, BoardType.JOB_LEVEL.getCacheKey(), cacheDirty);
                    if (val != null && val > 0.0) {
                        jobLevels.add(new RankEntry(uuid, name, val));
                    }
                }
            }
            index[0] = end;

            if (index[0] >= list.size()) {
                Comparator<RankEntry> byDesc = Comparator
                        .comparingDouble(RankEntry::value).reversed()
                        .thenComparing(RankEntry::name, String.CASE_INSENSITIVE_ORDER);
                richest.sort(byDesc);
                bossKills.sort(byDesc);
                wavesCleared.sort(byDesc);
                dungeonFloors.sort(byDesc);
                classLevels.sort(byDesc);
                jobLevels.sort(byDesc);

                EnumMap<BoardType, List<RankEntry>> next = new EnumMap<>(BoardType.class);
                next.put(BoardType.RICHEST, Collections.unmodifiableList(richest));
                next.put(BoardType.BOSS_KILLS, Collections.unmodifiableList(bossKills));
                next.put(BoardType.WAVES_CLEARED, Collections.unmodifiableList(wavesCleared));
                next.put(BoardType.DUNGEON_FLOOR, Collections.unmodifiableList(dungeonFloors));
                next.put(BoardType.CLASS_LEVEL, Collections.unmodifiableList(classLevels));
                next.put(BoardType.JOB_LEVEL, Collections.unmodifiableList(jobLevels));
                cachedBoards = next;

                if (cacheDirty[0]) {
                    dataStore.saveAsync();
                }

                if (activeRefreshTask != null) {
                    activeRefreshTask.cancel();
                    activeRefreshTask = null;
                }
            }
        }, 1L, 1L);
    }

    private String resolveName(OfflinePlayer op, UUID uuid, Map<UUID, String> dungeonNames) {
        String name = op.getName();
        if (name != null && !name.isBlank()) return name;
        String stored = dataStore.getPlayerName(uuid);
        if (stored != null && !stored.isBlank()) return stored;
        String dungeonStored = dungeonNames.get(uuid);
        if (dungeonStored != null && !dungeonStored.isBlank()) return dungeonStored;
        return uuid.toString().substring(0, 8);
    }

    private Double resolvePlaceholderNumber(OfflinePlayer op, String placeholder, String cacheKey, boolean[] dirty) {
        UUID uuid = op.getUniqueId();
        Double parsed = null;
        if (papiSetOffline != null && papiSetPlayer != null) {
            try {
                Player online = op.isOnline() ? op.getPlayer() : null;
                Object result = online != null
                        ? papiSetPlayer.invoke(null, online, placeholder)
                        : papiSetOffline.invoke(null, op, placeholder);
                if (result instanceof String str) {
                    parsed = parseNumeric(str, placeholder);
                }
            } catch (Throwable ignored) {
            }
        }
        if (parsed != null) {
            if (dataStore.setCachedPlaceholder(cacheKey, uuid, parsed)) {
                dirty[0] = true;
            }
            return parsed;
        }
        return dataStore.getCachedPlaceholder(cacheKey, uuid);
    }

    private void sampleOnlinePlaceholders(Player player) {
        if (!player.isOnline()) return;
        ensurePapiLoaded();
        if (papiSetPlayer == null) return;

        boolean dirty = false;
        String classPh = getPlaceholder(BoardType.CLASS_LEVEL);
        if (!classPh.isEmpty()) {
            Double val = invokeAndParse(player, classPh);
            if (val != null && dataStore.setCachedPlaceholder(BoardType.CLASS_LEVEL.getCacheKey(), player.getUniqueId(), val)) {
                dirty = true;
            }
        }
        String jobPh = getPlaceholder(BoardType.JOB_LEVEL);
        if (!jobPh.isEmpty()) {
            Double val = invokeAndParse(player, jobPh);
            if (val != null && dataStore.setCachedPlaceholder(BoardType.JOB_LEVEL.getCacheKey(), player.getUniqueId(), val)) {
                dirty = true;
            }
        }
        if (dirty) {
            dataStore.saveAsync();
        }
    }

    private Double invokeAndParse(Player player, String placeholder) {
        try {
            Object res = papiSetPlayer.invoke(null, player, placeholder);
            if (res instanceof String s) return parseNumeric(s, placeholder);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Double parseNumeric(String raw, String placeholder) {
        if (raw == null || raw.isBlank() || raw.equals(placeholder)) return null;
        String stripped = LEGACY_CODES.matcher(raw).replaceAll("").replace(",", "").trim();
        if (stripped.isEmpty() || stripped.contains("%")) return null;
        try {
            double v = Double.parseDouble(stripped);
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity mob) || mob instanceof Player) return;
        if (plugin.getWaveManager().isWaveMob(mob)) return;
        if (!isTrackedBoss(mob)) return;

        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker != null) {
            lastBossAttacker.put(mob.getUniqueId(), attacker.getUniqueId());
        }
    }

    private Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj) {
            ProjectileSource src = proj.getShooter();
            if (src instanceof Player p) return p;
        }
        if (damager instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player p) {
            return p;
        }
        if (damager instanceof Tameable tame && tame.getOwner() instanceof Player p) {
            return p;
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) {
            return p;
        }
        return null;
    }

    private boolean isTrackedBoss(LivingEntity mob) {
        boolean isDungeonMob = DUNGEON_MOB_KEY != null
                && mob.getPersistentDataContainer().has(DUNGEON_MOB_KEY, PersistentDataType.BYTE);
        boolean isDungeonOpBoss = DUNGEON_OP_BOSS_KEY != null
                && mob.getPersistentDataContainer().has(DUNGEON_OP_BOSS_KEY, PersistentDataType.BYTE);
        if (isDungeonMob && !isDungeonOpBoss) {
            return false;
        }
        if (isDungeonOpBoss) {
            return true;
        }

        double minHealth = plugin.getConfig().getDouble("boss-min-health", 500.0);
        AttributeInstance healthAttr = mob.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = healthAttr != null ? healthAttr.getValue() : 0.0;
        if (maxHealth >= minHealth) {
            return true;
        }

        String customNamePlain = plainCustomName(mob);
        if (!customNamePlain.isEmpty()) {
            String lower = customNamePlain.toLowerCase(Locale.ROOT);
            if (lower.contains("mahoraga") || lower.contains("m.e.t.a.")) {
                return true;
            }
            for (String target : plugin.getConfig().getStringList("rankings.boss-names")) {
                if (target != null && !target.isBlank() && lower.contains(target.trim().toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        }
        return false;
    }

    private String plainCustomName(LivingEntity mob) {
        Component cn = mob.customName();
        if (cn == null) return "";
        return LEGACY_CODES.matcher(PlainTextComponentSerializer.plainText().serialize(cn))
                .replaceAll("").trim();
    }

    public void handleMobKill(LivingEntity mob, Player killer) {
        UUID fallbackUuid = lastBossAttacker.remove(mob.getUniqueId());
        if (!isTrackedBoss(mob)) return;

        UUID killerUuid;
        String killerName;
        if (killer != null) {
            killerUuid = killer.getUniqueId();
            killerName = killer.getName();
        } else if (fallbackUuid != null) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(fallbackUuid);
            killerUuid = fallbackUuid;
            killerName = op.getName();
            if (killerName == null || killerName.isBlank()) {
                killerName = dataStore.getPlayerName(fallbackUuid);
            }
            if (killerName == null || killerName.isBlank()) {
                killerName = fallbackUuid.toString().substring(0, 8);
            }
        } else {
            return;
        }

        AttributeInstance healthAttr = mob.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = healthAttr != null ? healthAttr.getValue() : 0.0;
        String customNamePlain = plainCustomName(mob);
        String matchType;
        if (DUNGEON_OP_BOSS_KEY != null && mob.getPersistentDataContainer().has(DUNGEON_OP_BOSS_KEY, PersistentDataType.BYTE)) {
            matchType = "dungeon_op_boss";
        } else if (maxHealth >= plugin.getConfig().getDouble("boss-min-health", 500.0)) {
            matchType = "health";
        } else {
            matchType = "name";
        }

        int total = dataStore.incrementBossKills(killerUuid, killerName);
        String msg = "Boss kill tracked for " + killerName
                + " (entity=" + mob.getType()
                + ", maxHealth=" + maxHealth
                + ", name=\"" + customNamePlain + "\""
                + ", match=" + matchType
                + ", credit=" + (killer != null ? "direct" : "last-attacker")
                + ", totalKills=" + total + ")";
        plugin.getLogger().fine(msg);
        if (plugin.getConfig().getBoolean("rankings.debug-boss-kills", false)) {
            plugin.getLogger().info("[DEBUG] " + msg);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                sampleOnlinePlaceholders(player);
            }
        }, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sampleOnlinePlaceholders(event.getPlayer());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        openOverview(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }

    public void openOverview(Player player) {
        if (!player.isOnline()) return;

        GuiHolder holder = new GuiHolder(GuiHolder.MenuType.RANKINGS, "overview");
        Inventory inv = Bukkit.createInventory(holder, 27, plugin.guiComponent("&6Server Rankings"));
        holder.setInventory(inv);

        ItemStack filler = items.fillerPane();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        List<BoardType> active = getActiveBoards();
        int[] slots = switch (active.size()) {
            case 1 -> new int[]{13};
            case 2 -> new int[]{12, 14};
            case 3 -> new int[]{11, 13, 15};
            case 4 -> new int[]{10, 12, 14, 16};
            case 5 -> new int[]{11, 12, 13, 14, 15};
            default -> new int[]{10, 11, 12, 14, 15, 16};
        };

        for (int i = 0; i < active.size() && i < slots.length; i++) {
            BoardType type = active.get(i);
            List<RankEntry> entries = cachedBoards.getOrDefault(type, List.of());
            String leaderText = entries.isEmpty()
                    ? "&7No entries yet"
                    : "&f" + entries.get(0).name() + " &7(" + formatScore(type, entries.get(0).value()) + ")";
            int ownRank = findRank(entries, player.getUniqueId());
            String ownText = ownRank > 0
                    ? "&e#" + ownRank + " &7of " + entries.size() + " (" + formatScore(type, entries.get(ownRank - 1).value()) + ")"
                    : "&7Unranked";

            List<String> lore = List.of(
                    "&7#1: " + leaderText,
                    "&7Your Rank: " + ownText,
                    "",
                    "&aClick to view Top 10!"
            );
            inv.setItem(slots[i], items.guiItem(type.getIcon(), "&6&l" + type.getDisplayName(), lore, ACTION_BOARD_PREFIX + type.name()));
        }

        inv.setItem(22, items.guiItem(Material.ARROW, "&7Back to Main Menu", List.of("&8Return to WindRise Hub"), ACTION_BACK_HUB));
        player.openInventory(inv);
    }

    public void openBoard(Player player, BoardType type) {
        if (!player.isOnline()) return;

        GuiHolder holder = new GuiHolder(GuiHolder.MenuType.RANKINGS, type.name());
        Inventory inv = Bukkit.createInventory(holder, 45, plugin.guiComponent("&6Top 10: " + type.getDisplayName()));
        holder.setInventory(inv);

        ItemStack filler = items.fillerPane();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        List<RankEntry> entries = cachedBoards.getOrDefault(type, List.of());
        int[] topSlots = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};

        if (entries.isEmpty()) {
            long mins = Math.max(1L, plugin.getConfig().getLong("rankings.refresh-interval-minutes", 5L));
            inv.setItem(22, items.guiItem(Material.PAPER, "&eNo data yet",
                    List.of("&7Rankings refresh every " + mins + " minute(s).", "&7Check back shortly!"), null));
        } else {
            int limit = Math.min(10, entries.size());
            for (int i = 0; i < limit; i++) {
                RankEntry e = entries.get(i);
                String rankColor = switch (i) {
                    case 0 -> "&6";
                    case 1 -> "&f";
                    case 2 -> "&c";
                    default -> "&e";
                };
                inv.setItem(topSlots[i], playerHead(
                        e.uuid(),
                        rankColor + "#" + (i + 1) + " &b" + e.name(),
                        List.of("&7Score: &f" + formatScore(type, e.value()))
                ));
            }
        }

        int ownRank = findRank(entries, player.getUniqueId());
        List<String> ownLore;
        if (ownRank > 0) {
            RankEntry me = entries.get(ownRank - 1);
            ownLore = List.of(
                    "&eRank: &f#" + ownRank + " &7/ " + entries.size(),
                    "&eScore: &f" + formatScore(type, me.value())
            );
        } else {
            ownLore = List.of(
                    "&eRank: &7Unranked",
                    "&7Keep playing to appear on this board!"
            );
        }
        inv.setItem(40, playerHead(player.getUniqueId(), "&b&lYour Rank", ownLore));

        inv.setItem(36, items.guiItem(Material.ARROW, "&7Back to Rankings", List.of("&8Choose another board"), ACTION_OVERVIEW));
        inv.setItem(44, items.guiItem(Material.COMPASS, "&7Main Menu", List.of("&8Return to WindRise Hub"), ACTION_BACK_HUB));

        player.openInventory(inv);
    }

    public void handleClick(Player player, String action) {
        if (ACTION_BACK_HUB.equals(action)) {
            plugin.getCentralMenu().openHub(player);
            return;
        }
        if (ACTION_OVERVIEW.equals(action)) {
            openOverview(player);
            return;
        }
        if (action.startsWith(ACTION_BOARD_PREFIX)) {
            String name = action.substring(ACTION_BOARD_PREFIX.length());
            try {
                BoardType type = BoardType.valueOf(name);
                if (getActiveBoards().contains(type)) {
                    openBoard(player, type);
                } else {
                    openOverview(player);
                }
            } catch (IllegalArgumentException ignored) {
                openOverview(player);
            }
        }
    }

    private ItemStack playerHead(UUID uuid, String displayName, List<String> loreLines) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(uuid));
            meta.displayName(plugin.guiComponent(displayName));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) lore.add(plugin.guiComponent(line));
            meta.lore(lore);
            head.setItemMeta(meta);
        }
        return head;
    }

    private static int findRank(List<RankEntry> entries, UUID uuid) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).uuid().equals(uuid)) {
                return i + 1;
            }
        }
        return -1;
    }

    private String formatScore(BoardType type, double value) {
        return switch (type) {
            case RICHEST -> "$" + plugin.formatMoney(value);
            case BOSS_KILLS -> ((long) Math.round(value)) + " kills";
            case WAVES_CLEARED -> "Wave " + ((long) Math.round(value));
            case DUNGEON_FLOOR -> "Floor " + ((long) Math.round(value));
            case CLASS_LEVEL, JOB_LEVEL -> "Level " + ((long) Math.round(value));
        };
    }
}
