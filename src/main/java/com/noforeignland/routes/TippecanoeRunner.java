package com.noforeignland.routes;

import com.noforeignland.common.base.util.NflLogger;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Runs the tippecanoe command-line tool to build a folder of {z}/{x}/{y}.pbf vector tiles.
 * Runs at low priority with a capped thread count so it doesn't take over the machine.
 */
@Component
public class TippecanoeRunner {

    private static final NflLogger log = NflLogger.getLogger(TippecanoeRunner.class.getName());

    private final RoutesProperties properties;

    public TippecanoeRunner(RoutesProperties properties) {
        this.properties = properties;
    }

    public void buildTiles(Path geoJsonFile, Path tilesDir) throws IOException, InterruptedException {
        List<String> command = List.of(
                "nice", "-n", "10",               // low CPU priority
                properties.tippecanoePath(),
                "-e", tilesDir.toString(),        // write a folder of tiles
                "-l", "heat",                     // layer name used by the map style
                "-Z" + properties.minZoom(), "-z" + properties.maxZoom(), // the map enlarges max-zoom tiles beyond this
                "--drop-densest-as-needed",       // only thin if a tile is still too big
                "--no-tile-compression",          // plain .pbf so a simple local server can serve them
                "--force",                        // replace the previous build
                "-P",                             // parallel read of the line-delimited input
                geoJsonFile.toString());

        log.info("Running: %s", String.join(" ", command));
        ProcessBuilder builder = new ProcessBuilder(command).inheritIO();
        builder.environment().put("TIPPECANOE_MAX_THREADS", String.valueOf(properties.tippecanoeMaxThreads()));
        Process process = builder.start();
        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new IllegalStateException(String.format("tippecanoe failed with exit code %s", exitCode));
        }
    }
}
