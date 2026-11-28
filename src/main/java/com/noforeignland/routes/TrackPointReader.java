package com.noforeignland.routes;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.noforeignland.common.base.util.NflLogger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Streams BoatPositionFix records grouped by boat, without loading the table into memory.
 */
@Component
public class TrackPointReader {

    private static final NflLogger log = NflLogger.getLogger(TrackPointReader.class.getName());

    // the (boatId, dateTime) index provides the ordering, so MySQL doesn't sort the path text
    private static final String SQL = """
            SELECT boatId, path
            FROM BoatPositionFix FORCE INDEX (by_boat_id_and_time)
            WHERE boatId IS NOT NULL AND LENGTH(path) > 40
            ORDER BY boatId, dateTime
            """;

    // every fix, including single positions without a path (used for the total distance)
    private static final String ALL_FIXES_SQL = """
            SELECT boatId, dateTime, lat, lon, path
            FROM BoatPositionFix FORCE INDEX (by_boat_id_and_time)
            WHERE boatId IS NOT NULL
            ORDER BY boatId, dateTime
            """;

    private static final Type PATH_TYPE = new TypeToken<List<PathPoint>>() {
    }.getType();

    private final JdbcTemplate streamingJdbcTemplate;
    private final Gson gson = new Gson();

    public TrackPointReader(DataSource dataSource) {
        this.streamingJdbcTemplate = new JdbcTemplate(dataSource);
        // MySQL Connector/J streams rows one at a time only with this fetch size
        this.streamingJdbcTemplate.setFetchSize(Integer.MIN_VALUE);
    }

    /**
     * Calls boatConsumer once per boat with all of that boat's path points. Single positions are ignored.
     */
    public ReadStats streamBoatTracks(BiConsumer<Long, List<PathPoint>> boatConsumer) {
        BoatAccumulator accumulator = new BoatAccumulator(boatConsumer);
        streamingJdbcTemplate.query(SQL, (RowCallbackHandler) rs ->
                accumulator.add(rs.getLong("boatId"), rs.getString("path"), null));
        accumulator.flush();
        return new ReadStats(accumulator.records, accumulator.boats, accumulator.points, accumulator.parseErrors);
    }

    /**
     * Calls boatConsumer once per boat with all of its points: path points, plus the position of fixes without a path.
     */
    public ReadStats streamAllBoatPositions(BiConsumer<Long, List<PathPoint>> boatConsumer) {
        BoatAccumulator accumulator = new BoatAccumulator(boatConsumer);
        streamingJdbcTemplate.query(ALL_FIXES_SQL, (RowCallbackHandler) rs -> accumulator.add(
                rs.getLong("boatId"),
                rs.getString("path"),
                new PathPoint(rs.getObject("dateTime", Long.class), rs.getObject("lat", Double.class), rs.getObject("lon", Double.class))));
        accumulator.flush();
        return new ReadStats(accumulator.records, accumulator.boats, accumulator.points, accumulator.parseErrors);
    }

    public record ReadStats(long records, long boats, long points, long parseErrors) {
    }

    private class BoatAccumulator {
        private final BiConsumer<Long, List<PathPoint>> boatConsumer;
        private Long currentBoatId;
        private List<PathPoint> currentPoints = new ArrayList<>();
        private long records;
        private long boats;
        private long points;
        private long parseErrors;

        BoatAccumulator(BiConsumer<Long, List<PathPoint>> boatConsumer) {
            this.boatConsumer = boatConsumer;
        }

        /**
         * @param fixPosition the fix's own position, used when it has no path (null to ignore single positions)
         */
        void add(long boatId, String path, PathPoint fixPosition) {
            if (currentBoatId != null && currentBoatId != boatId) {
                flush();
            }
            currentBoatId = boatId;
            records++;
            if (path != null && path.length() > 40) {
                try {
                    List<PathPoint> parsed = gson.fromJson(path, PATH_TYPE);
                    if (parsed != null) {
                        currentPoints.addAll(parsed);
                        points += parsed.size();
                    }
                } catch (JsonParseException e) {
                    parseErrors++;
                    log.debug("Unparseable path for (boatId: %s): %s", boatId, e.getMessage());
                }
            } else if (fixPosition != null && fixPosition.isValid()) {
                currentPoints.add(fixPosition);
                points++;
            }
        }

        void flush() {
            if (currentBoatId != null) {
                boatConsumer.accept(currentBoatId, currentPoints);
                boats++;
                if (boats % 1000 == 0) {
                    log.info("Processed %s boats (%s records, %s points)", boats, records, points);
                }
            }
            currentBoatId = null;
            currentPoints = new ArrayList<>();
        }
    }
}
