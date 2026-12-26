package me.windrise.bossevents;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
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
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class BossEventManager implements CommandExecutor, TabCompleter, Listener {
    private enum State {
        IDLE,
        COUNTDOWN,
        ACTIVE
    }

    private final BossEventsPlugin plugin;
    private final DataStore dataStore;
    private final DiscordBridge discord;
    private final BossSpawner spawner;

    private static final DateTimeFormatter PHT_TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.US);
    private static final List<Integer> DEFAULT_NOTIFY_SECONDS = List.of(60, 20, 10, 5, 4, 3, 2, 1);

    private State state = State.IDLE;
    private BukkitTask scheduleTask;
    private BukkitTask loopTask;
    private ZonedDateTime nextSpawnTimePht;
    private ZonedDateTime nextCountdownTimePht;

    private BossSpawner.BossEntry upcomingBoss;
    private int countdownTotal = 0;
    private int countdownRemaining = 0;
    private long countdownEndMs = 0L;
    private List<Integer> notifyThresholds = DEFAULT_NOTIFY_SECONDS;
    private final Set<Integer> firedWarnings = new HashSet<>();
    private BossBar countdownBar;

    private BossSpawner.ActiveBoss activeBoss;
    private boolean despawnWarningSent = false;
    private int slainCount = 0;
    private String lastKillerName;
    private final Deque<String> recentBossIds = new ArrayDeque<>();

    public BossEventManager(BossEventsPlugin plugin, DataStore dataStore, DiscordBridge discord, BossSpawner spawner) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.discord = discord;
        this.spawner = spawner;
    }

    private ZoneId getScheduleZone() {
        String raw = plugin.getConfig().getString("schedule.timezone", "Asia/Manila");
        try {
            return ZoneId.of(raw == null || raw.isBlank() ? "Asia/Manila" : raw.trim());
        } catch (Exception e) {
            plugin.getLogger().warning("Invalid schedule.timezone '" + raw + "', falling back to Asia/Manila.");
            return ZoneId.of("Asia/Manila");
        }
    }

    private void computeNextSchedule() {
        ZoneId zone = getScheduleZone();
        int intervalHours = Math.max(1, plugin.getConfig().getInt("schedule.interval-hours", 1));
        int spawnMinute = Math.max(0, Math.min(59, plugin.getConfig().getInt("schedule.spawn-minute", 0)));
        int countdownSec = Math.max(10, plugin.getConfig().getInt("schedule.countdown-seconds", 300));

        ZonedDateTime now = ZonedDateTime.now(zone);
        int alignedHour = now.getHour() - (now.getHour() % intervalHours);
        ZonedDateTime candidate = now.truncatedTo(ChronoUnit.HOURS)
                .withHour(alignedHour)
                .withMinute(spawnMinute);
        while (!candidate.minusSeconds(countdownSec).isAfter(now)) {
            candidate = candidate.plusHours(intervalHours);
        }
        nextSpawnTimePht = candidate;
        nextCountdownTimePht = candidate.minusSeconds(countdownSec);
    }

    public void startScheduler() {
        cancelScheduleTask();
        computeNextSchedule();
        scheduleTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != State.IDLE) return;
            ZoneId zone = getScheduleZone();
            if (nextCountdownTimePht == null) {
                computeNextSchedule();
                return;
            }
            if (ZonedDateTime.now(zone).isBefore(nextCountdownTimePht)) {
                return;
            }
            if (dataStore.getSpawnPoint() != null) {
                int minOnline = Math.max(1, plugin.getConfig().getInt("schedule.min-players-online", 1));
                if (Bukkit.getOnlinePlayers().size() >= minOnline) {
                    BossSpawner.BossEntry picked = pickRandomBoss();
                    if (picked != null) {
                        int cd = Math.max(10, plugin.getConfig().getInt("schedule.countdown-seconds", 300));
                        startCountdown(picked, cd);
                        return;
                    }
                    plugin.getLogger().warning("No bosses available in pool; waiting for next Philippine Time slot.");
                }
            }
            computeNextSchedule();
        }, 20L, 20L);
    }

    public void onConfigReload() {
        if (state == State.IDLE) {
            startScheduler();
        }
    }

    public void shutdown() {
        cancelScheduleTask();
        cancelLoopTask();
        clearCountdownBar();
        state = State.IDLE;
        upcomingBoss = null;
        activeBoss = null;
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

    private BossSpawner.BossEntry pickRandomBoss() {
        List<BossSpawner.BossEntry> pool = spawner.getAvailablePool();
        if (pool.isEmpty()) return null;

        int avoid = Math.max(0, plugin.getConfig().getInt("pool.avoid-recent-count", 3));
        List<BossSpawner.BossEntry> candidates = new ArrayList<>();
        if (avoid > 0 && pool.size() > 1) {
            for (BossSpawner.BossEntry e : pool) {
                if (!recentBossIds.contains(e.id().toLowerCase(Locale.ROOT))) {
                    candidates.add(e);
                }
            }
        }
        if (candidates.isEmpty()) candidates = pool;

        BossSpawner.BossEntry chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        rememberBoss(chosen.id(), avoid);
        return chosen;
    }

    private void rememberBoss(String id, int limit) {
        if (limit <= 0) {
            recentBossIds.clear();
            return;
        }
        recentBossIds.addLast(id.toLowerCase(Locale.ROOT));
        while (recentBossIds.size() > limit) {
            recentBossIds.removeFirst();
        }
    }

    private void startCountdown(BossSpawner.BossEntry boss, int seconds) {
        cancelLoopTask();
        clearCountdownBar();

        state = State.COUNTDOWN;
        upcomingBoss = boss;
        countdownTotal = seconds;
        countdownRemaining = seconds;
        countdownEndMs = System.currentTimeMillis() + seconds * 1000L;

        List<Integer> configured = plugin.getConfig().getIntegerList("schedule.notify-at-seconds");
        List<Integer> sorted = new ArrayList<>(configured.isEmpty() ? DEFAULT_NOTIFY_SECONDS : configured);
        sorted.sort(Comparator.reverseOrder());
        notifyThresholds = sorted;
        firedWarnings.clear();

        boolean reveal = plugin.getConfig().getBoolean("schedule.reveal-boss-during-countdown", false);
        String label = reveal ? boss.displayName() : "A Mystery Boss";
        String spawnTimeText = ZonedDateTime.now(getScheduleZone()).plusSeconds(seconds).format(PHT_TIME_FMT);

        countdownBar = BossBar.bossBar(
                plugin.color("&c&lBoss Event: &e" + label + " &7in " + formatTime(seconds)),
                1.0f,
                BossBar.Color.RED,
                BossBar.Overlay.PROGRESS
        );
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(countdownBar);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.0f);
        }
        announceCountdown(label, seconds, false);

        String cdDiscord = plugin.getConfig().getString("discord.messages.boss-countdown",
                "⏳ **BOSS INCOMING!** A random boss will invade the Boss Arena in **{time}** ({spawn_time} PHT)! Jump in-game and run `/boss join`!");
        if (cdDiscord != null && !cdDiscord.isBlank()) {
            discord.sendMessage(cdDiscord
                    .replace("{time}", formatTime(seconds))
                    .replace("{spawn_time}", spawnTimeText), true);
        }

        loopTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != State.COUNTDOWN) return;
            long msLeft = countdownEndMs - System.currentTimeMillis();
            countdownRemaining = (int) Math.max(0L, (msLeft + 999L) / 1000L);
            if (countdownRemaining <= 0) {
                cancelLoopTask();
                clearCountdownBar();
                spawnBossNow(upcomingBoss, Bukkit.getConsoleSender());
                return;
            }
            if (countdownBar != null) {
                float progress = Math.max(0f, Math.min(1f, (float) countdownRemaining / Math.max(1, countdownTotal)));
                countdownBar.progress(progress);
                countdownBar.name(plugin.color("&c&lBoss Event: &e" + label + " &7in " + formatTime(countdownRemaining)));
                for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(countdownBar);
            }
            Integer trigger = null;
            for (int threshold : notifyThresholds) {
                if (threshold >= countdownTotal) continue;
                if (countdownRemaining <= threshold && firedWarnings.add(threshold)) {
                    trigger = threshold;
                }
            }
            if (trigger != null) {
                boolean urgent = trigger <= 20;
                announceCountdown(label, countdownRemaining, urgent);
            }
        }, 10L, 10L);
    }

    private void announceCountdown(String bossLabel, int seconds, boolean urgent) {
        String t = formatTime(seconds);
        String prefix = urgent ? "&4&l[LAST CHANCE] " : "&c&l[Boss Arena] ";
        Bukkit.broadcast(plugin.color(prefix + "&e" + bossLabel + " &eappears in &f" + t
                + "&e! Run &f/boss join &eto enter the arena!"));
        Title title = Title.title(
                plugin.color(urgent ? "&4&lBoss Spawning Soon!" : "&c&lBoss Incoming!"),
                plugin.color("&e" + bossLabel + " &7- /boss join (" + t + ")"),
                Title.Times.times(Duration.ofMillis(150), Duration.ofSeconds(urgent ? 3 : 2), Duration.ofMillis(400))
        );
        Sound sound = urgent ? Sound.BLOCK_BELL_USE : Sound.ENTITY_EXPERIENCE_ORB_PICKUP;
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showTitle(title);
            p.playSound(p.getLocation(), sound, 0.9f, urgent ? 1.1f : 1.0f);
        }
    }

    private void spawnBossNow(BossSpawner.BossEntry entry, CommandSender feedback) {
        Location spawnLoc = dataStore.getSpawnPoint();
        if (spawnLoc == null || spawnLoc.getWorld() == null) {
            state = State.IDLE;
            upcomingBoss = null;
            feedback.sendMessage(plugin.color("&cBoss spawn point is not set or world is unloaded. Run /boss setspawn."));
            startScheduler();
            return;
        }

        World world = spawnLoc.getWorld();
        int cx = spawnLoc.getBlockX() >> 4;
        int cz = spawnLoc.getBlockZ() >> 4;
        world.getChunkAtAsync(cx, cz).whenComplete((chunk, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null) {
                state = State.IDLE;
                upcomingBoss = null;
                feedback.sendMessage(plugin.color("&cFailed to load boss arena chunk: " + err.getMessage()));
                startScheduler();
                return;
            }

            BossSpawner.ActiveBoss spawned = spawner.spawn(entry, spawnLoc);
            if (spawned == null) {
                state = State.IDLE;
                upcomingBoss = null;
                feedback.sendMessage(plugin.color("&cFailed to spawn boss '" + entry.id() + "' (" + entry.source() + "). Check console."));
                startScheduler();
                return;
            }

            state = State.ACTIVE;
            upcomingBoss = null;
            activeBoss = spawned;
            slainCount = 0;
            lastKillerName = null;

            if (plugin.getConfig().getBoolean("arena.lightning-effect", true)) {
                world.strikeLightningEffect(spawnLoc);
            }
            for (Player p : world.getPlayers()) {
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 0.9f);
            }

            String bossName = entry.displayName();
            Bukkit.broadcast(plugin.color("&8&m----------------------------------------"));
            Bukkit.broadcast(plugin.color("&4&l[BOSS APPEARED] &c" + bossName + " &ehas invaded the Boss Arena!"));
            Bukkit.broadcast(plugin.color("&eType &f/boss join &eto join the fight!"));
            Bukkit.broadcast(plugin.color("&8&m----------------------------------------"));

            Title title = Title.title(
                    plugin.color("&4&lBOSS APPEARED!"),
                    plugin.color("&c" + bossName + " &7(/boss join)"),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofSeconds(1))
            );
            for (Player p : Bukkit.getOnlinePlayers()) p.showTitle(title);

            String discordTpl = plugin.getConfig().getString("discord.messages.boss-appeared",
                    "⚔️ **BOSS APPEARED!** **{boss}** has invaded the Boss Arena! Jump in-game and run `/boss join` to fight!");
            discord.sendMessage(discordTpl.replace("{boss}", bossName), true);

            startActiveMonitor();
        }));
    }

    private void startActiveMonitor() {
        cancelLoopTask();
        int timeoutMin = Math.max(0, plugin.getConfig().getInt("schedule.despawn-timeout-minutes", 25));
        long timeoutMs = timeoutMin * 60_000L;
        despawnWarningSent = false;

        loopTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != State.ACTIVE || activeBoss == null) {
                cancelLoopTask();
                return;
            }
            if (!activeBoss.isAlive()) {
                onBossDefeated();
                return;
            }
            if (timeoutMs > 0) {
                long elapsedMs = System.currentTimeMillis() - activeBoss.spawnTimeMs();
                long remainingMs = timeoutMs - elapsedMs;
                if (remainingMs <= 0L) {
                    onBossEscaped();
                    return;
                }
                if (!despawnWarningSent && timeoutMs > 5 * 60_000L && remainingMs <= 5 * 60_000L) {
                    despawnWarningSent = true;
                    String bossName = activeBoss.entry().displayName();
                    Bukkit.broadcast(plugin.color("&c&l[Boss Arena] &e" + bossName
                            + " &ewill despawn in &f" + formatTime((int) (remainingMs / 1000L)) + "&e! Defeat it soon!"));
                }
            }
        }, 20L, 20L);
    }

    private void onBossDefeated() {
        if (activeBoss == null) return;
        BossSpawner.ActiveBoss finished = activeBoss;
        String bossName = finished.entry().displayName();
        String killer = lastKillerName != null ? lastKillerName : finished.getLastHitterName();
        if (killer == null || killer.isBlank()) killer = "the heroes";
        String elapsed = formatDuration(System.currentTimeMillis() - finished.spawnTimeMs());
        int deaths = slainCount;

        cancelLoopTask();
        activeBoss = null;
        lastKillerName = null;
        slainCount = 0;
        state = State.IDLE;

        Bukkit.broadcast(plugin.color("&a&l[BOSS DEFEATED] &e" + bossName + " &awas slain by &f" + killer
                + " &ain &f" + elapsed + "&a! &7(Player deaths: " + deaths + ")"));

        String tpl = plugin.getConfig().getString("discord.messages.boss-defeated",
                "🏆 **BOSS DEFEATED!** **{boss}** was slain by **{killer}** in {time}! (Player deaths: {deaths})");
        discord.sendMessage(tpl
                .replace("{boss}", bossName)
                .replace("{killer}", killer)
                .replace("{time}", elapsed)
                .replace("{deaths}", String.valueOf(deaths)), false);

        startScheduler();
    }

    private void onBossEscaped() {
        if (activeBoss == null) return;
        BossSpawner.ActiveBoss escaped = activeBoss;
        String bossName = escaped.entry().displayName();
        String elapsed = formatDuration(System.currentTimeMillis() - escaped.spawnTimeMs());

        cancelLoopTask();
        escaped.forceStop();
        activeBoss = null;
        lastKillerName = null;
        slainCount = 0;
        state = State.IDLE;

        Bukkit.broadcast(plugin.color("&c&l[Boss Arena] &7" + bossName + " vanished after " + elapsed + " without being defeated."));
        String tpl = plugin.getConfig().getString("discord.messages.boss-escaped",
                "⏳ **{boss}** vanished from the Boss Arena after {time} without being defeated.");
        discord.sendMessage(tpl.replace("{boss}", bossName).replace("{time}", elapsed), false);

        startScheduler();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBossEntityDeath(EntityDeathEvent event) {
        if (state != State.ACTIVE || activeBoss == null) return;
        LivingEntity dead = event.getEntity();
        if (activeBoss.body() != null && activeBoss.body().getUniqueId().equals(dead.getUniqueId())) {
            if (dead.getKiller() != null) {
                lastKillerName = dead.getKiller().getName();
            } else {
                lastKillerName = activeBoss.getLastHitterName();
            }
            Bukkit.getScheduler().runTask(plugin, this::onBossDefeated);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (state != State.ACTIVE || activeBoss == null || !activeBoss.isAlive()) return;
        Player player = event.getEntity();

        boolean killedByBoss = false;
        EntityDamageEvent lastDmg = player.getLastDamageCause();
        if (lastDmg instanceof EntityDamageByEntityEvent edbe) {
            Entity damager = edbe.getDamager();
            if (damager instanceof Projectile proj) {
                ProjectileSource src = proj.getShooter();
                if (src instanceof Entity e) damager = e;
            }
            if (spawner.isKnownBossEntity(damager, activeBoss)) {
                killedByBoss = true;
            }
        }

        if (!killedByBoss) {
            Location center = activeBoss.spawnLocation();
            double radius = Math.max(5.0, plugin.getConfig().getDouble("arena.radius", 60.0));
            if (center != null && center.getWorld() != null && center.getWorld().equals(player.getWorld())
                    && center.distanceSquared(player.getLocation()) <= radius * radius) {
                killedByBoss = true;
            }
        }

        if (!killedByBoss) return;

        slainCount++;
        String bossName = activeBoss.entry().displayName();
        Bukkit.broadcast(plugin.color("&4💀 &c" + player.getName() + " &7was slain by &c" + bossName + " &7in the Boss Arena!"));

        String tpl = plugin.getConfig().getString("discord.messages.player-slain",
                "💀 **{player}** was slain by **{boss}** in the Boss Arena! (Victims: {deaths})");
        discord.sendMessage(tpl
                .replace("{player}", player.getName())
                .replace("{boss}", bossName)
                .replace("{deaths}", String.valueOf(slainCount)), false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (countdownBar != null) {
            event.getPlayer().hideBossBar(countdownBar);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            handleStatus(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> handleJoin(sender);
            case "status" -> handleStatus(sender);
            case "list" -> handleList(sender);
            case "setspawn" -> handleSetSpawn(sender);
            case "setjoin" -> handleSetJoin(sender);
            case "spawn" -> handleSpawnCommand(sender, args);
            case "stop" -> handleStop(sender);
            case "reload" -> handleReload(sender);
            default -> sender.sendMessage(plugin.color("&eUsage: /boss <join | status | list | setspawn | setjoin | spawn [now] [id] | stop | reload>"));
        }
        return true;
    }

    private void handleJoin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        boolean allowIdle = plugin.getConfig().getBoolean("arena.allow-join-when-idle", true);
        if (state == State.IDLE && !allowIdle) {
            player.sendMessage(plugin.color("&cNo boss event is active right now. Check &f/boss status&c."));
            return;
        }
        Location dest = dataStore.getJoinPoint();
        if (dest == null) dest = dataStore.getSpawnPoint();
        if (dest == null) {
            player.sendMessage(plugin.color("&cThe Boss Arena spawn point has not been set yet."));
            return;
        }
        player.teleport(dest);
        if (state == State.ACTIVE && activeBoss != null) {
            player.sendMessage(plugin.color("&cTeleported to the Boss Arena! Active boss: &f" + activeBoss.entry().displayName()));
        } else if (state == State.COUNTDOWN) {
            player.sendMessage(plugin.color("&eTeleported to the Boss Arena! Boss spawns in &f" + formatTime(countdownRemaining) + "&e."));
        } else {
            player.sendMessage(plugin.color("&aTeleported to the Boss Arena!"));
        }
    }

    private void handleStatus(CommandSender sender) {
        if (state == State.ACTIVE && activeBoss != null) {
            LivingEntity body = activeBoss.body();
            String hpText = "unknown";
            if (body != null && body.isValid()) {
                AttributeInstance max = body.getAttribute(Attribute.MAX_HEALTH);
                double maxVal = max != null ? max.getValue() : body.getHealth();
                hpText = ((int) Math.ceil(body.getHealth())) + "/" + ((int) Math.ceil(maxVal)) + " HP";
            }
            int timeoutMin = Math.max(0, plugin.getConfig().getInt("schedule.despawn-timeout-minutes", 25));
            String despawnText = "";
            if (timeoutMin > 0) {
                long leftSec = Math.max(0L, (timeoutMin * 60_000L - (System.currentTimeMillis() - activeBoss.spawnTimeMs())) / 1000L);
                despawnText = ", despawns in " + formatTime((int) leftSec);
            }
            sender.sendMessage(plugin.color("&c&l[Boss Arena] &eActive: &f" + activeBoss.entry().displayName()
                    + " &7(" + hpText + ", deaths: " + slainCount + despawnText + ") — &f/boss join"));
        } else if (state == State.COUNTDOWN) {
            boolean reveal = plugin.getConfig().getBoolean("schedule.reveal-boss-during-countdown", false);
            String name = (reveal && upcomingBoss != null) ? upcomingBoss.displayName() : "A Mystery Boss";
            String spawnAt = ZonedDateTime.now(getScheduleZone()).plusSeconds(countdownRemaining).format(PHT_TIME_FMT);
            sender.sendMessage(plugin.color("&e&l[Boss Arena] &f" + name + " &espawns in &f"
                    + formatTime(countdownRemaining) + " &7(" + spawnAt + " PHT)&e! Run &f/boss join"));
        } else {
            if (!dataStore.hasSpawnPoint()) {
                sender.sendMessage(plugin.color("&e[Boss Arena] No spawn point set yet (admin: /boss setspawn)."));
                return;
            }
            if (nextCountdownTimePht != null && nextSpawnTimePht != null) {
                long secsUntilJoin = Math.max(0L, Duration.between(ZonedDateTime.now(getScheduleZone()), nextCountdownTimePht).getSeconds());
                sender.sendMessage(plugin.color("&e[Boss Arena] Next boss: &f" + nextSpawnTimePht.format(PHT_TIME_FMT)
                        + " PHT &7(5m join opens at &f" + nextCountdownTimePht.format(PHT_TIME_FMT)
                        + " PHT&7, in &f" + formatTime((int) secsUntilJoin) + "&7)."));
            } else {
                sender.sendMessage(plugin.color("&e[Boss Arena] Waiting for next scheduled spawn."));
            }
        }
    }

    private void handleList(CommandSender sender) {
        List<BossSpawner.BossEntry> pool = spawner.getAvailablePool();
        if (pool.isEmpty()) {
            sender.sendMessage(plugin.color("&cNo bosses found in the active pool. Check HarbingerBosses/MahoragaBoss/MetaBoss."));
            return;
        }
        sender.sendMessage(plugin.color("&bRandom Boss Pool (&f" + pool.size() + "&b):"));
        StringBuilder sb = new StringBuilder("&7");
        for (int i = 0; i < pool.size(); i++) {
            if (i > 0) sb.append("&8, &7");
            sb.append(pool.get(i).id());
        }
        sender.sendMessage(plugin.color(sb.toString()));
    }

    private void handleSetSpawn(CommandSender sender) {
        if (!requireAdmin(sender)) return;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        dataStore.setSpawnPoint(player.getLocation());
        player.sendMessage(plugin.color("&aBoss spawn point saved! Automatic random bosses will spawn here."));
        if (state == State.IDLE) {
            startScheduler();
        }
    }

    private void handleSetJoin(CommandSender sender) {
        if (!requireAdmin(sender)) return;
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        dataStore.setJoinPoint(player.getLocation());
        player.sendMessage(plugin.color("&aBoss Arena /boss join point saved!"));
    }

    private void handleSpawnCommand(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) return;
        if (!dataStore.hasSpawnPoint()) {
            sender.sendMessage(plugin.color("&cSet the boss spawn point first with /boss setspawn."));
            return;
        }
        if (state == State.ACTIVE || state == State.COUNTDOWN) {
            sender.sendMessage(plugin.color("&cA boss event or countdown is already active! Use /boss stop first."));
            return;
        }
        boolean instant = false;
        String bossId = null;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("now")) {
                instant = true;
            } else if (bossId == null) {
                bossId = args[i];
            }
        }

        BossSpawner.BossEntry chosen;
        if (bossId != null) {
            chosen = spawner.findById(bossId);
            if (chosen == null) {
                sender.sendMessage(plugin.color("&cUnknown boss ID: &f" + bossId + "&c. Use /boss list to see valid IDs."));
                return;
            }
        } else {
            chosen = pickRandomBoss();
            if (chosen == null) {
                sender.sendMessage(plugin.color("&cNo bosses available in the pool."));
                return;
            }
        }
        cancelLoopTask();
        clearCountdownBar();
        if (instant) {
            sender.sendMessage(plugin.color("&eSpawning &f" + chosen.displayName() + " &e(&f" + chosen.id() + "&e) immediately..."));
            spawnBossNow(chosen, sender);
        } else {
            int cd = Math.max(10, plugin.getConfig().getInt("schedule.countdown-seconds", 300));
            sender.sendMessage(plugin.color("&aStarted &f" + formatTime(cd) + " &ajoin countdown for &f" + chosen.displayName()
                    + " &a(&f" + chosen.id() + "&a). Use &f/boss spawn now &ato skip countdown."));
            startCountdown(chosen, cd);
        }
    }

    private void handleStop(CommandSender sender) {
        if (!requireAdmin(sender)) return;
        if (state == State.IDLE) {
            sender.sendMessage(plugin.color("&eNo boss event or countdown is running."));
            return;
        }
        cancelLoopTask();
        clearCountdownBar();
        if (activeBoss != null) {
            activeBoss.forceStop();
            activeBoss = null;
        }
        upcomingBoss = null;
        slainCount = 0;
        lastKillerName = null;
        state = State.IDLE;
        Bukkit.broadcast(plugin.color("&c&l[Boss Arena] &7Current boss event stopped by an admin."));
        startScheduler();
    }

    private void handleReload(CommandSender sender) {
        if (!requireAdmin(sender)) return;
        plugin.reloadConfig();
        onConfigReload();
        sender.sendMessage(plugin.color("&aWindRiseBossEvents configuration reloaded! Pool size: &f"
                + spawner.getAvailablePool().size()));
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission("windrisebossevents.admin")) {
            sender.sendMessage(plugin.color("&cYou do not have permission to do that."));
            return false;
        }
        return true;
    }

    private void clearCountdownBar() {
        if (countdownBar == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.hideBossBar(countdownBar);
        }
        countdownBar = null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String s : List.of("join", "status", "list")) {
                if (s.startsWith(prefix)) out.add(s);
            }
            if (sender.hasPermission("windrisebossevents.admin")) {
                for (String s : List.of("setspawn", "setjoin", "spawn", "stop", "reload")) {
                    if (s.startsWith(prefix)) out.add(s);
                }
            }
        } else if ((args.length == 2 || (args.length == 3 && args[1].equalsIgnoreCase("now")))
                && args[0].equalsIgnoreCase("spawn") && sender.hasPermission("windrisebossevents.admin")) {
            String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
            if (args.length == 2 && "now".startsWith(prefix)) out.add("now");
            List<String> ids = new ArrayList<>();
            for (BossSpawner.BossEntry e : spawner.getAllInstalledBosses()) {
                if (e.id().toLowerCase(Locale.ROOT).startsWith(prefix)) ids.add(e.id());
            }
            Collections.sort(ids);
            out.addAll(ids);
        }
        return out;
    }

    private static String formatTime(int seconds) {
        if (seconds < 0) seconds = 0;
        int h = seconds / 3600;
        int m = (seconds % 3600) / 60;
        int s = seconds % 60;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }

    private static String formatDuration(long ms) {
        return formatTime((int) Math.max(1L, ms / 1000L));
    }
}
