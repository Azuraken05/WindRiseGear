package me.windrise.builds;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

public final class Schematic {
    public record Header(
            int version,
            int dataVersion,
            int width,
            int height,
            int length,
            int offsetX,
            int offsetY,
            int offsetZ
    ) {
        public long totalBlocks() {
            return (long) width * height * length;
        }
    }

    private final Header header;
    private final String[] palette;
    private final byte[] blockData;

    private Schematic(Header header, String[] palette, byte[] blockData) {
        this.header = header;
        this.palette = palette;
        this.blockData = blockData;
    }

    public Header header() {
        return header;
    }

    public String[] palette() {
        return palette;
    }

    public byte[] blockData() {
        return blockData;
    }

    public int width() {
        return header.width();
    }

    public int height() {
        return header.height();
    }

    public int length() {
        return header.length();
    }

    public int offsetX() {
        return header.offsetX();
    }

    public int offsetY() {
        return header.offsetY();
    }

    public int offsetZ() {
        return header.offsetZ();
    }

    public static Header loadHeader(Path path) throws IOException {
        NbtReader.NbtCompound root = unwrapRoot(NbtReader.readFile(path));
        return parseHeader(root);
    }

    public static Schematic load(Path path) throws IOException {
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

        return new Schematic(header, palette, data);
    }

    private static NbtReader.NbtCompound unwrapRoot(NbtReader.NbtCompound root) {
        if (!root.has("Version")) {
            NbtReader.NbtCompound nested = root.getCompound("Schematic");
            if (nested != null) {
                return nested;
            }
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

        int offX = 0, offY = 0, offZ = 0;
        int[] offset = root.getIntArray("Offset");
        if (offset != null && offset.length >= 3) {
            offX = offset[0];
            offY = offset[1];
            offZ = offset[2];
        }
        return new Header(version, dataVersion, width, height, length, offX, offY, offZ);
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
            if ((b & 0x80) == 0) {
                return value;
            }
            shift += 7;
            if (shift >= 35) {
                throw new IOException("Varint overflow in block data at byte " + cursor[0]);
            }
        }
    }

    public static boolean isAirState(String state) {
        if (state == null || state.isEmpty()) return true;
        String base = state;
        int bracket = base.indexOf('[');
        if (bracket >= 0) base = base.substring(0, bracket);
        if (base.startsWith("minecraft:")) base = base.substring("minecraft:".length());
        return base.equals("air") || base.equals("cave_air") || base.equals("void_air");
    }

    public long countNonAirBlocks() throws IOException {
        long expected = header.totalBlocks();
        boolean[] airFlags = new boolean[palette.length];
        for (int i = 0; i < palette.length; i++) {
            airFlags[i] = isAirState(palette[i]);
        }

        int[] cursor = {0};
        long count = 0;
        long nonAir = 0;
        while (cursor[0] < blockData.length && count < expected) {
            int id = readVarInt(blockData, cursor);
            if (id < 0 || id >= palette.length) {
                throw new IOException("Block data palette index out of range: " + id + " (max " + (palette.length - 1) + ")");
            }
            if (!airFlags[id]) {
                nonAir++;
            }
            count++;
        }
        if (count != expected) {
            throw new IOException("Block data entry count mismatch: expected " + expected + ", read " + count);
        }
        return nonAir;
    }

    public int paletteEntryCount() {
        int c = 0;
        for (String s : palette) {
            if (s != null) c++;
        }
        return c;
    }
}
