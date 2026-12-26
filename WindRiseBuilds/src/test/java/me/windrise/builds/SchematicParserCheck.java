package me.windrise.builds;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Dev-only standalone check to verify parsing of Sponge .schem files.
 * Lives in src/test/java so it is NOT packaged into WindRiseBuilds-1.0.0.jar.
 */
public final class SchematicParserCheck {
    private SchematicParserCheck() {}

    public static void main(String[] args) throws IOException {
        Path dir = Path.of(args.length > 0 ? args[0] : "..").toAbsolutePath().normalize();
        System.out.println("Scanning directory: " + dir);

        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.schem")) {
            for (Path p : stream) {
                if (Files.isRegularFile(p)) files.add(p);
            }
        }
        files.sort(Comparator.comparing(p -> p.getFileName().toString()));

        if (files.isEmpty()) {
            System.out.println("No .schem files found.");
            return;
        }

        for (Path p : files) {
            long startMs = System.currentTimeMillis();
            Schematic schem = Schematic.load(p);
            Schematic.Header h = schem.header();
            long nonAir = schem.countNonAirBlocks();
            long elapsedMs = System.currentTimeMillis() - startMs;

            System.out.printf(
                    "%s | v%d (DataVersion %d) | size=%dx%dx%d (total=%d) | offset=(%d,%d,%d) | palette=%d | nonAir=%d | parsedIn=%dms%n",
                    p.getFileName(),
                    h.version(),
                    h.dataVersion(),
                    h.width(), h.height(), h.length(),
                    h.totalBlocks(),
                    h.offsetX(), h.offsetY(), h.offsetZ(),
                    schem.paletteEntryCount(),
                    nonAir,
                    elapsedMs
            );
        }
    }
}
