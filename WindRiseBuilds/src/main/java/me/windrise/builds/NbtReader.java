package me.windrise.builds;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class NbtReader {
    private static final int TAG_END = 0;
    private static final int TAG_BYTE = 1;
    private static final int TAG_SHORT = 2;
    private static final int TAG_INT = 3;
    private static final int TAG_LONG = 4;
    private static final int TAG_FLOAT = 5;
    private static final int TAG_DOUBLE = 6;
    private static final int TAG_BYTE_ARRAY = 7;
    private static final int TAG_STRING = 8;
    private static final int TAG_LIST = 9;
    private static final int TAG_COMPOUND = 10;
    private static final int TAG_INT_ARRAY = 11;
    private static final int TAG_LONG_ARRAY = 12;

    private NbtReader() {}

    public static NbtCompound readFile(Path path) throws IOException {
        try (InputStream raw = Files.newInputStream(path);
             PushbackInputStream pb = new PushbackInputStream(raw, 2)) {
            byte[] magic = new byte[2];
            int n = pb.read(magic);
            if (n < 2) {
                throw new EOFException("File is too small to be valid NBT: " + path);
            }
            pb.unread(magic, 0, n);
            boolean gzip = (magic[0] == (byte) 0x1f) && (magic[1] == (byte) 0x8b);
            InputStream stream = gzip ? new GZIPInputStream(pb, 65536) : pb;
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(stream, 65536))) {
                int rootType = in.readUnsignedByte();
                if (rootType != TAG_COMPOUND) {
                    throw new IOException("Expected root TAG_Compound (10), got " + rootType);
                }
                readString(in); // root tag name
                return readCompound(in);
            }
        }
    }

    private static Object readPayload(DataInputStream in, int type) throws IOException {
        return switch (type) {
            case TAG_BYTE -> in.readByte();
            case TAG_SHORT -> in.readShort();
            case TAG_INT -> in.readInt();
            case TAG_LONG -> in.readLong();
            case TAG_FLOAT -> in.readFloat();
            case TAG_DOUBLE -> in.readDouble();
            case TAG_BYTE_ARRAY -> readByteArray(in);
            case TAG_STRING -> readString(in);
            case TAG_LIST -> readList(in);
            case TAG_COMPOUND -> readCompound(in);
            case TAG_INT_ARRAY -> readIntArray(in);
            case TAG_LONG_ARRAY -> readLongArray(in);
            default -> throw new IOException("Unknown NBT tag type: " + type);
        };
    }

    private static String readString(DataInputStream in) throws IOException {
        int len = in.readUnsignedShort();
        byte[] bytes = in.readNBytes(len);
        if (bytes.length != len) {
            throw new EOFException("Unexpected end of stream reading NBT string of length " + len);
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static byte[] readByteArray(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0) throw new IOException("Negative NBT byte array length: " + len);
        byte[] data = in.readNBytes(len);
        if (data.length != len) {
            throw new EOFException("Unexpected end of stream reading NBT byte array of length " + len);
        }
        return data;
    }

    private static int[] readIntArray(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0) throw new IOException("Negative NBT int array length: " + len);
        int[] data = new int[len];
        for (int i = 0; i < len; i++) {
            data[i] = in.readInt();
        }
        return data;
    }

    private static long[] readLongArray(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0) throw new IOException("Negative NBT long array length: " + len);
        long[] data = new long[len];
        for (int i = 0; i < len; i++) {
            data[i] = in.readLong();
        }
        return data;
    }

    private static List<Object> readList(DataInputStream in) throws IOException {
        int elemType = in.readUnsignedByte();
        int len = in.readInt();
        if (len < 0) throw new IOException("Negative NBT list length: " + len);
        if (len == 0 || elemType == TAG_END) {
            return List.of();
        }
        List<Object> list = new ArrayList<>(Math.min(len, 1024));
        for (int i = 0; i < len; i++) {
            list.add(readPayload(in, elemType));
        }
        return list;
    }

    private static NbtCompound readCompound(DataInputStream in) throws IOException {
        Map<String, Object> map = new LinkedHashMap<>();
        while (true) {
            int type = in.readUnsignedByte();
            if (type == TAG_END) break;
            String name = readString(in);
            Object val = readPayload(in, type);
            map.put(name, val);
        }
        return new NbtCompound(map);
    }

    public static final class NbtCompound {
        private final Map<String, Object> values;

        NbtCompound(Map<String, Object> values) {
            this.values = values;
        }

        public boolean has(String key) {
            return values.containsKey(key);
        }

        public Object get(String key) {
            return values.get(key);
        }

        public Set<Map.Entry<String, Object>> entries() {
            return values.entrySet();
        }

        public int getInt(String key, int fallback) {
            Object v = values.get(key);
            return v instanceof Number n ? n.intValue() : fallback;
        }

        public short getShort(String key, short fallback) {
            Object v = values.get(key);
            return v instanceof Number n ? n.shortValue() : fallback;
        }

        public int getUnsignedShort(String key) throws IOException {
            Object v = values.get(key);
            if (!(v instanceof Short s)) {
                throw new IOException("Missing or invalid short tag: " + key);
            }
            return Short.toUnsignedInt(s);
        }

        public byte[] getByteArray(String key) throws IOException {
            Object v = values.get(key);
            if (!(v instanceof byte[] arr)) {
                throw new IOException("Missing or invalid byte array tag: " + key);
            }
            return arr;
        }

        public int[] getIntArray(String key) {
            Object v = values.get(key);
            return v instanceof int[] arr ? arr : null;
        }

        public NbtCompound getCompound(String key) {
            Object v = values.get(key);
            return v instanceof NbtCompound c ? c : null;
        }
    }
}
