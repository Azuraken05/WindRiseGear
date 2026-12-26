package me.windrise.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class SchematicArenaManager {
    public record RelPos(int x, int y, int z) {}

    public record ArenaMeta(String id, String displayName, DungeonTheme theme, File file, int schematicIndex) {}

    public record AnalyzedSchematic(
            DungeonSchematic schematic,
            int[] blockIndices,
            int nonAirCount,
            int largestComponentSize,
            int minFloorY,
            RelPos bossRel,
            RelPos playerRel,
            RelPos portalRel,
            List<RelPos> mobRels
    ) {}

    private static final class ArenaInstance {
        final int instanceIndex;
        final int originX;
        final int originY;
        final int originZ;
        boolean pasted = false;
        String occupiedByRunId = null;
        ChamberGenerator.ChamberGeometry cachedGeom = null;

        ArenaInstance(int instanceIndex, int originX, int originY, int originZ) {
            this.instanceIndex = instanceIndex;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
        }
    }

    private static final List<String> BUNDLED_SCHEMATICS = List.of(
            "graveyard-arena.schem",
            "kamisato-slumber-party.schem",
            "dawnwinerygenshinnointerior.schem",
            "kamisatoestate.schem",
            "beidou-ship.schem"
    );

    private static final int ORIGIN_Y = 64;
    private static final int SCHEMATIC_SPACING_X = 400; // negative X: -400, -800, -1200, ...
    private static final int INSTANCE_SPACING_Z = 320;
    private static final long TIME_BUDGET_NANOS = 6_000_000L;

    private final DungeonsPlugin plugin;
    private final ChamberGenerator generator;

    private final Map<String, ArenaMeta> registry = new LinkedHashMap<>();
    private final Map<String, AnalyzedSchematic> analysisCache = new HashMap<>();
    private final Map<String, List<ArenaInstance>> instancePools = new HashMap<>();
    private final Set<String> warnedUnknownStates = Collections.synchronizedSet(new HashSet<>());

    public SchematicArenaManager(DungeonsPlugin plugin, ChamberGenerator generator) {
        this.plugin = plugin;
        this.generator = generator;
    }

    public void init() {
        File folder = new File(plugin.getDataFolder(), "schematics");
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("Could not create schematics folder: " + folder.getPath());
        }

        for (String name : BUNDLED_SCHEMATICS) {
            File out = new File(folder, name);
            if (!out.exists()) {
                try (InputStream in = plugin.getResource("schematics/" + name)) {
                    if (in != null) {
                        Files.copy(in, out.toPath());
                    }
                } catch (IOException e) {
                    plugin.getLogger().log(Level.WARNING, "Failed to extract bundled schematic " + name, e);
                }
            }
        }

        registry.clear();
        File[] files = folder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".schem"));
        if (files != null) {
            Arrays.sort(files, Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)));
            int idx = 0;
            for (File f : files) {
                String id = f.getName().substring(0, f.getName().length() - 6).toLowerCase(Locale.ROOT);
                ArenaMeta meta = buildMeta(id, f, idx++);
                registry.put(id, meta);
            }
        }
        plugin.getLogger().info("Loaded " + registry.size() + " schematic dungeon arena(s): " + String.join(", ", registry.keySet()));
    }

    private ArenaMeta buildMeta(String id, File file, int idx) {
        return switch (id) {
            case "graveyard-arena" -> new ArenaMeta(id, "Graveyard Arena", DungeonTheme.STONE_CRYPT, file, idx);
            case "kamisato-slumber-party" -> new ArenaMeta(id, "Kamisato Courtyard", DungeonTheme.ANCIENT_RUINS, file, idx);
            case "dawnwinerygenshinnointerior" -> new ArenaMeta(id, "Dawn Winery Grounds", DungeonTheme.DESERT_TOMB, file, idx);
            case "kamisatoestate" -> new ArenaMeta(id, "Kamisato Estate", DungeonTheme.AMETHYST_SANCTUM, file, idx);
            case "beidou-ship" -> new ArenaMeta(id, "Beidou's Alcor Ship", DungeonTheme.SUNKEN_TEMPLE, file, idx);
            default -> new ArenaMeta(id, titleCase(id), DungeonTheme.STONE_CRYPT, file, idx);
        };
    }

    private static String titleCase(String raw) {
        String[] parts = raw.replace('_', '-').split("-");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.isEmpty() ? raw : sb.toString();
    }

    public boolean hasSchematics() {
        return !registry.isEmpty();
    }

    public Collection<ArenaMeta> getArenas() {
        return Collections.unmodifiableCollection(registry.values());
    }

    public List<String> getAvailableIds() {
        return new ArrayList<>(registry.keySet());
    }

    public boolean containsArena(String id) {
        return id != null && registry.containsKey(id.toLowerCase(Locale.ROOT));
    }

    public ArenaMeta getMeta(String id) {
        return id == null ? null : registry.get(id.toLowerCase(Locale.ROOT));
    }

    public String pickRandomId(boolean isOpBoss, String lastArenaId, Random rng) {
        if (registry.isEmpty()) return null;
        List<String> pool = new ArrayList<>();
        if (isOpBoss) {
            for (String preferred : plugin.getConfig().getStringList("schematics.op-boss-schematics")) {
                if (preferred != null) {
                    String key = preferred.trim().toLowerCase(Locale.ROOT);
                    if (registry.containsKey(key)) pool.add(key);
                }
            }
        }
        if (pool.isEmpty()) {
            pool.addAll(registry.keySet());
        }
        if (pool.size() > 1 && lastArenaId != null) {
            String prev = lastArenaId.toLowerCase(Locale.ROOT);
            pool.removeIf(s -> s.equals(prev));
        }
        if (pool.isEmpty()) {
            pool.addAll(registry.keySet());
        }
        return pool.get(rng.nextInt(pool.size()));
    }

    public void releaseRun(String runId) {
        if (runId == null) return;
        for (List<ArenaInstance> list : instancePools.values()) {
            for (ArenaInstance inst : list) {
                if (runId.equals(inst.occupiedByRunId)) {
                    inst.occupiedByRunId = null;
                }
            }
        }
    }

    private ArenaInstance acquireInstance(ArenaMeta meta, String runId) {
        List<ArenaInstance> pool = instancePools.computeIfAbsent(meta.id(), k -> new ArrayList<>());
        for (ArenaInstance inst : pool) {
            if (inst.occupiedByRunId == null) {
                inst.occupiedByRunId = runId;
                return inst;
            }
        }
        int index = pool.size();
        int ox = -(meta.schematicIndex() + 1) * SCHEMATIC_SPACING_X;
        int oz = index * INSTANCE_SPACING_Z;
        ArenaInstance created = new ArenaInstance(index, ox, ORIGIN_Y, oz);
        created.occupiedByRunId = runId;
        pool.add(created);
        return created;
    }

    public void prepareArena(World world, String runId, String schematicId, DungeonTheme themeOverride,
                             Consumer<String> progressCallback,
                             Consumer<ChamberGenerator.ChamberGeometry> onComplete,
                             Runnable onFailure) {
        ArenaMeta meta = getMeta(schematicId);
        if (meta == null || world == null) {
            onFailure.run();
            return;
        }
        DungeonTheme effectiveTheme = themeOverride != null ? themeOverride : meta.theme();
        ArenaInstance inst = acquireInstance(meta, runId);

        // Reuse already-pasted instance instantly (0 ms!)
        if (inst.pasted && inst.cachedGeom != null) {
            ChamberGenerator.ChamberGeometry base = inst.cachedGeom;
            ChamberGenerator.ChamberGeometry updated = new ChamberGenerator.ChamberGeometry(
                    base.centerX(), base.baseY(), base.centerZ(),
                    base.halfSize(), base.height(),
                    base.portalX(), base.portalY(), base.portalZ(),
                    base.minX(), base.maxX(), base.minY(), base.maxY(), base.minZ(), base.maxZ(),
                    true, meta.displayName(), effectiveTheme, base.layout(),
                    base.playerSpawn(), base.bossSpawn(), base.portalCenter(), base.mobSpawns()
            );
            generator.lockPortalBars(world, updated);
            onComplete.accept(updated);
            return;
        }

        // Load & analyze asynchronously if not cached yet
        AnalyzedSchematic cached = analysisCache.get(meta.id());
        if (cached != null) {
            preloadAndPaste(world, runId, meta, inst, cached, effectiveTheme, progressCallback, onComplete, onFailure);
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                DungeonSchematic schem = DungeonSchematic.load(meta.file().toPath());
                AnalyzedSchematic analyzed = analyze(schem);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    analysisCache.put(meta.id(), analyzed);
                    if (!runId.equals(inst.occupiedByRunId)) return;
                    preloadAndPaste(world, runId, meta, inst, analyzed, effectiveTheme, progressCallback, onComplete, onFailure);
                });
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Failed to load/analyze schematic " + meta.id(), t);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (runId.equals(inst.occupiedByRunId)) inst.occupiedByRunId = null;
                    onFailure.run();
                });
            }
        });
    }

    private void preloadAndPaste(World world, String runId, ArenaMeta meta, ArenaInstance inst,
                                 AnalyzedSchematic analyzed, DungeonTheme effectiveTheme,
                                 Consumer<String> progressCallback,
                                 Consumer<ChamberGenerator.ChamberGeometry> onComplete,
                                 Runnable onFailure) {
        DungeonSchematic schem = analyzed.schematic();
        int minCx = inst.originX >> 4;
        int maxCx = (inst.originX + schem.width()) >> 4;
        int minCz = inst.originZ >> 4;
        int maxCz = (inst.originZ + schem.length()) >> 4;

        List<CompletableFuture<Chunk>> futures = new ArrayList<>();
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                futures.add(world.getChunkAtAsync(cx, cz));
            }
        }

        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).whenComplete((v, err) -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!runId.equals(inst.occupiedByRunId)) return;
                if (err != null) {
                    plugin.getLogger().log(Level.WARNING, "Chunk preload failed for schematic " + meta.id(), err);
                    inst.occupiedByRunId = null;
                    onFailure.run();
                    return;
                }
                startBatchedPaste(world, runId, meta, inst, analyzed, effectiveTheme, progressCallback, onComplete);
            });
        });
    }

    private void startBatchedPaste(World world, String runId, ArenaMeta meta, ArenaInstance inst,
                                   AnalyzedSchematic analyzed, DungeonTheme effectiveTheme,
                                   Consumer<String> progressCallback,
                                   Consumer<ChamberGenerator.ChamberGeometry> onComplete) {
        DungeonSchematic schem = analyzed.schematic();
        String[] rawPalette = schem.palette();
        BlockData[] resolvedPalette = new BlockData[rawPalette.length];
        for (int i = 0; i < rawPalette.length; i++) {
            String raw = rawPalette[i];
            if (raw == null || DungeonSchematic.isAirState(raw)) {
                resolvedPalette[i] = null;
            } else {
                resolvedPalette[i] = resolveBlockData(raw);
            }
        }

        int w = schem.width();
        int h = schem.height();
        int l = schem.length();
        int[] indices = analyzed.blockIndices();
        int totalBlocks = w * h * l;

        final int[] cursor = {0};
        final int[] placed = {0};
        final int[] nextMilestonePct = {25};
        final int nonAirTotal = Math.max(1, analyzed.nonAirCount());

        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!runId.equals(inst.occupiedByRunId)) {
                // Keep partial work clean? Leave unflagged so next run finishes or re-pastes cleanly
                task.cancel();
                return;
            }
            long deadline = System.nanoTime() + TIME_BUDGET_NANOS;
            int ops = 0;
            while (cursor[0] < totalBlocks) {
                int i = cursor[0]++;
                int palId = indices[i];
                BlockData data = resolvedPalette[palId];
                if (data == null) continue;

                int x = i % w;
                int z = (i / w) % l;
                int y = i / (w * l);
                world.getBlockAt(inst.originX + x, inst.originY + y, inst.originZ + z).setBlockData(data, false);
                placed[0]++;
                ops++;
                if ((ops & 63) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
            }

            int pct = (int) ((placed[0] * 100L) / nonAirTotal);
            if (progressCallback != null && pct >= nextMilestonePct[0] && pct < 100) {
                progressCallback.accept("&7Building &f" + meta.displayName() + "&7... &e" + nextMilestonePct[0] + "%");
                nextMilestonePct[0] += 25;
            }

            if (cursor[0] >= totalBlocks) {
                task.cancel();
                ChamberGenerator.ChamberGeometry geom = buildGeometryAndPortal(world, meta, inst, analyzed, effectiveTheme);
                inst.pasted = true;
                inst.cachedGeom = geom;
                onComplete.accept(geom);
            }
        }, 1L, 1L);
    }

    private ChamberGenerator.ChamberGeometry buildGeometryAndPortal(
            World world, ArenaMeta meta, ArenaInstance inst, AnalyzedSchematic analyzed, DungeonTheme effectiveTheme) {
        DungeonSchematic schem = analyzed.schematic();
        int ox = inst.originX;
        int oy = inst.originY;
        int oz = inst.originZ;

        RelPos pRel = analyzed.playerRel();
        RelPos bRel = analyzed.bossRel();
        RelPos ptRel = analyzed.portalRel();

        int px = ox + ptRel.x();
        int py = oy + ptRel.y();
        int pz = oz + ptRel.z();

        generator.buildPortalArchImmediate(world, px, py, pz, effectiveTheme);

        // Compute facing yaw so player looks toward the boss on spawn
        float yaw = lookYaw(pRel.x(), pRel.z(), bRel.x(), bRel.z());
        Location playerSpawn = new Location(world, ox + pRel.x() + 0.5, oy + pRel.y() + 1.0, oz + pRel.z() + 0.5, yaw, 0f);
        Location bossSpawn = new Location(world, ox + bRel.x() + 0.5, oy + bRel.y() + 1.0, oz + bRel.z() + 0.5, 0f, 0f);
        Location portalCenter = new Location(world, px + 0.5, py + 2.5, pz + 0.5);

        List<Location> mobSpawns = new ArrayList<>(analyzed.mobRels().size());
        for (RelPos r : analyzed.mobRels()) {
            mobSpawns.add(new Location(world, ox + r.x() + 0.5, oy + r.y() + 1.0, oz + r.z() + 0.5));
        }
        if (mobSpawns.isEmpty()) {
            mobSpawns.add(bossSpawn.clone());
        }

        int minX = ox;
        int maxX = ox + schem.width() - 1;
        int minY = oy + analyzed.minFloorY();
        int maxY = oy + schem.height() - 1;
        int minZ = oz;
        int maxZ = oz + schem.length() - 1;

        return new ChamberGenerator.ChamberGeometry(
                ox + schem.width() / 2,
                minY,
                oz + schem.length() / 2,
                Math.max(schem.width(), schem.length()) / 2,
                schem.height(),
                px, py, pz,
                minX, maxX, minY, maxY, minZ, maxZ,
                true, meta.displayName(), effectiveTheme, ChamberGenerator.Layout.GRAND_CATHEDRAL,
                playerSpawn, bossSpawn, portalCenter, mobSpawns
        );
    }

    private float lookYaw(int fromX, int fromZ, int toX, int toZ) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private BlockData resolveBlockData(String raw) {
        String normalized = DungeonSchematic.normalizeBlockState(raw);
        try {
            return Bukkit.createBlockData(normalized);
        } catch (IllegalArgumentException ignored) {
            int bracket = normalized.indexOf('[');
            if (bracket > 0) {
                String base = normalized.substring(0, bracket);
                try {
                    return Bukkit.createBlockData(base);
                } catch (IllegalArgumentException ignored2) {
                }
            }
            if (warnedUnknownStates.add(raw)) {
                plugin.getLogger().warning("Skipping unknown schematic block state: " + raw);
            }
            return null;
        }
    }

    // --- Pure-Java Connected-Component Floor Analyzer (safe off-thread and in CLI checks) ---

    public static AnalyzedSchematic analyze(DungeonSchematic schem) throws IOException {
        int w = schem.width();
        int h = schem.height();
        int l = schem.length();
        String[] palette = schem.palette();
        int[] indices = schem.decodeBlockIndices();

        boolean[] passable = new boolean[palette.length];
        boolean[] solidFloor = new boolean[palette.length];
        boolean[] airFlag = new boolean[palette.length];
        for (int i = 0; i < palette.length; i++) {
            String s = palette[i];
            airFlag[i] = DungeonSchematic.isAirState(s);
            passable[i] = isPassable(s);
            solidFloor[i] = isSolidFloor(s);
        }

        int nonAir = 0;
        for (int id : indices) {
            if (!airFlag[id]) nonAir++;
        }

        // Build top-most walkable lookup per (x, z) and full 3D walkable set
        // Encoded coordinate index: ((y * l) + z) * w + x
        int total = w * h * l;
        boolean[] walkable = new boolean[total];
        int[] bestYPerCol = new int[w * l];
        Arrays.fill(bestYPerCol, -1);

        // Scan all cells for solid floor + 3 passable blocks above
        for (int y = 0; y < h - 3; y++) {
            int yBase = y * w * l;
            int y1Base = (y + 1) * w * l;
            int y2Base = (y + 2) * w * l;
            int y3Base = (y + 3) * w * l;
            for (int z = 0; z < l; z++) {
                int zOff = z * w;
                for (int x = 0; x < w; x++) {
                    int idx = yBase + zOff + x;
                    if (!solidFloor[indices[idx]]) continue;
                    if (passable[indices[y1Base + zOff + x]]
                            && passable[indices[y2Base + zOff + x]]
                            && passable[indices[y3Base + zOff + x]]) {
                        walkable[idx] = true;
                        bestYPerCol[zOff + x] = y;
                    }
                }
            }
        }

        // BFS flood-fill (4-neighbor X/Z, |dy| <= 1) to find largest connected walkable region
        boolean[] visited = new boolean[total];
        List<RelPos> bestComponent = List.of();
        int[] dx4 = {1, -1, 0, 0};
        int[] dz4 = {0, 0, 1, -1};
        ArrayDeque<Integer> queue = new ArrayDeque<>();

        for (int idx = 0; idx < total; idx++) {
            if (!walkable[idx] || visited[idx]) continue;
            List<RelPos> comp = new ArrayList<>();
            visited[idx] = true;
            queue.add(idx);
            while (!queue.isEmpty()) {
                int cur = queue.poll();
                int cx = cur % w;
                int cz = (cur / w) % l;
                int cy = cur / (w * l);
                comp.add(new RelPos(cx, cy, cz));

                for (int d = 0; d < 4; d++) {
                    int nx = cx + dx4[d];
                    int nz = cz + dz4[d];
                    if (nx < 0 || nx >= w || nz < 0 || nz >= l) continue;
                    for (int dy = -1; dy <= 1; dy++) {
                        int ny = cy + dy;
                        if (ny < 0 || ny >= h - 3) continue;
                        int nIdx = (ny * l + nz) * w + nx;
                        if (walkable[nIdx] && !visited[nIdx]) {
                            visited[nIdx] = true;
                            queue.add(nIdx);
                        }
                    }
                }
            }
            if (comp.size() > bestComponent.size()) {
                bestComponent = comp;
            }
        }

        if (bestComponent.isEmpty()) {
            throw new IOException("No walkable surface found inside schematic");
        }

        // Mark component lookup per column for fast openness scoring
        int[][] compYGrid = new int[w][l];
        for (int x = 0; x < w; x++) Arrays.fill(compYGrid[x], -1);
        long sumX = 0, sumZ = 0;
        int minFloorY = Integer.MAX_VALUE;
        for (RelPos p : bestComponent) {
            sumX += p.x();
            sumZ += p.z();
            if (p.y() < minFloorY) minFloorY = p.y();
            // Keep highest reachable floor for openness lookup in case of overlap
            if (p.y() > compYGrid[p.x()][p.z()]) {
                compYGrid[p.x()][p.z()] = p.y();
            }
        }
        double centX = sumX / (double) bestComponent.size();
        double centZ = sumZ / (double) bestComponent.size();

        // Compute openness (count of nearby connected tiles within radius 3 and |dy| <= 1)
        int[] openness = new int[bestComponent.size()];
        for (int i = 0; i < bestComponent.size(); i++) {
            RelPos p = bestComponent.get(i);
            int score = 0;
            for (int ox = -3; ox <= 3; ox++) {
                int nx = p.x() + ox;
                if (nx < 0 || nx >= w) continue;
                for (int oz = -3; oz <= 3; oz++) {
                    int nz = p.z() + oz;
                    if (nz < 0 || nz >= l) continue;
                    int ny = compYGrid[nx][nz];
                    if (ny >= 0 && Math.abs(ny - p.y()) <= 1) {
                        score++;
                    }
                }
            }
            openness[i] = score;
        }

        // 1. Boss spawn: open tile closest to centroid
        int bossIdx = 0;
        double bestBossScore = Double.MAX_VALUE;
        for (int i = 0; i < bestComponent.size(); i++) {
            if (openness[i] < 18 && bestComponent.size() > 50) continue;
            RelPos p = bestComponent.get(i);
            double dist = Math.hypot(p.x() - centX, p.z() - centZ);
            double score = dist - openness[i] * 0.25;
            if (score < bestBossScore) {
                bestBossScore = score;
                bossIdx = i;
            }
        }
        RelPos bossRel = bestComponent.get(bossIdx);

        // 2. Player spawn: open tile 12..28 blocks from boss (fallback: farthest open tile)
        RelPos playerRel = bossRel;
        double bestPlayerScore = -Double.MAX_VALUE;
        for (int i = 0; i < bestComponent.size(); i++) {
            if (openness[i] < 15 && bestComponent.size() > 50) continue;
            RelPos p = bestComponent.get(i);
            double d = Math.hypot(p.x() - bossRel.x(), p.z() - bossRel.z());
            double inBand = (d >= 12.0 && d <= 28.0) ? 100.0 : 0.0;
            double score = inBand + openness[i] * 0.5 - Math.abs(d - 20.0);
            if (score > bestPlayerScore) {
                bestPlayerScore = score;
                playerRel = p;
            }
        }

        // 3. Exit portal: opposite side from player relative to boss, preferring 5x5 open floor + 6 blocks clearance
        double dirX = playerRel.x() - bossRel.x();
        double dirZ = playerRel.z() - bossRel.z();
        RelPos portalRel = bossRel;
        double bestPortalScore = -Double.MAX_VALUE;
        for (int i = 0; i < bestComponent.size(); i++) {
            RelPos p = bestComponent.get(i);
            double distBoss = Math.hypot(p.x() - bossRel.x(), p.z() - bossRel.z());
            double distPlayer = Math.hypot(p.x() - playerRel.x(), p.z() - playerRel.z());
            if (distBoss < 8.0 || distPlayer < 10.0) continue;

            double vx = p.x() - bossRel.x();
            double vz = p.z() - bossRel.z();
            double dot = vx * dirX + vz * dirZ;
            boolean opposite = dot <= 0.0;

            boolean hasFootprint = p.x() >= 3 && p.x() <= w - 4 && p.z() >= 2 && p.z() <= l - 3
                    && p.y() + 6 < h;
            int flatClear = 0;
            if (hasFootprint) {
                for (int ox = -2; ox <= 2; ox++) {
                    for (int oz = -2; oz <= 2; oz++) {
                        int ny = compYGrid[p.x() + ox][p.z() + oz];
                        if (ny >= 0 && Math.abs(ny - p.y()) <= 1) flatClear++;
                    }
                }
            }
            int skyClear = hasAirClearance(indices, passable, w, h, l, p.x(), p.y(), p.z(), 6) ? 1 : 0;
            double score = (opposite ? 200.0 : 0.0)
                    + (distBoss <= 28.0 ? 80.0 : 0.0)
                    + flatClear * 4.0
                    + skyClear * 50.0
                    + openness[i] * 0.4
                    - Math.abs(distBoss - 18.0);
            if (score > bestPortalScore) {
                bestPortalScore = score;
                portalRel = p;
            }
        }

        // 4. Up to 12 well-spaced mob spawn points (>= 8 blocks from player, >= 4 blocks apart)
        List<RelPos> candidates = new ArrayList<>();
        for (int i = 0; i < bestComponent.size(); i++) {
            if (openness[i] < 10 && bestComponent.size() > 50) continue;
            RelPos p = bestComponent.get(i);
            if (Math.hypot(p.x() - playerRel.x(), p.z() - playerRel.z()) < 8.0) continue;
            if (Math.hypot(p.x() - portalRel.x(), p.z() - portalRel.z()) < 5.0) continue;
            candidates.add(p);
        }
        // Deterministically shuffle using schematic dimensions so spawns distribute evenly
        Collections.shuffle(candidates, new Random((long) w * 73856093L ^ (long) h * 19349663L ^ (long) l * 83492791L));
        List<RelPos> mobRels = new ArrayList<>(12);
        for (RelPos c : candidates) {
            boolean tooClose = false;
            for (RelPos chosen : mobRels) {
                if (Math.hypot(c.x() - chosen.x(), c.z() - chosen.z()) < 4.5) {
                    tooClose = true;
                    break;
                }
            }
            if (!tooClose) {
                mobRels.add(c);
                if (mobRels.size() >= 12) break;
            }
        }
        if (mobRels.isEmpty()) {
            mobRels.add(bossRel);
        }

        return new AnalyzedSchematic(schem, indices, nonAir, bestComponent.size(), minFloorY, bossRel, playerRel, portalRel, mobRels);
    }

    private static boolean hasAirClearance(int[] indices, boolean[] passable, int w, int h, int l,
                                           int cx, int by, int cz, int heightNeeded) {
        for (int dx = -2; dx <= 2; dx++) {
            int x = cx + dx;
            if (x < 0 || x >= w) return false;
            for (int dy = 1; dy <= heightNeeded; dy++) {
                int y = by + dy;
                if (y >= h) return false;
                if (!passable[indices[(y * l + cz) * w + x]]) return false;
            }
        }
        return true;
    }

    private static boolean isPassable(String s) {
        if (DungeonSchematic.isAirState(s)) return true;
        String b = DungeonSchematic.baseName(s);
        return b.endsWith("_carpet") || b.equals("grass") || b.equals("short_grass") || b.equals("tall_grass")
                || b.equals("fern") || b.equals("large_fern") || b.equals("snow") || b.contains("flower")
                || b.equals("poppy") || b.equals("dandelion") || b.equals("torch") || b.equals("wall_torch")
                || b.equals("soul_torch") || b.equals("lantern") || b.equals("soul_lantern") || b.equals("vine")
                || b.contains("button") || b.contains("pressure_plate") || b.contains("sign") || b.contains("banner")
                || b.equals("red_tulip") || b.equals("azure_bluet") || b.equals("oxeye_daisy") || b.equals("cornflower")
                || b.equals("lily_of_the_valley") || b.equals("pink_petals") || b.equals("leaf_litter") || b.equals("moss_carpet");
    }

    private static boolean isSolidFloor(String s) {
        if (isPassable(s)) return false;
        String b = DungeonSchematic.baseName(s);
        return !(b.equals("water") || b.equals("lava") || b.equals("fire") || b.equals("soul_fire")
                || b.contains("leaves") || b.contains("fence") || b.contains("wall") || b.contains("bars")
                || b.contains("pane") || b.contains("door") || b.contains("trapdoor") || b.contains("stairs")
                || b.contains("slab") || b.contains("bed") || b.contains("chain") || b.contains("campfire")
                || b.contains("glass") || b.contains("barrier") || b.equals("cobweb") || b.equals("bamboo")
                || b.equals("scaffolding") || b.equals("sweet_berry_bush") || b.equals("cactus") || b.equals("magma_block")
                || b.contains("rail") || b.contains("head") || b.contains("skull") || b.contains("candle")
                || b.contains("chest") || b.contains("barrel") || b.contains("pot") || b.contains("anvil"));
    }
}
