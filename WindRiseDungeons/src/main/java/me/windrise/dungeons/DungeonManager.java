package me.windrise.dungeons;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class DungeonManager implements CommandExecutor, TabCompleter, Listener {
    private static final int SLOT_SPACING = 512;
    private static final int CHAMBER_OFFSET_Z = 160;
    private static final int BASE_Y = 64;

    private final class DungeonRun {
        final String runId;
        final int slotIndex;
        final Set<UUID> members = new LinkedHashSet<>();
        final Map<UUID, Location> returnLocations = new HashMap<>();
        final Map<UUID, Double> earnedMoney = new HashMap<>();
        final Map<UUID, List<ItemStack>> earnedItems = new HashMap<>();
        final Set<UUID> activeMobs = new HashSet<>();

        int currentFloor;
        int livesRemaining;
        int chamberToggle = 0; // alternates 0 <-> 1
        boolean generating = false;
        boolean floorCleared = false;
        int pendingToSpawn = 0;
        boolean usedProcedural = false;
        DungeonTheme lastTheme = null;
        String lastArenaId = null;
        String forcedArenaId = null;

        ChamberGenerator.ChamberGeometry currentGeom;
        DungeonBossController.OpBossState bossState;
        BossBar floorBar;

        Location chestBlockLoc = null;
        BlockData chestOriginalData = null;
        final Map<UUID, List<ItemStack>> floorChestLoot = new HashMap<>();
        final Set<UUID> claimedFloorChest = new HashSet<>();

        DungeonRun(String runId, int slotIndex, int startFloor, int lives) {
            this.runId = runId;
            this.slotIndex = slotIndex;
            this.currentFloor = startFloor;
            this.livesRemaining = lives;
        }

        int chamberBaseX() { return slotIndex * SLOT_SPACING; }
        int chamberBaseZ(int toggle) { return toggle * CHAMBER_OFFSET_Z; }
    }

    private record PartyInvite(UUID leaderId, long expiresAtMs) {}

    private final DungeonsPlugin plugin;
    private final DataStore dataStore;
    private final DiscordBridge discord;
    private final ChamberGenerator generator;
    private final SchematicArenaManager schematicManager;
    private final DungeonBossController bossController;
    private final DungeonLootTable lootTable;
    private final NamespacedKey actionKey;

    private World dungeonWorld;
    private int nextSlot = 1;
    private BukkitTask tickTask;

    private final Map<String, DungeonRun> runsById = new HashMap<>();
    private final Map<UUID, String> playerRunId = new HashMap<>();
    private final Map<UUID, Set<UUID>> parties = new HashMap<>(); // leader -> members (includes leader)
    private final Map<UUID, UUID> playerLeader = new HashMap<>(); // member -> leader
    private final Map<UUID, PartyInvite> pendingInvites = new HashMap<>();
    private final Map<UUID, Location> pendingRespawn = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingItemDelivery = new HashMap<>();

    public DungeonManager(DungeonsPlugin plugin, DataStore dataStore, DiscordBridge discord,
                          ChamberGenerator generator, SchematicArenaManager schematicManager,
                          DungeonBossController bossController, DungeonLootTable lootTable) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.discord = discord;
        this.generator = generator;
        this.schematicManager = schematicManager;
        this.bossController = bossController;
        this.lootTable = lootTable;
        this.actionKey = new NamespacedKey(plugin, "gui_action");
    }

    public void initWorldAndTasks() {
        String worldName = plugin.getConfig().getString("world-name", "windrise_dungeons");
        dungeonWorld = Bukkit.getWorld(worldName);
        if (dungeonWorld == null) {
            WorldCreator wc = new WorldCreator(worldName);
            wc.generator(new VoidChunkGenerator());
            wc.generateStructures(false);
            wc.environment(World.Environment.NORMAL);
            dungeonWorld = wc.createWorld();
        }
        if (dungeonWorld != null) {
            dungeonWorld.setAutoSave(false);
            dungeonWorld.setSpawnFlags(false, false);
        }

        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRuns, 10L, 10L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (DungeonRun run : new ArrayList<>(runsById.values())) {
            endRun(run, "&cServer shutting down — returning safely with earned rewards!", false);
        }
        runsById.clear();
        playerRunId.clear();
    }

    private boolean isDungeonWorld(World w) {
        return dungeonWorld != null && w != null && dungeonWorld.getUID().equals(w.getUID());
    }

    private void tickRuns() {
        for (DungeonRun run : new ArrayList<>(runsById.values())) {
            List<Player> onlineMembers = getOnlineMembers(run);
            if (onlineMembers.isEmpty()) {
                endRun(run, "&7Dungeon closed (all players left).", false);
                continue;
            }
            if (run.generating || run.currentGeom == null) continue;

            // Remove dead/invalid mobs
            run.activeMobs.removeIf(id -> {
                Entity e = Bukkit.getEntity(id);
                return !(e instanceof LivingEntity le) || !le.isValid() || le.isDead();
            });

            // Spawn batch if under max-alive
            spawnPendingBatch(run);

            // Tick boss AI & boss bar
            if (run.bossState != null) {
                Entity b = Bukkit.getEntity(run.bossState.entityId);
                if (b == null || !b.isValid() || b.isDead()) {
                    onBossDefeatedInRun(run, onlineMembers);
                } else {
                    bossController.tickOpBoss(run.bossState, run.currentGeom, onlineMembers,
                            run.runId, run.activeMobs, run.currentFloor, Math.max(1, run.members.size()));
                    for (Player p : onlineMembers) p.showBossBar(run.bossState.bar);
                }
            }

            // Void-rescue & bounds guard for players (especially open-air schematics like Beidou's Ship)
            ChamberGenerator.ChamberGeometry geom = run.currentGeom;
            for (Player p : onlineMembers) {
                if (!isDungeonWorld(p.getWorld()) || p.isDead()) continue;
                Location pl = p.getLocation();
                if (pl.getY() < geom.minY() - 6.0
                        || pl.getX() < geom.minX() - 14.0 || pl.getX() > geom.maxX() + 14.0
                        || pl.getZ() < geom.minZ() - 14.0 || pl.getZ() > geom.maxZ() + 14.0) {
                    p.setFallDistance(0f);
                    p.teleport(geom.playerSpawn());
                    p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
                    p.sendMessage(plugin.color("&eYou fell out of the arena — returned to the entrance!"));
                }
            }

            // Keep active mobs/bosses from falling into the void and soft-locking the floor
            for (UUID mid : new ArrayList<>(run.activeMobs)) {
                Entity me = Bukkit.getEntity(mid);
                if (me == null || !me.isValid()) continue;
                Location ml = me.getLocation();
                if (ml.getY() < geom.minY() - 4.0
                        || ml.getX() < geom.minX() - 10.0 || ml.getX() > geom.maxX() + 10.0
                        || ml.getZ() < geom.minZ() - 10.0 || ml.getZ() > geom.maxZ() + 10.0) {
                    me.teleport(geom.bossSpawn());
                }
            }

            // Update floor bar
            if (run.floorBar != null) {
                int remaining = run.activeMobs.size() + run.pendingToSpawn;
                if (run.floorCleared) {
                    run.floorBar.color(BossBar.Color.GREEN);
                    run.floorBar.name(plugin.color("&a&lFloor " + run.currentFloor + " Cleared! &eEnter the Portal → Floor " + (run.currentFloor + 1)));
                    run.floorBar.progress(1.0f);
                } else {
                    run.floorBar.color(BossBar.Color.BLUE);
                    run.floorBar.name(plugin.color("&b&lFloor " + run.currentFloor + " &7(" + geom.arenaName()
                            + ") &f- " + remaining + " left &7| &c❤ " + run.livesRemaining));
                }
                for (Player p : onlineMembers) p.showBossBar(run.floorBar);
            }

            // Check floor cleared
            if (!run.floorCleared && run.activeMobs.isEmpty() && run.pendingToSpawn <= 0 && run.bossState == null) {
                onFloorCleared(run, onlineMembers);
            }

            // Sparkling particle effect above spawned Treasure Chest
            if (run.chestBlockLoc != null) {
                Location chestTop = run.chestBlockLoc.clone().add(0.5, 1.15, 0.5);
                dungeonWorld.spawnParticle(Particle.ENCHANT, chestTop, 10, 0.4, 0.35, 0.4, 0.3);
                dungeonWorld.spawnParticle(Particle.END_ROD, chestTop, 2, 0.3, 0.3, 0.3, 0.01);
            }

            // Ambient theme atmosphere particles inside the larger dungeon
            for (int i = 0; i < 6; i++) {
                double rx = geom.minX() + ThreadLocalRandom.current().nextDouble(2.0, Math.max(3.0, geom.maxX() - geom.minX() - 2.0));
                double ry = geom.minY() + ThreadLocalRandom.current().nextDouble(1.0, Math.max(3.0, Math.min(18.0, geom.maxY() - geom.minY())));
                double rz = geom.minZ() + ThreadLocalRandom.current().nextDouble(2.0, Math.max(3.0, geom.maxZ() - geom.minZ() - 2.0));
                dungeonWorld.spawnParticle(geom.theme().getParticle(), rx, ry, rz, 1, 0.2, 0.2, 0.2, 0.01);
            }

            // Render Exit Portal particles & check player entry
            Location portal = geom.portalCenter();
            if (run.floorCleared) {
                dungeonWorld.spawnParticle(Particle.PORTAL, portal, 32, 1.1, 1.6, 0.3, 0.25);
                dungeonWorld.spawnParticle(Particle.REVERSE_PORTAL, portal, 16, 0.9, 1.4, 0.25, 0.05);
                dungeonWorld.spawnParticle(Particle.END_ROD, portal, 6, 0.9, 1.2, 0.25, 0.02);
                for (Player p : onlineMembers) {
                    if (isDungeonWorld(p.getWorld())
                            && (p.getLocation().distanceSquared(portal) <= 7.5
                                || p.getLocation().getBlock().getType() == Material.NETHER_PORTAL)) {
                        advanceToFloor(run, run.currentFloor + 1);
                        break;
                    }
                }
            } else {
                dungeonWorld.spawnParticle(Particle.SMOKE, portal, 8, 0.9, 1.4, 0.2, 0.01);
                dungeonWorld.spawnParticle(Particle.FLAME, portal, 6, 0.7, 1.1, 0.15, 0.01);
            }
        }
    }

    private void startNewRun(Player leader, int startFloor) {
        startNewRun(leader, startFloor, null);
    }

    private void startNewRun(Player leader, int startFloor, String forcedArenaId) {
        if (dungeonWorld == null) {
            leader.sendMessage(plugin.color("&cDungeon world is not available."));
            return;
        }
        Set<UUID> partySet = getPartyMembers(leader.getUniqueId());
        for (UUID u : partySet) {
            if (playerRunId.containsKey(u)) {
                leader.sendMessage(plugin.color("&cSomeone in your party is already inside a dungeon."));
                return;
            }
        }

        // Verify startFloor (checkpoint or admin override)
        int maxAllowed = 1;
        if (leader.hasPermission("windrisedungeons.admin")) {
            maxAllowed = Math.max(1, startFloor);
        } else {
            int interval = Math.max(1, plugin.getConfig().getInt("checkpoints.interval", 10));
            for (int cp : dataStore.getUnlockedCheckpoints(leader.getUniqueId(), interval)) {
                if (cp > maxAllowed) maxAllowed = cp;
            }
        }
        int floor = Math.max(1, Math.min(startFloor, maxAllowed));
        if (startFloor > maxAllowed) {
            leader.sendMessage(plugin.color("&cYou haven't unlocked Floor " + startFloor + " yet! Starting at Floor " + floor + "."));
        }

        int lives = Math.max(1, plugin.getConfig().getInt("party.team-lives", 3));
        String runId = UUID.randomUUID().toString().substring(0, 8);
        DungeonRun run = new DungeonRun(runId, nextSlot++, floor, lives);
        run.forcedArenaId = forcedArenaId;

        for (UUID u : partySet) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) {
                run.members.add(u);
                run.returnLocations.put(u, p.getLocation().clone());
                playerRunId.put(u, runId);
                p.sendMessage(plugin.color("&b&l[Dungeon] &eGenerating Floor " + floor + "..."));
            }
        }
        if (run.members.isEmpty()) return;

        run.floorBar = BossBar.bossBar(plugin.color("&b&lDungeon Floor " + floor), 1.0f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
        runsById.put(runId, run);
        generateAndEnterFloor(run, floor);
    }

    private void advanceToFloor(DungeonRun run, int nextFloor) {
        if (run.generating) return;
        run.currentFloor = nextFloor;
        run.chamberToggle = 1 - run.chamberToggle; // Alternate A <-> B
        for (Player p : getOnlineMembers(run)) {
            p.sendMessage(plugin.color("&b&l[Dungeon] &eGenerating Floor " + nextFloor + "..."));
        }
        generateAndEnterFloor(run, nextFloor);
    }

    private void generateAndEnterFloor(DungeonRun run, int floor) {
        run.generating = true;
        run.floorCleared = false;
        clearTreasureChestAndBankUnclaimed(run);
        cleanupRunMobs(run);
        schematicManager.releaseRun(run.runId);

        int opEvery = Math.max(1, plugin.getConfig().getInt("scaling.op-boss-every", 50));
        int miniEvery = Math.max(1, plugin.getConfig().getInt("scaling.miniboss-every", 10));
        boolean isOpBoss = (floor % opEvery == 0);
        boolean isMiniBoss = !isOpBoss && (floor % miniEvery == 0);

        Random rng = new Random(System.nanoTime() ^ (floor * 31337L));
        DungeonTheme theme = DungeonTheme.forFloor(floor, rng, run.lastTheme);
        run.lastTheme = theme;

        String chosenSchem = null;
        if (run.forcedArenaId != null) {
            if (schematicManager.containsArena(run.forcedArenaId)) {
                chosenSchem = run.forcedArenaId;
            }
            run.forcedArenaId = null;
        } else if (plugin.getConfig().getBoolean("schematics.enabled", true) && schematicManager.hasSchematics()) {
            if (isOpBoss) {
                if (plugin.getConfig().getBoolean("schematics.use-on-op-boss", true)) {
                    chosenSchem = schematicManager.pickRandomId(true, run.lastArenaId, rng);
                }
            } else {
                double chance = plugin.getConfig().getDouble("schematics.chance-regular-floor", 0.65);
                if (rng.nextDouble() < chance) {
                    chosenSchem = schematicManager.pickRandomId(false, run.lastArenaId, rng);
                }
            }
        }

        if (chosenSchem != null) {
            final String schemId = chosenSchem;
            run.lastArenaId = schemId;
            schematicManager.prepareArena(
                    dungeonWorld,
                    run.runId,
                    schemId,
                    isOpBoss ? theme : null,
                    progress -> {
                        for (Player p : getOnlineMembers(run)) {
                            p.sendMessage(plugin.color("&b[Dungeon] " + progress));
                        }
                    },
                    geom -> onArenaReady(run, floor, geom, geom.theme(), isOpBoss, isMiniBoss),
                    () -> {
                        if (!runsById.containsKey(run.runId)) return;
                        run.usedProcedural = true;
                        ChamberGenerator.Layout layout = generator.pickLayout(floor, isOpBoss, rng);
                        generator.generate(dungeonWorld, run.chamberBaseX(), BASE_Y, run.chamberBaseZ(run.chamberToggle),
                                floor, theme, layout, rng.nextLong(),
                                geom -> onArenaReady(run, floor, geom, theme, isOpBoss, isMiniBoss));
                    }
            );
            return;
        }

        run.usedProcedural = true;
        ChamberGenerator.Layout layout = generator.pickLayout(floor, isOpBoss, rng);
        int cx = run.chamberBaseX();
        int cz = run.chamberBaseZ(run.chamberToggle);
        generator.generate(dungeonWorld, cx, BASE_Y, cz, floor, theme, layout, rng.nextLong(),
                geom -> onArenaReady(run, floor, geom, theme, isOpBoss, isMiniBoss));
    }

    private void onArenaReady(DungeonRun run, int floor, ChamberGenerator.ChamberGeometry geom,
                              DungeonTheme theme, boolean isOpBoss, boolean isMiniBoss) {
        if (!runsById.containsKey(run.runId)) return;
        run.currentGeom = geom;
        run.generating = false;

        List<Player> online = getOnlineMembers(run);
        for (Player p : online) {
            p.setFallDistance(0f);
            p.teleport(geom.playerSpawn());
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
            p.showTitle(Title.title(
                    plugin.color(isOpBoss ? "&4&lFLOOR " + floor + " BOSS!" : "&b&lFloor " + floor),
                    plugin.color("&7" + geom.arenaName() + (isMiniBoss ? " &6- Mini-Boss" : "")),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(2), Duration.ofMillis(500))
            ));
            if (isOpBoss) {
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.7f);
            }
        }

        // Spawn floor enemies
        int partySize = Math.max(1, run.members.size());
        if (isOpBoss) {
            DungeonBossController.OpBossState boss = bossController.spawnOpBoss(
                    geom.bossSpawn(), run.runId, floor, partySize, theme);
            run.bossState = boss;
            if (boss != null) run.activeMobs.add(boss.entityId);
            run.pendingToSpawn = Math.min(8, 2 + partySize);
        } else if (isMiniBoss) {
            DungeonBossController.OpBossState mini = bossController.spawnMiniBoss(
                    geom.bossSpawn(), run.runId, floor, partySize, theme);
            run.bossState = mini;
            if (mini != null) run.activeMobs.add(mini.entityId);
            run.pendingToSpawn = 3 + partySize;
        } else {
            int base = Math.max(1, plugin.getConfig().getInt("scaling.base-mobs", 6));
            double perFloor = Math.max(0.0, plugin.getConfig().getDouble("scaling.mobs-per-floor", 0.35));
            run.pendingToSpawn = (int) Math.round(base + floor * perFloor + (partySize - 1) * 2);
        }
        spawnPendingBatch(run);
    }

    private void spawnPendingBatch(DungeonRun run) {
        if (run.pendingToSpawn <= 0 || run.currentGeom == null) return;
        int maxAlive = Math.max(1, plugin.getConfig().getInt("scaling.max-alive-per-room", 25));
        int canSpawn = Math.min(run.pendingToSpawn, maxAlive - run.activeMobs.size());
        if (canSpawn <= 0) return;

        List<Location> spots = run.currentGeom.mobSpawns();
        int partySize = Math.max(1, run.members.size());
        for (int i = 0; i < canSpawn; i++) {
            Location loc = spots.get(ThreadLocalRandom.current().nextInt(spots.size()));
            LivingEntity mob = bossController.spawnRegularMob(loc, run.runId, run.currentFloor, partySize);
            if (mob != null) run.activeMobs.add(mob.getUniqueId());
            run.pendingToSpawn--;
        }
    }

    private void onBossDefeatedInRun(DungeonRun run, List<Player> online) {
        DungeonBossController.OpBossState boss = run.bossState;
        run.bossState = null;
        if (boss == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(boss.bar);

        boolean wasOp = (run.currentFloor % Math.max(1, plugin.getConfig().getInt("scaling.op-boss-every", 50)) == 0);
        int tier = Math.max(1, run.currentFloor / Math.max(1, plugin.getConfig().getInt("scaling.op-boss-every", 50)));
        if (wasOp) {
            double opMoney = plugin.getConfig().getDouble("rewards.op-boss-bonus-money-per-tier", 100000.0) * tier;
            int coreCount = Math.min(4, tier);
            for (UUID u : run.members) {
                run.earnedMoney.merge(u, opMoney, Double::sum);
                List<ItemStack> chest = run.floorChestLoot.computeIfAbsent(u, k -> new ArrayList<>());
                chest.add(bossController.createCompatibleBossCore(coreCount));
                chest.add(new ItemStack(Material.TOTEM_OF_UNDYING, 1));
                chest.add(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, Math.min(4, tier)));
                chest.addAll(lootTable.rollOpBossExtras(run.currentFloor, tier));
            }
            List<String> names = new ArrayList<>();
            for (Player p : online) names.add(p.getName());
            String cleanTitle = boss.title.replaceAll("(?i)[&§][0-9A-FK-ORX]", "");
            Bukkit.broadcast(plugin.color("&5&l[DUNGEON] &d" + String.join(", ", names)
                    + " &eDEFEATED &4" + cleanTitle + " &ein the Infinite Dungeon!"));
            String msg = plugin.getConfig().getString("discord.op-boss-clear-message",
                    "🏰 **DUNGEON FLOOR {floor} CONQUERED!** **{players}** defeated **{boss}** in the Infinite Dungeon!");
            discord.sendMessage(msg
                    .replace("{floor}", String.valueOf(run.currentFloor))
                    .replace("{players}", String.join(", ", names))
                    .replace("{boss}", cleanTitle));
        } else {
            double bonus = plugin.getConfig().getDouble("rewards.miniboss-bonus-money", 10000.0);
            double coreChance = plugin.getConfig().getDouble("rewards.miniboss-core-chance", 0.20);
            for (UUID u : run.members) {
                run.earnedMoney.merge(u, bonus, Double::sum);
                List<ItemStack> chest = run.floorChestLoot.computeIfAbsent(u, k -> new ArrayList<>());
                if (ThreadLocalRandom.current().nextDouble() < coreChance) {
                    chest.add(bossController.createCompatibleBossCore(1));
                }
                chest.addAll(lootTable.rollMiniBossExtras(run.currentFloor));
            }
        }
    }

    private void onFloorCleared(DungeonRun run, List<Player> online) {
        run.floorCleared = true;
        if (run.currentGeom != null) {
            generator.ignitePortal(dungeonWorld, run.currentGeom);
        }
        int floor = run.currentFloor;
        double baseMoney = plugin.getConfig().getDouble("rewards.money-per-floor", 2000.0);
        double growth = plugin.getConfig().getDouble("rewards.money-floor-growth", 0.04);
        double floorMoney = baseMoney * (1.0 + growth * (floor - 1));
        int cpInterval = Math.max(1, plugin.getConfig().getInt("checkpoints.interval", 10));

        boolean spawnRegularChest = (floor % 5 != 0)
                && run.floorChestLoot.isEmpty()
                && ThreadLocalRandom.current().nextDouble() < plugin.getConfig().getDouble("loot.regular-floor-chest-chance", 0.35);

        for (UUID u : run.members) {
            run.earnedMoney.merge(u, floorMoney, Double::sum);
            if (floor % 5 == 0) {
                List<ItemStack> chest = run.floorChestLoot.computeIfAbsent(u, k -> new ArrayList<>());
                chest.add(new ItemStack(Material.DIAMOND, Math.min(16, 2 + floor / 10)));
                chest.add(new ItemStack(Material.GOLDEN_APPLE, 1));
                if (floor >= 20) chest.add(new ItemStack(Material.NETHERITE_SCRAP, 1));
                chest.addAll(lootTable.rollMilestoneExtras(floor));
            } else if (spawnRegularChest) {
                run.floorChestLoot.computeIfAbsent(u, k -> new ArrayList<>())
                        .addAll(lootTable.rollRegularFloorChest(floor));
            }
            Player p = Bukkit.getPlayer(u);
            int prevBest = dataStore.getBestFloor(u);
            dataStore.recordFloorCleared(u, p != null ? p.getName() : null, floor);
            if (p != null && p.isOnline()) {
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
                p.sendMessage(plugin.color("&a&lFloor " + floor + " cleared! &e+$" + plugin.formatMoney(floorMoney)
                        + " banked. &bWalk into the Portal for Floor " + (floor + 1) + "!"));
                if (floor % cpInterval == 0 && floor > prevBest) {
                    p.sendMessage(plugin.color("&d&lCHECKPOINT UNLOCKED! &eYou can now start from &fFloor " + (floor + 1) + " &ein /dungeon!"));
                }
            }
        }

        if (!run.floorChestLoot.isEmpty()) {
            spawnTreasureChest(run);
        }
    }

    private void spawnTreasureChest(DungeonRun run) {
        if (run.currentGeom == null || dungeonWorld == null) return;
        ChamberGenerator.ChamberGeometry geom = run.currentGeom;
        int cx = geom.portalX();
        int cy = geom.portalY() + 1;
        int cz = geom.portalZ() + 2;

        Block block = dungeonWorld.getBlockAt(cx, cy, cz);
        run.chestBlockLoc = block.getLocation();
        run.chestOriginalData = block.getBlockData().clone();

        BlockData chestData = Material.CHEST.createBlockData();
        if (chestData instanceof Directional dir) {
            dir.setFacing(BlockFace.SOUTH);
        }
        block.setBlockData(chestData, false);

        Location fx = block.getLocation().add(0.5, 0.9, 0.5);
        dungeonWorld.spawnParticle(Particle.TOTEM_OF_UNDYING, fx, 35, 0.6, 0.6, 0.6, 0.12);
        dungeonWorld.spawnParticle(Particle.END_ROD, fx, 20, 0.5, 0.6, 0.5, 0.05);

        int opEvery = Math.max(1, plugin.getConfig().getInt("scaling.op-boss-every", 50));
        boolean isOp = run.currentFloor % opEvery == 0;
        Sound openSnd = isOp ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.BLOCK_CHEST_OPEN;
        for (Player p : getOnlineMembers(run)) {
            p.playSound(p.getLocation(), openSnd, 1.0f, 1.0f);
            p.sendMessage(plugin.color("&6&l✦ TREASURE CHEST SPAWNED! &eRight-click the glowing chest in front of the Portal to claim your drops!"));
        }
    }

    private void clearTreasureChestAndBankUnclaimed(DungeonRun run) {
        if (run.chestBlockLoc != null && run.chestOriginalData != null && dungeonWorld != null) {
            run.chestBlockLoc.getBlock().setBlockData(run.chestOriginalData, false);
        }
        run.chestBlockLoc = null;
        run.chestOriginalData = null;

        for (Map.Entry<UUID, List<ItemStack>> e : new HashMap<>(run.floorChestLoot).entrySet()) {
            UUID u = e.getKey();
            if (run.claimedFloorChest.contains(u)) continue;
            List<ItemStack> unclaimed = e.getValue();
            if (unclaimed == null || unclaimed.isEmpty()) continue;
            run.earnedItems.computeIfAbsent(u, k -> new ArrayList<>()).addAll(unclaimed);
            Player p = Bukkit.getPlayer(u);
            String name = p != null ? p.getName() : dataStore.getPlayerName(u);
            if (name == null) name = u.toString().substring(0, 8);
            announceDrops(run, name, unclaimed, false);
            if (p != null && p.isOnline()) {
                p.sendMessage(plugin.color("&e[Treasure Chest] &7Unclaimed Floor " + run.currentFloor + " loot was safely banked for payout!"));
            }
        }
        run.floorChestLoot.clear();
        run.claimedFloorChest.clear();
    }

    private void openTreasureChestGui(DungeonRun run, Player player) {
        UUID u = player.getUniqueId();
        List<ItemStack> loot = run.floorChestLoot.get(u);
        if (loot == null || loot.isEmpty() || run.claimedFloorChest.contains(u)) {
            player.sendMessage(plugin.color("&7You already claimed your drops from this Treasure Chest!"));
            return;
        }

        GuiHolder holder = new GuiHolder(GuiHolder.Type.CHEST);
        Inventory inv = Bukkit.createInventory(holder, 27, plugin.guiComponent("&6&lFloor " + run.currentFloor + " Treasure Chest"));
        holder.setInventory(inv);

        ItemStack filler = fillerPane();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);

        int[] slots = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21};
        for (int i = 0; i < loot.size() && i < slots.length; i++) {
            ItemStack preview = loot.get(i).clone();
            ItemMeta meta = preview.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, "claim_chest");
                preview.setItemMeta(meta);
            }
            inv.setItem(slots[i], preview);
        }

        inv.setItem(22, guiItem(Material.EMERALD_BLOCK, "&a&lClaim All Loot",
                List.of("&7Click to collect all " + loot.size() + " drop(s)!", "&8Auto-claims when you close this menu."),
                "claim_chest"));

        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.9f, 1.0f);
        player.openInventory(inv);
    }

    private void claimChestLoot(DungeonRun run, Player player) {
        UUID u = player.getUniqueId();
        if (!run.claimedFloorChest.add(u)) return;
        List<ItemStack> loot = run.floorChestLoot.remove(u);
        if (loot == null || loot.isEmpty()) return;

        plugin.giveOrDrop(player, loot.toArray(new ItemStack[0]));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
        announceDrops(run, player.getName(), loot, true);
    }

    private void announceDrops(DungeonRun run, String playerName, List<ItemStack> loot, boolean announceToParty) {
        List<String> names = new ArrayList<>(loot.size());
        for (ItemStack item : loot) {
            names.add(lootTable.describeItem(item));
        }
        String joined = String.join("&7, &f", names);
        if (announceToParty) {
            for (Player member : getOnlineMembers(run)) {
                member.sendMessage(plugin.color("&6&l[Treasure Chest] &b" + playerName
                        + " &eopened the Floor " + run.currentFloor + " chest and got: &f" + joined));
            }
        }

        boolean broadcastRare = plugin.getConfig().getBoolean("loot.broadcast-rare-drops", true);
        for (ItemStack item : loot) {
            if (!lootTable.isBroadcastWorthy(item)) continue;
            String itemName = lootTable.describeItem(item);
            boolean mythic = lootTable.isMythic(item);
            if (broadcastRare) {
                String tag = mythic ? "&5&l[MYTHIC DROP] " : "&6&l[DUNGEON DROP] ";
                String color = mythic ? "&d" : "&e";
                Bukkit.broadcast(plugin.color(tag + "&b" + playerName + " &epulled " + color + itemName
                        + " &efrom a Floor " + run.currentFloor + " Treasure Chest!"));
            }
            if (mythic) {
                String tpl = plugin.getConfig().getString("discord.mythic-drop-message",
                        "✨ **MYTHIC DUNGEON DROP!** **{player}** pulled **{item}** on Floor {floor} of the Infinite Dungeon!");
                discord.sendMessage(tpl
                        .replace("{player}", playerName)
                        .replace("{item}", itemName)
                        .replace("{floor}", String.valueOf(run.currentFloor)));
            }
        }
    }

    private void endRun(DungeonRun run, String message, boolean teleportOut) {
        runsById.remove(run.runId);
        clearTreasureChestAndBankUnclaimed(run);
        cleanupRunMobs(run);
        schematicManager.releaseRun(run.runId);
        if (run.floorBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(run.floorBar);
        }
        if (run.bossState != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(run.bossState.bar);
            run.bossState = null;
        }

        for (UUID u : new ArrayList<>(run.members)) {
            playerRunId.remove(u);
            payoutAndReturn(run, u, message, teleportOut);
        }

        if (dungeonWorld != null && run.usedProcedural) {
            if (!plugin.isEnabled()) {
                generator.clearAreaSync(dungeonWorld, run.chamberBaseX(), BASE_Y, run.chamberBaseZ(0), 31, 19);
                generator.clearAreaSync(dungeonWorld, run.chamberBaseX(), BASE_Y, run.chamberBaseZ(1), 31, 19);
            } else {
                generator.clearAreaBatched(dungeonWorld, run.chamberBaseX(), BASE_Y, run.chamberBaseZ(0), 31, 19);
                generator.clearAreaBatched(dungeonWorld, run.chamberBaseX(), BASE_Y, run.chamberBaseZ(1), 31, 19);
            }
        }
    }

    private void payoutAndReturn(DungeonRun run, UUID uuid, String reason, boolean teleportOut) {
        double money = run.earnedMoney.getOrDefault(uuid, 0.0);
        List<ItemStack> items = new ArrayList<>(run.earnedItems.getOrDefault(uuid, List.of()));
        if (!run.claimedFloorChest.contains(uuid)) {
            List<ItemStack> chestLeft = run.floorChestLoot.remove(uuid);
            if (chestLeft != null && !chestLeft.isEmpty()) {
                run.claimedFloorChest.add(uuid);
                items.addAll(chestLeft);
                Player online = Bukkit.getPlayer(uuid);
                String name = online != null ? online.getName() : dataStore.getPlayerName(uuid);
                if (name == null) name = uuid.toString().substring(0, 8);
                announceDrops(run, name, chestLeft, false);
            }
        }
        Economy econ = plugin.getEconomy();
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        if (econ != null && money > 0.0) {
            econ.depositPlayer(op, money);
        }

        Player p = Bukkit.getPlayer(uuid);
        if (p != null && p.isOnline()) {
            if (run.floorBar != null) p.hideBossBar(run.floorBar);
            if (run.bossState != null) p.hideBossBar(run.bossState.bar);
            if (teleportOut) {
                Location exit = dataStore.getExitLocation();
                if (exit == null) exit = run.returnLocations.get(uuid);
                if (exit != null) {
                    if (p.isDead()) {
                        pendingRespawn.put(uuid, exit);
                    } else {
                        p.teleport(exit);
                    }
                }
            }
            if (!items.isEmpty()) {
                if (p.isDead()) {
                    pendingItemDelivery.computeIfAbsent(uuid, k -> new ArrayList<>()).addAll(items);
                } else {
                    plugin.giveOrDrop(p, items.toArray(new ItemStack[0]));
                }
            }
            if (reason != null && !reason.isEmpty()) p.sendMessage(plugin.color(reason));
            if (money > 0.0 || !items.isEmpty()) {
                p.sendMessage(plugin.color("&6[Dungeon Payout] &e$" + plugin.formatMoney(money)
                        + (items.isEmpty() ? "" : " &7+ " + items.size() + " loot stack(s)")));
            }
        } else if (!items.isEmpty()) {
            pendingItemDelivery.computeIfAbsent(uuid, k -> new ArrayList<>()).addAll(items);
        }
    }

    private void cleanupRunMobs(DungeonRun run) {
        for (UUID id : new ArrayList<>(run.activeMobs)) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        run.activeMobs.clear();
        if (run.bossState != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(run.bossState.bar);
            run.bossState = null;
        }
    }

    private List<Player> getOnlineMembers(DungeonRun run) {
        List<Player> out = new ArrayList<>();
        for (UUID u : run.members) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) out.add(p);
        }
        return out;
    }

    private Set<UUID> getPartyMembers(UUID uuid) {
        UUID leader = playerLeader.getOrDefault(uuid, uuid);
        Set<UUID> set = parties.get(leader);
        if (set == null || set.isEmpty()) return Set.of(uuid);
        return new LinkedHashSet<>(set);
    }

    // --- Event Listeners ---

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        if (!isDungeonWorld(victim.getWorld())) return;

        // No PvP inside dungeons
        if (victim instanceof Player && event.getDamager() instanceof Player) {
            event.setCancelled(true);
            return;
        }
        if (victim instanceof Player && event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnyEntityDamage(EntityDamageEvent event) {
        Entity victim = event.getEntity();
        if (!isDungeonWorld(victim.getWorld())) return;

        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.VOID && victim instanceof Player p) {
            String rId = playerRunId.get(p.getUniqueId());
            DungeonRun run = rId != null ? runsById.get(rId) : null;
            if (run != null && run.currentGeom != null) {
                event.setCancelled(true);
                p.setFallDistance(0f);
                p.teleport(run.currentGeom.playerSpawn());
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
                p.sendMessage(plugin.color("&eYou fell into the void — returned to the entrance!"));
                return;
            }
        }
        if (bossController.isDungeonMob(victim)) {
            if (cause == EntityDamageEvent.DamageCause.SUFFOCATION
                    || cause == EntityDamageEvent.DamageCause.FALL
                    || cause == EntityDamageEvent.DamageCause.DROWNING
                    || cause == EntityDamageEvent.DamageCause.CRAMMING) {
                event.setCancelled(true);
                return;
            }
        }

        // Virtual HP mitigation & Arcane Shield for OP Bosses (applies to ALL damage sources)
        if (bossController.isOpBoss(victim)
                && cause != EntityDamageEvent.DamageCause.VOID
                && cause != EntityDamageEvent.DamageCause.KILL) {
            String rId = bossController.getRunId(victim);
            DungeonRun run = rId != null ? runsById.get(rId) : null;
            if (run != null && run.bossState != null) {
                double dmg = event.getDamage() * run.bossState.damageMitigation;
                if (run.bossState.shieldTicks > 0) dmg *= 0.45;
                event.setDamage(Math.max(0.1, dmg));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerPortal(PlayerPortalEvent event) {
        if (!isDungeonWorld(event.getPlayer().getWorld())) return;
        event.setCancelled(true);
        String rId = playerRunId.get(event.getPlayer().getUniqueId());
        DungeonRun run = rId != null ? runsById.get(rId) : null;
        if (run != null && run.floorCleared && !run.generating) {
            advanceToFloor(run, run.currentFloor + 1);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityPortal(EntityPortalEvent event) {
        if (isDungeonWorld(event.getEntity().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        String rId = playerRunId.get(p.getUniqueId());
        if (rId == null) return;
        DungeonRun run = runsById.get(rId);
        if (run == null) return;

        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.getDrops().clear();
        event.setDroppedExp(0);

        run.livesRemaining--;
        if (run.livesRemaining <= 0) {
            endRun(run, "&c&lTEAM WIPED! &7All team lives lost — returned safely with your earned loot!", true);
        } else {
            if (run.currentGeom != null) {
                pendingRespawn.put(p.getUniqueId(), run.currentGeom.playerSpawn());
            }
            for (Player member : getOnlineMembers(run)) {
                member.sendMessage(plugin.color("&c☠ &f" + p.getName() + " &cdied! Team lives left: &f" + run.livesRemaining));
            }
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        Location target = pendingRespawn.remove(p.getUniqueId());
        if (target != null) {
            event.setRespawnLocation(target);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
            }, 2L);
        }
        flushPendingItems(p);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (!p.isDead()) flushPendingItems(p);
    }

    private void flushPendingItems(Player p) {
        List<ItemStack> items = pendingItemDelivery.remove(p.getUniqueId());
        if (items == null || items.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) plugin.giveOrDrop(p, items.toArray(new ItemStack[0]));
        }, 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID u = p.getUniqueId();
        String rId = playerRunId.remove(u);
        if (rId != null) {
            DungeonRun run = runsById.get(rId);
            if (run != null) {
                run.members.remove(u);
                payoutAndReturn(run, u, null, false);
                if (run.members.isEmpty()) endRun(run, null, false);
            }
        }
        leaveParty(u);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        if (!bossController.isDungeonMob(event.getEntity())) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
    }

    @EventHandler(ignoreCancelled = true)
    public void onNaturalSpawn(CreatureSpawnEvent event) {
        if (isDungeonWorld(event.getLocation().getWorld())
                && event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld()) && !event.getPlayer().hasPermission("windrisedungeons.admin")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld()) && !event.getPlayer().hasPermission("windrisedungeons.admin")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFireballLaunch(ProjectileLaunchEvent event) {
        if (event.getEntity() instanceof Fireball fb && isDungeonWorld(fb.getWorld())) {
            fb.setIsIncendiary(false);
            fb.setYield(0f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) {
            event.blockList().clear();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        if (isDungeonWorld(event.getLocation().getWorld())) event.blockList().clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        if (isDungeonWorld(event.getBlock().getWorld())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (!(event instanceof EntityCombustByBlockEvent) && !(event instanceof EntityCombustByEntityEvent)
                && bossController.isDungeonMob(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    // --- Chest GUIs ---

    public void openMainGui(Player player) {
        GuiHolder holder = new GuiHolder(GuiHolder.Type.MAIN);
        Inventory inv = Bukkit.createInventory(holder, 36, plugin.guiComponent("&5&lInfinite Dungeon"));
        holder.setInventory(inv);

        ItemStack filler = fillerPane();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);

        int interval = Math.max(1, plugin.getConfig().getInt("checkpoints.interval", 10));
        int best = dataStore.getBestFloor(player.getUniqueId());
        List<Integer> cps = dataStore.getUnlockedCheckpoints(player.getUniqueId(), interval);
        int partySize = getPartyMembers(player.getUniqueId()).size();

        inv.setItem(4, guiItem(Material.NETHER_STAR, "&5&lYour Progress", List.of(
                "&eBest Floor Cleared: &f" + best,
                "&eParty Size: &f" + partySize + "/4",
                "&7Invite friends: &f/dungeon invite <player>",
                "&7Every 50th floor spawns an &4OP Boss&7!"
        ), null));

        // Show up to 7 highest unlocked checkpoints across row 2 (slots 10..16)
        int startIdx = Math.max(0, cps.size() - 7);
        int slot = 10;
        for (int i = startIdx; i < cps.size() && slot <= 16; i++) {
            int cp = cps.get(i);
            boolean isBossJump = (cp % 50 == 1 && cp > 1);
            inv.setItem(slot++, guiItem(
                    cp == 1 ? Material.IRON_SWORD : (isBossJump ? Material.NETHERITE_SWORD : Material.ENDER_PEARL),
                    cp == 1 ? "&a&lStart Floor 1" : "&b&lCheckpoint: Floor " + cp,
                    List.of("&7Click to enter with your party!", "&7Team lives: &c3 &7| Keep Inventory: &aON"),
                    "start_" + cp
            ));
        }

        inv.setItem(21, guiItem(Material.GOLD_INGOT, "&6&lDeepest Floor Top 10",
                List.of("&7See who climbed the deepest!"), "open_top"));
        if (playerRunId.containsKey(player.getUniqueId())) {
            inv.setItem(23, guiItem(Material.BARRIER, "&c&lLeave Current Dungeon",
                    List.of("&7Cash out earned rewards and exit."), "leave_dg"));
        } else {
            inv.setItem(23, guiItem(Material.BOOK, "&e&lHow It Works", List.of(
                    "&7• Infinite floors with changing themes",
                    "&7• Enter the Portal when cleared to go deeper",
                    "&7• Mini-Boss every 10 floors",
                    "&7• OP Multi-Phase Boss every 50 floors!",
                    "&7• Checkpoints unlock every 10 floors"
            ), null));
        }

        player.openInventory(inv);
    }

    public void openTopGui(Player player) {
        GuiHolder holder = new GuiHolder(GuiHolder.Type.TOP);
        Inventory inv = Bukkit.createInventory(holder, 45, plugin.guiComponent("&6Dungeon Top 10"));
        holder.setInventory(inv);
        ItemStack filler = fillerPane();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);

        Map<UUID, Integer> snap = dataStore.getBestFloorSnapshot();
        List<Map.Entry<UUID, Integer>> sorted = new ArrayList<>(snap.entrySet());
        sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

        int[] topSlots = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};
        for (int i = 0; i < Math.min(10, sorted.size()); i++) {
            Map.Entry<UUID, Integer> e = sorted.get(i);
            String name = dataStore.getPlayerName(e.getKey());
            if (name == null) name = Bukkit.getOfflinePlayer(e.getKey()).getName();
            if (name == null) name = e.getKey().toString().substring(0, 8);
            inv.setItem(topSlots[i], playerHead(e.getKey(), "&e#" + (i + 1) + " &b" + name,
                    List.of("&7Deepest Floor: &f" + e.getValue())));
        }
        inv.setItem(40, playerHead(player.getUniqueId(), "&b&lYour Best Floor",
                List.of("&eBest Floor: &f" + dataStore.getBestFloor(player.getUniqueId()))));
        inv.setItem(36, guiItem(Material.ARROW, "&7Back", List.of("&8Return to Dungeon menu"), "open_main"));
        player.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChestInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Player p = event.getPlayer();
        if (!isDungeonWorld(p.getWorld())) return;
        String rId = playerRunId.get(p.getUniqueId());
        DungeonRun run = rId != null ? runsById.get(rId) : null;
        if (run == null || run.chestBlockLoc == null) return;
        Location clicked = event.getClickedBlock().getLocation();
        if (clicked.getBlockX() == run.chestBlockLoc.getBlockX()
                && clicked.getBlockY() == run.chestBlockLoc.getBlockY()
                && clicked.getBlockZ() == run.chestBlockLoc.getBlockZ()) {
            event.setCancelled(true);
            if (event.getHand() != EquipmentSlot.HAND) return;
            openTreasureChestGui(run, p);
        }
    }

    @EventHandler
    public void onGuiClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof GuiHolder holder)) return;
        if (holder.getType() != GuiHolder.Type.CHEST) return;
        if (!(event.getPlayer() instanceof Player player)) return;
        String rId = playerRunId.get(player.getUniqueId());
        DungeonRun run = rId != null ? runsById.get(rId) : null;
        if (run != null) {
            claimChestLoot(run, player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof GuiHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (holder.getType() == GuiHolder.Type.CHEST) {
            String rId = playerRunId.get(player.getUniqueId());
            DungeonRun run = rId != null ? runsById.get(rId) : null;
            if (run != null) claimChestLoot(run, player);
            player.closeInventory();
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;
        String action = clicked.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
        if (action == null) return;

        if (action.startsWith("start_")) {
            int floor = Integer.parseInt(action.substring("start_".length()));
            player.closeInventory();
            startNewRun(player, floor);
        } else if ("open_top".equals(action)) {
            openTopGui(player);
        } else if ("open_main".equals(action)) {
            openMainGui(player);
        } else if ("leave_dg".equals(action)) {
            player.closeInventory();
            handleLeave(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGuiDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) {
            event.setCancelled(true);
        }
    }

    // --- Commands ---

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("Use /dungeon setexit or /dungeon reload in-game.");
                return true;
            }
            openMainGui(p);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "start" -> {
                if (!(sender instanceof Player p)) return true;
                int floor = 1;
                if (args.length >= 2) {
                    try { floor = Math.max(1, Integer.parseInt(args[1])); }
                    catch (NumberFormatException e) { p.sendMessage(plugin.color("&cInvalid floor number.")); return true; }
                }
                String forcedArena = null;
                if (args.length >= 3) {
                    String candidate = args[2].toLowerCase(Locale.ROOT);
                    if (!schematicManager.containsArena(candidate)) {
                        p.sendMessage(plugin.color("&cUnknown arena '&f" + args[2] + "&c'. Use &f/dungeon arenas &cto list them."));
                        return true;
                    }
                    forcedArena = candidate;
                }
                startNewRun(p, floor, forcedArena);
            }
            case "arenas" -> {
                Collection<SchematicArenaManager.ArenaMeta> arenas = schematicManager.getArenas();
                if (arenas.isEmpty()) {
                    sender.sendMessage(plugin.color("&eNo schematic dungeon arenas loaded."));
                    return true;
                }
                sender.sendMessage(plugin.color("&bSchematic Dungeon Arenas (&f" + arenas.size() + "&b):"));
                for (SchematicArenaManager.ArenaMeta m : arenas) {
                    sender.sendMessage(plugin.color("&7- &f" + m.id() + " &8(&d" + m.displayName() + "&8, theme: " + m.theme().getDisplayName() + ")"));
                }
            }
            case "invite" -> {
                if (!(sender instanceof Player p)) return true;
                handleInvite(p, args);
            }
            case "accept" -> {
                if (!(sender instanceof Player p)) return true;
                handleAccept(p);
            }
            case "leave" -> {
                if (!(sender instanceof Player p)) return true;
                handleLeave(p);
            }
            case "top" -> {
                if (!(sender instanceof Player p)) return true;
                openTopGui(p);
            }
            case "setexit" -> {
                if (!sender.hasPermission("windrisedungeons.admin")) {
                    sender.sendMessage(plugin.color("&cNo permission.")); return true;
                }
                if (!(sender instanceof Player p)) return true;
                dataStore.setExitLocation(p.getLocation());
                p.sendMessage(plugin.color("&aDungeon exit location saved!"));
            }
            case "testloot" -> {
                if (!sender.hasPermission("windrisedungeons.admin")) {
                    sender.sendMessage(plugin.color("&cNo permission.")); return true;
                }
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("This command can only be used in-game."); return true;
                }
                int floor = 50;
                if (args.length >= 2) {
                    try { floor = Math.max(1, Integer.parseInt(args[1])); }
                    catch (NumberFormatException e) { p.sendMessage(plugin.color("&cInvalid floor number.")); return true; }
                }
                int opEvery = Math.max(1, plugin.getConfig().getInt("scaling.op-boss-every", 50));
                int miniEvery = Math.max(1, plugin.getConfig().getInt("scaling.miniboss-every", 10));
                List<ItemStack> drops = new ArrayList<>();
                if (floor % 5 == 0) {
                    drops.add(new ItemStack(Material.DIAMOND, Math.min(16, 2 + floor / 10)));
                    drops.add(new ItemStack(Material.GOLDEN_APPLE, 1));
                    if (floor >= 20) drops.add(new ItemStack(Material.NETHERITE_SCRAP, 1));
                    drops.addAll(lootTable.rollMilestoneExtras(floor));
                }
                if (floor % opEvery == 0) {
                    int tier = Math.max(1, floor / opEvery);
                    drops.add(bossController.createCompatibleBossCore(Math.min(4, tier)));
                    drops.add(new ItemStack(Material.TOTEM_OF_UNDYING, 1));
                    drops.add(new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, Math.min(4, tier)));
                    drops.addAll(lootTable.rollOpBossExtras(floor, tier));
                } else if (floor % miniEvery == 0) {
                    drops.addAll(lootTable.rollMiniBossExtras(floor));
                }
                if (drops.isEmpty()) {
                    drops.addAll(lootTable.rollRegularFloorChest(floor));
                }
                plugin.giveOrDrop(p, drops.toArray(new ItemStack[0]));
                p.sendMessage(plugin.color("&aRolled Floor &f" + floor + " &aloot (" + drops.size() + " item stack(s)):"));
                for (ItemStack d : drops) {
                    String badge = lootTable.isMythic(d) ? " &5[MYTHIC BROADCAST]"
                            : (lootTable.isBroadcastWorthy(d) ? " &6[RARE BROADCAST]" : "");
                    p.sendMessage(plugin.color("&7- &e" + lootTable.describeItem(d) + badge));
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("windrisedungeons.admin")) {
                    sender.sendMessage(plugin.color("&cNo permission.")); return true;
                }
                plugin.reloadConfig();
                schematicManager.init();
                sender.sendMessage(plugin.color("&aWindRiseDungeons config & schematics reloaded!"));
            }
            default -> sender.sendMessage(plugin.color("&eUsage: /dungeon [start [floor] [arena] | arenas | invite <player> | accept | leave | top | setexit | testloot <floor> | reload]"));
        }
        return true;
    }

    private void handleInvite(Player leader, String[] args) {
        if (args.length < 2) {
            leader.sendMessage(plugin.color("&eUsage: /dungeon invite <player>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null || target.equals(leader)) {
            leader.sendMessage(plugin.color("&cPlayer not found."));
            return;
        }
        int maxSize = Math.max(1, plugin.getConfig().getInt("party.max-size", 4));
        if (getPartyMembers(leader.getUniqueId()).size() >= maxSize) {
            leader.sendMessage(plugin.color("&cYour party is full (max " + maxSize + ")."));
            return;
        }
        long timeout = plugin.getConfig().getLong("party.invite-timeout-seconds", 60L) * 1000L;
        pendingInvites.put(target.getUniqueId(), new PartyInvite(leader.getUniqueId(), System.currentTimeMillis() + timeout));
        leader.sendMessage(plugin.color("&aInvited &f" + target.getName() + " &ato your dungeon party!"));
        target.sendMessage(plugin.color("&b[Dungeon] &f" + leader.getName() + " &einvited you to a party! Run &f/dungeon accept"));
    }

    private void handleAccept(Player player) {
        PartyInvite inv = pendingInvites.remove(player.getUniqueId());
        if (inv == null || System.currentTimeMillis() > inv.expiresAtMs()) {
            player.sendMessage(plugin.color("&cNo active dungeon invite found."));
            return;
        }
        Player leader = Bukkit.getPlayer(inv.leaderId());
        if (leader == null || !leader.isOnline()) {
            player.sendMessage(plugin.color("&cThat party leader is no longer online."));
            return;
        }
        leaveParty(player.getUniqueId());
        Set<UUID> members = parties.computeIfAbsent(leader.getUniqueId(), k -> {
            Set<UUID> s = new LinkedHashSet<>();
            s.add(k);
            return s;
        });
        members.add(player.getUniqueId());
        playerLeader.put(leader.getUniqueId(), leader.getUniqueId());
        playerLeader.put(player.getUniqueId(), leader.getUniqueId());
        player.sendMessage(plugin.color("&aJoined &f" + leader.getName() + "&a's dungeon party!"));
        leader.sendMessage(plugin.color("&a" + player.getName() + " joined your dungeon party! (" + members.size() + "/4)"));
    }

    private void handleLeave(Player player) {
        UUID u = player.getUniqueId();
        String rId = playerRunId.remove(u);
        if (rId != null) {
            DungeonRun run = runsById.get(rId);
            if (run != null) {
                run.members.remove(u);
                payoutAndReturn(run, u, "&eYou left the dungeon and received your earned rewards.", true);
                if (run.members.isEmpty()) endRun(run, null, false);
                return;
            }
        }
        if (leaveParty(u)) {
            player.sendMessage(plugin.color("&eYou left your dungeon party."));
        } else {
            player.sendMessage(plugin.color("&eYou are not inside a dungeon or party."));
        }
    }

    private boolean leaveParty(UUID u) {
        UUID leader = playerLeader.remove(u);
        if (leader == null) return false;
        Set<UUID> set = parties.get(leader);
        if (set == null) return false;
        set.remove(u);
        if (leader.equals(u)) {
            for (UUID m : new ArrayList<>(set)) playerLeader.remove(m);
            parties.remove(leader);
        } else if (set.size() <= 1) {
            parties.remove(leader);
            playerLeader.remove(leader);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            for (String s : List.of("start", "arenas", "invite", "accept", "leave", "top")) {
                if (s.startsWith(p)) out.add(s);
            }
            if (sender.hasPermission("windrisedungeons.admin")) {
                for (String s : List.of("setexit", "testloot", "reload")) {
                    if (s.startsWith(p)) out.add(s);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("testloot") && sender.hasPermission("windrisedungeons.admin")) {
            String p = args[1];
            for (String s : List.of("5", "10", "30", "50", "100", "150")) {
                if (s.startsWith(p)) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("invite")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase(Locale.ROOT).startsWith(p)) out.add(pl.getName());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("start")) {
            String p = args[2].toLowerCase(Locale.ROOT);
            for (String id : schematicManager.getAvailableIds()) {
                if (id.startsWith(p)) out.add(id);
            }
        }
        return out;
    }

    private ItemStack guiItem(Material mat, String name, List<String> loreLines, String action) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(plugin.guiComponent(name));
        if (loreLines != null && !loreLines.isEmpty()) {
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String s : loreLines) lore.add(plugin.guiComponent(s));
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        if (action != null) meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack playerHead(UUID uuid, String name, List<String> loreLines) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(uuid));
            meta.displayName(plugin.guiComponent(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String s : loreLines) lore.add(plugin.guiComponent(s));
            meta.lore(lore);
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack fillerPane() {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            meta.setHideTooltip(true);
            item.setItemMeta(meta);
        }
        return item;
    }
}
