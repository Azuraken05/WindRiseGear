package me.windrise.builds;

import java.io.*;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class UndoStore {
    private static final int MAGIC = 0x57524255; // "WRBU"
    private static final byte VERSION = 1;

    private UndoStore() {}

    public static void writeVarInt(OutputStream out, int value) throws IOException {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    public static final class UndoRecorder {
        private final String worldName;
        private final int minX, minY, minZ;
        private final int width, height, length;

        private final Map<String, Integer> paletteIds = new HashMap<>();
        private final List<String> paletteList = new ArrayList<>();
        private final ByteArrayOutputStream encoded = new ByteArrayOutputStream(16384);

        private int lastIndex = -1;
        private int changedCount = 0;

        public UndoRecorder(String worldName, int minX, int minY, int minZ, int width, int height, int length) {
            this.worldName = worldName;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.width = width;
            this.height = height;
            this.length = length;
        }

        public void record(int index, String oldBlockData) {
            int delta = index - lastIndex;
            if (delta <= 0) {
                throw new IllegalArgumentException("Undo indices must be strictly increasing (index=" + index + ", last=" + lastIndex + ")");
            }
            Integer id = paletteIds.get(oldBlockData);
            if (id == null) {
                id = paletteList.size();
                paletteIds.put(oldBlockData, id);
                paletteList.add(oldBlockData);
            }
            try {
                writeVarInt(encoded, delta);
                writeVarInt(encoded, id);
            } catch (IOException impossible) {
                throw new UncheckedIOException(impossible);
            }
            lastIndex = index;
            changedCount++;
        }

        public int changedCount() {
            return changedCount;
        }

        public UndoData snapshot() {
            return new UndoData(
                    worldName,
                    minX, minY, minZ,
                    width, height, length,
                    paletteList.toArray(new String[0]),
                    changedCount,
                    encoded.toByteArray()
            );
        }
    }

    public record UndoData(
            String worldName,
            int minX, int minY, int minZ,
            int width, int height, int length,
            String[] palette,
            int changedCount,
            byte[] encoded
    ) {
        public void save(Path target) throws IOException {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
            try (DataOutputStream out = new DataOutputStream(
                    new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp), 65536), 65536))) {
                out.writeInt(MAGIC);
                out.writeByte(VERSION);
                out.writeUTF(worldName);
                out.writeInt(minX);
                out.writeInt(minY);
                out.writeInt(minZ);
                out.writeInt(width);
                out.writeInt(height);
                out.writeInt(length);
                out.writeInt(palette.length);
                for (String state : palette) {
                    out.writeUTF(state);
                }
                out.writeInt(changedCount);
                out.writeInt(encoded.length);
                out.write(encoded);
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }

        public static UndoData load(Path file) throws IOException {
            try (DataInputStream in = new DataInputStream(
                    new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file), 65536), 65536))) {
                int magic = in.readInt();
                if (magic != MAGIC) {
                    throw new IOException("Invalid undo file header (bad magic)");
                }
                byte version = in.readByte();
                if (version != VERSION) {
                    throw new IOException("Unsupported undo file version: " + version);
                }
                String worldName = in.readUTF();
                int minX = in.readInt();
                int minY = in.readInt();
                int minZ = in.readInt();
                int width = in.readInt();
                int height = in.readInt();
                int length = in.readInt();
                int paletteSize = in.readInt();
                if (paletteSize < 0) {
                    throw new IOException("Negative undo palette size: " + paletteSize);
                }
                String[] palette = new String[paletteSize];
                for (int i = 0; i < paletteSize; i++) {
                    palette[i] = in.readUTF();
                }
                int changedCount = in.readInt();
                int encodedLen = in.readInt();
                if (changedCount < 0 || encodedLen < 0) {
                    throw new IOException("Corrupt undo file lengths");
                }
                byte[] encoded = in.readNBytes(encodedLen);
                if (encoded.length != encodedLen) {
                    throw new EOFException("Unexpected end of undo file payload");
                }
                return new UndoData(worldName, minX, minY, minZ, width, height, length, palette, changedCount, encoded);
            }
        }
    }
}
