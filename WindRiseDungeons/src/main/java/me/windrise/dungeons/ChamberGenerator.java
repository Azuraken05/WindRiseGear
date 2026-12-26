package me.windrise.dungeons;

import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

public final class ChamberGenerator {
    public enum Layout {
        PILLARED_HALL,
        CROSS_BRIDGE,
        RING_ARENA,
        TWIN_PLATFORMS,
        SUNKEN_SANCTUM,
        CRYPT_MAZE,
        FORTRESS_COURTYARD,
        GRAND_CATHEDRAL
    }

    public record ChamberGeometry(
            int centerX, int baseY, int centerZ,
            int halfSize, int height,
            int portalX, int portalY, int portalZ,
            int minX, int maxX, int minY, int maxY, int minZ, int maxZ,
            boolean schematicArena,
            String arenaName,
            DungeonTheme theme, Layout layout,
            Location playerSpawn,
            Location bossSpawn,
            Location portalCenter,
            List<Location> mobSpawns
    ) {}

    private record BlockEdit(int x, int y, int z, Material mat) {}

    private static final long TIME_BUDGET_NANOS = 6_000_000L; // 6 ms per tick
    private static final int MAX_CLEAR_HALF = 31;
    private static final int MAX_CLEAR_HEIGHT = 19;

    private final DungeonsPlugin plugin;

    public ChamberGenerator(DungeonsPlugin plugin) {
        this.plugin = plugin;
    }

    public Layout pickLayout(int floor, boolean isOpBossFloor, Random rng) {
        if (isOpBossFloor) return Layout.GRAND_CATHEDRAL;
        Layout[] regular = {
                Layout.PILLARED_HALL,
                Layout.CROSS_BRIDGE,
                Layout.RING_ARENA,
                Layout.TWIN_PLATFORMS,
                Layout.SUNKEN_SANCTUM,
                Layout.CRYPT_MAZE,
                Layout.FORTRESS_COURTYARD
        };
        return regular[rng.nextInt(regular.length)];
    }

