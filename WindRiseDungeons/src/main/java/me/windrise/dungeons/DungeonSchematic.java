package me.windrise.dungeons;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

public final class DungeonSchematic {
    public record Header(
            int version,
            int dataVersion,
            int width,
            int height,
            int length
    ) {
        public long totalBlocks() {
            return (long) width * height * length;
        }
    }

    private final Header header;
    private final String[] palette;
    private final byte[] blockData;

    private DungeonSchematic(Header header, String[] palette, byte[] blockData) {
        this.header = header;
        this.palette = palette;
        this.blockData = blockData;
    }

    public Header header() { return header; }
    public String[] palette() { return palette; }
    public byte[] blockData() { return blockData; }
    public int width() { return header.width(); }
    public int height() { return header.height(); }
    public int length() { return header.length(); }

    public static DungeonSchematic load(Path path) throws IOException {
        NbtReader.NbtCompound root = unwrapRoot(NbtReader.readFile(path));
        Header header = parseHeader(root);

        NbtReader.NbtCompound paletteTag;
        byte[] data;
        NbtReader.NbtCompound blocks = root.getCompound("Blocks");
        if (header.version() >= 3 && blocks != null) {
            paletteTag = blocks.getCompound("Palette");
            data = blocks.getByteArray("Data");
        } else if (root.has("Palette") && root.has("BlockData")) {
            paletteTag = root.getCompound("Palette");
            data = root.getByteArray("BlockData");
        } else if (blocks != null) {
            paletteTag = blocks.getCompound("Palette");
            data = blocks.getByteArray("Data");
        } else {
            throw new IOException("Unsupported schematic layout (missing Palette/BlockData or Blocks.Palette/Blocks.Data)");
        }

        if (paletteTag == null) {
            throw new IOException("Schematic palette compound is missing or invalid");
        }

        int maxIndex = -1;
        for (Map.Entry<String, Object> entry : paletteTag.entries()) {
            if (entry.getValue() instanceof Number n) {
                int idx = n.intValue();
                if (idx < 0) {
                    throw new IOException("Negative palette index " + idx + " for state " + entry.getKey());
                }
                if (idx > maxIndex) maxIndex = idx;
            }
        }
        if (maxIndex < 0) {
            throw new IOException("Schematic palette is empty");
        }

        String[] palette = new String[maxIndex + 1];
        for (Map.Entry<String, Object> entry : paletteTag.entries()) {
            if (entry.getValue() instanceof Number n) {
                palette[n.intValue()] = entry.getKey();
            }
        }

        return new DungeonSchematic(header, palette, data);
    }

    public int[] decodeBlockIndices() throws IOException {
        long totalLong = header.totalBlocks();
        if (totalLong > Integer.MAX_VALUE) {
            throw new IOException("Schematic too large: " + totalLong + " blocks");
        }
        int total = (int) totalLong;
        int[] indices = new int[total];
        int[] cursor = {0};
        for (int i = 0; i < total; i++) {
            int id = readVarInt(blockData, cursor);
            if (id < 0 || id >= palette.length) {
                throw new IOException("Palette index out of range: " + id + " (max " + (palette.length - 1) + ")");
            }
            indices[i] = id;
        }
        return indices;
    }

    private static NbtReader.NbtCompound unwrapRoot(NbtReader.NbtCompound root) {
        if (!root.has("Version")) {
            NbtReader.NbtCompound nested = root.getCompound("Schematic");
            if (nested != null) return nested;
        }
        return root;
    }

    private static Header parseHeader(NbtReader.NbtCompound root) throws IOException {
        int version = root.getInt("Version", 2);
        int dataVersion = root.getInt("DataVersion", 0);
        int width = root.getUnsignedShort("Width");
        int height = root.getUnsignedShort("Height");
        int length = root.getUnsignedShort("Length");
        if (width <= 0 || height <= 0 || length <= 0) {
            throw new IOException("Invalid schematic dimensions: " + width + " x " + height + " x " + length);
        }
        return new Header(version, dataVersion, width, height, length);
    }

    public static int readVarInt(byte[] data, int[] cursor) throws IOException {
        int value = 0;
        int shift = 0;
        while (true) {
            if (cursor[0] >= data.length) {
                throw new IOException("Unexpected end of varint stream at byte " + cursor[0]);
            }
            byte b = data[cursor[0]++];
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
            shift += 7;
            if (shift >= 35) {
                throw new IOException("Varint overflow in block data at byte " + cursor[0]);
            }
        }
    }

    public static String baseName(String state) {
        if (state == null || state.isEmpty()) return "air";
        int bracket = state.indexOf('[');
        String base = bracket >= 0 ? state.substring(0, bracket) : state;
        return base.startsWith("minecraft:") ? base.substring("minecraft:".length()) : base;
    }

    public static String normalizeBlockState(String raw) {
        if (raw == null || raw.isEmpty()) return "minecraft:air";
        int bracket = raw.indexOf('[');
        String base = bracket >= 0 ? raw.substring(0, bracket) : raw;
        String props = bracket >= 0 ? raw.substring(bracket) : "";
        String cleanBase = base.startsWith("minecraft:") ? base.substring("minecraft:".length()) : base;
        if (cleanBase.equals("grass")) {
            return "minecraft:short_grass" + props;
        }
        if (cleanBase.equals("chain")) {
            return "minecraft:iron_chain" + props;
        }
        return raw;
    }

    public static boolean isAirState(String state) {
        String b = baseName(state);
        return b.equals("air") || b.equals("cave_air") || b.equals("void_air");
    }
}
