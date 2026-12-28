import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.List;
import java.util.zip.*;

public final class BuildBossPacks {
    private static final Path ROOT = Path.of(".").toAbsolutePath().normalize();
    private static final Path JAVA_V8 = ROOT.resolve("WindRise-BossGear-Java-v8.zip");
    private static final Path GEYSER_ZIP = ROOT.resolve("discord_12_28_2026_14_52.zip");
    private static final Path UPDATE_DIR = ROOT.resolve("BossesUpdate");
    private static final Path RP_DIR = UPDATE_DIR.resolve("WindRiseBosses_RP");
    private static final Path OUT_DIR = UPDATE_DIR.resolve("output");

    private record ItemSpec(String id, String displayName, String mcMaterial, int cmd, String parent, String mappingFile) {}

    private static final List<ItemSpec> ITEMS = List.of(
            new ItemSpec("silbon_hat", "El Silbón's Wide Hat", "minecraft:carved_pumpkin", 1001, "minecraft:item/generated", "armor"),
            new ItemSpec("silbon_sack", "Sack of Whistling Bones", "minecraft:iron_hoe", 1002, "minecraft:item/handheld", "weapons"),
            new ItemSpec("krampus_horns", "Krampus Horns", "minecraft:carved_pumpkin", 2001, "minecraft:item/generated", "armor"),
            new ItemSpec("krampus_rod", "Krampus's Birch Rod", "minecraft:blaze_rod", 2002, "minecraft:item/handheld", "weapons"),
            new ItemSpec("rusted_chains", "Rusted Chains", "minecraft:iron_chain", 2003, "minecraft:item/handheld", "weapons"),
            new ItemSpec("cursed_coal", "Lump of Cursed Coal", "minecraft:coal", 2004, "minecraft:item/generated", "weapons")
    );