    public void generate(World world, int centerX, int baseY, int centerZ,
                         int floor, DungeonTheme theme, Layout layout,
                         long seed, Consumer<ChamberGeometry> onComplete) {
        int half = layout == Layout.GRAND_CATHEDRAL ? 30 : 25; // 61x61 boss cathedral, 51x51 regular
        int height = layout == Layout.GRAND_CATHEDRAL ? 18 : 14;
        Random rng = new Random(seed);

        List<BlockEdit> edits = new ArrayList<>((half * 2 + 1) * (half * 2 + 1) * 4);

        // 1. Floor, ceiling, outer Gothic walls & clear interior air
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int adx = Math.abs(dx);
                int adz = Math.abs(dz);
                boolean isOuterWall = adx == half || adz == half;
                boolean isCorner = adx >= half - 2 && adz >= half - 2;
                boolean isRib = (adx % 6 == 0) || (adz % 6 == 0);
                int wx = centerX + dx;
                int wz = centerZ + dz;

                // Floor (y = baseY)
                Material floorMat;
                if (isOuterWall || isCorner || (adx % 6 == 0 && adz % 6 == 0)) {
                    floorMat = theme.getTrim();
                } else if (adx == half - 1 || adz == half - 1) {
                    floorMat = theme.getPillar();
                } else if ((adx + adz) % 7 == 0) {
                    floorMat = theme.getTrim();
                } else {
                    floorMat = rng.nextInt(4) == 0 ? theme.getFloorAlt() : theme.getFloor();
                }
                edits.add(new BlockEdit(wx, baseY, wz, floorMat));

                // Ceiling (y = baseY + height) with recessed vault ribs
                Material ceilMat;
                if (isOuterWall || isCorner) {
                    ceilMat = theme.getPillar();
                } else if (adx % 6 == 0 && adz % 6 == 0) {
                    ceilMat = theme.getLight();
                } else if (isRib) {
                    ceilMat = theme.getPillar();
                } else {
                    ceilMat = theme.getWall();
                }
                edits.add(new BlockEdit(wx, baseY + height, wz, ceilMat));

                // Walls & interior air
                for (int dy = 1; dy < height; dy++) {
                    if (isOuterWall) {
                        Material wMat;
                        if (isCorner || dy == 1 || dy == height - 1 || dy == height - 2) {
                            wMat = theme.getPillar();
                        } else if ((adx % 6 == 0 && !isCorner) || (adz % 6 == 0 && !isCorner)) {
                            // Vertical buttress columns on wall
                            wMat = (dy == height / 2) ? theme.getLight() : theme.getPillar();
                        } else if (dy >= 3 && dy <= height - 4 && (adx % 6 == 3 || adz % 6 == 3)) {
                            // Iron bar / grate alcove windows along walls
                            wMat = theme.getBars();
                        } else if (dy == 2 || dy == height - 3) {
                            wMat = theme.getTrim();
                        } else {
                            wMat = theme.getWall();
                        }
                        edits.add(new BlockEdit(wx, baseY + dy, wz, wMat));
                    } else {
                        edits.add(new BlockEdit(wx, baseY + dy, wz, Material.AIR));
                    }
                }
            }
        }

        // 2. Perimeter inward Gothic buttresses, sconces, and ceiling cornice
        addPerimeterButtresses(edits, centerX, baseY, centerZ, half, height, theme);

        // 3. Hanging chains & chandeliers across the ceiling
        addHangingChandeliers(edits, centerX, baseY, centerZ, half, height, theme, rng);

        // 4. Layout-specific dungeon architecture
        applyLayout(edits, centerX, baseY, centerZ, half, height, theme, layout);

        // 5. Grand Entry Foyer (South side: intro runway + arch + braziers)
        buildEntryFoyer(edits, centerX, baseY, centerZ, half, height, theme);

        // 6. Grand Exit Portal Arch (5 wide x 6 tall) near north wall (sealed with bars until cleared)
        int portalZ = centerZ - half + 3;
        buildExitPortalArch(edits, centerX, baseY, portalZ, theme);

        // 7. Compute spawns (12 well-spaced mob spawn points)
        Location playerSpawn = new Location(world, centerX + 0.5, baseY + 1.0, centerZ + half - 3.5, 180f, 0f);
        Location bossSpawn = new Location(world, centerX + 0.5, baseY + 1.0, centerZ + 0.5, 0f, 0f);
        Location portalCenter = new Location(world, centerX + 0.5, baseY + 2.5, portalZ + 0.5);

        List<Location> mobSpawns = new ArrayList<>(12);
        int spawnRadius = half - 6;
        for (int i = 0; i < 12; i++) {
            double angle = (Math.PI * 2.0 * i) / 12.0;
            int sx = centerX + (int) Math.round(Math.cos(angle) * (spawnRadius * 0.72));
            int sz = centerZ + (int) Math.round(Math.sin(angle) * (spawnRadius * 0.68)) - 1;
            if (sz > centerZ + half - 9) sz = centerZ + half - 9;
            if (sz < portalZ + 5) sz = portalZ + 5;
            // Avoid colliding with spawn point directly inside thick layout pillars
            mobSpawns.add(new Location(world, sx + 0.5, baseY + 1.0, sz + 0.5));
        }

        ChamberGeometry geom = new ChamberGeometry(
                centerX, baseY, centerZ, half, height,
                centerX, baseY, portalZ,
                centerX - half, centerX + half, baseY, baseY + height, centerZ - half, centerZ + half,
                false, theme.getDisplayName(),
                theme, layout,
                playerSpawn, bossSpawn, portalCenter, mobSpawns
        );

        // 8. Apply block edits within 6 ms/tick budget (applyPhysics = false)
        final int[] idx = {0};
        final int total = edits.size();
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            long deadline = System.nanoTime() + TIME_BUDGET_NANOS;
            while (idx[0] < total) {
                BlockEdit e = edits.get(idx[0]++);
                world.getBlockAt(e.x, e.y, e.z).setBlockData(e.mat.createBlockData(), false);
                if ((idx[0] & 63) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
            }
            if (idx[0] >= total) {
                task.cancel();
                onComplete.accept(geom);
            }
        }, 1L, 1L);
    }

    public void ignitePortal(World world, ChamberGeometry geom) {
        if (world == null || geom == null) return;
        BlockData portalData = Material.NETHER_PORTAL.createBlockData();
        if (portalData instanceof Orientable o) {
            o.setAxis(Axis.X);
        }
        int px = geom.portalX();
        int py = geom.portalY();
        int pz = geom.portalZ();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 1; dy <= 4; dy++) {
                world.getBlockAt(px + dx, py + dy, pz).setBlockData(portalData, false);
            }
        }
        Location pc = geom.portalCenter();
        world.playSound(pc, Sound.BLOCK_END_PORTAL_SPAWN, 1.0f, 1.0f);
        world.playSound(pc, Sound.BLOCK_PORTAL_TRIGGER, 0.9f, 1.1f);
        world.spawnParticle(Particle.PORTAL, pc, 80, 1.3, 1.8, 0.5, 0.4);
        world.spawnParticle(Particle.REVERSE_PORTAL, pc, 45, 1.1, 1.6, 0.4, 0.08);
        world.spawnParticle(Particle.WITCH, pc, 30, 1.2, 1.6, 0.4, 0.05);
        world.spawnParticle(Particle.END_ROD, pc, 24, 1.0, 1.5, 0.4, 0.06);
    }

    public void lockPortalBars(World world, ChamberGeometry geom) {
        if (world == null || geom == null) return;
        BlockData bars = geom.theme().getBars().createBlockData();
        int px = geom.portalX();
        int py = geom.portalY();
        int pz = geom.portalZ();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 1; dy <= 4; dy++) {
                world.getBlockAt(px + dx, py + dy, pz).setBlockData(bars, false);
            }
        }
    }

    public void buildPortalArchImmediate(World world, int px, int py, int pz, DungeonTheme theme) {
        BlockData air = Material.AIR.createBlockData();
        BlockData obs = Material.OBSIDIAN.createBlockData();
        BlockData crying = Material.CRYING_OBSIDIAN.createBlockData();
        BlockData bars = theme.getBars().createBlockData();
        BlockData trim = theme.getTrim().createBlockData();
        BlockData light = theme.getLight().createBlockData();
        BlockData accent = theme.getAccent().createBlockData();
        BlockData pillar = theme.getPillar().createBlockData();

        // Solid foundation pad + clear pocket around portal so nothing blocks entry
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -1; dz <= 2; dz++) {
                BlockData floor = (Math.abs(dx) == 3 || dz == -1 || dz == 2) ? trim : (dz == 1 ? light : accent);
                world.getBlockAt(px + dx, py, pz + dz).setBlockData(floor, false);
                for (int dy = 1; dy <= 6; dy++) {
                    world.getBlockAt(px + dx, py + dy, pz + dz).setBlockData(air, false);
                }
            }
        }
        // Flanking sentinel pillars
        for (int sx : new int[]{-3, 3}) {
            for (int dy = 1; dy <= 6; dy++) {
                world.getBlockAt(px + sx, py + dy, pz).setBlockData(dy == 6 ? light : pillar, false);
            }
            world.getBlockAt(px + sx, py + 1, pz + 1).setBlockData(accent, false);
            world.getBlockAt(px + sx, py + 2, pz + 1).setBlockData(light, false);
        }
        // 5 wide x 6 tall portal frame (dx = -2..2, dy = 1..5), locked with theme bars
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 1; dy <= 5; dy++) {
                boolean outer = Math.abs(dx) == 2 || dy == 5;
                boolean corner = Math.abs(dx) == 2 && (dy == 1 || dy == 5);
                if (outer) {
                    world.getBlockAt(px + dx, py + dy, pz).setBlockData(corner ? crying : obs, false);
                } else {
                    world.getBlockAt(px + dx, py + dy, pz).setBlockData(bars, false);
                }
            }
        }
    }

    public void clearAreaSync(World world, int centerX, int baseY, int centerZ, int half, int height) {
        int h = Math.min(MAX_CLEAR_HALF, half);
        int top = Math.min(MAX_CLEAR_HEIGHT, height);
        BlockData air = Material.AIR.createBlockData();
        for (int dx = -h; dx <= h; dx++) {
            for (int dz = -h; dz <= h; dz++) {
                for (int dy = 0; dy <= top; dy++) {
                    world.getBlockAt(centerX + dx, baseY + dy, centerZ + dz).setBlockData(air, false);
                }
            }
        }
    }

    public void clearAreaBatched(World world, int centerX, int baseY, int centerZ, int half, int height) {
        int h = Math.min(MAX_CLEAR_HALF, half);
        int top = Math.min(MAX_CLEAR_HEIGHT, height);
        BlockData air = Material.AIR.createBlockData();
        final int[] x = {-h};
        final int[] z = {-h};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            long deadline = System.nanoTime() + TIME_BUDGET_NANOS;
            while (x[0] <= h) {
                int wx = centerX + x[0];
                int wz = centerZ + z[0];
                for (int dy = 0; dy <= top; dy++) {
                    world.getBlockAt(wx, baseY + dy, wz).setBlockData(air, false);
                }
                z[0]++;
                if (z[0] > h) {
                    z[0] = -h;
                    x[0]++;
                }
                if (System.nanoTime() >= deadline) {
                    return;
                }
            }
            task.cancel();
        }, 1L, 1L);
    }

    private void addPerimeterButtresses(List<BlockEdit> edits, int cx, int by, int cz,
                                        int half, int height, DungeonTheme theme) {
        for (int d = -half + 6; d <= half - 6; d += 6) {
            // North & South inward buttress ribs
            for (int side : new int[]{-1, 1}) {
                int wz = cz + side * (half - 1);
                for (int dy = 1; dy <= height - 1; dy++) {
                    Material m = (dy == 1 || dy == height - 1) ? theme.getTrim()
                            : (dy == 4 ? theme.getLight() : theme.getPillar());
                    edits.add(new BlockEdit(cx + d, by + dy, wz, m));
                }
                // Upper vault corbel
                edits.add(new BlockEdit(cx + d, by + height - 2, cz + side * (half - 2), theme.getTrim()));
                edits.add(new BlockEdit(cx + d, by + height - 1, cz + side * (half - 2), theme.getPillar()));

                // West & East inward buttress ribs
                int wx = cx + side * (half - 1);
                for (int dy = 1; dy <= height - 1; dy++) {
                    Material m = (dy == 1 || dy == height - 1) ? theme.getTrim()
                            : (dy == 4 ? theme.getLight() : theme.getPillar());
                    edits.add(new BlockEdit(wx, by + dy, cz + d, m));
                }
                edits.add(new BlockEdit(cx + side * (half - 2), by + height - 2, cz + d, theme.getTrim()));
                edits.add(new BlockEdit(cx + side * (half - 2), by + height - 1, cz + d, theme.getPillar()));
            }
        }
        // Corner heavy diagonal bastions & floor accent braziers
        for (int sx : new int[]{-1, 1}) {
            for (int sz : new int[]{-1, 1}) {
                int bx = cx + sx * (half - 2);
                int bz = cz + sz * (half - 2);
                edits.add(new BlockEdit(bx, by + 1, bz, theme.getTrim()));
                edits.add(new BlockEdit(bx, by + 2, bz, theme.getLight()));
            }
        }
    }

    private void addHangingChandeliers(List<BlockEdit> edits, int cx, int by, int cz,
                                       int half, int height, DungeonTheme theme, Random rng) {
        int step = half >= 28 ? 12 : 10;
        for (int ox = -step; ox <= step; ox += step) {
            for (int oz = -step; oz <= step; oz += step) {
                int drop = 2 + rng.nextInt(3); // 2-4 blocks down
                int startDy = height - 1;
                for (int i = 0; i < drop; i++) {
                    edits.add(new BlockEdit(cx + ox, by + startDy - i, cz + oz, theme.getChain()));
                }
                edits.add(new BlockEdit(cx + ox, by + startDy - drop, cz + oz, theme.getLight()));
            }
        }
    }

    private void buildEntryFoyer(List<BlockEdit> edits, int cx, int by, int cz,
                                 int half, int height, DungeonTheme theme) {
        int zStart = cz + half - 6;
        int zEnd = cz + half - 1;
        // Grand carpet/runway leading from spawn into the arena
        for (int dz = zStart; dz <= zEnd; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                edits.add(new BlockEdit(cx + dx, by, dz, Math.abs(dx) == 2 ? theme.getTrim() : theme.getAccent()));
            }
        }
        // Entry archway framing the south foyer (kept tall & wide for mobile players)
        int archZ = cz + half - 5;
        for (int dx : new int[]{-4, 4}) {
            for (int dy = 1; dy <= 6; dy++) {
                edits.add(new BlockEdit(cx + dx, by + dy, archZ, dy == 4 ? theme.getLight() : theme.getPillar()));
            }
        }
        for (int dx = -4; dx <= 4; dx++) {
            edits.add(new BlockEdit(cx + dx, by + 6, archZ, theme.getTrim()));
        }
        // Flanking entry braziers
        for (int dx : new int[]{-4, 4}) {
            edits.add(new BlockEdit(cx + dx, by + 1, cz + half - 2, theme.getPillar()));
            edits.add(new BlockEdit(cx + dx, by + 2, cz + half - 2, theme.getLight()));
        }
    }

    private void buildExitPortalArch(List<BlockEdit> edits, int cx, int by, int portalZ, DungeonTheme theme) {
        // Raised stepped threshold in front of portal
        for (int dx = -3; dx <= 3; dx++) {
            edits.add(new BlockEdit(cx + dx, by, portalZ + 1, Math.abs(dx) == 3 ? theme.getAccent() : theme.getLight()));
            edits.add(new BlockEdit(cx + dx, by, portalZ + 2, theme.getTrim()));
        }
        // Flanking sentinel pillars
        for (int sx : new int[]{-3, 3}) {
            for (int dy = 1; dy <= 6; dy++) {
                edits.add(new BlockEdit(cx + sx, by + dy, portalZ, dy == 6 ? theme.getLight() : theme.getPillar()));
            }
            edits.add(new BlockEdit(cx + sx, by + 1, portalZ + 1, theme.getAccent()));
            edits.add(new BlockEdit(cx + sx, by + 2, portalZ + 1, theme.getLight()));
        }
        // 5 wide x 6 tall portal frame (dx = -2..2, dy = 1..5)
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 1; dy <= 5; dy++) {
                boolean outer = Math.abs(dx) == 2 || dy == 5;
                boolean corner = Math.abs(dx) == 2 && (dy == 1 || dy == 5);
                if (outer) {
                    edits.add(new BlockEdit(cx + dx, by + dy, portalZ,
                            corner ? Material.CRYING_OBSIDIAN : Material.OBSIDIAN));
                } else {
                    // Sealed with iron bars / theme bars until floor is cleared
                    edits.add(new BlockEdit(cx + dx, by + dy, portalZ, theme.getBars()));
                }
            }
        }
    }

    private void applyLayout(List<BlockEdit> edits, int cx, int by, int cz,
                             int half, int height, DungeonTheme theme, Layout layout) {
        switch (layout) {
            case PILLARED_HALL -> {
                int[] offsets = {-14, -7, 7, 14};
                for (int ox : offsets) {
                    for (int oz : offsets) {
                        if (Math.abs(ox) == 7 && Math.abs(oz) == 7) continue;
                        buildThickPillar(edits, cx + ox, by, cz + oz, height - 1, theme.getPillar(), theme.getTrim(), theme.getLight());
                    }
                }
                // Central inlaid rune circle
                drawFloorRing(edits, cx, by, cz, 5.2, 6.4, theme.getAccent());
                drawFloorDisk(edits, cx, by, cz, 2.2, theme.getLight());
            }
            case CROSS_BRIDGE -> {
                // Grand wide cross walkways with glowing edges & corner sanctuary accents
                for (int d = -half + 5; d <= half - 6; d++) {
                    for (int w = -3; w <= 3; w++) {
                        Material m = Math.abs(w) == 3 ? theme.getTrim() : theme.getAccent();
                        edits.add(new BlockEdit(cx + d, by, cz + w, m));
                        edits.add(new BlockEdit(cx + w, by, cz + d, m));
                    }
                }
                for (int sx : new int[]{-1, 1}) {
                    for (int sz : new int[]{-1, 1}) {
                        buildThickPillar(edits, cx + sx * 13, by, cz + sz * 13, height - 1, theme.getPillar(), theme.getTrim(), theme.getLight());
                        for (int dx = -3; dx <= 3; dx++) {
                            for (int dz = -3; dz <= 3; dz++) {
                                if (Math.abs(dx) == 3 || Math.abs(dz) == 3) {
                                    edits.add(new BlockEdit(cx + sx * 13 + dx, by, cz + sz * 13 + dz, theme.getLight()));
                                }
                            }
                        }
                    }
                }
            }
            case RING_ARENA -> {
                drawFloorRing(edits, cx, by, cz, 12.5, 14.2, theme.getTrim());
                drawFloorRing(edits, cx, by, cz, 6.0, 7.2, theme.getAccent());
                drawFloorDisk(edits, cx, by, cz, 2.5, theme.getLight());
                for (int i = 0; i < 8; i++) {
                    double angle = (Math.PI * 2.0 * i) / 8.0 + Math.PI / 8.0;
                    int px = cx + (int) Math.round(Math.cos(angle) * 16.0);
                    int pz = cz + (int) Math.round(Math.sin(angle) * 15.0);
                    buildThickPillar(edits, px, by, pz, height - 1, theme.getPillar(), theme.getTrim(), theme.getLight());
                }
            }
            case TWIN_PLATFORMS -> {
                // Raised flanking battle decks (1 block high, Bedrock-friendly)
                for (int sx : new int[]{-1, 1}) {
                    for (int dx = 9; dx <= 18; dx++) {
                        for (int dz = -11; dz <= 10; dz++) {
                            boolean edge = dx == 9 || dx == 18 || dz == -11 || dz == 10;
                            edits.add(new BlockEdit(cx + sx * dx, by + 1, cz + dz, edge ? theme.getTrim() : theme.getFloorAlt()));
                        }
                    }
                    buildThickPillar(edits, cx + sx * 14, by + 1, cz - 8, height - 2, theme.getPillar(), theme.getTrim(), theme.getLight());
                    buildThickPillar(edits, cx + sx * 14, by + 1, cz + 7, height - 2, theme.getPillar(), theme.getTrim(), theme.getLight());
                }
            }
            case SUNKEN_SANCTUM -> {
                // Multi-stepped central altar dais with glowing brazier corners
                for (int dx = -7; dx <= 7; dx++) {
                    for (int dz = -7; dz <= 7; dz++) {
                        boolean border = Math.abs(dx) == 7 || Math.abs(dz) == 7;
                        edits.add(new BlockEdit(cx + dx, by + 1, cz + dz, border ? theme.getTrim() : theme.getFloorAlt()));
                    }
                }
                for (int dx = -3; dx <= 3; dx++) {
                    for (int dz = -3; dz <= 3; dz++) {
                        edits.add(new BlockEdit(cx + dx, by + 2, cz + dz,
                                (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) ? theme.getLight() : theme.getAccent()));
                    }
                }
                for (int sx : new int[]{-1, 1}) {
                    for (int sz : new int[]{-1, 1}) {
                        edits.add(new BlockEdit(cx + sx * 7, by + 2, cz + sz * 7, theme.getLight()));
                        buildThickPillar(edits, cx + sx * 16, by, cz + sz * 15, height - 1, theme.getPillar(), theme.getTrim(), theme.getLight());
                    }
                }
            }
            case CRYPT_MAZE -> {
                // Wide ruined archway corridors (5+ block openings, easy on mobile)
                for (int sx : new int[]{-1, 1}) {
                    int wx = cx + sx * 11;
                    for (int dz = -13; dz <= 12; dz++) {
                        if (Math.abs(dz) <= 2 || Math.abs(dz - 9) <= 2 || Math.abs(dz + 9) <= 2) continue;
                        for (int dy = 1; dy <= 5; dy++) {
                            edits.add(new BlockEdit(wx, by + dy, cz + dz,
                                    dy == 5 ? theme.getTrim() : (dy == 3 ? theme.getBars() : theme.getWall())));
                        }
                    }
                    // Connecting east-west low ruined arches
                    int wz = cz + sx * 11;
                    for (int dx = -12; dx <= 12; dx++) {
                        if (Math.abs(dx) <= 3 || Math.abs(dx) >= 10) continue;
                        for (int dy = 1; dy <= 4; dy++) {
                            edits.add(new BlockEdit(cx + dx, by + dy, wz,
                                    dy == 4 ? theme.getTrim() : (dy == 2 ? theme.getLight() : theme.getPillar())));
                        }
                    }
                }
                drawFloorDisk(edits, cx, by, cz, 2.5, theme.getAccent());
            }
            case FORTRESS_COURTYARD -> {
                // 4 corner bastion towers (solid low walls + light beacons) surrounding central court
                for (int sx : new int[]{-1, 1}) {
                    for (int sz : new int[]{-1, 1}) {
                        int bx = cx + sx * 15;
                        int bz = cz + sz * 13;
                        for (int dx = -3; dx <= 3; dx++) {
                            for (int dz = -3; dz <= 3; dz++) {
                                boolean wallEdge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                                edits.add(new BlockEdit(bx + dx, by + 1, bz + dz, wallEdge ? theme.getTrim() : theme.getFloorAlt()));
                                if (Math.abs(dx) == 3 && Math.abs(dz) == 3) {
                                    for (int dy = 2; dy <= height - 2; dy++) {
                                        edits.add(new BlockEdit(bx + dx, by + dy, bz + dz, dy == 4 ? theme.getLight() : theme.getPillar()));
                                    }
                                }
                            }
                        }
                    }
                }
                // Central courtyard cross pathways
                drawFloorRing(edits, cx, by, cz, 7.0, 8.2, theme.getAccent());
                drawFloorDisk(edits, cx, by, cz, 2.2, theme.getLight());
            }
            case GRAND_CATHEDRAL -> {
                // Massive 61x61 vaulted boss cathedral for Floor 50, 100, 150+
                for (int ox : new int[]{-20, -11, 11, 20}) {
                    for (int oz : new int[]{-18, -7, 4, 15}) {
                        buildThickPillar(edits, cx + ox, by, cz + oz, height - 1, theme.getPillar(), theme.getTrim(), theme.getLight());
                    }
                }
                // Grand central processional aisle from foyer to portal
                for (int dz = -half + 6; dz <= half - 6; dz++) {
                    for (int dx = -3; dx <= 3; dx++) {
                        edits.add(new BlockEdit(cx + dx, by, cz + dz, Math.abs(dx) == 3 ? theme.getTrim() : theme.getAccent()));
                    }
                }
                // Sovereign Boss Dais in center
                drawFloorRing(edits, cx, by, cz, 7.5, 9.0, theme.getAccent());
                drawFloorRing(edits, cx, by, cz, 4.0, 5.2, theme.getTrim());
                drawFloorDisk(edits, cx, by, cz, 2.5, theme.getLight());
                for (int i = 0; i < 4; i++) {
                    double angle = (Math.PI * 0.5 * i) + Math.PI / 4.0;
                    int tx = cx + (int) Math.round(Math.cos(angle) * 9.0);
                    int tz = cz + (int) Math.round(Math.sin(angle) * 9.0);
                    edits.add(new BlockEdit(tx, by + 1, tz, theme.getPillar()));
                    edits.add(new BlockEdit(tx, by + 2, tz, theme.getLight()));
                }
            }
        }
    }

    private void buildThickPillar(List<BlockEdit> edits, int x, int baseY, int z, int topDy,
                                  Material pillar, Material trim, Material light) {
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                for (int dy = 1; dy <= topDy; dy++) {
                    Material m;
                    if (dy == 1 || dy == topDy) {
                        m = trim;
                    } else if (dy == topDy / 2 && dx == 0 && dz == 0) {
                        m = light;
                    } else {
                        m = pillar;
                    }
                    edits.add(new BlockEdit(x + dx, baseY + dy, z + dz, m));
                }
            }
        }
    }

    private void drawFloorRing(List<BlockEdit> edits, int cx, int by, int cz,
                               double inner, double outer, Material mat) {
        int r = (int) Math.ceil(outer);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist >= inner && dist <= outer) {
                    edits.add(new BlockEdit(cx + dx, by, cz + dz, mat));
                }
            }
        }
    }

    private void drawFloorDisk(List<BlockEdit> edits, int cx, int by, int cz, double radius, Material mat) {
        int r = (int) Math.ceil(radius);
        double rSq = radius * radius;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz <= rSq) {
                    edits.add(new BlockEdit(cx + dx, by, cz + dz, mat));
                }
            }
        }
    }
}
