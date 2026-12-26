package me.windrise.gear;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class WaveManager implements CommandExecutor, TabCompleter, Listener {
    private enum State {
        IDLE,
        COUNTDOWN,
        ACTIVE
    }

    private record LengthOption(int waves, int weight) {}
    private record Milestone(Material material, int amount, int minWave, double chance) {}

    private static final EnumSet<EntityType> FORBIDDEN_MOBS = EnumSet.of(
            EntityType.CREEPER,
            EntityType.GHAST,
            EntityType.RAVAGER
    );

    private static final int POTION_DURATION_TICKS = 20 * 600; // 10 minutes

    private final GearPlugin plugin;
    private final DataStore dataStore;
    private final ItemFactory items;

    private final NamespacedKey waveMobKey;
    private final NamespacedKey waveBossKey;
    private final NamespacedKey waveFinalBossKey;

    private State state = State.IDLE;
    private BukkitTask scheduleTask;
    private BukkitTask loopTask;

    private int countdownTotal = 0;
    private int countdownRemaining = 0;

    private int currentWave = 0;
    private int totalWaves = 5;
    private int wavesCleared = 0;
    private int miniBossesDefeated = 0;
    private int waveTotalToSpawn = 0;
    private int pendingToSpawn = 0;
    private int waveSecondsElapsed = 0;
    private int emptyArenaSeconds = 0;
    private int betweenWaveSeconds = 0;

    private double currentHealthMult = 1.0;
    private double currentDamageMult = 1.0;
    private int currentLivingParticipants = 1;

    private UUID activeBossId;
    private boolean activeBossIsFinal = false;
    private final Set<UUID> activeMobs = new HashSet<>();
    private final Set<UUID> participants = new HashSet<>();
    private final Set<UUID> deadParticipants = new HashSet<>();
    private final Set<UUID> paidOut = new HashSet<>();
    private final Map<UUID, Double> damageDealt = new HashMap<>();
    private final Map<UUID, Double> pendingMoney = new HashMap<>();
    private final Map<UUID, Integer> pendingCores = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingItems = new HashMap<>();
    private final Map<UUID, List<ItemStack>> pendingRespawnItems = new HashMap<>();

    private BossBar progressBar;
    private BossBar bossBar;

    public WaveManager(GearPlugin plugin, DataStore dataStore, ItemFactory items) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.items = items;
        this.waveMobKey = new NamespacedKey(plugin, "wave_mob");
        this.waveBossKey = new NamespacedKey(plugin, "wave_boss");
        this.waveFinalBossKey = new NamespacedKey(plugin, "wave_final_boss");
    }

    public boolean isWaveMob(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(waveMobKey, PersistentDataType.BYTE);
    }

    public boolean isWaveBoss(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(waveBossKey, PersistentDataType.BYTE);
    }

    public boolean isEventRunning() {
        return state != State.IDLE;
    }

    public void startScheduler() {
        cancelScheduleTask();
        int minMin = Math.max(1, plugin.getConfig().getInt("wave.schedule.min-minutes", 45));
        int maxMin = Math.max(minMin, plugin.getConfig().getInt("wave.schedule.max-minutes", 90));
        int chosenMin = minMin == maxMin
                ? minMin
                : ThreadLocalRandom.current().nextInt(minMin, maxMin + 1);
        long delayTicks = chosenMin * 60L * 20L;

        scheduleTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            scheduleTask = null;
            if (state == State.IDLE && dataStore.getWaveCenter() != null) {
                int minOnline = Math.max(1, plugin.getConfig().getInt("wave.schedule.min-players-online", 2));
                if (Bukkit.getOnlinePlayers().size() >= minOnline) {
                    int cd = Math.max(5, plugin.getConfig().getInt("wave.countdown-seconds", 120));
                    int waves = pickWeightedLength();
                    startCountdown(cd, waves);
                    return;
                }
            }
            startScheduler();
        }, delayTicks);
    }

    public void onConfigReload() {
        if (state == State.IDLE) {
            startScheduler();
        }
    }

    public void shutdown() {
        cancelScheduleTask();
        cancelLoopTask();
        despawnAllWaveMobs();
        clearBossBars();
        state = State.IDLE;
        resetRunData();
    }

    private void cancelScheduleTask() {
        if (scheduleTask != null) {
            scheduleTask.cancel();
            scheduleTask = null;
        }
    }

    private void cancelLoopTask() {
        if (loopTask != null) {
            loopTask.cancel();
            loopTask = null;
        }
    }

    private void resetRunData() {
        currentWave = 0;
        wavesCleared = 0;
        miniBossesDefeated = 0;
        waveTotalToSpawn = 0;
        pendingToSpawn = 0;
        waveSecondsElapsed = 0;
        emptyArenaSeconds = 0;
        betweenWaveSeconds = 0;
        currentHealthMult = 1.0;
        currentDamageMult = 1.0;
        currentLivingParticipants = 1;
        activeBossId = null;
        activeBossIsFinal = false;
        activeMobs.clear();
        participants.clear();
        deadParticipants.clear();
        paidOut.clear();
        damageDealt.clear();
        pendingMoney.clear();
        pendingCores.clear();
        pendingItems.clear();
    }

    private int pickWeightedLength() {
        List<LengthOption> options = new ArrayList<>();
        for (Map<?, ?> map : plugin.getConfig().getMapList("wave.length-options")) {
            int waves = readInt(map, "waves", 0);
            int weight = readInt(map, "weight", 0);
            if (waves > 0 && weight > 0) {
                options.add(new LengthOption(waves, weight));
            }
        }
        if (options.isEmpty()) {
            options = List.of(
                    new LengthOption(5, 30),
                    new LengthOption(15, 30),
                    new LengthOption(20, 20),
                    new LengthOption(35, 15),
                    new LengthOption(50, 5)
            );
        }
        int totalWeight = 0;
        for (LengthOption opt : options) totalWeight += opt.weight();
        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        int acc = 0;
        for (LengthOption opt : options) {
            acc += opt.weight();
            if (roll < acc) return opt.waves();
        }
        return options.get(0).waves();
    }

    private static int readInt(Map<?, ?> map, String key, int fallback) {
        Object val = map.get(key);
        if (val instanceof Number n) return n.intValue();
        if (val != null) {
            try {
                return Integer.parseInt(val.toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static double readDouble(Map<?, ?> map, String key, double fallback) {
        Object val = map.get(key);
        if (val instanceof Number n) return n.doubleValue();
        if (val != null) {
            try {
                return Double.parseDouble(val.toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(plugin.color("&eUsage: /wave <join | setcenter | radius <n> | start [waves] | stop>"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> handleJoin(sender);
            case "setcenter" -> handleSetCenter(sender);
            case "radius" -> handleRadius(sender, args);
            case "start" -> handleStart(sender, args);
            case "stop" -> handleStop(sender);
            default -> sender.sendMessage(plugin.color("&eUsage: /wave <join | setcenter | radius <n> | start [waves] | stop>"));
        }
        return true;
    }

    private void handleSetCenter(CommandSender sender) {
        if (!requireAdmin(sender)) return;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        dataStore.setWaveCenter(player.getLocation());
        player.sendMessage(plugin.color("&aWave arena center saved! Radius is currently &f" + (int) dataStore.getWaveRadius() + " &ablocks."));
    }

    private void handleRadius(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) return;
        if (args.length < 2) {
            sender.sendMessage(plugin.color("&eUsage: /wave radius <5-200> (current: " + (int) dataStore.getWaveRadius() + ")"));
            return;
        }
        double radius;
        try {
            radius = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            sender.sendMessage(plugin.color("&cInvalid radius number."));
            return;
        }
        if (!Double.isFinite(radius) || radius < 5.0 || radius > 200.0) {
            sender.sendMessage(plugin.color("&cRadius must be between 5 and 200."));
            return;
        }
        dataStore.setWaveRadius(radius);
        sender.sendMessage(plugin.color("&aWave arena radius set to &f" + (int) radius + " &ablocks."));
    }

    private void handleJoin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        if (state == State.IDLE) {
            player.sendMessage(plugin.color("&cNo wave event is currently active."));
            return;
        }
        Location center = dataStore.getWaveCenter();
        if (center == null) {
            player.sendMessage(plugin.color("&cThe wave arena is not configured or its world is unavailable."));
            return;
        }
        if (state == State.ACTIVE && deadParticipants.contains(player.getUniqueId())) {
            player.sendMessage(plugin.color("&cYou were already defeated in this wave event."));
            return;
        }
        player.teleport(findSafeLocation(center, Math.min(3.0, dataStore.getWaveRadius() * 0.25)));
        if (state == State.ACTIVE) {
            participants.add(player.getUniqueId());
            if (progressBar != null) player.showBossBar(progressBar);
            if (bossBar != null) player.showBossBar(bossBar);
        } else if (progressBar != null) {
            player.showBossBar(progressBar);
        }
        player.sendMessage(plugin.color("&aTeleported to the &6Wave Arena &7(" + totalWaves + " waves)&a!"));
    }

    private void handleStart(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) return;
        Location center = dataStore.getWaveCenter();
        if (center == null) {
            sender.sendMessage(plugin.color("&cSet the arena center first with /wave setcenter."));
            return;
        }
        if (state == State.ACTIVE) {
            sender.sendMessage(plugin.color("&cA wave event is already running."));
            return;
        }

        Integer forcedWaves = null;
        if (args.length >= 2) {
            try {
                int parsed = Integer.parseInt(args[1]);
                if (parsed < 1 || parsed > 100) {
                    sender.sendMessage(plugin.color("&cWave count must be between 1 and 100."));
                    return;
                }
                forcedWaves = parsed;
            } catch (NumberFormatException e) {
                sender.sendMessage(plugin.color("&cInvalid wave count: " + args[1]));
                return;
            }
        }

        int chosenWaves = forcedWaves != null ? forcedWaves : (state == State.COUNTDOWN ? totalWaves : pickWeightedLength());
        List<Player> inArena = getEligiblePlayersInArena(center);

        if (state == State.COUNTDOWN) {
            if (inArena.isEmpty()) {
                sender.sendMessage(plugin.color("&cNobody is inside the arena yet. Use /wave join first."));
                return;
            }
            beginActiveEvent(chosenWaves);
            sender.sendMessage(plugin.color("&aSkipped countdown and started a &f" + chosenWaves + "-wave &aevent!"));
            return;
        }

        if (!inArena.isEmpty()) {
            cancelScheduleTask();
            beginActiveEvent(chosenWaves);
            sender.sendMessage(plugin.color("&aStarted a &f" + chosenWaves + "-wave &aevent!"));
        } else {
            cancelScheduleTask();
            int cd = Math.max(5, plugin.getConfig().getInt("wave.admin-empty-arena-countdown-seconds", 15));
            startCountdown(cd, chosenWaves);
            sender.sendMessage(plugin.color("&eNobody is in the arena yet; started a " + cd + "s countdown for a &f" + chosenWaves + "-wave &eevent."));
        }
    }

    private void handleStop(CommandSender sender) {
        if (!requireAdmin(sender)) return;
        if (state == State.IDLE) {
            sender.sendMessage(plugin.color("&eNo wave event is running."));
            return;
        }
        cancelLoopTask();
        int cleared = wavesCleared;
        if (state == State.ACTIVE) {
            payoutAllRemaining();
        }
        despawnAllWaveMobs();
        clearBossBars();
        state = State.IDLE;
        resetRunData();
        Bukkit.broadcast(plugin.color("&c&l[Wave Event] &7Stopped by an admin after &f" + cleared + " &7wave(s) cleared."));
        startScheduler();
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission("windrisegear.admin")) {
            sender.sendMessage(plugin.color("&cYou do not have permission to do that."));
            return false;
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            addMatch(out, prefix, "join");
            if (sender.hasPermission("windrisegear.admin")) {
                addMatch(out, prefix, "setcenter");
                addMatch(out, prefix, "radius");
                addMatch(out, prefix, "start");
                addMatch(out, prefix, "stop");
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("start") && sender.hasPermission("windrisegear.admin")) {
            String prefix = args[1];
            for (String w : List.of("5", "15", "20", "35", "50")) {
                if (w.startsWith(prefix)) out.add(w);
            }
        }
        return out;
    }

    private void startCountdown(int seconds, int plannedWaves) {
        cancelLoopTask();
        clearBossBars();
        resetRunData();

        state = State.COUNTDOWN;
        totalWaves = plannedWaves;
        countdownTotal = seconds;
        countdownRemaining = seconds;

        progressBar = BossBar.bossBar(
                plugin.color("&6&lWave Event (" + totalWaves + " waves) in " + formatTime(seconds)),
                1.0f,
                BossBar.Color.YELLOW,
                BossBar.Overlay.PROGRESS
        );
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(progressBar);
        }
        announceCountdown(seconds);

        loopTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != State.COUNTDOWN) return;
            countdownRemaining--;
            if (countdownRemaining <= 0) {
                Location center = dataStore.getWaveCenter();
                if (center == null || getEligiblePlayersInArena(center).isEmpty()) {
                    cancelLoopTask();
                    clearBossBars();
                    state = State.IDLE;
                    Bukkit.broadcast(plugin.color("&6&l[Wave Event] &7Cancelled because no players entered the arena."));
                    startScheduler();
                    return;
                }
                beginActiveEvent(totalWaves);
                return;
            }

            if (progressBar != null) {
                float progress = Math.max(0f, Math.min(1f, (float) countdownRemaining / Math.max(1, countdownTotal)));
                progressBar.progress(progress);
                progressBar.name(plugin.color("&6&lWave Event (" + totalWaves + " waves) in " + formatTime(countdownRemaining)));
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(progressBar);
                }
            }

            if (countdownRemaining == 60 || countdownRemaining == 30 || countdownRemaining == 10
                    || (countdownRemaining <= 5 && countdownRemaining >= 1)) {
                announceCountdown(countdownRemaining);
            }
        }, 20L, 20L);
    }

    private void announceCountdown(int seconds) {
        String timeStr = formatTime(seconds);
        Bukkit.broadcast(plugin.color("&6&l[Wave Event] &eA &f" + totalWaves + "-wave &eevent starts in &f" + timeStr
                + "&e! Use &f/wave join &eor &f/central &eto join the arena!"));
        Title title = Title.title(
                plugin.color("&6&l" + totalWaves + "-Wave Event Starting!"),
                plugin.color("&eUse /wave join or /central &7(" + timeStr + ")"),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(2), Duration.ofMillis(500))
        );
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(title);
        }
    }

    private void beginActiveEvent(int waveCount) {
        cancelLoopTask();
        clearBossBars();
        resetRunData();

        state = State.ACTIVE;
        totalWaves = Math.max(1, waveCount);

        Location center = dataStore.getWaveCenter();
        if (center == null) {
            state = State.IDLE;
            startScheduler();
            return;
        }
        for (Player p : getEligiblePlayersInArena(center)) {
            participants.add(p.getUniqueId());
        }

        progressBar = BossBar.bossBar(
                plugin.color("&c&lWave Event (" + totalWaves + " waves)"),
                1.0f,
                BossBar.Color.PURPLE,
                BossBar.Overlay.PROGRESS
        );

        Bukkit.broadcast(plugin.color("&6&l[Wave Event] &aA &f" + totalWaves + "-wave &abattle has begun! Use &f/wave join &ato defend the arena."));
        spawnNextWave();

        loopTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickActiveEvent, 20L, 20L);
    }

    private void tickActiveEvent() {
        if (state != State.ACTIVE) return;
        Location center = dataStore.getWaveCenter();
        if (center == null) {
            finishFailure("The arena world became unavailable.");
            return;
        }

        List<Player> inArena = getEligiblePlayersInArena(center);
        for (Player p : inArena) {
            participants.add(p.getUniqueId());
        }

        if (inArena.isEmpty()) {
            emptyArenaSeconds++;
            int grace = Math.max(5, plugin.getConfig().getInt("wave.empty-arena-grace-seconds", 20));
            if (emptyArenaSeconds >= grace) {
                finishFailure("No defenders remained inside the arena.");
                return;
            }
        } else {
            emptyArenaSeconds = 0;
        }

        // Clean dead/invalid mob UUIDs and leash escaped mobs inside arena
        double maxDistSq = Math.pow(dataStore.getWaveRadius() + 3.0, 2);
        Iterator<UUID> it = activeMobs.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            Entity ent = Bukkit.getEntity(id);
            if (!(ent instanceof LivingEntity le) || !le.isValid() || le.isDead()) {
                it.remove();
                if (id.equals(activeBossId)) {
                    onTrackedBossRemoved();
                }
                continue;
            }
            if (!center.getWorld().equals(le.getWorld()) || center.distanceSquared(le.getLocation()) > maxDistSq) {
                le.teleport(findSafeLocation(center, dataStore.getWaveRadius() * 0.7));
            }
        }

        if (betweenWaveSeconds > 0) {
            betweenWaveSeconds--;
            updateProgressBar();
            syncBarsToViewers(center);
            if (betweenWaveSeconds == 0) {
                spawnNextWave();
            }
            return;
        }

        // Per-wave time limit
        waveSecondsElapsed++;
        int waveTimeLimit = Math.max(20, plugin.getConfig().getInt("wave.wave-time-limit-seconds", 120));
        if (waveSecondsElapsed >= waveTimeLimit) {
            finishFailure("Wave " + currentWave + "/" + totalWaves + " time limit (" + waveTimeLimit + "s) expired!");
            return;
        }

        // Spawn next batch if under max-alive
        spawnPendingBatch(center);

        updateProgressBar();
        syncBarsToViewers(center);

        if (pendingToSpawn <= 0 && activeMobs.isEmpty()) {
            onWaveCleared(center);
        }
    }

    private void onWaveCleared(Location center) {
        wavesCleared = currentWave;
        accrueWaveClearRewards(currentWave);

        if (currentWave >= totalWaves) {
            addCompletionBonuses();
            finishVictory();
        } else {
            betweenWaveSeconds = Math.max(3, plugin.getConfig().getInt("wave.between-waves-seconds", 10));
            String milestoneTag = (currentWave % 5 == 0) ? " &d(Milestone bonuses earned!)" : "";
            broadcastToArena(center, "&a&lWave " + currentWave + "/" + totalWaves + " cleared!" + milestoneTag
                    + " &eNext wave in &f" + betweenWaveSeconds + "s&e...");
        }
    }

    private void spawnNextWave() {
        Location center = dataStore.getWaveCenter();
        if (center == null) return;

        currentWave++;
        waveSecondsElapsed = 0;
        currentLivingParticipants = Math.max(1, getEligiblePlayersInArena(center).size());

        // Compute capped health & damage multipliers
        double hpBase = plugin.getConfig().getDouble("wave.scaling.health-multiplier-base", 1.0);
        double hpPerWave = plugin.getConfig().getDouble("wave.scaling.health-multiplier-per-wave", 0.12);
        double hpPerPlayer = plugin.getConfig().getDouble("wave.scaling.health-multiplier-per-player", 0.25);
        double hpMax = plugin.getConfig().getDouble("wave.scaling.health-multiplier-max", 6.0);
        currentHealthMult = Math.min(hpMax, hpBase + hpPerWave * (currentWave - 1) + hpPerPlayer * (currentLivingParticipants - 1));

        double dmgBase = plugin.getConfig().getDouble("wave.scaling.damage-multiplier-base", 1.0);
        double dmgPerWave = plugin.getConfig().getDouble("wave.scaling.damage-multiplier-per-wave", 0.06);
        double dmgPerPlayer = plugin.getConfig().getDouble("wave.scaling.damage-multiplier-per-player", 0.10);
        double dmgMax = plugin.getConfig().getDouble("wave.scaling.damage-multiplier-max", 3.0);
        currentDamageMult = Math.min(dmgMax, dmgBase + dmgPerWave * (currentWave - 1) + dmgPerPlayer * (currentLivingParticipants - 1));

        int miniEvery = Math.max(1, plugin.getConfig().getInt("wave.boss.miniboss-every-waves", 5));
        boolean isFinalWave = currentWave >= totalWaves;
        boolean isMiniBossWave = !isFinalWave && (currentWave % miniEvery == 0);

        if (isFinalWave) {
            spawnWaveBoss(center, dataStore.getWaveRadius(), true);
            int minBase = Math.max(0, plugin.getConfig().getInt("wave.boss.final-boss-minions-base", 6));
            int minPerExtra = Math.max(0, plugin.getConfig().getInt("wave.boss.final-boss-minions-per-extra-player", 2));
            pendingToSpawn = minBase + minPerExtra * (currentLivingParticipants - 1);
            waveTotalToSpawn = 1 + pendingToSpawn;
            spawnPendingBatch(center);
            Bukkit.broadcast(plugin.color("&4&l[Wave " + currentWave + "/" + totalWaves + "] &cTHE FINAL WAVE BOSS HAS ARRIVED!"));
        } else if (isMiniBossWave) {
            spawnWaveBoss(center, dataStore.getWaveRadius(), false);
            int minBase = Math.max(0, plugin.getConfig().getInt("wave.boss.minions-base", 3));
            int minPerExtra = Math.max(0, plugin.getConfig().getInt("wave.boss.minions-per-extra-player", 1));
            pendingToSpawn = minBase + minPerExtra * (currentLivingParticipants - 1);
            waveTotalToSpawn = 1 + pendingToSpawn;
            spawnPendingBatch(center);
            Bukkit.broadcast(plugin.color("&6&l[Wave " + currentWave + "/" + totalWaves + "] &cMini-Boss wave!"));
        } else {
            int baseMobs = Math.max(1, plugin.getConfig().getInt("wave.scaling.base-mobs-per-wave", 6));
            double growth = Math.max(0.0, plugin.getConfig().getDouble("wave.scaling.mobs-per-wave-growth", 1.5));
            int perExtraPlayer = Math.max(0, plugin.getConfig().getInt("wave.scaling.mobs-per-extra-player", 3));
            int count = (int) Math.round(baseMobs + currentWave * growth + perExtraPlayer * (currentLivingParticipants - 1));
            pendingToSpawn = Math.max(1, count);
            waveTotalToSpawn = pendingToSpawn;
            spawnPendingBatch(center);
            broadcastToArena(center, "&6&l[Wave " + currentWave + "/" + totalWaves + "] &e" + waveTotalToSpawn
                    + " enemies incoming! &7(HP x" + formatOneDec(currentHealthMult) + ", DMG x" + formatOneDec(currentDamageMult) + ")");
        }

        updateProgressBar();
        syncBarsToViewers(center);
    }

    private void spawnPendingBatch(Location center) {
        if (pendingToSpawn <= 0) return;
        int maxAlive = Math.max(1, plugin.getConfig().getInt("wave.max-alive", 40));
        int canSpawn = Math.min(pendingToSpawn, maxAlive - activeMobs.size());
        if (canSpawn <= 0) return;

        List<EntityType> pool = buildMobPool(currentWave);
        double radius = dataStore.getWaveRadius();
        for (int i = 0; i < canSpawn; i++) {
            EntityType type = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
            spawnWaveMob(center, radius, type, currentWave, currentHealthMult, currentDamageMult);
            pendingToSpawn--;
        }
    }

    private LivingEntity spawnWaveMob(Location center, double radius, EntityType type,
                                      int wave, double hpMult, double dmgMult) {
        Location loc = findSafeLocation(center, Math.max(3.0, radius * 0.8));
        Entity spawned = center.getWorld().spawnEntity(loc, type);
        if (!(spawned instanceof LivingEntity mob)) {
            spawned.remove();
            return null;
        }
        mob.getPersistentDataContainer().set(waveMobKey, PersistentDataType.BYTE, (byte) 1);
        mob.setRemoveWhenFarAway(false);
        preventDaylightBurn(mob);
        if (mob instanceof PiglinAbstract piglin) {
            piglin.setImmuneToZombification(true);
        }

        AttributeInstance maxHp = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null) {
            double scaled = Math.max(1.0, maxHp.getBaseValue() * hpMult);
            maxHp.setBaseValue(scaled);
            mob.setHealth(scaled);
        }
        AttributeInstance atk = mob.getAttribute(Attribute.ATTACK_DAMAGE);
        if (atk != null) {
            atk.setBaseValue(atk.getBaseValue() * dmgMult);
        }

        applyWaveBuffsAndArmor(mob, wave);
        zeroEquipmentDrops(mob);

        activeMobs.add(mob.getUniqueId());
        return mob;
    }

    private LivingEntity spawnWaveBoss(Location center, double radius, boolean isFinal) {
        String typeName = plugin.getConfig().getString("wave.boss.type", "ZOMBIE");
        EntityType type = parseLivingMobType(typeName, EntityType.ZOMBIE);
        Location loc = findSafeLocation(center, Math.max(2.0, radius * 0.4));
        Entity spawned = center.getWorld().spawnEntity(loc, type);
        if (!(spawned instanceof LivingEntity boss)) {
            spawned.remove();
            return null;
        }

        boss.getPersistentDataContainer().set(waveMobKey, PersistentDataType.BYTE, (byte) 1);
        boss.getPersistentDataContainer().set(waveBossKey, PersistentDataType.BYTE, (byte) 1);
        if (isFinal) {
            boss.getPersistentDataContainer().set(waveFinalBossKey, PersistentDataType.BYTE, (byte) 1);
        }
        boss.setRemoveWhenFarAway(false);
        preventDaylightBurn(boss);
        if (boss instanceof PiglinAbstract piglin) {
            piglin.setImmuneToZombification(true);
        }

        String rawName = isFinal
                ? plugin.getConfig().getString("wave.boss.final-boss-name", "&4&lFinal Wave Boss")
                : plugin.getConfig().getString("wave.boss.miniboss-name", "&c&lWave Mini-Boss");
        boss.customName(plugin.color(rawName));
        boss.setCustomNameVisible(true);

        if (boss instanceof Zombie z) {
            z.setBaby(false);
        }

        double baseHp = Math.max(20.0, plugin.getConfig().getDouble("wave.boss.base-health", 200.0));
        double bossScale = isFinal
                ? plugin.getConfig().getDouble("wave.boss.final-boss-health-scale", 2.0)
                : plugin.getConfig().getDouble("wave.boss.miniboss-health-scale", 1.0);
        double finalHp = baseHp * bossScale * currentHealthMult;
        AttributeInstance maxHp = boss.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null) {
            maxHp.setBaseValue(finalHp);
            boss.setHealth(finalHp);
        }

        double bossDmgMult = isFinal
                ? plugin.getConfig().getDouble("wave.boss.final-boss-damage-multiplier", 2.0)
                : plugin.getConfig().getDouble("wave.boss.damage-multiplier", 1.5);
        AttributeInstance dmg = boss.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dmg != null) {
            dmg.setBaseValue(dmg.getBaseValue() * bossDmgMult * Math.min(2.0, currentDamageMult * 0.8 + 0.2));
        }

        EntityEquipment eq = boss.getEquipment();
        if (eq != null) {
            if (isFinal) {
                eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
                eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
                eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.NETHERITE_AXE));
            } else {
                eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
                eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
                eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
            }
        }
        applyWavePotions(boss, currentWave);
        zeroEquipmentDrops(boss);

        activeBossId = boss.getUniqueId();
        activeBossIsFinal = isFinal;
        activeMobs.add(boss.getUniqueId());

        bossBar = BossBar.bossBar(
                plugin.color(rawName + " &7(Wave " + currentWave + "/" + totalWaves + ")"),
                1.0f,
                isFinal ? BossBar.Color.PURPLE : BossBar.Color.RED,
                BossBar.Overlay.NOTCHED_10
        );
        return boss;
    }

    private void applyWaveBuffsAndArmor(LivingEntity mob, int wave) {
        int startWave = plugin.getConfig().getInt("wave.buffs.start-wave", 10);
        if (wave < startWave) return;

        applyWavePotions(mob, wave);

        int ironWave = plugin.getConfig().getInt("wave.buffs.armor.iron-wave", 10);
        int diamondWave = plugin.getConfig().getInt("wave.buffs.armor.diamond-wave", 20);
        int netheriteWave = plugin.getConfig().getInt("wave.buffs.armor.netherite-wave", 35);

        EntityEquipment eq = mob.getEquipment();
        if (eq == null) return;
        if (!(mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof PiglinAbstract || mob instanceof Pillager || mob instanceof Vindicator)) {
            return;
        }

        if (wave >= netheriteWave) {
            eq.setHelmet(new ItemStack(Material.NETHERITE_HELMET));
            eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
            eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
        } else if (wave >= diamondWave) {
            eq.setHelmet(new ItemStack(Material.DIAMOND_HELMET));
            eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
            eq.setBoots(new ItemStack(Material.DIAMOND_BOOTS));
        } else if (wave >= ironWave) {
            eq.setHelmet(new ItemStack(Material.IRON_HELMET));
            eq.setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
            eq.setLeggings(new ItemStack(Material.IRON_LEGGINGS));
            eq.setBoots(new ItemStack(Material.IRON_BOOTS));
        }
    }

    private void applyWavePotions(LivingEntity mob, int wave) {
        int startWave = plugin.getConfig().getInt("wave.buffs.start-wave", 10);
        if (wave < startWave) return;

        int maxAmp = Math.max(0, plugin.getConfig().getInt("wave.buffs.effects.max-amplifier", 2));
        int speedWave = plugin.getConfig().getInt("wave.buffs.effects.speed-wave", 10);
        int strWave = plugin.getConfig().getInt("wave.buffs.effects.strength-wave", 15);
        int resWave = plugin.getConfig().getInt("wave.buffs.effects.resistance-wave", 22);

        if (wave >= speedWave) {
            int amp = Math.min(maxAmp, (wave - speedWave) / 12);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, POTION_DURATION_TICKS, amp, false, false));
        }
        if (wave >= strWave) {
            int amp = Math.min(maxAmp, (wave - strWave) / 12);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, POTION_DURATION_TICKS, amp, false, false));
        }
        if (wave >= resWave) {
            int amp = Math.min(maxAmp, (wave - resWave) / 12);
            mob.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, POTION_DURATION_TICKS, amp, false, false));
        }
    }

    private List<EntityType> buildMobPool(int wave) {
        List<EntityType> pool = new ArrayList<>();
        for (Map<?, ?> tier : plugin.getConfig().getMapList("wave.tiers")) {
            int minW = readInt(tier, "min-wave", 1);
            int maxW = readInt(tier, "max-wave", 999);
            if (wave >= minW && wave <= maxW) {
                Object mobsObj = tier.get("mobs");
                if (mobsObj instanceof List<?> list) {
                    for (Object o : list) {
                        if (o != null) {
                            EntityType t = parseLivingMobType(o.toString(), null);
                            if (t != null && !FORBIDDEN_MOBS.contains(t)) {
                                pool.add(t);
                            }
                        }
                    }
                }
            }
        }
        if (pool.isEmpty()) {
            pool.add(EntityType.ZOMBIE);
            pool.add(EntityType.SKELETON);
            pool.add(EntityType.SPIDER);
        }
        return pool;
    }

    private EntityType parseLivingMobType(String name, EntityType fallback) {
        if (name == null || name.isBlank()) return fallback;
        try {
            EntityType t = EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT));
            if (t.isAlive() && t.isSpawnable() && t != EntityType.PLAYER && !FORBIDDEN_MOBS.contains(t)) {
                return t;
            }
        } catch (IllegalArgumentException ignored) {
        }
        return fallback;
    }

    private void preventDaylightBurn(LivingEntity mob) {
        if (mob instanceof Zombie z) {
            z.setShouldBurnInDay(false);
        } else if (mob instanceof AbstractSkeleton s) {
            s.setShouldBurnInDay(false);
        } else if (mob instanceof Phantom p) {
            p.setShouldBurnInDay(false);
        }
    }

    private void zeroEquipmentDrops(LivingEntity mob) {
        EntityEquipment eq = mob.getEquipment();
        if (eq == null) return;
        eq.setHelmetDropChance(0f);
        eq.setChestplateDropChance(0f);
        eq.setLeggingsDropChance(0f);
        eq.setBootsDropChance(0f);
        eq.setItemInMainHandDropChance(0f);
        eq.setItemInOffHandDropChance(0f);
    }

    private void updateProgressBar() {
        if (progressBar == null) return;
        if (betweenWaveSeconds > 0) {
            progressBar.name(plugin.color("&aWave " + currentWave + "/" + totalWaves + " cleared! &eNext wave in " + betweenWaveSeconds + "s"));
            progressBar.progress(1.0f);
        } else {
            int remaining = activeMobs.size() + pendingToSpawn;
            int limit = Math.max(20, plugin.getConfig().getInt("wave.wave-time-limit-seconds", 120));
            int timeLeft = Math.max(0, limit - waveSecondsElapsed);
            float frac = Math.max(0f, Math.min(1f, (float) remaining / Math.max(1, waveTotalToSpawn)));
            progressBar.name(plugin.color("&c&lWave " + currentWave + "/" + totalWaves
                    + " &7- &f" + remaining + " &7left | &e" + formatTime(timeLeft)));
            progressBar.progress(frac);
        }
        updateBossHealthBar();
    }

    private void updateBossHealthBar() {
        if (bossBar == null || activeBossId == null) return;
        Entity ent = Bukkit.getEntity(activeBossId);
        if (!(ent instanceof LivingEntity boss) || !boss.isValid() || boss.isDead()) {
            hideBossBar();
            return;
        }
        AttributeInstance maxHp = boss.getAttribute(Attribute.MAX_HEALTH);
        double max = maxHp != null ? maxHp.getValue() : 1.0;
        float frac = (float) Math.max(0.0, Math.min(1.0, boss.getHealth() / Math.max(1.0, max)));
        bossBar.progress(frac);
    }

    private void syncBarsToViewers(Location center) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean show = participants.contains(p.getUniqueId()) || isInsideArena(p.getLocation(), center);
            if (show) {
                if (progressBar != null) p.showBossBar(progressBar);
                if (bossBar != null) p.showBossBar(bossBar);
            } else {
                if (progressBar != null) p.hideBossBar(progressBar);
                if (bossBar != null) p.hideBossBar(bossBar);
            }
        }
    }

    private void hideBossBar() {
        if (bossBar == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideBossBar(bossBar);
        }
        bossBar = null;
    }

    private void clearBossBars() {
        if (progressBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(progressBar);
            }
            progressBar = null;
        }
        hideBossBar();
    }

    // --- Rewards Logic ---

    private void accrueWaveClearRewards(int clearedWave) {
        double baseMoney = Math.max(0.0, plugin.getConfig().getDouble("wave.rewards.money-per-wave", 10000.0));
        double growth = Math.max(0.0, plugin.getConfig().getDouble("wave.rewards.money-wave-growth", 0.03));
        double waveMoney = baseMoney * (1.0 + growth * (clearedWave - 1));
        List<Milestone> milestones = (clearedWave % 5 == 0) ? loadMilestones(clearedWave) : List.of();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (UUID uuid : participants) {
            if (deadParticipants.contains(uuid) || paidOut.contains(uuid)) continue;
            pendingMoney.merge(uuid, waveMoney, Double::sum);

            if (!milestones.isEmpty()) {
                List<ItemStack> itemsList = pendingItems.computeIfAbsent(uuid, k -> new ArrayList<>());
                for (Milestone m : milestones) {
                    if (rng.nextDouble() < m.chance()) {
                        itemsList.add(new ItemStack(m.material(), m.amount()));
                    }
                }
            }
        }
    }

    private void addCompletionBonuses() {
        double bonusPerWave = Math.max(0.0, plugin.getConfig().getDouble("wave.rewards.completion-bonus-per-wave", 5000.0));
        double bonus = bonusPerWave * totalWaves;
        if (bonus <= 0.0) return;

        for (UUID uuid : participants) {
            if (deadParticipants.contains(uuid) || paidOut.contains(uuid)) continue;
            pendingMoney.merge(uuid, bonus, Double::sum);
        }
    }

    private void rollBossCoreRewards(boolean isFinalBoss) {
        double coreChance;
        int minWavesForGuaranteed = plugin.getConfig().getInt("wave.rewards.guaranteed-final-boss-min-waves", 20);
        if (isFinalBoss && totalWaves >= minWavesForGuaranteed) {
            coreChance = 1.0;
        } else {
            double base = plugin.getConfig().getDouble("wave.rewards.boss-core-base-chance", 0.15);
            double perMini = plugin.getConfig().getDouble("wave.rewards.boss-core-per-miniboss", 0.10);
            double max = plugin.getConfig().getDouble("wave.rewards.boss-core-max-chance", 1.0);
            coreChance = Math.max(0.0, Math.min(max, base + perMini * miniBossesDefeated));
        }

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (UUID uuid : participants) {
            if (deadParticipants.contains(uuid) || paidOut.contains(uuid)) continue;
            if (rng.nextDouble() < coreChance) {
                pendingCores.merge(uuid, 1, Integer::sum);
            }
        }
    }

    private List<Milestone> loadMilestones(int wave) {
        List<Milestone> list = new ArrayList<>();
        for (Map<?, ?> map : plugin.getConfig().getMapList("wave.rewards.milestones")) {
            Object matObj = map.get("material");
            if (matObj == null) continue;
            Material mat = Material.matchMaterial(matObj.toString().trim());
            if (mat == null || mat.isAir()) continue;
            int amount = Math.max(1, readInt(map, "amount", 1));
            int minWave = readInt(map, "min-wave", 5);
            double chance = Math.max(0.0, Math.min(1.0, readDouble(map, "chance", 1.0)));
            if (wave >= minWave) {
                list.add(new Milestone(mat, amount, minWave, chance));
            }
        }
        return list;
    }

    private int payoutAllRemaining() {
        int rewarded = 0;
        for (UUID uuid : new ArrayList<>(participants)) {
            if (payoutPlayer(uuid, false, false)) {
                rewarded++;
            }
        }
        return rewarded;
    }

    private boolean payoutPlayer(UUID uuid, boolean isDeath, boolean isQuit) {
        if (paidOut.contains(uuid)) return false;
        paidOut.add(uuid);

        double minDamage = Math.max(0.0, plugin.getConfig().getDouble("wave.rewards.min-damage", 20.0));
        double dealt = damageDealt.getOrDefault(uuid, 0.0);
        double money = pendingMoney.getOrDefault(uuid, 0.0);
        int cores = pendingCores.getOrDefault(uuid, 0);
        List<ItemStack> extras = pendingItems.getOrDefault(uuid, List.of());

        if (dealt < minDamage) return false;

        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        String name = op.getName() != null ? op.getName() : dataStore.getPlayerName(uuid);
        if (wavesCleared > 0) {
            dataStore.recordBestWave(uuid, name, wavesCleared);
        }

        if (money <= 0.0 && cores <= 0 && extras.isEmpty()) return false;

        Economy econ = plugin.getEconomy();
        if (econ != null && money > 0.0) {
            econ.depositPlayer(op, money);
        }

        List<ItemStack> allItems = new ArrayList<>();
        for (int i = 0; i < cores; i++) {
            allItems.add(items.createGearOrCore(ItemFactory.ID_CORE));
        }
        allItems.addAll(extras);

        Player online = op.isOnline() ? op.getPlayer() : null;
        if (online != null && !allItems.isEmpty()) {
            if (isDeath) {
                pendingRespawnItems.computeIfAbsent(uuid, k -> new ArrayList<>()).addAll(allItems);
            } else {
                plugin.giveOrDrop(online, allItems.toArray(new ItemStack[0]));
            }
        } else if (online == null && !allItems.isEmpty() && !isQuit) {
            pendingRespawnItems.computeIfAbsent(uuid, k -> new ArrayList<>()).addAll(allItems);
        }

        if (online != null) {
            StringBuilder msg = new StringBuilder("&a[Wave Rewards] &eEarned &f$").append(plugin.formatMoney(money));
            if (cores > 0) {
                msg.append("&e, &b").append(cores).append("x Boss Core");
            }
            if (!extras.isEmpty()) {
                msg.append("&e, &d").append(extras.size()).append(" milestone item(s)");
            }
            msg.append("&e!");
            online.sendMessage(plugin.color(msg.toString()));
        }
        return true;
    }

    private void onTrackedBossRemoved() {
        boolean wasFinal = activeBossIsFinal;
        activeBossId = null;
        activeBossIsFinal = false;
        hideBossBar();
        if (state == State.ACTIVE) {
            if (!wasFinal) {
                miniBossesDefeated++;
                rollBossCoreRewards(false);
                Bukkit.broadcast(plugin.color("&6&l[Wave Event] &aMini-Boss defeated! Boss Core chance increased!"));
            } else {
                rollBossCoreRewards(true);
                Bukkit.broadcast(plugin.color("&6&l[Wave Event] &aThe Final Wave Boss has been defeated!"));
            }
        }
    }

    private void finishVictory() {
        cancelLoopTask();
        int cleared = wavesCleared;
        int total = totalWaves;
        int rewardedCount = payoutAllRemaining();

        despawnAllWaveMobs();
        clearBossBars();
        state = State.IDLE;
        resetRunData();

        Bukkit.broadcast(plugin.color("&6&l[Wave Event] &aVictory! All &f" + cleared + "/" + total
                + " &awaves cleared! &7(" + rewardedCount + " player(s) rewarded)"));
        startScheduler();
    }

    private void finishFailure(String reason) {
        cancelLoopTask();
        int cleared = wavesCleared;
        int rewardedCount = payoutAllRemaining();

        despawnAllWaveMobs();
        clearBossBars();
        state = State.IDLE;
        resetRunData();

        Bukkit.broadcast(plugin.color("&6&l[Wave Event] &cEnded: &7" + reason
                + " (" + cleared + " wave(s) cleared, " + rewardedCount + " player(s) paid earned rewards)"));
        startScheduler();
    }

    private void despawnAllWaveMobs() {
        for (UUID id : new ArrayList<>(activeMobs)) {
            Entity ent = Bukkit.getEntity(id);
            if (ent != null) ent.remove();
        }
        activeMobs.clear();
        activeBossId = null;
        activeBossIsFinal = false;

        for (World world : Bukkit.getWorlds()) {
            for (Entity ent : world.getEntities()) {
                if (isWaveMob(ent)) {
                    ent.remove();
                }
            }
        }
    }

    private List<Player> getEligiblePlayersInArena(Location center) {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isDead() && !deadParticipants.contains(p.getUniqueId()) && isInsideArena(p.getLocation(), center)) {
                out.add(p);
            }
        }
        return out;
    }

    private boolean isInsideArena(Location loc, Location center) {
        if (loc == null || center == null || loc.getWorld() == null || center.getWorld() == null) return false;
        if (!loc.getWorld().equals(center.getWorld())) return false;
        double r = dataStore.getWaveRadius();
        return loc.distanceSquared(center) <= r * r;
    }

    private Location findSafeLocation(Location center, double maxOffset) {
        World world = center.getWorld();
        if (world == null) return center.clone();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = rng.nextDouble() * Math.PI * 2.0;
            double dist = rng.nextDouble() * maxOffset;
            int x = (int) Math.floor(center.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(center.getZ() + Math.sin(angle) * dist);
            int baseY = (int) Math.floor(center.getY());
            for (int dy = 4; dy >= -6; dy--) {
                int y = baseY + dy;
                if (y < world.getMinHeight() + 1 || y >= world.getMaxHeight() - 2) continue;
                Material floor = world.getBlockAt(x, y - 1, z).getType();
                Material body = world.getBlockAt(x, y, z).getType();
                Material head = world.getBlockAt(x, y + 1, z).getType();
                if (floor.isSolid() && !body.isSolid() && !head.isSolid()) {
                    return new Location(world, x + 0.5, y, z + 0.5, center.getYaw(), center.getPitch());
                }
            }
        }
        return center.clone();
    }

    private void broadcastToArena(Location center, String message) {
        Component comp = plugin.color(message);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (participants.contains(p.getUniqueId()) || isInsideArena(p.getLocation(), center)) {
                p.sendMessage(comp);
            }
        }
    }

    private static String formatTime(int seconds) {
        int m = seconds / 60;
        int s = seconds % 60;
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }

    private static String formatOneDec(double val) {
        return String.format(Locale.ROOT, "%.1f", val);
    }

    private static void addMatch(List<String> out, String prefix, String candidate) {
        if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            out.add(candidate);
        }
    }

    // --- Event Listeners ---

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (event instanceof EntityCombustByBlockEvent || event instanceof EntityCombustByEntityEvent) return;
        if (isWaveMob(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        Entity ent = event.getEntity();
        if (isWaveMob(ent)) {
            event.blockList().clear();
            return;
        }
        if (ent instanceof Projectile proj && proj.getShooter() instanceof Entity shooter && isWaveMob(shooter)) {
            event.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockChange(EntityChangeBlockEvent event) {
        if (isWaveMob(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (state != State.ACTIVE) return;
        if (!isWaveMob(event.getEntity())) return;

        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker != null) {
            damageDealt.merge(attacker.getUniqueId(), event.getFinalDamage(), Double::sum);
            participants.add(attacker.getUniqueId());
        }
        if (event.getEntity().getUniqueId().equals(activeBossId)) {
            Bukkit.getScheduler().runTask(plugin, this::updateBossHealthBar);
        }
    }

    private Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj) {
            ProjectileSource src = proj.getShooter();
            if (src instanceof Player p) return p;
        }
        if (damager instanceof Tameable tame && tame.getOwner() instanceof Player p) {
            return p;
        }
        if (damager instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player p) {
            return p;
        }
        return null;
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!isWaveMob(entity)) return;

        event.getDrops().clear();
        event.setDroppedExp(0);

        UUID id = entity.getUniqueId();
        activeMobs.remove(id);
        if (id.equals(activeBossId)) {
            onTrackedBossRemoved();
        }
        if (state == State.ACTIVE) {
            Location center = dataStore.getWaveCenter();
            if (center != null) {
                spawnPendingBatch(center);
            }
            updateProgressBar();
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (state != State.ACTIVE) return;
        Player player = event.getEntity();
        UUID uuid = player.getUniqueId();
        if (!participants.contains(uuid)) return;

        deadParticipants.add(uuid);
        boolean keepRewards = plugin.getConfig().getBoolean("wave.rewards.keep-rewards-on-death", true);
        if (keepRewards) {
            payoutPlayer(uuid, true, false);
            player.sendMessage(plugin.color("&cYou fell in the Wave Event! Earned rewards were saved for you."));
        } else {
            paidOut.add(uuid);
            pendingMoney.remove(uuid);
            pendingCores.remove(uuid);
            pendingItems.remove(uuid);
            player.sendMessage(plugin.color("&cYou fell in the Wave Event!"));
        }

        Location center = dataStore.getWaveCenter();
        if (center != null && getEligiblePlayersInArena(center).isEmpty()) {
            finishFailure("All defenders were defeated!");
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        List<ItemStack> toGive = pendingRespawnItems.remove(player.getUniqueId());
        if (toGive == null || toGive.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.giveOrDrop(player, toGive.toArray(new ItemStack[0]));
            }
        }, 2L);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.isDead()) return;
        List<ItemStack> toGive = pendingRespawnItems.remove(player.getUniqueId());
        if (toGive == null || toGive.isEmpty()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.giveOrDrop(player, toGive.toArray(new ItemStack[0]));
            }
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (progressBar != null) player.hideBossBar(progressBar);
        if (bossBar != null) player.hideBossBar(bossBar);

        if (state == State.ACTIVE && participants.contains(player.getUniqueId())) {
            payoutPlayer(player.getUniqueId(), false, true);
        }
    }
}