    public static void main(String[] args) throws Exception {
        Files.createDirectories(RP_DIR.resolve("assets/windrise/items"));
        Files.createDirectories(RP_DIR.resolve("assets/windrise/models/item"));
        Files.createDirectories(RP_DIR.resolve("assets/windrise/textures/item"));
        Files.createDirectories(RP_DIR.resolve("assets/windrise/sounds/boss/silbon"));
        Files.createDirectories(RP_DIR.resolve("assets/windrise/sounds/boss/krampus"));
        Files.createDirectories(OUT_DIR.resolve("Geyser-Spigot/packs"));
        Files.createDirectories(OUT_DIR.resolve("Geyser-Spigot/custom_mappings"));

        // 1. Generate 6 crisp 32x32 pixel-art PNG textures
        Map<String, byte[]> texturePngs = new LinkedHashMap<>();
        texturePngs.put("silbon_hat", toPngBytes(drawSilbonHat()));
        texturePngs.put("silbon_sack", toPngBytes(drawSilbonSack()));
        texturePngs.put("krampus_horns", toPngBytes(drawKrampusHorns()));
        texturePngs.put("krampus_rod", toPngBytes(drawKrampusRod()));
        texturePngs.put("rusted_chains", toPngBytes(drawRustedChains()));
        texturePngs.put("cursed_coal", toPngBytes(drawCursedCoal()));

        for (var e : texturePngs.entrySet()) {
            Files.write(RP_DIR.resolve("assets/windrise/textures/item/" + e.getKey() + ".png"), e.getValue());
        }
        byte[] packIcon = toPngBytes(drawPackIcon());
        Files.write(RP_DIR.resolve("pack.png"), packIcon);

        // 2. Write standalone WindRiseBosses_RP metadata, item defs, models, sounds.json, README_SOUNDS.txt
        String packMcmeta = """
                {
                  "pack": {
                    "description": "WindRise Bosses (El Silbon & Krampus)",
                    "min_format": [75, 0],
                    "max_format": [999, 0],
                    "pack_format": 84
                  }
                }
                """;
        Files.writeString(RP_DIR.resolve("pack.mcmeta"), packMcmeta, StandardCharsets.UTF_8);

        for (ItemSpec item : ITEMS) {
            String itemDef = "{\"model\": {\"type\": \"minecraft:model\", \"model\": \"windrise:item/" + item.id + "\"}}";
            String modelDef = "{\"parent\": \"" + item.parent + "\", \"textures\": {\"layer0\": \"windrise:item/" + item.id + "\"}}";
            Files.writeString(RP_DIR.resolve("assets/windrise/items/" + item.id + ".json"), itemDef, StandardCharsets.UTF_8);
            Files.writeString(RP_DIR.resolve("assets/windrise/models/item/" + item.id + ".json"), modelDef, StandardCharsets.UTF_8);
        }

        String standaloneSounds = """
                {
                  "boss.silbon.whistle": {
                    "category": "hostile",
                    "sounds": [
                      {"name": "windrise:boss/silbon/whistle", "stream": false}
                    ]
                  },
                  "boss.silbon.ambient": {
                    "category": "hostile",
                    "sounds": [
                      {"name": "windrise:boss/silbon/ambient", "stream": false}
                    ]
                  },
                  "boss.krampus.chains": {
                    "category": "hostile",
                    "sounds": [
                      {"name": "windrise:boss/krampus/chains", "stream": false}
                    ]
                  },
                  "boss.krampus.roar": {
                    "category": "hostile",
                    "sounds": [
                      {"name": "windrise:boss/krampus/roar", "stream": false}
                    ]
                  }
                }
                """;
        Files.writeString(RP_DIR.resolve("assets/windrise/sounds.json"), standaloneSounds, StandardCharsets.UTF_8);

        String readmeSounds = """
                Custom Audio Instructions (WindRiseBosses)
                ==========================================
                The plugin already plays pitched vanilla fallback sounds by default
                (sounds.use-vanilla-fallback: true in plugins/WindRiseBosses/config.yml).

                To add your own custom .ogg sound effects (mono, Ogg Vorbis):
                  - assets/windrise/sounds/boss/silbon/whistle.ogg   -> windrise:boss.silbon.whistle
                  - assets/windrise/sounds/boss/silbon/ambient.ogg   -> windrise:boss.silbon.ambient
                  - assets/windrise/sounds/boss/krampus/chains.ogg   -> windrise:boss.krampus.chains
                  - assets/windrise/sounds/boss/krampus/roar.ogg     -> windrise:boss.krampus.roar

                Then re-run BuildBossPacks.java to repackage the ZIP/mcpack and get the new SHA-1!
                """;
        Files.writeString(RP_DIR.resolve("README_SOUNDS.txt"), readmeSounds, StandardCharsets.UTF_8);

        // 3. Zip standalone WindRiseBosses_RP.zip
        Path standaloneZip = OUT_DIR.resolve("WindRiseBosses_RP.zip");
        zipDirectory(RP_DIR, standaloneZip);
        String standaloneSha1 = sha1(standaloneZip);
        System.out.println("Standalone RP: " + standaloneZip + " (" + Files.size(standaloneZip) + " bytes) SHA1=" + standaloneSha1);

        // 4. Merge into WindRise-BossGear-Java-v8.zip -> WindRise-BossGear-Java-v9.zip
        Path javaV9 = OUT_DIR.resolve("WindRise-BossGear-Java-v9.zip");
        buildMergedJavaV9(texturePngs, javaV9);
        String javaV9Sha1 = sha1(javaV9);
        System.out.println("Merged Java v9: " + javaV9 + " (" + Files.size(javaV9) + " bytes) SHA1=" + javaV9Sha1);

        // 5. Merge into WindRise-BossGear-Bedrock-v3.mcpack -> v4.mcpack + update Geyser custom_mappings
        Path bedrockV4 = OUT_DIR.resolve("Geyser-Spigot/packs/WindRise-BossGear-Bedrock-v4.mcpack");
        Path weaponsMapOut = OUT_DIR.resolve("Geyser-Spigot/custom_mappings/windrise_weapons.json");
        Path armorMapOut = OUT_DIR.resolve("Geyser-Spigot/custom_mappings/windrise_armor.json");
        buildMergedBedrockAndMappings(texturePngs, bedrockV4, weaponsMapOut, armorMapOut);
        String bedrockSha1 = sha1(bedrockV4);
        System.out.println("Merged Bedrock v4: " + bedrockV4 + " (" + Files.size(bedrockV4) + " bytes) SHA1=" + bedrockSha1);

        // Write SHA-1 manifest file for easy copy-paste
        String shaReport = "WindRise-BossGear-Java-v9.zip SHA1: " + javaV9Sha1 + "\n"
                + "WindRise-BossGear-Bedrock-v4.mcpack SHA1: " + bedrockSha1 + "\n"
                + "WindRiseBosses_RP.zip SHA1: " + standaloneSha1 + "\n";
        Files.writeString(OUT_DIR.resolve("SHA1_HASHES.txt"), shaReport, StandardCharsets.UTF_8);
    }

