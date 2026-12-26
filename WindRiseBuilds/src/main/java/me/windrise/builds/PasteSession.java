package me.windrise.builds;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public final class PasteSession {
    private final BuildsPlugin plugin;
    private final Path undoFile;

    private ActiveJob activeJob;
    private volatile boolean savingUndo = false;

    private static final class SenderRef {
        private final UUID playerId;
        private final String name;

        SenderRef(CommandSender sender) {
            if (sender instanceof Player p) {
                this.playerId = p.getUniqueId();
                this.name = p.getName();
            } else {
                this.playerId = null;
                this.name = "CONSOLE";
            }
        }

        void send(BuildsPlugin plugin, String message) {
            Component comp = plugin.color(message);
            if (playerId == null) {
                Bukkit.getConsoleSender().sendMessage(comp);
                return;
            }
            Player p = Bukkit.getPlayer(playerId);
            if (p != null && p.isOnline()) {
                p.sendMessage(comp);
            } else {
                plugin.getLogger().info("[To offline " + name + "] " + stripColor(message));
            }
        }

        private static String stripColor(String msg) {
            return msg.replaceAll("(?i)[&§][0-9A-FK-ORX]", "");
        }
    }

    private static final class ActiveJob {
        final String label;
        final SenderRef sender;
        final World world;
        final UndoStore.UndoRecorder recorder;
        volatile boolean cancelled = false;
        BukkitTask task;
        int minChunkX, maxChunkX, minChunkZ, maxChunkZ;
        boolean ticketsAdded = false;

        ActiveJob(String label, SenderRef sender, World world, UndoStore.UndoRecorder recorder) {
            this.label = label;
            this.sender = sender;
            this.world = world;
            this.recorder = recorder;
        }

        void addChunkTickets(BuildsPlugin plugin, int minX, int minZ, int width, int length) {
            this.minChunkX = minX >> 4;
            this.maxChunkX = (minX + width - 1) >> 4;
            this.minChunkZ = minZ >> 4;
            this.maxChunkZ = (minZ + length - 1) >> 4;
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    world.addPluginChunkTicket(cx, cz, plugin);
                }
            }
            ticketsAdded = true;
        }

        void releaseChunkTickets(BuildsPlugin plugin) {
            if (!ticketsAdded) return;
            world.removePluginChunkTickets(plugin);
            ticketsAdded = false;
        }
    }

    public PasteSession(BuildsPlugin plugin) {
        this.plugin = plugin;
        this.undoFile = plugin.getDataFolder().toPath().resolve("undo").resolve("last.bin");
    }

    public boolean isBusy() {
        return activeJob != null;
    }

    public boolean isSavingUndo() {
        return savingUndo;
    }

    public void startPaste(CommandSender commandSender, String name, Schematic schematic,
                           World world, int minX, int minY, int minZ, boolean includeAir) {
        SenderRef sender = new SenderRef(commandSender);
        if (activeJob != null) {
            sender.send(plugin, "&cAnother paste or undo is already running. Use /wrbuild cancel first.");
            return;
        }

        int width = schematic.width();
        int height = schematic.height();
        int length = schematic.length();
        long totalBlocks = schematic.header().totalBlocks();

        // Resolve palette entries ONCE on the main thread
        String[] rawPalette = schematic.palette();
        BlockData[] resolvedPalette = new BlockData[rawPalette.length];
        boolean[] isAirEntry = new boolean[rawPalette.length];
        Set<String> warnedUnknown = new HashSet<>();

        for (int i = 0; i < rawPalette.length; i++) {
            String state = rawPalette[i];
            if (state == null) continue;
            try {
                BlockData data = Bukkit.createBlockData(state);
                resolvedPalette[i] = data;
                isAirEntry[i] = data.getMaterial().isAir();
            } catch (IllegalArgumentException e) {
                if (warnedUnknown.add(state)) {
                    plugin.getLogger().warning("Unknown block state in schematic '" + name + "', skipping: " + state);
                }
                resolvedPalette[i] = null;
            }
        }

        UndoStore.UndoRecorder recorder = new UndoStore.UndoRecorder(
                world.getName(), minX, minY, minZ, width, height, length);
        ActiveJob job = new ActiveJob("paste '" + name + "'", sender, world, recorder);
        activeJob = job;

        sender.send(plugin, "&ePreloading chunks for &f" + name + " &e(" + width + " x " + height + " x " + length + ")...");
        preloadChunks(job, minX, minZ, width, length, () -> {
            if (job.cancelled || activeJob != job) return;
            runPasteLoop(job, name, schematic.blockData(), resolvedPalette, isAirEntry,
                    minX, minY, minZ, width, height, length, totalBlocks, includeAir);
        });
    }

    private void runPasteLoop(ActiveJob job, String name, byte[] blockData, BlockData[] palette, boolean[] isAirEntry,
                              int minX, int minY, int minZ, int width, int height, int length,
                              long totalBlocks, boolean includeAir) {
        final long startTimeMs = System.currentTimeMillis();
        final int[] cursor = {0};
        final int[] pos = {0, 0, 0}; // x, y, z
        final long[] scanned = {0};
        final long[] placed = {0};
        final int[] lastPercent = {0};
        final int layerSize = width * length;

        job.sender.send(plugin, "&aChunks loaded! Pasting &f" + name + " &a...");

        job.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (job.cancelled || activeJob != job) {
                return;
            }
            long budgetNs = Math.max(1L, plugin.getConfig().getLong("max-ms-per-tick", 8L)) * 1_000_000L;
            long tickStartNs = System.nanoTime();
            long opsThisTick = 0;

            while (scanned[0] < totalBlocks && (opsThisTick == 0 || (System.nanoTime() - tickStartNs) < budgetNs)) {
                int x = pos[0];
                int y = pos[1];
                int z = pos[2];
                int index = y * layerSize + z * width + x;

                int paletteId;
                try {
                    paletteId = Schematic.readVarInt(blockData, cursor);
                } catch (IOException e) {
                    finishJob(job, false);
                    saveUndoAsync(job.recorder, false);
                    plugin.getLogger().log(Level.SEVERE, "Error decoding block data for schematic " + name, e);
                    job.sender.send(plugin, "&cPaste failed due to invalid block data: " + e.getMessage());
                    return;
                }

                if (paletteId >= 0 && paletteId < palette.length) {
                    BlockData target = palette[paletteId];
                    if (target != null && (includeAir || !isAirEntry[paletteId])) {
                        Block block = job.world.getBlockAt(minX + x, minY + y, minZ + z);
                        BlockData oldData = block.getBlockData();
                        if (!oldData.equals(target)) {
                            job.recorder.record(index, oldData.getAsString());
                            block.setBlockData(target, false);
                            placed[0]++;
                        }
                    }
                }

                scanned[0]++;
                opsThisTick++;

                x++;
                if (x >= width) {
                    x = 0;
                    z++;
                    if (z >= length) {
                        z = 0;
                        y++;
                    }
                }
                pos[0] = x;
                pos[1] = y;
                pos[2] = z;
            }

            int pct = (int) ((scanned[0] * 100L) / Math.max(1L, totalBlocks));
            int bucket = (pct / 10) * 10;
            if (bucket >= 10 && bucket < 100 && bucket > lastPercent[0]) {
                lastPercent[0] = bucket;
                job.sender.send(plugin, "&ePasting &f" + name + "&e: &a" + bucket + "% &7(" + placed[0] + " blocks changed)");
            }

            if (scanned[0] >= totalBlocks) {
                double elapsedSec = (System.currentTimeMillis() - startTimeMs) / 1000.0;
                finishJob(job, true);
                saveUndoAsync(job.recorder, true);

                int centerX = minX + width / 2;
                int centerY = minY + height / 2;
                int centerZ = minZ + length / 2;
                job.sender.send(plugin, String.format(
                        "&a&lPaste complete! &f%s &7(%d blocks changed in %.1fs)", name, placed[0], elapsedSec));
                job.sender.send(plugin, "&ePaste center: &fX=" + centerX + " Y=" + centerY + " Z=" + centerZ);
                job.sender.send(plugin, "&7Reminder: stand in the lobby center and run &f/central set&7, or in the arena center run &f/wave setcenter &7and &f/wave radius <n>&7.");
            }
        }, 1L, 1L);
    }

    public void startUndo(CommandSender commandSender) {
        SenderRef sender = new SenderRef(commandSender);
        if (activeJob != null) {
            sender.send(plugin, "&cAnother paste or undo is already running. Use /wrbuild cancel first.");
            return;
        }
        if (savingUndo) {
            sender.send(plugin, "&eUndo data is still being saved. Please try again in a moment.");
            return;
        }
        if (!Files.exists(undoFile)) {
            sender.send(plugin, "&cNo undo data found.");
            return;
        }

        sender.send(plugin, "&eLoading last undo file...");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            UndoStore.UndoData data;
            try {
                data = UndoStore.UndoData.load(undoFile);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to read undo file", e);
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.send(plugin, "&cFailed to load undo data: " + e.getMessage()));
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> beginLoadedUndo(sender, data));
        });
    }

    private void beginLoadedUndo(SenderRef sender, UndoStore.UndoData data) {
        if (activeJob != null) {
            sender.send(plugin, "&cAnother paste or undo is already running.");
            return;
        }
        World world = Bukkit.getWorld(data.worldName());
        if (world == null) {
            sender.send(plugin, "&cWorld '&f" + data.worldName() + "&c' is not loaded.");
            return;
        }
        if (data.changedCount() == 0) {
            sender.send(plugin, "&eLast paste changed 0 blocks; nothing to undo.");
            return;
        }

        String[] rawPalette = data.palette();
        BlockData[] resolvedPalette = new BlockData[rawPalette.length];
        Set<String> warnedUnknown = new HashSet<>();
        for (int i = 0; i < rawPalette.length; i++) {
            String state = rawPalette[i];
            if (state == null) continue;
            try {
                resolvedPalette[i] = Bukkit.createBlockData(state);
            } catch (IllegalArgumentException e) {
                if (warnedUnknown.add(state)) {
                    plugin.getLogger().warning("Unknown block state in undo file, skipping: " + state);
                }
                resolvedPalette[i] = null;
            }
        }

        ActiveJob job = new ActiveJob("undo", sender, world, null);
        activeJob = job;

        sender.send(plugin, "&ePreloading chunks to undo &f" + data.changedCount() + " &eblocks...");
        preloadChunks(job, data.minX(), data.minZ(), data.width(), data.length(), () -> {
            if (job.cancelled || activeJob != job) return;
            runUndoLoop(job, data, resolvedPalette);
        });
    }

    private void runUndoLoop(ActiveJob job, UndoStore.UndoData data, BlockData[] palette) {
        final long startTimeMs = System.currentTimeMillis();
        final byte[] encoded = data.encoded();
        final int[] cursor = {0};
        final int[] prevIndex = {-1};
        final int[] done = {0};
        final int[] restored = {0};
        final int[] lastPercent = {0};
        final int total = data.changedCount();
        final int width = data.width();
        final int layerSize = width * data.length();

        job.sender.send(plugin, "&aChunks loaded! Restoring blocks...");

        job.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (job.cancelled || activeJob != job) {
                return;
            }
            long budgetNs = Math.max(1L, plugin.getConfig().getLong("max-ms-per-tick", 8L)) * 1_000_000L;
            long tickStartNs = System.nanoTime();
            long opsThisTick = 0;

            while (done[0] < total && (opsThisTick == 0 || (System.nanoTime() - tickStartNs) < budgetNs)) {
                int delta;
                int paletteId;
                try {
                    delta = Schematic.readVarInt(encoded, cursor);
                    paletteId = Schematic.readVarInt(encoded, cursor);
                } catch (IOException e) {
                    finishJob(job, false);
                    plugin.getLogger().log(Level.SEVERE, "Corrupt undo stream", e);
                    job.sender.send(plugin, "&cUndo failed due to corrupt undo data: " + e.getMessage());
                    return;
                }

                int index = prevIndex[0] + delta;
                prevIndex[0] = index;

                if (paletteId >= 0 && paletteId < palette.length && palette[paletteId] != null) {
                    int y = index / layerSize;
                    int rem = index - y * layerSize;
                    int z = rem / width;
                    int x = rem - z * width;

                    Block block = job.world.getBlockAt(data.minX() + x, data.minY() + y, data.minZ() + z);
                    block.setBlockData(palette[paletteId], false);
                    restored[0]++;
                }

                done[0]++;
                opsThisTick++;
            }

            int pct = (int) ((done[0] * 100L) / Math.max(1, total));
            int bucket = (pct / 10) * 10;
            if (bucket >= 10 && bucket < 100 && bucket > lastPercent[0]) {
                lastPercent[0] = bucket;
                job.sender.send(plugin, "&eUndoing: &a" + bucket + "% &7(" + restored[0] + "/" + total + ")");
            }

            if (done[0] >= total) {
                double elapsedSec = (System.currentTimeMillis() - startTimeMs) / 1000.0;
                finishJob(job, true);
                job.sender.send(plugin, String.format(
                        "&a&lUndo complete! &7(%d blocks restored in %.1fs)", restored[0], elapsedSec));
            }
        }, 1L, 1L);
    }

    private void preloadChunks(ActiveJob job, int minX, int minZ, int width, int length, Runnable onReady) {
        job.addChunkTickets(plugin, minX, minZ, width, length);
        List<CompletableFuture<Chunk>> futures = new ArrayList<>();
        for (int cx = job.minChunkX; cx <= job.maxChunkX; cx++) {
            for (int cz = job.minChunkZ; cz <= job.maxChunkZ; cz++) {
                futures.add(job.world.getChunkAtAsync(cx, cz));
            }
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .whenComplete((ignored, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (job.cancelled || activeJob != job) {
                        job.releaseChunkTickets(plugin);
                        return;
                    }
                    if (err != null) {
                        finishJob(job, false);
                        plugin.getLogger().log(Level.SEVERE, "Chunk preload failed during " + job.label, err);
                        job.sender.send(plugin, "&cFailed to preload chunks: " + err.getMessage());
                        return;
                    }
                    onReady.run();
                }));
    }

    public void cancel(CommandSender commandSender) {
        if (activeJob == null) {
            commandSender.sendMessage(plugin.color("&eNo paste or undo is currently running."));
            return;
        }
        ActiveJob job = activeJob;
        String label = job.label;
        finishJob(job, false);
        if (job.recorder != null && job.recorder.changedCount() > 0) {
            saveUndoAsync(job.recorder, false);
            commandSender.sendMessage(plugin.color("&cCancelled &f" + label + "&c. Partial undo data was saved."));
        } else {
            commandSender.sendMessage(plugin.color("&cCancelled &f" + label + "&c."));
        }
    }

    public void shutdown() {
        ActiveJob job = activeJob;
        if (job != null) {
            finishJob(job, false);
            if (job.recorder != null && job.recorder.changedCount() > 0) {
                try {
                    job.recorder.snapshot().save(undoFile);
                } catch (IOException e) {
                    plugin.getLogger().log(Level.SEVERE, "Failed to save partial undo data on shutdown", e);
                }
            }
        }
    }

    private void finishJob(ActiveJob job, boolean completed) {
        job.cancelled = !completed;
        if (job.task != null) {
            job.task.cancel();
            job.task = null;
        }
        job.releaseChunkTickets(plugin);
        if (activeJob == job) {
            activeJob = null;
        }
    }

    private void saveUndoAsync(UndoStore.UndoRecorder recorder, boolean overwriteIfEmpty) {
        if (recorder == null) return;
        if (!overwriteIfEmpty && recorder.changedCount() == 0) return;

        UndoStore.UndoData snapshot = recorder.snapshot();
        savingUndo = true;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                snapshot.save(undoFile);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to save undo data to " + undoFile, e);
            } finally {
                savingUndo = false;
            }
        });
    }
}
