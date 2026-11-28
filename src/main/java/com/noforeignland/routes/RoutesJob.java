package com.noforeignland.routes;

import com.noforeignland.common.base.util.JsonUtils;
import com.noforeignland.common.base.util.NflLogger;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Streams the tracks once, writes the filtered track lines as GeoJSON, builds the tiles, then writes meta.json.
 */
@Component
@ConditionalOnProperty(name = "nfl.routes.task", havingValue = "tiles", matchIfMissing = true)
public class RoutesJob implements ApplicationRunner {

    private static final NflLogger log = NflLogger.getLogger(RoutesJob.class.getName());

    private final RoutesProperties properties;
    private final TrackPointReader reader;
    private final BoatTrackProcessor processor;
    private final GeoJsonWriter writer;
    private final TippecanoeRunner tippecanoe;

    public RoutesJob(RoutesProperties properties, TrackPointReader reader, BoatTrackProcessor processor,
                      GeoJsonWriter writer, TippecanoeRunner tippecanoe) {
        this.properties = properties;
        this.reader = reader;
        this.processor = processor;
        this.writer = writer;
        this.tippecanoe = tippecanoe;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        buildTiles();
    }

    private void buildTiles() throws Exception {
        Path outputDir = Path.of(properties.outputDir()).toAbsolutePath();
        Files.createDirectories(outputDir);
        Path geoJsonFile = outputDir.resolve("tracks.geojsonl");
        Path tilesDir = outputDir.resolve("tiles");
        Path metaFile = outputDir.resolve("meta.json");

        long start = System.currentTimeMillis();
        long[] lines = {0};
        TrackPointReader.ReadStats readStats;
        log.info("Reading tracks...");
        try (BufferedWriter geoJson = Files.newBufferedWriter(geoJsonFile)) {
            readStats = reader.streamBoatTracks((boatId, points) ->
                    processor.tracksForBoat(points).forEach(track -> {
                        writer.writeTrack(geoJson, track);
                        lines[0]++;
                    }));
        }
        log.info("Read %s", readStats);
        log.info("Segments: %s", processor.getStats());
        log.info("Wrote %s track lines to %s", lines[0], geoJsonFile);
        long writeDone = System.currentTimeMillis();

        tippecanoe.buildTiles(geoJsonFile, tilesDir);
        long tilesDone = System.currentTimeMillis();

        // written last, so the viewer only picks up a new build once its tiles are complete
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("generatedTime", System.currentTimeMillis());
        meta.put("minZoom", properties.minZoom());
        meta.put("maxZoom", properties.maxZoom());
        Files.writeString(metaFile, JsonUtils.toPrettyJson(meta));

        log.info("Done. Read and write: %ss, tiles: %ss. Output: %s",
                (writeDone - start) / 1000, (tilesDone - writeDone) / 1000, outputDir);
    }
}