    private static void buildMergedJavaV9(Map<String, byte[]> texturePngs, Path outZip) throws Exception {
        Set<String> added = new HashSet<>();
        try (ZipFile in = new ZipFile(JAVA_V8.toFile());
             ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(outZip))) {
            out.setLevel(Deflater.DEFAULT_COMPRESSION);
            Enumeration<? extends ZipEntry> en = in.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                byte[] data;
                try (InputStream is = in.getInputStream(e)) {
                    data = is.readAllBytes();
                }
                if (name.equals("pack.mcmeta")) {
                    String meta = new String(data, StandardCharsets.UTF_8)
                            .replace("WindRise Boss Gear", "WindRise Boss Gear v9 (incl. El Silbon & Krampus)");
                    data = meta.getBytes(StandardCharsets.UTF_8);
                } else if (name.equals("assets/windrise/sounds.json")) {
                    String json = new String(data, StandardCharsets.UTF_8);
                    String additions = """
                             "boss.silbon.whistle": {
                              "category": "hostile",
                              "sounds": [{"name": "windrise:boss/silbon/whistle", "stream": false}]
                             },
                             "boss.silbon.ambient": {
                              "category": "hostile",
                              "sounds": [{"name": "windrise:boss/silbon/ambient", "stream": false}]
                             },
                             "boss.krampus.chains": {
                              "category": "hostile",
                              "sounds": [{"name": "windrise:boss/krampus/chains", "stream": false}]
                             },
                             "boss.krampus.roar": {
                              "category": "hostile",
                              "sounds": [{"name": "windrise:boss/krampus/roar", "stream": false}]
                             }""";
                    if (!json.contains("\"boss.silbon.whistle\"")) {
                        json = appendObjectEntries(json, json.lastIndexOf('}'), additions);
                    }
                    checkBalancedJson(json, "java sounds.json");
                    data = json.getBytes(StandardCharsets.UTF_8);
                }
                putEntry(out, name, data);
                added.add(name);
            }

            for (ItemSpec item : ITEMS) {
                String defPath = "assets/windrise/items/" + item.id + ".json";
                String modelPath = "assets/windrise/models/item/" + item.id + ".json";
                String texPath = "assets/windrise/textures/item/" + item.id + ".png";
                if (!added.contains(defPath)) {
                    putEntry(out, defPath, ("{\"model\": {\"type\": \"minecraft:model\", \"model\": \"windrise:item/" + item.id + "\"}}").getBytes(StandardCharsets.UTF_8));
                }
                if (!added.contains(modelPath)) {
                    putEntry(out, modelPath, ("{\"parent\": \"" + item.parent + "\", \"textures\": {\"layer0\": \"windrise:item/" + item.id + "\"}}").getBytes(StandardCharsets.UTF_8));
                }
                if (!added.contains(texPath)) {
                    putEntry(out, texPath, texturePngs.get(item.id));
                }
            }
        }
    }

    private static void buildMergedBedrockAndMappings(Map<String, byte[]> texturePngs,
                                                      Path bedrockOut, Path weaponsOut, Path armorOut) throws Exception {
        byte[] bedrockV3Bytes = null;
        byte[] weaponsBytes = null;
        byte[] armorBytes = null;

        try (ZipFile gz = new ZipFile(GEYSER_ZIP.toFile())) {
            bedrockV3Bytes = readZipEntry(gz, "Geyser-Spigot/packs/WindRise-BossGear-Bedrock-v3.mcpack");
            weaponsBytes = readZipEntry(gz, "Geyser-Spigot/custom_mappings/windrise_weapons.json");
            armorBytes = readZipEntry(gz, "Geyser-Spigot/custom_mappings/windrise_armor.json");
        }

        // Write temp v3 mcpack to read via ZipFile
        Path tmpV3 = UPDATE_DIR.resolve("tools/tmp_v3.mcpack");
        Files.write(tmpV3, bedrockV3Bytes);
        Set<String> added = new HashSet<>();
        try (ZipFile in = new ZipFile(tmpV3.toFile());
             ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(bedrockOut))) {
            out.setLevel(Deflater.DEFAULT_COMPRESSION);
            Enumeration<? extends ZipEntry> en = in.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                byte[] data;
                try (InputStream is = in.getInputStream(e)) {
                    data = is.readAllBytes();
                }
                if (name.equals("manifest.json")) {
                    String m = new String(data, StandardCharsets.UTF_8)
                            .replace("\"version\": [\n      3,\n      0,\n      0\n    ]",
                                     "\"version\": [\n      4,\n      0,\n      0\n    ]")
                            .replace("\"version\": [3, 0, 0]", "\"version\": [4, 0, 0]");
                    checkBalancedJson(m, "bedrock manifest.json");
                    data = m.getBytes(StandardCharsets.UTF_8);
                } else if (name.equals("textures/item_texture.json")) {
                    String json = new String(data, StandardCharsets.UTF_8);
                    StringBuilder sb = new StringBuilder();
                    boolean first = true;
                    for (ItemSpec item : ITEMS) {
                        String key = "windrise_" + item.id;
                        if (json.contains("\"" + key + "\"")) continue;
                        if (!first) sb.append(",\n");
                        first = false;
                        sb.append("    \"").append(key).append("\": {\n")
                          .append("      \"textures\": \"textures/items/").append(key).append("\"\n")
                          .append("    }");
                    }
                    if (!sb.isEmpty()) {
                        int tdIdx = json.indexOf("\"texture_data\"");
                        int open = json.indexOf('{', tdIdx);
                        int close = findMatchingClose(json, open, '{', '}');
                        json = appendObjectEntries(json, close, sb.toString());
                    }
                    checkBalancedJson(json, "bedrock item_texture.json");
                    data = json.getBytes(StandardCharsets.UTF_8);
                } else if (name.equals("sounds/sound_definitions.json")) {
                    String json = new String(data, StandardCharsets.UTF_8);
                    String additions = """
                             "windrise:boss.silbon.whistle": {
                              "category": "hostile",
                              "sounds": [{"name": "sounds/boss/silbon/whistle", "stream": false}]
                             },
                             "windrise:boss.silbon.ambient": {
                              "category": "hostile",
                              "sounds": [{"name": "sounds/boss/silbon/ambient", "stream": false}]
                             },
                             "windrise:boss.krampus.chains": {
                              "category": "hostile",
                              "sounds": [{"name": "sounds/boss/krampus/chains", "stream": false}]
                             },
                             "windrise:boss.krampus.roar": {
                              "category": "hostile",
                              "sounds": [{"name": "sounds/boss/krampus/roar", "stream": false}]
                             }""";
                    if (!json.contains("\"windrise:boss.silbon.whistle\"")) {
                        int sdIdx = json.indexOf("\"sound_definitions\"");
                        int open = json.indexOf('{', sdIdx);
                        int close = findMatchingClose(json, open, '{', '}');
                        json = appendObjectEntries(json, close, additions);
                    }
                    checkBalancedJson(json, "bedrock sound_definitions.json");
                    data = json.getBytes(StandardCharsets.UTF_8);
                }
                putEntry(out, name, data);
                added.add(name);
            }
            for (ItemSpec item : ITEMS) {
                String texPath = "textures/items/windrise_" + item.id + ".png";
                if (!added.contains(texPath)) {
                    putEntry(out, texPath, texturePngs.get(item.id));
                }
            }
        } finally {
            Files.deleteIfExists(tmpV3);
        }

        // Update Geyser custom mappings (weapons & armor)
        String weaponsJson = new String(weaponsBytes, StandardCharsets.UTF_8);
        String armorJson = new String(armorBytes, StandardCharsets.UTF_8);

        for (ItemSpec item : ITEMS) {
            if ("weapons".equals(item.mappingFile)) {
                weaponsJson = insertGeyserMapping(weaponsJson, item);
            } else {
                armorJson = insertGeyserMapping(armorJson, item);
            }
        }

        checkBalancedJson(weaponsJson, "windrise_weapons.json");
        checkBalancedJson(armorJson, "windrise_armor.json");
        Files.writeString(weaponsOut, weaponsJson, StandardCharsets.UTF_8);
        Files.writeString(armorOut, armorJson, StandardCharsets.UTF_8);
    }

    private static String insertGeyserMapping(String json, ItemSpec item) {
        if (json.contains("\"windrise:" + item.id + "\"")) return json;
        String entry = """
                   {
                    "type": "definition",
                    "model": "windrise:%s",
                    "bedrock_identifier": "windrise:%s",
                    "display_name": "%s",
                    "bedrock_options": {
                     "icon": "windrise_%s",
                     "creative_category": "none"
                    }
                   }""".formatted(item.id, item.id, item.displayName, item.id);

        String matKey = "\"" + item.mcMaterial + "\"";
        int keyIdx = json.indexOf(matKey);
        if (keyIdx >= 0) {
            int arrOpen = json.indexOf('[', keyIdx);
            int arrClose = findMatchingClose(json, arrOpen, '[', ']');
            return appendArrayEntry(json, arrClose, entry);
        }
        int itemsIdx = json.indexOf("\"items\"");
        int objOpen = json.indexOf('{', itemsIdx);
        int objClose = findMatchingClose(json, objOpen, '{', '}');
        String newMatBlock = "  " + matKey + ": [\n" + entry + "\n  ]";
        return appendObjectEntries(json, objClose, newMatBlock);
    }

    private static String appendObjectEntries(String json, int closeBraceIdx, String entries) {
        int prev = closeBraceIdx - 1;
        while (prev >= 0 && Character.isWhitespace(json.charAt(prev))) prev--;
        boolean needsComma = prev >= 0 && json.charAt(prev) != '{';
        return json.substring(0, prev + 1) + (needsComma ? "," : "") + "\n" + entries + "\n" + json.substring(closeBraceIdx);
    }

    private static String appendArrayEntry(String json, int closeBracketIdx, String entry) {
        int prev = closeBracketIdx - 1;
        while (prev >= 0 && Character.isWhitespace(json.charAt(prev))) prev--;
        boolean needsComma = prev >= 0 && json.charAt(prev) != '[';
        return json.substring(0, prev + 1) + (needsComma ? "," : "") + "\n" + entry + "\n  " + json.substring(closeBracketIdx);
    }

    private static int findMatchingClose(String s, int openIdx, char openCh, char closeCh) {
        int depth = 0;
        boolean inStr = false;
        boolean esc = false;
        for (int i = openIdx; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == openCh) depth++;
            else if (c == closeCh) {
                depth--;
                if (depth == 0) return i;
            }
        }
        throw new IllegalStateException("Unclosed " + openCh + " at index " + openIdx);
    }

    private static void checkBalancedJson(String s, String label) {
        Deque<Character> stack = new ArrayDeque<>();
        boolean inStr = false, esc = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == '{' || c == '[') stack.push(c);
            else if (c == '}') {
                if (stack.isEmpty() || stack.pop() != '{') throw new IllegalStateException("Unbalanced } in " + label + " at " + i);
            } else if (c == ']') {
                if (stack.isEmpty() || stack.pop() != '[') throw new IllegalStateException("Unbalanced ] in " + label + " at " + i);
            }
        }
        if (inStr || !stack.isEmpty()) throw new IllegalStateException("Invalid JSON balance in " + label);
    }

    private static byte[] readZipEntry(ZipFile zf, String name) throws IOException {
        ZipEntry e = zf.getEntry(name);
        if (e == null) throw new FileNotFoundException("Missing entry " + name);
        try (InputStream is = zf.getInputStream(e)) {
            return is.readAllBytes();
        }
    }

    private static void putEntry(ZipOutputStream out, String name, byte[] data) throws IOException {
        ZipEntry ne = new ZipEntry(name);
        out.putNextEntry(ne);
        out.write(data);
        out.closeEntry();
    }

    private static void zipDirectory(Path dir, Path outZip) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(outZip))) {
            Files.walk(dir).filter(Files::isRegularFile).sorted().forEach(p -> {
                String rel = dir.relativize(p).toString().replace('\\', '/');
                try {
                    putEntry(out, rel, Files.readAllBytes(p));
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });
        }
    }

    private static String sha1(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-1");
        md.update(Files.readAllBytes(file));
        byte[] digest = md.digest();
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] toPngBytes(BufferedImage img) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "PNG", baos);
        return baos.toByteArray();
    }

    // --- 32x32 Dark-Fantasy Pixel-Art Texture Generators ---

    private static BufferedImage blank() {
        return new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
    }

    private static BufferedImage drawSilbonHat() {
        BufferedImage img = blank();
        Graphics2D g = img.createGraphics();
        // Shadowy wide brim
        g.setColor(new Color(20, 20, 24));
        g.fillRoundRect(1, 18, 30, 8, 8, 6);
        g.setColor(new Color(42, 42, 50));
        g.fillRoundRect(2, 17, 28, 6, 8, 6);
        g.setColor(new Color(62, 62, 72));
        g.fillRect(4, 18, 24, 2);
        // Tall weathered crown
        g.setColor(new Color(18, 18, 22));
        g.fillRect(8, 6, 16, 13);
        g.setColor(new Color(38, 38, 46));
        g.fillRect(9, 7, 14, 12);
        g.setColor(new Color(58, 58, 68));
        g.fillRect(10, 8, 6, 9);
        // Pale ghostly hat band
        g.setColor(new Color(185, 195, 200));
        g.fillRect(9, 15, 14, 3);
        g.setColor(new Color(220, 235, 238));
        g.fillRect(10, 15, 9, 1);
        // Tattered notches on brim
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(3, 24, 2, 2);
        g.fillRect(25, 23, 2, 3);
        g.fillRect(13, 25, 2, 1);
        // Subtle skull-mist eyes peeking under brim
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(new Color(170, 245, 240, 230));
        g.fillRect(12, 22, 2, 2);
        g.fillRect(18, 22, 2, 2);
        g.dispose();
        return img;
    }

    private static BufferedImage drawSilbonSack() {
        BufferedImage img = blank();
        Graphics2D g = img.createGraphics();
        // Bones poking out the top
        g.setColor(new Color(235, 230, 215));
        g.fillRect(11, 3, 3, 8);
        g.fillRect(10, 2, 2, 2);
        g.fillRect(13, 2, 2, 2);
        g.fillRect(19, 4, 3, 7);
        g.fillRect(18, 3, 2, 2);
        g.fillRect(21, 3, 2, 2);
        // Mini skull peeking out
        g.fillRoundRect(13, 4, 7, 7, 2, 2);
        g.setColor(new Color(30, 28, 32));
        g.fillRect(14, 6, 2, 2);
        g.fillRect(17, 6, 2, 2);
        // Sack outline
        g.setColor(new Color(45, 34, 24));
        g.fillOval(5, 11, 22, 19);
        // Weathered burlap body
        g.setColor(new Color(122, 98, 70));
        g.fillOval(6, 12, 20, 17);
        g.setColor(new Color(148, 122, 88));
        g.fillOval(8, 14, 12, 12);
        g.setColor(new Color(88, 68, 48));
        g.fillRect(14, 14, 2, 14);
        // Rope tie
        g.setColor(new Color(196, 168, 112));
        g.fillRect(10, 11, 12, 3);
        g.setColor(new Color(138, 112, 68));
        g.fillRect(10, 13, 12, 1);
        // Patch & glowing soul seam
        g.setColor(new Color(98, 78, 56));
        g.fillRect(18, 20, 5, 4);
        g.setColor(new Color(140, 230, 235, 200));
        g.fillRect(9, 17, 2, 1);
        g.fillRect(22, 18, 1, 2);
        g.dispose();
        return img;
    }

    private static BufferedImage drawKrampusHorns() {
        BufferedImage img = blank();
        Graphics2D g = img.createGraphics();
        // Left & right curved obsidian horns
        int[][] left = {{12,24,6,4},{9,20,5,5},{7,15,5,6},{5,9,5,7},{7,5,4,5},{10,3,3,4}};
        for (int[] r : left) {
            g.setColor(new Color(22, 18, 20));
            g.fillRect(r[0]-1, r[1]-1, r[2]+2, r[3]+2);
            g.setColor(new Color(62, 52, 54));
            g.fillRect(r[0], r[1], r[2], r[3]);
            // Mirror right
            int rx = 32 - r[0] - r[2];
            g.setColor(new Color(22, 18, 20));
            g.fillRect(rx-1, r[1]-1, r[2]+2, r[3]+2);
            g.setColor(new Color(62, 52, 54));
            g.fillRect(rx, r[1], r[2], r[3]);
        }
        // Ridges & crimson tips
        g.setColor(new Color(185, 35, 35));
        g.fillRect(10, 3, 3, 3);
        g.fillRect(19, 3, 3, 3);
        g.setColor(new Color(120, 108, 112));
        for (int y = 9; y <= 21; y += 4) {
            g.fillRect(7, y, 4, 1);
            g.fillRect(21, y, 4, 1);
        }
        // Center iron band
        g.setColor(new Color(95, 25, 28));
        g.fillRect(10, 23, 12, 4);
        g.setColor(new Color(240, 195, 95));
        g.fillRect(14, 24, 4, 2);
        g.dispose();
        return img;
    }

    private static BufferedImage drawKrampusRod() {
        BufferedImage img = blank();
        Graphics2D g = img.createGraphics();
        // Diagonal birch switch shaft
        for (int i = 0; i < 22; i++) {
            int x = 5 + i;
            int y = 26 - i;
            g.setColor(new Color(55, 45, 38));
            g.fillRect(x - 1, y - 1, 4, 4);
            boolean darkBand = (i % 5 == 2);
            g.setColor(darkBand ? new Color(75, 65, 58) : new Color(222, 214, 196));
            g.fillRect(x, y, 2, 2);
        }
        // Branching birch twigs near top
        g.setColor(new Color(205, 195, 175));
        g.fillRect(22, 3, 2, 6);
        g.fillRect(24, 8, 5, 2);
        g.fillRect(18, 6, 4, 2);
        // Frost & ember bindings
        g.setColor(new Color(120, 215, 255));
        g.fillRect(15, 14, 4, 2);
        g.fillRect(21, 9, 4, 2);
        g.setColor(new Color(255, 85, 35));
        g.fillRect(25, 3, 3, 3);
        g.fillRect(27, 7, 2, 2);
        g.fillRect(17, 5, 2, 2);
        // Iron wire grip
        g.setColor(new Color(130, 50, 40));
        g.fillRect(5, 24, 4, 4);
        g.dispose();
        return img;
    }

    private static BufferedImage drawRustedChains() {
        BufferedImage img = blank();
        Graphics2D g = img.createGraphics();
        // 3 heavy diagonal interlocking chain links
        int[][] centers = {{9, 22}, {16, 15}, {23, 8}};
        for (int[] c : centers) {
            g.setColor(new Color(28, 22, 20));
            g.fillRoundRect(c[0]-6, c[1]-6, 12, 12, 5, 5);
            g.setColor(new Color(92, 86, 84));
            g.fillRoundRect(c[0]-5, c[1]-5, 10, 10, 4, 4);
            // Rust highlights
            g.setColor(new Color(168, 78, 36));
            g.fillRect(c[0]-4, c[1]-4, 4, 2);
            g.fillRect(c[0]+1, c[1]+2, 3, 2);
            // Hollow inside
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(c[0]-2, c[1]-2, 4, 4);
            g.setComposite(AlphaComposite.SrcOver);
        }
        // Iron sparkle
        g.setColor(new Color(195, 200, 208));
        g.fillRect(12, 11, 2, 1);
        g.fillRect(20, 4, 2, 1);
        g.dispose();
        return img;
    }

    private static BufferedImage drawCursedCoal() {
        BufferedImage img = blank();
        Graphics2D g = img.createGraphics();
        // Jagged dark coal rock
        g.setColor(new Color(16, 14, 18));
        g.fillPolygon(new int[]{8, 16, 25, 27, 22, 11, 5}, new int[]{8, 4, 9, 19, 27, 26, 17}, 7);
        g.setColor(new Color(42, 38, 46));
        g.fillPolygon(new int[]{9, 16, 24, 25, 21, 12, 7}, new int[]{9, 6, 10, 18, 25, 24, 17}, 7);
        g.setColor(new Color(68, 62, 74));
        g.fillPolygon(new int[]{10, 16, 20, 14, 9}, new int[]{10, 7, 12, 15, 14}, 5);
        // Glowing cursed crimson & soul-cyan cracks
        g.setColor(new Color(255, 55, 45));
        g.fillRect(14, 12, 2, 8);
        g.fillRect(16, 15, 5, 2);
        g.fillRect(11, 18, 4, 2);
        g.setColor(new Color(255, 180, 90));
        g.fillRect(14, 15, 2, 2);
        g.setColor(new Color(100, 235, 255));
        g.fillRect(19, 11, 2, 3);
        g.fillRect(10, 14, 2, 2);
        g.dispose();
        return img;
    }

    private static BufferedImage drawPackIcon() {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(18, 16, 24));
        g.fillRect(0, 0, 64, 64);
        g.setColor(new Color(185, 35, 45));
        g.fillRect(0, 0, 64, 4);
        g.fillRect(0, 60, 64, 4);
        g.drawImage(drawKrampusHorns(), 4, 6, 28, 28, null);
        g.drawImage(drawSilbonHat(), 32, 6, 28, 28, null);
        g.drawImage(drawSilbonSack(), 6, 32, 26, 26, null);
        g.drawImage(drawKrampusRod(), 34, 32, 26, 26, null);
        g.dispose();
        return img;
    }
}
